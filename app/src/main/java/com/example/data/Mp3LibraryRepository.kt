package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.model.LocalTrack
import com.example.model.NasRepositoryConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class FastLibraryScanResult(
    val tracks: List<LocalTrack>,
    val uncachedTrackIds: Set<String>,
    val folderCoverUris: Map<String, Uri> = emptyMap(),
    val trackArtistLogoUris: Map<String, Uri> = emptyMap(),
    val folderNameLogoUris: Map<String, Uri> = emptyMap(),
    val nasWarnings: List<String> = emptyList()
)

class Mp3LibraryRepository(
    private val context: Context,
    private val nasClient: NasMusicClient? = null
) {

    private val artCacheDir: File by lazy {
        File(context.filesDir, "album_art").apply { mkdirs() }
    }

    private val indexCacheFile: File by lazy {
        File(context.filesDir, "sonocast_library_index_v1.tsv")
    }

    private val supportedExtensions = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg")
    private val supportedCoverExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val preferredCoverNames = setOf("cover", "folder", "front", "album", "albumart", "artwork")
    private val artistLogoFileNames = setOf("logo", "artist_logo", "band_logo", "artist-logo", "band-logo")
    private val leadingTrackNumberRegex = Regex("^(\\d{1,3})[\\s._-]+")
    private val yearHintRegex = Regex("(19|20)\\d{2}")
    private val currentCacheSchemaVersion = 4

    /**
     * Instant cold-start hydration (< 50ms): loads the persisted library snapshot from disk
     * so tracks and cached album covers appear immediately while background discovery runs.
     */
    suspend fun loadCachedTracksInstant(): List<LocalTrack> = withContext(Dispatchers.IO) {
        val diskCache = readMetadataCache()
        if (diskCache.isEmpty()) return@withContext emptyList()

        val initial = diskCache.values.map { cached ->
            val token = stableToken(cached.id)
            val existingArt = File(artCacheDir, "$token.jpg")
                .takeIf { it.exists() && it.length() > 0L }
                ?.absolutePath
            LocalTrack(
                id = cached.id,
                streamToken = token,
                uri = Uri.parse(cached.id),
                title = cached.title,
                artist = cached.artist,
                album = cached.album,
                year = cached.year,
                trackNumber = cached.trackNumber,
                durationMs = cached.durationMs,
                bitrateKbps = cached.bitrateKbps,
                mimeType = cached.mimeType,
                fileSizeBytes = cached.sizeBytes,
                fileName = cached.fileName,
                albumArtPath = existingArt
            )
        }.sortedBy { it.title.lowercase() }

        propagateSharedAlbumArtwork(initial)
    }

    suspend fun clearMetadataCache() = withContext(Dispatchers.IO) {
        runCatching { indexCacheFile.delete() }
    }

    suspend fun clearMetadataAndArtworkCache() = withContext(Dispatchers.IO) {
        runCatching { indexCacheFile.delete() }
        runCatching {
            artCacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    /**
     * Background MP3 discovery: walks SAF folders and imported files, detecting embedded & folder
     * artwork and streaming newly discovered tracks live.
     */
    suspend fun discoverTracksInBackground(
        folderUris: Set<String>,
        fileUris: Set<String>,
        nasRepos: List<NasRepositoryConfig> = emptyList(),
        onDiscoveredBatch: ((List<LocalTrack>) -> Unit)? = null,
        onScanProgress: ((String) -> Unit)? = null
    ): FastLibraryScanResult = withContext(Dispatchers.IO) {
        val diskCache = readMetadataCache()
        val scanLock = Any()
        val discoveredTracks = LinkedHashMap<String, LocalTrack>()
        val uncachedIds = LinkedHashSet<String>()
        val folderCoverMap = LinkedHashMap<String, Uri>()
        val trackArtistLogoMap = LinkedHashMap<String, Uri>()
        val folderNameLogoMap = LinkedHashMap<String, Uri>()
        val pendingBatch = ArrayList<LocalTrack>(20)
        val nasWarnings = ArrayList<String>()
        var hasEmittedFirstBatch = false

        fun recordCandidate(candidate: AudioFileCandidate) {
            val id = candidate.uri.toString()
            val token = stableToken(id)
            val existingArt = File(artCacheDir, "$token.jpg")
                .takeIf { it.exists() && it.length() > 0L }
                ?.absolutePath

            var batchToEmit: List<LocalTrack>? = null
            synchronized(scanLock) {
                if (discoveredTracks.containsKey(id)) return

                if (candidate.folderCoverUri != null) {
                    folderCoverMap[id] = candidate.folderCoverUri
                }
                if (candidate.artistLogoUri != null) {
                    trackArtistLogoMap[id] = candidate.artistLogoUri
                }

                val cached = diskCache[id]?.takeIf { it.sizeBytes == candidate.sizeBytes }
                val track = if (cached != null) {
                    if (cached.schemaVersion < currentCacheSchemaVersion) {
                        uncachedIds.add(id)
                    }
                    LocalTrack(
                        id = id,
                        streamToken = token,
                        uri = candidate.uri,
                        title = cached.title,
                        artist = cached.artist,
                        album = cached.album,
                        year = cached.year,
                        trackNumber = cached.trackNumber,
                        durationMs = cached.durationMs,
                        bitrateKbps = cached.bitrateKbps,
                        mimeType = candidate.mimeType,
                        fileSizeBytes = candidate.sizeBytes,
                        fileName = candidate.displayName,
                        albumArtPath = existingArt
                    )
                } else {
                    uncachedIds.add(id)
                    buildInstantFallbackTrack(candidate, token, existingArt)
                }

                discoveredTracks[id] = track
                if (onDiscoveredBatch != null) {
                    pendingBatch.add(track)
                    val threshold = if (!hasEmittedFirstBatch) 8 else 20
                    if (pendingBatch.size >= threshold) {
                        hasEmittedFirstBatch = true
                        batchToEmit = pendingBatch.toList()
                        pendingBatch.clear()
                    }
                }
            }
            batchToEmit?.let { onDiscoveredBatch?.invoke(it) }
        }

        if (folderUris.isNotEmpty() || fileUris.isNotEmpty()) {
            onScanProgress?.invoke("Scanning local music folders…")
        }

        for (treeUriString in folderUris) {
            runCatching {
                val treeUri = Uri.parse(treeUriString)
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                scanDocumentTree(
                    treeUri = treeUri,
                    parentDocId = rootDocId,
                    folderStack = emptyList(),
                    inheritedArtistLogoUri = null,
                    onFolderLogoFound = { folderName, logoUri ->
                        val key = normalizeArtistLogoKey(folderName)
                        if (key.isNotBlank()) {
                            synchronized(scanLock) {
                                folderNameLogoMap.putIfAbsent(key, logoUri)
                            }
                        }
                    },
                    onCandidate = ::recordCandidate,
                    depth = 0
                )
            }
        }

        for (fileUriString in fileUris) {
            runCatching {
                val uri = Uri.parse(fileUriString)
                val meta = querySingleDocument(uri)
                if (meta != null && isSupportedAudio(meta.displayName, meta.mimeType)) {
                    recordCandidate(meta)
                }
            }
        }

        if (nasRepos.isNotEmpty() && nasClient != null) {
            nasClient.registerRepositories(nasRepos)
            for (repo in nasRepos) {
                onScanProgress?.invoke("Connecting to ${repo.name}…")
                var lastProgressMs = 0L
                val outcome = runCatching {
                    nasClient.scanRepositoryAudio(
                        repo = repo,
                        onFolderLogoFound = { folderName, logoUri ->
                            val key = normalizeArtistLogoKey(folderName)
                            if (key.isNotBlank()) {
                                synchronized(scanLock) {
                                    folderNameLogoMap.putIfAbsent(key, logoUri)
                                }
                            }
                        },
                        onEntryFound = { entry ->
                            val segments = entry.folderPathSegments
                            val albumHint = segments.lastOrNull()
                            val artistHint = if (segments.size >= 2) segments[segments.size - 2] else null
                            recordCandidate(
                                AudioFileCandidate(
                                    uri = entry.uri,
                                    displayName = entry.displayName.ifBlank { "Untitled.mp3" },
                                    mimeType = resolveMimeType(entry.displayName, entry.mimeType),
                                    sizeBytes = entry.sizeBytes,
                                    parentArtistHint = artistHint,
                                    parentAlbumHint = albumHint,
                                    folderCoverUri = entry.folderCoverUri,
                                    artistLogoUri = entry.artistLogoUri
                                )
                            )
                        },
                        onProgress = { folderName, foldersScanned, tracksFound ->
                            val now = System.currentTimeMillis()
                            if (foldersScanned == 1 || now - lastProgressMs >= 180L) {
                                lastProgressMs = now
                                val folderLabel = if (folderName.length > 26) {
                                    folderName.take(25) + "…"
                                } else {
                                    folderName
                                }
                                onScanProgress?.invoke(
                                    "Scanning ${repo.name}: $folderLabel ($foldersScanned ${if (foldersScanned == 1) "folder" else "folders"} · $tracksFound tracks)"
                                )
                            }
                        }
                    )
                }.getOrElse { err ->
                    NasScanOutcome(
                        errorMessage = "Could not scan ${repo.name}: ${err.message ?: "network error"}"
                    )
                }
                outcome.errorMessage?.takeIf { it.isNotBlank() }?.let { warning ->
                    nasWarnings.add(warning)
                }
            }
        }

        val remainingBatch = synchronized(scanLock) {
            if (onDiscoveredBatch != null && pendingBatch.isNotEmpty()) {
                val copy = pendingBatch.toList()
                pendingBatch.clear()
                copy
            } else {
                null
            }
        }
        remainingBatch?.let { onDiscoveredBatch?.invoke(it) }

        val sortedTracks = propagateSharedAlbumArtwork(
            discoveredTracks.values.sortedBy { it.title.lowercase() }
        )

        val updatedCache = LinkedHashMap<String, CachedTrackEntry>(sortedTracks.size)
        sortedTracks.forEach { track ->
            val schemaVer = if (track.id in uncachedIds) 1 else currentCacheSchemaVersion
            updatedCache[track.id] = CachedTrackEntry(
                id = track.id,
                sizeBytes = track.fileSizeBytes,
                title = track.title,
                artist = track.artist,
                album = track.album,
                year = track.year,
                trackNumber = track.trackNumber,
                durationMs = track.durationMs,
                bitrateKbps = track.bitrateKbps,
                mimeType = track.mimeType,
                fileName = track.fileName,
                schemaVersion = schemaVer
            )
        }
        writeMetadataCache(updatedCache)

        FastLibraryScanResult(
            tracks = sortedTracks,
            uncachedTrackIds = uncachedIds,
            folderCoverUris = folderCoverMap,
            trackArtistLogoUris = trackArtistLogoMap,
            folderNameLogoUris = folderNameLogoMap,
            nasWarnings = nasWarnings
        )
    }

    /**
     * Lightweight logo-only scan across connected SAF folders to pick up newly added local
     * logo.png files without touching the MP3 index or reloading album covers.
     */
    suspend fun scanFolderArtistLogosOnly(
        folderUris: Set<String>,
        nasRepos: List<NasRepositoryConfig> = emptyList()
    ): Map<String, Uri> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, Uri>()
            for (treeUriString in folderUris) {
                runCatching {
                    val treeUri = Uri.parse(treeUriString)
                    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    scanDocumentTreeForLogosOnly(
                        treeUri = treeUri,
                        parentDocId = rootDocId,
                        currentFolderName = null,
                        found = found,
                        depth = 0
                    )
                }
            }
            if (nasRepos.isNotEmpty() && nasClient != null) {
                nasClient.registerRepositories(nasRepos)
                for (repo in nasRepos) {
                    runCatching {
                        val nasLogos = nasClient.scanRepositoryLogosOnly(repo)
                        nasLogos.forEach { (key, uri) -> found.putIfAbsent(key, uri) }
                    }
                }
            }
            found
        }

    private fun scanDocumentTreeForLogosOnly(
        treeUri: Uri,
        parentDocId: String,
        currentFolderName: String?,
        found: MutableMap<String, Uri>,
        depth: Int
    ) {
        if (depth > 8) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        val subDirs = ArrayList<Pair<String, String>>()
        var dirLogoUri: Uri? = null

        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""

                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    subDirs.add(docId to displayName)
                } else if (dirLogoUri == null && isCoverImageFile(displayName, mimeType)) {
                    val baseName = displayName.substringBeforeLast(".").trim().lowercase()
                    if (baseName in artistLogoFileNames) {
                        dirLogoUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }
        }

        if (dirLogoUri != null && !currentFolderName.isNullOrBlank()) {
            val key = normalizeArtistLogoKey(currentFolderName)
            if (key.isNotBlank()) {
                found.putIfAbsent(key, dirLogoUri)
            }
        }

        for ((subDocId, subName) in subDirs) {
            scanDocumentTreeForLogosOnly(
                treeUri = treeUri,
                parentDocId = subDocId,
                currentFolderName = subName.ifBlank { currentFolderName },
                found = found,
                depth = depth + 1
            )
        }
    }

    /**
     * Phase 2 (Non-blocking background): Enriches uncached tracks in parallel using FastId3TagReader
     * + embedded/folder artwork extraction, emitting frequent small batches so album covers appear live.
     */
    suspend fun enrichTracksInBackground(
        allTracks: List<LocalTrack>,
        uncachedIds: Set<String>,
        folderCoverUris: Map<String, Uri> = emptyMap(),
        onProgress: (updatedTracks: Map<String, LocalTrack>, completed: Int, total: Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val toEnrich = allTracks.filter { it.id in uncachedIds }
        val total = toEnrich.size
        if (total == 0) return@withContext

        val diskCache = ConcurrentHashMap(readMetadataCache())
        val folderCoverCache = ConcurrentHashMap<String, String>()
        val albumArtByKey = ConcurrentHashMap<String, String>()

        // Pre-seed album art map from any tracks that already have cached covers
        allTracks.forEach { track ->
            val art = track.albumArtPath
            val key = albumShareKey(track.artist, track.album)
            if (!art.isNullOrBlank() && key != null) {
                albumArtByKey.putIfAbsent(key, art)
            }
        }

        val completedCount = AtomicInteger(0)
        val semaphore = Semaphore(6)
        val chunkSize = 12

        for (chunk in toEnrich.chunked(chunkSize)) {
            val batchUpdates = coroutineScope {
                chunk.map { track ->
                    async {
                        semaphore.withPermit {
                            val enriched = enrichSingleTrackFast(
                                track = track,
                                folderCoverUri = folderCoverUris[track.id],
                                folderCoverCache = folderCoverCache,
                                albumArtByKey = albumArtByKey
                            )
                            diskCache[enriched.id] = CachedTrackEntry(
                                id = enriched.id,
                                sizeBytes = enriched.fileSizeBytes,
                                title = enriched.title,
                                artist = enriched.artist,
                                album = enriched.album,
                                year = enriched.year,
                                trackNumber = enriched.trackNumber,
                                durationMs = enriched.durationMs,
                                bitrateKbps = enriched.bitrateKbps,
                                mimeType = enriched.mimeType,
                                fileName = enriched.fileName,
                                schemaVersion = currentCacheSchemaVersion
                            )
                            completedCount.incrementAndGet()
                            enriched
                        }
                    }
                }.awaitAll()
            }

            onProgress(
                batchUpdates.associateBy { it.id },
                completedCount.get(),
                total
            )
        }

        writeMetadataCache(diskCache)
    }

    /**
     * On-demand extraction fallback when playing a track whose cover art wasn't cached yet.
     */
    suspend fun extractAlbumArtAndDurationOnDemand(track: LocalTrack): LocalTrack =
        withContext(Dispatchers.IO) {
            val cachedArtFile = File(artCacheDir, "${track.streamToken}.jpg")
            if (cachedArtFile.exists() && cachedArtFile.length() > 0L && track.durationMs > 0L) {
                return@withContext track.copy(albumArtPath = cachedArtFile.absolutePath)
            }

            var updated = track
            val retriever = MediaMetadataRetriever()
            try {
                if (NasMusicClient.isNasUri(track.uri)) {
                    val playbackSource = nasClient?.resolvePlaybackSource(track.uri)
                    if (playbackSource != null) {
                        retriever.setDataSource(playbackSource.streamUri.toString(), playbackSource.headers)
                    } else {
                        return@withContext track
                    }
                } else {
                    setRetrieverDataSource(retriever, track.uri)
                }
                val exactDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val rawBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toIntOrNull() ?: 0
                val exactBitrate = if (rawBitrate > 1000) rawBitrate / 1000 else rawBitrate

                var artPath = track.albumArtPath
                if (cachedArtFile.exists() && cachedArtFile.length() > 0L) {
                    artPath = cachedArtFile.absolutePath
                } else {
                    val picture = retriever.embeddedPicture
                    if (picture != null && picture.isNotEmpty()) {
                        artPath = saveScaledArtworkBytes(picture, track.streamToken)
                    }
                }

                updated = track.copy(
                    durationMs = if (exactDuration > 0L) exactDuration else track.durationMs,
                    bitrateKbps = if (exactBitrate > 0) exactBitrate else track.bitrateKbps,
                    albumArtPath = artPath
                )
            } catch (_: Exception) {
                // Keep existing metadata if retriever fails
            } finally {
                runCatching { retriever.release() }
            }
            updated
        }

    fun propagateSharedAlbumArtwork(tracks: List<LocalTrack>): List<LocalTrack> {
        val artByAlbum = HashMap<String, String>()
        tracks.forEach { track ->
            val art = track.albumArtPath
            val key = albumShareKey(track.artist, track.album)
            if (!art.isNullOrBlank() && key != null && !artByAlbum.containsKey(key)) {
                artByAlbum[key] = art
            }
        }
        if (artByAlbum.isEmpty()) return tracks
        return tracks.map { track ->
            if (!track.albumArtPath.isNullOrBlank()) {
                track
            } else {
                val shared = albumShareKey(track.artist, track.album)?.let { artByAlbum[it] }
                if (shared != null) track.copy(albumArtPath = shared) else track
            }
        }
    }

    private fun albumShareKey(artist: String, album: String): String? {
        val cleanAlbum = album.trim().lowercase()
        if (cleanAlbum.isBlank() || cleanAlbum == "local library" || cleanAlbum == "unknown album") {
            return null
        }
        return "${artist.trim().lowercase()}|$cleanAlbum"
    }

    private fun enrichSingleTrackFast(
        track: LocalTrack,
        folderCoverUri: Uri?,
        folderCoverCache: ConcurrentHashMap<String, String>,
        albumArtByKey: ConcurrentHashMap<String, String>
    ): LocalTrack {
        val existingArtFile = File(artCacheDir, "${track.streamToken}.jpg")
        var resolvedArtPath = track.albumArtPath ?: existingArtFile
            .takeIf { it.exists() && it.length() > 0L }
            ?.absolutePath

        if (track.fileExtension.equals("mp3", ignoreCase = true)) {
            val needArt = resolvedArtPath.isNullOrBlank()
            val parsed = runCatching {
                openInputStreamForUri(track.uri)?.use { stream ->
                    FastId3TagReader.read(stream, track.fileSizeBytes, extractArtwork = needArt)
                }
            }.getOrNull()

            if (parsed != null) {
                val fallbackTrackNum = if (track.trackNumber > 0) {
                    track.trackNumber
                } else {
                    leadingTrackNumberRegex.find(track.fileName.substringBeforeLast(".").trim())
                        ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                }
                var resolvedDurationMs = parsed.durationMs
                var resolvedBitrateKbps = parsed.bitrateKbps

                if (needArt && parsed.albumArtBytes != null && parsed.albumArtBytes.isNotEmpty()) {
                    resolvedArtPath = saveScaledArtworkBytes(parsed.albumArtBytes, track.streamToken)
                }

                val resolvedArtist = parsed.artist?.takeIf { it.isNotBlank() } ?: track.artist
                val resolvedAlbum = parsed.album?.takeIf { it.isNotBlank() } ?: track.album
                val shareKey = albumShareKey(resolvedArtist, resolvedAlbum)

                if (resolvedArtPath.isNullOrBlank() && shareKey != null) {
                    resolvedArtPath = albumArtByKey[shareKey]
                }

                // Fallback to MediaMetadataRetriever for local files if duration is non-exact or cover missing
                val isNasTrack = NasMusicClient.isNasUri(track.uri)
                val needsRetrieverForDuration = !isNasTrack && (!parsed.isExactDuration || resolvedDurationMs <= 0L)
                val needsRetrieverForArt = !isNasTrack && resolvedArtPath.isNullOrBlank()
                if (needsRetrieverForDuration || needsRetrieverForArt) {
                    val mmr = MediaMetadataRetriever()
                    try {
                        setRetrieverDataSource(mmr, track.uri)
                        if (needsRetrieverForDuration) {
                            val exactMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                ?.toLongOrNull() ?: 0L
                            val rawBr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                                ?.toIntOrNull() ?: 0
                            val exactBr = if (rawBr > 1000) rawBr / 1000 else rawBr
                            if (exactMs > 0L) resolvedDurationMs = exactMs
                            if (exactBr > 0) resolvedBitrateKbps = exactBr
                        }
                        if (needsRetrieverForArt) {
                            val pic = mmr.embeddedPicture
                            if (pic != null && pic.isNotEmpty()) {
                                resolvedArtPath = saveScaledArtworkBytes(pic, track.streamToken)
                            }
                        }
                    } catch (_: Exception) {
                        // Keep fast tags if retriever fails
                    } finally {
                        runCatching { mmr.release() }
                    }
                }

                if (resolvedArtPath.isNullOrBlank() && folderCoverUri != null) {
                    resolvedArtPath = loadAndCacheFolderCover(folderCoverUri, folderCoverCache)
                }

                if (!resolvedArtPath.isNullOrBlank() && shareKey != null) {
                    albumArtByKey.putIfAbsent(shareKey, resolvedArtPath)
                }

                return track.copy(
                    title = parsed.title?.takeIf { it.isNotBlank() } ?: track.title,
                    artist = resolvedArtist,
                    album = resolvedAlbum,
                    year = if (parsed.year > 0) parsed.year else track.year,
                    trackNumber = if (parsed.trackNumber > 0) parsed.trackNumber else fallbackTrackNum,
                    durationMs = if (resolvedDurationMs > 0L) resolvedDurationMs else track.durationMs,
                    bitrateKbps = if (resolvedBitrateKbps > 0) resolvedBitrateKbps else track.bitrateKbps,
                    albumArtPath = resolvedArtPath
                )
            }
            if (resolvedArtPath.isNullOrBlank() && folderCoverUri != null) {
                resolvedArtPath = loadAndCacheFolderCover(folderCoverUri, folderCoverCache)
                if (!resolvedArtPath.isNullOrBlank()) {
                    return track.copy(albumArtPath = resolvedArtPath)
                }
            }
            return track
        }

        if (NasMusicClient.isNasUri(track.uri)) {
            if (resolvedArtPath.isNullOrBlank() && folderCoverUri != null) {
                resolvedArtPath = loadAndCacheFolderCover(folderCoverUri, folderCoverCache)
            }
            return if (resolvedArtPath != track.albumArtPath) {
                track.copy(albumArtPath = resolvedArtPath)
            } else {
                track
            }
        }

        val retriever = MediaMetadataRetriever()
        return try {
            setRetrieverDataSource(retriever, track.uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotBlank() } ?: track.title
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotBlank() } ?: track.artist
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotBlank() } ?: track.album
            val parsedYear = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?.let { yearHintRegex.find(it)?.value?.toIntOrNull() } ?: 0
            val parsedTrackNum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore("/")?.trim()?.toIntOrNull() ?: 0
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: track.durationMs
            val rawBitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull() ?: 0
            val bitrateKbps = if (rawBitrate > 1000) rawBitrate / 1000 else rawBitrate

            if (resolvedArtPath.isNullOrBlank()) {
                val picture = retriever.embeddedPicture
                if (picture != null && picture.isNotEmpty()) {
                    resolvedArtPath = saveScaledArtworkBytes(picture, track.streamToken)
                }
            }
            if (resolvedArtPath.isNullOrBlank() && folderCoverUri != null) {
                resolvedArtPath = loadAndCacheFolderCover(folderCoverUri, folderCoverCache)
            }

            val shareKey = albumShareKey(artist, album)
            if (resolvedArtPath.isNullOrBlank() && shareKey != null) {
                resolvedArtPath = albumArtByKey[shareKey]
            } else if (!resolvedArtPath.isNullOrBlank() && shareKey != null) {
                albumArtByKey.putIfAbsent(shareKey, resolvedArtPath)
            }

            track.copy(
                title = title,
                artist = artist,
                album = album,
                year = if (parsedYear > 0) parsedYear else track.year,
                trackNumber = if (parsedTrackNum > 0) parsedTrackNum else track.trackNumber,
                durationMs = if (durationMs > 0L) durationMs else track.durationMs,
                bitrateKbps = if (bitrateKbps > 0) bitrateKbps else track.bitrateKbps,
                albumArtPath = resolvedArtPath
            )
        } catch (_: Exception) {
            track
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun loadAndCacheFolderCover(
        coverUri: Uri,
        cache: ConcurrentHashMap<String, String>
    ): String? {
        val key = coverUri.toString()
        cache[key]?.let { existing ->
            if (File(existing).exists()) return existing
        }
        val token = "folder_${stableToken(key)}"
        val existingFile = File(artCacheDir, "$token.jpg")
        if (existingFile.exists() && existingFile.length() > 0L) {
            cache[key] = existingFile.absolutePath
            return existingFile.absolutePath
        }
        val bytes = runCatching {
            if (NasMusicClient.isNasUri(coverUri)) {
                nasClient?.fetchBytes(coverUri, maxBytes = 6L * 1024L * 1024L)
            } else {
                context.contentResolver.openInputStream(coverUri)?.use { stream ->
                    stream.readBytes()
                }
            }
        }.getOrNull() ?: return null
        if (bytes.isEmpty() || bytes.size > 6 * 1024 * 1024) return null
        val saved = saveScaledArtworkBytes(bytes, token)
        if (saved != null) {
            cache[key] = saved
        }
        return saved
    }

    private fun saveScaledArtworkBytes(bytes: ByteArray, token: String): String? {
        return runCatching {
            val outFile = File(artCacheDir, "$token.jpg")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return null

            val maxDimension = 600
            if (width <= maxDimension && height <= maxDimension && bytes.size <= 220 * 1024) {
                outFile.writeBytes(bytes)
                return outFile.absolutePath
            }

            var sampleSize = 1
            while ((width / sampleSize) > maxDimension * 2 || (height / sampleSize) > maxDimension * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            try {
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
                }
            } finally {
                bitmap.recycle()
            }
            outFile.takeIf { it.exists() && it.length() > 0L }?.absolutePath
        }.getOrNull()
    }

    private fun buildInstantFallbackTrack(
        candidate: AudioFileCandidate,
        token: String,
        artPath: String?
    ): LocalTrack {
        val rawName = candidate.displayName.substringBeforeLast(".").trim()
        val parsedTrackNum = leadingTrackNumberRegex.find(rawName)
            ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        var title = rawName.replace(leadingTrackNumberRegex, "").ifBlank { rawName }
        var artist = candidate.parentArtistHint ?: "Unknown Artist"
        val album = candidate.parentAlbumHint ?: "Local Library"
        val yearHint = candidate.parentAlbumHint?.let { yearHintRegex.find(it)?.value?.toIntOrNull() } ?: 0

        if (title.contains(" - ")) {
            val parts = title.split(" - ", limit = 2)
            if (parts[0].isNotBlank() && parts[1].isNotBlank()) {
                artist = parts[0].trim()
                title = parts[1].trim()
            }
        }

        return LocalTrack(
            id = candidate.uri.toString(),
            streamToken = token,
            uri = candidate.uri,
            title = title.ifBlank { "Untitled Track" },
            artist = artist,
            album = album,
            year = yearHint,
            trackNumber = parsedTrackNum,
            durationMs = 0L,
            bitrateKbps = 0,
            mimeType = candidate.mimeType,
            fileSizeBytes = candidate.sizeBytes,
            fileName = candidate.displayName,
            albumArtPath = artPath
        )
    }

    private fun scanDocumentTree(
        treeUri: Uri,
        parentDocId: String,
        folderStack: List<String>,
        inheritedArtistLogoUri: Uri?,
        onFolderLogoFound: (folderName: String, logoUri: Uri) -> Unit,
        onCandidate: (AudioFileCandidate) -> Unit,
        depth: Int
    ) {
        if (depth > 8) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        val subDirs = ArrayList<Pair<String, String>>()
        val audioDocs = ArrayList<RawDocEntry>()
        var preferredFolderCoverUri: Uri? = null
        var fallbackFolderCoverUri: Uri? = null
        var dirArtistLogoUri: Uri? = null

        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                val mimeType = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L

                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    subDirs.add(docId to displayName)
                } else if (isSupportedAudio(displayName, mimeType)) {
                    audioDocs.add(RawDocEntry(docId, displayName, mimeType, size))
                } else if (isCoverImageFile(displayName, mimeType)) {
                    val imageDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val baseName = displayName.substringBeforeLast(".").trim().lowercase()
                    if (baseName in artistLogoFileNames) {
                        if (dirArtistLogoUri == null) {
                            dirArtistLogoUri = imageDocUri
                        }
                    } else if (baseName in preferredCoverNames && preferredFolderCoverUri == null) {
                        preferredFolderCoverUri = imageDocUri
                    } else if (fallbackFolderCoverUri == null) {
                        fallbackFolderCoverUri = imageDocUri
                    }
                }
            }
        }

        val currentFolderName = folderStack.lastOrNull()
        if (dirArtistLogoUri != null && !currentFolderName.isNullOrBlank()) {
            onFolderLogoFound(currentFolderName, dirArtistLogoUri)
        }
        val effectiveArtistLogoUri = dirArtistLogoUri ?: inheritedArtistLogoUri
        val folderCover = preferredFolderCoverUri ?: fallbackFolderCoverUri
        val albumHint = currentFolderName
        val artistHint = if (folderStack.size >= 2) folderStack[folderStack.size - 2] else null

        for (entry in audioDocs) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.docId)
            onCandidate(
                AudioFileCandidate(
                    uri = docUri,
                    displayName = entry.displayName.ifBlank { "Untitled.mp3" },
                    mimeType = resolveMimeType(entry.displayName, entry.mimeType),
                    sizeBytes = entry.sizeBytes,
                    parentArtistHint = artistHint,
                    parentAlbumHint = albumHint,
                    folderCoverUri = folderCover,
                    artistLogoUri = effectiveArtistLogoUri
                )
            )
        }

        for ((subDocId, subName) in subDirs) {
            val nextStack = if (subName.isNotBlank()) folderStack + subName else folderStack
            scanDocumentTree(
                treeUri = treeUri,
                parentDocId = subDocId,
                folderStack = nextStack,
                inheritedArtistLogoUri = effectiveArtistLogoUri,
                onFolderLogoFound = onFolderLogoFound,
                onCandidate = onCandidate,
                depth = depth + 1
            )
        }
    }

    private fun isCoverImageFile(displayName: String, mimeType: String): Boolean {
        val ext = displayName.substringAfterLast(".", "").lowercase()
        return ext in supportedCoverExtensions || mimeType.startsWith("image/", ignoreCase = true)
    }

    private fun resolveLocalFile(uri: Uri): File? {
        if (!uri.scheme.equals("file", ignoreCase = true)) return null
        val path = uri.path ?: return null
        return File(path).takeIf { it.exists() && it.isFile }
    }

    private fun openInputStreamForUri(uri: Uri): InputStream? {
        if (NasMusicClient.isNasUri(uri)) {
            return nasClient?.openByteRangeStream(uri, maxBytes = 256L * 1024L)
        }
        resolveLocalFile(uri)?.let { return FileInputStream(it) }
        return context.contentResolver.openInputStream(uri)
    }

    private fun setRetrieverDataSource(retriever: MediaMetadataRetriever, uri: Uri) {
        val localFile = resolveLocalFile(uri)
        if (localFile != null) {
            retriever.setDataSource(localFile.absolutePath)
        } else {
            retriever.setDataSource(context, uri)
        }
    }

    private fun querySingleDocument(uri: Uri): AudioFileCandidate? {
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val localFile = resolveLocalFile(uri) ?: return null
            return AudioFileCandidate(
                uri = uri,
                displayName = localFile.name,
                mimeType = resolveMimeType(localFile.name, ""),
                sizeBytes = localFile.length(),
                parentArtistHint = null,
                parentAlbumHint = null,
                folderCoverUri = null
            )
        }

        val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        var name = uri.lastPathSegment?.substringAfterLast("/") ?: "Track.mp3"
        var size = 0L

        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    name = cursor.getString(nameIdx)
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }

        val mime = context.contentResolver.getType(uri).orEmpty()
        return AudioFileCandidate(
            uri = uri,
            displayName = name,
            mimeType = resolveMimeType(name, mime),
            sizeBytes = size,
            parentArtistHint = null,
            parentAlbumHint = null,
            folderCoverUri = null
        )
    }

    private fun readMetadataCache(): MutableMap<String, CachedTrackEntry> {
        val map = HashMap<String, CachedTrackEntry>()
        if (!indexCacheFile.exists()) return map
        runCatching {
            indexCacheFile.forEachLine(Charsets.UTF_8) { line ->
                val parts = line.split('\t')
                if (parts.size >= 7) {
                    val id = parts[0]
                    val size = parts[1].toLongOrNull() ?: 0L
                    val title = parts[2]
                    val artist = parts[3]
                    val album = parts[4]
                    val duration = parts[5].toLongOrNull() ?: 0L
                    val bitrate = parts[6].toIntOrNull() ?: 0
                    val mimeType = parts.getOrNull(7)?.ifBlank { "audio/mpeg" } ?: "audio/mpeg"
                    val fileName = parts.getOrNull(8)?.ifBlank { "$title.mp3" } ?: "$title.mp3"
                    val year = parts.getOrNull(9)?.toIntOrNull() ?: 0
                    val trackNumber = parts.getOrNull(10)?.toIntOrNull() ?: 0
                    val schemaVersion = parts.getOrNull(11)?.toIntOrNull() ?: 1
                    map[id] = CachedTrackEntry(
                        id = id,
                        sizeBytes = size,
                        title = title,
                        artist = artist,
                        album = album,
                        year = year,
                        trackNumber = trackNumber,
                        durationMs = duration,
                        bitrateKbps = bitrate,
                        mimeType = mimeType,
                        fileName = fileName,
                        schemaVersion = schemaVersion
                    )
                }
            }
        }
        return map
    }

    private fun writeMetadataCache(cache: Map<String, CachedTrackEntry>) {
        runCatching {
            val tmpFile = File(context.filesDir, "sonocast_library_index_v1.tmp")
            tmpFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                cache.values.forEach { entry ->
                    writer.write(sanitizeTsv(entry.id))
                    writer.write("\t")
                    writer.write(entry.sizeBytes.toString())
                    writer.write("\t")
                    writer.write(sanitizeTsv(entry.title))
                    writer.write("\t")
                    writer.write(sanitizeTsv(entry.artist))
                    writer.write("\t")
                    writer.write(sanitizeTsv(entry.album))
                    writer.write("\t")
                    writer.write(entry.durationMs.toString())
                    writer.write("\t")
                    writer.write(entry.bitrateKbps.toString())
                    writer.write("\t")
                    writer.write(sanitizeTsv(entry.mimeType))
                    writer.write("\t")
                    writer.write(sanitizeTsv(entry.fileName))
                    writer.write("\t")
                    writer.write(entry.year.toString())
                    writer.write("\t")
                    writer.write(entry.trackNumber.toString())
                    writer.write("\t")
                    writer.write(entry.schemaVersion.toString())
                    writer.newLine()
                }
            }
            tmpFile.renameTo(indexCacheFile)
        }
    }

    private fun sanitizeTsv(value: String): String {
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
    }

    private fun isSupportedAudio(displayName: String, mimeType: String): Boolean {
        val ext = displayName.substringAfterLast(".", "").lowercase()
        return ext in supportedExtensions ||
            mimeType.startsWith("audio/", ignoreCase = true)
    }

    private fun resolveMimeType(displayName: String, rawMime: String): String {
        val ext = displayName.substringAfterLast(".", "").lowercase()
        return when (ext) {
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "m4a", "aac" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            else -> when {
                rawMime.equals("audio/mp3", ignoreCase = true) ||
                    rawMime.equals("audio/x-mpeg", ignoreCase = true) -> "audio/mpeg"
                rawMime.startsWith("audio/", ignoreCase = true) -> rawMime
                else -> "audio/mpeg"
            }
        }
    }

    private fun stableToken(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private data class RawDocEntry(
        val docId: String,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long
    )

    private data class AudioFileCandidate(
        val uri: Uri,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val parentArtistHint: String?,
        val parentAlbumHint: String?,
        val folderCoverUri: Uri?,
        val artistLogoUri: Uri? = null
    )

    private data class CachedTrackEntry(
        val id: String,
        val sizeBytes: Long,
        val title: String,
        val artist: String,
        val album: String,
        val year: Int,
        val trackNumber: Int,
        val durationMs: Long,
        val bitrateKbps: Int,
        val mimeType: String,
        val fileName: String,
        val schemaVersion: Int
    )
}
