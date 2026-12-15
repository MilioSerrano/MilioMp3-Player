package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.LocalTrack
import com.example.model.UserPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Versioned, portable snapshot of all user favourites.
 * Tracks are identified both by their raw [trackIds] and by source-independent
 * [trackSignatures] (artist|album|title or filename) so favourites survive app
 * updates, NAS reconnections, folder re-picks, and backup/restore across installs.
 */
data class FavoritesSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
    val artistKeys: Set<String> = emptySet(),
    val albumKeys: Set<String> = emptySet(),
    val trackIds: Set<String> = emptySet(),
    val trackSignatures: Set<String> = emptySet(),
    val playlists: List<UserPlaylist> = emptyList()
) {
    val isEmpty: Boolean
        get() = artistKeys.isEmpty() &&
            albumKeys.isEmpty() &&
            trackIds.isEmpty() &&
            trackSignatures.isEmpty() &&
            playlists.isEmpty()

    val totalCount: Int
        get() = artistKeys.size + albumKeys.size + maxOf(trackIds.size, trackSignatures.size)

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val BACKUP_FILE_NAME = "miliop3_favourites.json"
        const val VAULT_FILE_NAME = "miliop3_favourites_vault.json"
    }
}

fun normalizeFavoriteKey(value: String): String = value.trim().lowercase()

/**
 * Produces a stable, URI-independent fingerprint for a track so favourites stay matched
 * even if the track's SAF document URI, NAS repo UUID, or server URL changes across versions.
 */
fun buildTrackFavoriteSignature(track: LocalTrack): String {
    val artist = normalizeFavoriteKey(track.artist)
    val album = normalizeFavoriteKey(track.album)
    val title = normalizeFavoriteKey(track.title)
    val hasUsefulTags = title.isNotEmpty() &&
        (artist.isNotEmpty() && artist != "unknown artist" ||
            album.isNotEmpty() && album != "unknown album")
    return if (hasUsefulTags) {
        "meta::$artist|$album|$title"
    } else {
        val file = normalizeFavoriteKey(track.fileName)
        if (file.isNotEmpty()) {
            "file::$file"
        } else {
            "meta::$artist|$album|$title"
        }
    }
}

object FavoritesSerializer {

    fun toJson(snapshot: FavoritesSnapshot): String {
        val root = JSONObject()
        root.put("app", "MilioP3 Player")
        root.put("schemaVersion", snapshot.schemaVersion)
        root.put("updatedAtEpochMs", snapshot.updatedAtEpochMs)
        root.put("artists", JSONArray(snapshot.artistKeys.sorted()))
        root.put("albums", JSONArray(snapshot.albumKeys.sorted()))
        root.put("trackSignatures", JSONArray(snapshot.trackSignatures.sorted()))
        root.put("trackIds", JSONArray(snapshot.trackIds.sorted()))
        root.put("playlists", PlaylistsSerializer.toJsonArray(snapshot.playlists))
        return root.toString(2)
    }

    fun fromJson(raw: String): FavoritesSnapshot? {
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val hasRecognizedKey = root.has("artists") ||
                root.has("albums") ||
                root.has("trackSignatures") ||
                root.has("trackIds") ||
                root.has("playlists") ||
                root.has("favoriteArtistKeys") ||
                root.has("favoriteAlbumKeys") ||
                root.has("favoriteTrackIds")
            if (!hasRecognizedKey) return null

            val artists = readNormalizedSet(root, "artists", "favoriteArtistKeys")
            val albums = readNormalizedSet(root, "albums", "favoriteAlbumKeys")
            val signatures = readRawSet(root, "trackSignatures", "favoriteTrackSignatures")
            val trackIds = readRawSet(root, "trackIds", "favoriteTrackIds")
            val playlists = PlaylistsSerializer.fromJsonArray(root.optJSONArray("playlists"))
            val schemaVersion = root.optInt("schemaVersion", FavoritesSnapshot.CURRENT_SCHEMA_VERSION)
            val updatedAt = root.optLong("updatedAtEpochMs", System.currentTimeMillis())

            FavoritesSnapshot(
                schemaVersion = schemaVersion,
                updatedAtEpochMs = updatedAt,
                artistKeys = artists,
                albumKeys = albums,
                trackIds = trackIds,
                trackSignatures = signatures,
                playlists = playlists
            )
        }.getOrNull()
    }

    fun merge(primary: FavoritesSnapshot, incoming: FavoritesSnapshot): FavoritesSnapshot {
        return FavoritesSnapshot(
            schemaVersion = maxOf(primary.schemaVersion, incoming.schemaVersion, FavoritesSnapshot.CURRENT_SCHEMA_VERSION),
            updatedAtEpochMs = maxOf(primary.updatedAtEpochMs, incoming.updatedAtEpochMs, System.currentTimeMillis()),
            artistKeys = primary.artistKeys + incoming.artistKeys,
            albumKeys = primary.albumKeys + incoming.albumKeys,
            trackIds = primary.trackIds + incoming.trackIds,
            trackSignatures = primary.trackSignatures + incoming.trackSignatures,
            playlists = PlaylistsSerializer.merge(primary.playlists, incoming.playlists)
        )
    }

    private fun readNormalizedSet(root: JSONObject, vararg keys: String): Set<String> {
        val result = LinkedHashSet<String>()
        for (key in keys) {
            val array = root.optJSONArray(key) ?: continue
            for (i in 0 until array.length()) {
                val normalized = normalizeFavoriteKey(array.optString(i))
                if (normalized.isNotEmpty()) {
                    result.add(normalized)
                }
            }
        }
        return result
    }

    private fun readRawSet(root: JSONObject, vararg keys: String): Set<String> {
        val result = LinkedHashSet<String>()
        for (key in keys) {
            val array = root.optJSONArray(key) ?: continue
            for (i in 0 until array.length()) {
                val value = array.optString(i).trim()
                if (value.isNotEmpty()) {
                    result.add(value)
                }
            }
        }
        return result
    }
}

/**
 * Dual-redundancy vault that mirrors favourites atomically to app-private filesDir
 * (backed up by Android Auto Backup) and optionally auto-syncs to a user-chosen external
 * SAF JSON file so favourites can never be lost across updates, reinstalls, or new devices.
 */
class FavoritesVault(private val context: Context) {

    private val vaultFile: File by lazy {
        File(context.filesDir, FavoritesSnapshot.VAULT_FILE_NAME)
    }

    suspend fun readInternalVault(): FavoritesSnapshot? = withContext(Dispatchers.IO) {
        if (!vaultFile.exists() || vaultFile.length() <= 0L) return@withContext null
        runCatching {
            FavoritesSerializer.fromJson(vaultFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    suspend fun writeInternalVault(snapshot: FavoritesSnapshot): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val json = FavoritesSerializer.toJson(snapshot)
            val parent = vaultFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tempFile = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
            FileOutputStream(tempFile).use { fos ->
                fos.write(json.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tempFile.renameTo(vaultFile)) {
                tempFile.copyTo(vaultFile, overwrite = true)
                tempFile.delete()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun writeToExternalUri(uri: Uri, snapshot: FavoritesSnapshot): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val json = FavoritesSerializer.toJson(snapshot)
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri)
                ?: return@runCatching false
            stream.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            true
        }.getOrDefault(false)
    }

    suspend fun readFromExternalUri(uri: Uri): FavoritesSnapshot? = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            FavoritesSerializer.fromJson(text)
        }.getOrNull()
    }
}
