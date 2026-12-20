package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ArtistLogoRepository
import com.example.data.FavoritesSerializer
import com.example.data.FavoritesSnapshot
import com.example.data.FavoritesVault
import com.example.data.LibraryPreferences
import com.example.data.Mp3LibraryRepository
import com.example.data.NasConnectionTestResult
import com.example.data.NasCredentialStore
import com.example.data.NasMusicClient
import com.example.data.PlaylistsSerializer
import com.example.data.PlaylistsVault
import com.example.data.StoredAppPreferences
import com.example.data.buildTrackFavoriteSignature
import com.example.data.normalizeArtistLogoKey
import com.example.data.normalizeFavoriteKey
import com.example.model.ArtistSortOrder
import com.example.model.LibraryDisplayMode
import com.example.model.LibraryFilterTab
import com.example.model.LibrarySortOrder
import com.example.model.LocalTrack
import com.example.model.NasProtocol
import com.example.model.NasRepositoryConfig
import com.example.model.PlaylistSortOrder
import com.example.model.PlaylistTrackSortOrder
import com.example.model.RepeatMode
import com.example.model.TransportState
import com.example.model.UserPlaylist
import com.example.playback.LocalAudioPlayer
import com.example.playback.MediaControlCommand
import com.example.playback.MediaPlaybackService
import com.example.playback.MediaSessionSnapshot
import com.example.sonos.HybridSonosBridge
import com.example.sonos.LocalHttpAudioServer
import com.example.sonos.SonosGeneration
import com.example.sonos.SonosSoapClient
import com.example.sonos.SonosSpeaker
import java.util.UUID
import com.example.ui.components.isIronMaidenArtist
import com.example.ui.theme.DEFAULT_HIGHLIGHT_COLOR_ARGB
import com.example.widget.MilioP3WidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val isNowPlayingExpanded: Boolean = false,
    val isQueueVisible: Boolean = false,
    val isSettingsVisible: Boolean = false,
    // Library
    val tracks: List<LocalTrack> = emptyList(),
    val artistLogoPaths: Map<String, String> = emptyMap(),
    val connectedFolderUris: Set<String> = emptySet(),
    val importedFileCount: Int = 0,
    val nasRepositories: List<NasRepositoryConfig> = emptyList(),
    val isScanningLibrary: Boolean = false,
    val isDiscoveringInBackground: Boolean = false,
    val scanStatusText: String? = null,
    val isInitialHydrationComplete: Boolean = false,
    val enrichmentCompleted: Int = 0,
    val enrichmentTotal: Int = 0,
    val searchQuery: String = "",
    val sortOrder: LibrarySortOrder = LibrarySortOrder.TITLE,
    val artistSortOrder: ArtistSortOrder = ArtistSortOrder.YEAR_ALBUM,
    val filterTab: LibraryFilterTab = LibraryFilterTab.ARTISTS,
    val displayMode: LibraryDisplayMode = LibraryDisplayMode.LIST,
    val highlightColorArgb: Int = DEFAULT_HIGHLIGHT_COLOR_ARGB,
    val selectedArtistFilter: String? = null,
    val selectedAlbumFilter: String? = null,
    val showFavoritesOnly: Boolean = false,
    val favoriteArtistKeys: Set<String> = emptySet(),
    val favoriteAlbumKeys: Set<String> = emptySet(),
    val favoriteTrackIds: Set<String> = emptySet(),
    val favoriteTrackSignatures: Set<String> = emptySet(),
    val favoritesBackupFileUri: String? = null,
    // Playlists
    val playlists: List<UserPlaylist> = emptyList(),
    val selectedPlaylistId: String? = null,
    val playlistSortOrder: PlaylistSortOrder = PlaylistSortOrder.NAME_AZ,
    val playlistTrackSortOrder: PlaylistTrackSortOrder = PlaylistTrackSortOrder.CUSTOM,
    // Queue & Local Playback
    val queue: List<LocalTrack> = emptyList(),
    val currentQueueIndex: Int = -1,
    val transportState: TransportState = TransportState.STOPPED,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isPreparingTrack: Boolean = false,
    val volumePercent: Int = 50,
    val isMuted: Boolean = false,
    // Sonos S1 / S2 & Hybrid Bridge
    val isSonosSheetVisible: Boolean = false,
    val sonosSpeakers: List<SonosSpeaker> = emptyList(),
    val selectedSonosSpeakerIds: Set<String> = emptySet(),
    val isSonosOutputActive: Boolean = false,
    val isScanningSonos: Boolean = false,
    val sonosScanError: String? = null,
    val sonosManualIps: Set<String> = emptySet(),
    val sonosHybridSyncOffsetMs: Int = 0,
    val sonosLastDriftMs: Long = 0L,
    val sonosHardwareVolumeHudTick: Int = 0,
    // Transient feedback
    val statusMessage: String? = null
) {
    val currentTrack: LocalTrack?
        get() = queue.getOrNull(currentQueueIndex)

    val artworkLoadedCount: Int
        get() = tracks.count { !it.albumArtPath.isNullOrBlank() }

    val hasAnyMusicSources: Boolean
        get() = connectedFolderUris.isNotEmpty() || importedFileCount > 0 || nasRepositories.isNotEmpty()

    val favoriteTrackCount: Int
        get() = maxOf(favoriteTrackIds.size, favoriteTrackSignatures.size)

    val selectedPlaylist: UserPlaylist?
        get() = selectedPlaylistId?.let { id -> playlists.firstOrNull { it.id == id } }

    val selectedSonosSpeakers: List<SonosSpeaker>
        get() = sonosSpeakers.filter { it.id in selectedSonosSpeakerIds }

    val hasS1AndS2Selected: Boolean
        get() = selectedSonosSpeakers.any { it.generation == SonosGeneration.S1 } &&
            selectedSonosSpeakers.any { it.generation == SonosGeneration.S2 }

    val isHybridSonosBridgeActive: Boolean
        get() = isSonosOutputActive && hasS1AndS2Selected

    val activeSonosSummaryLabel: String?
        get() {
            if (!isSonosOutputActive) return null
            val selected = selectedSonosSpeakers
            if (selected.isEmpty()) return null
            return when {
                isHybridSonosBridgeActive -> "HYBRID S1+S2 · ${selected.size} ROOMS"
                selected.size == 1 -> "${selected.first().roomName.uppercase()} · ${selected.first().generation.badgeLabel}"
                else -> "SONOS ${selected.first().generation.badgeLabel} · ${selected.size} ROOMS"
            }
        }

    fun resolvePlaylistTracks(playlist: UserPlaylist): List<LocalTrack> {
        if (playlist.entries.isEmpty() || tracks.isEmpty()) return emptyList()
        val byId = tracks.associateBy { it.id }
        val bySignature = tracks.associateBy { buildTrackFavoriteSignature(it) }
        return playlist.entries.mapNotNull { entry ->
            byId[entry.trackId] ?: entry.signature.takeIf { it.isNotEmpty() }?.let { bySignature[it] }
        }
    }

    fun resolvePlaylistYear(playlist: UserPlaylist): Int {
        return resolvePlaylistTracks(playlist)
            .map { it.year }
            .filter { it > 0 }
            .minOrNull() ?: 0
    }

    fun resolvePlaylistYearSpan(playlist: UserPlaylist): String? {
        val years = resolvePlaylistTracks(playlist).map { it.year }.filter { it > 0 }
        if (years.isEmpty()) return null
        val minYear = years.min()
        val maxYear = years.max()
        return if (minYear == maxYear) minYear.toString() else "$minYear–$maxYear"
    }

    val sortedPlaylists: List<UserPlaylist>
        get() {
            val q = searchQuery.trim().lowercase()
            val matching = playlists.filter { playlist ->
                q.isEmpty() ||
                    playlist.name.lowercase().contains(q) ||
                    playlist.description.lowercase().contains(q) ||
                    resolvePlaylistTracks(playlist).any { track ->
                        track.title.lowercase().contains(q) ||
                            track.artist.lowercase().contains(q) ||
                            track.album.lowercase().contains(q)
                    }
            }
            return when (playlistSortOrder) {
                PlaylistSortOrder.NAME_AZ -> matching.sortedBy { it.name.lowercase() }
                PlaylistSortOrder.YEAR -> matching.sortedWith(
                    compareBy<UserPlaylist> {
                        val yr = resolvePlaylistYear(it)
                        if (yr > 0) yr else Int.MAX_VALUE
                    }.thenBy { it.name.lowercase() }
                )
                PlaylistSortOrder.RECENT -> matching.sortedByDescending { it.updatedAtEpochMs }
                PlaylistSortOrder.TRACK_COUNT -> matching.sortedWith(
                    compareByDescending<UserPlaylist> { resolvePlaylistTracks(it).size }
                        .thenBy { it.name.lowercase() }
                )
            }
        }

    val selectedPlaylistTracks: List<LocalTrack>
        get() {
            val playlist = selectedPlaylist ?: return emptyList()
            val resolved = resolvePlaylistTracks(playlist)
            val q = searchQuery.trim().lowercase()
            val filtered = resolved.filter { track ->
                val matchesSearch = q.isEmpty() ||
                    track.title.lowercase().contains(q) ||
                    track.artist.lowercase().contains(q) ||
                    track.album.lowercase().contains(q)
                val matchesFav = !showFavoritesOnly || isTrackFavorite(track)
                matchesSearch && matchesFav
            }
            return when (playlistTrackSortOrder) {
                PlaylistTrackSortOrder.CUSTOM -> filtered
                PlaylistTrackSortOrder.TITLE_AZ -> filtered.sortedBy { it.title.lowercase() }
                PlaylistTrackSortOrder.YEAR -> filtered.sortedWith(
                    compareBy<LocalTrack> { if (it.year > 0) it.year else Int.MAX_VALUE }
                        .thenBy { it.album.lowercase() }
                        .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                )
                PlaylistTrackSortOrder.ARTIST -> filtered.sortedWith(
                    compareBy<LocalTrack> { it.artist.lowercase() }
                        .thenBy { if (it.year > 0) it.year else Int.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                )
            }
        }

    fun isFavoriteArtist(artist: String): Boolean {
        val key = normalizeFavoriteKey(artist)
        return key.isNotEmpty() && key in favoriteArtistKeys
    }

    fun isFavoriteAlbum(album: String): Boolean {
        val key = normalizeFavoriteKey(album)
        return key.isNotEmpty() && key in favoriteAlbumKeys
    }

    fun isTrackFavorite(track: LocalTrack): Boolean {
        if (track.id.isNotEmpty() && track.id in favoriteTrackIds) return true
        if (favoriteTrackSignatures.isEmpty()) return false
        val signature = buildTrackFavoriteSignature(track)
        return signature.isNotEmpty() && signature in favoriteTrackSignatures
    }

    fun isFavoriteTrack(trackId: String): Boolean {
        if (trackId.isEmpty()) return false
        if (trackId in favoriteTrackIds) return true
        if (favoriteTrackSignatures.isEmpty()) return false
        val matched = tracks.firstOrNull { it.id == trackId }
            ?: queue.firstOrNull { it.id == trackId }
            ?: return false
        return buildTrackFavoriteSignature(matched) in favoriteTrackSignatures
    }

    private fun matchesFavoritesScope(track: LocalTrack): Boolean {
        if (!showFavoritesOnly) return true
        return when {
            selectedAlbumFilter != null -> {
                if (isFavoriteAlbum(selectedAlbumFilter)) true else isTrackFavorite(track)
            }
            selectedArtistFilter != null -> {
                if (isFavoriteArtist(selectedArtistFilter)) {
                    true
                } else if (artistSortOrder == ArtistSortOrder.TRACKS_AZ) {
                    isTrackFavorite(track)
                } else {
                    isFavoriteAlbum(track.album) || isTrackFavorite(track)
                }
            }
            filterTab == LibraryFilterTab.ARTISTS -> isFavoriteArtist(track.artist)
            filterTab == LibraryFilterTab.ALBUMS -> isFavoriteAlbum(track.album)
            filterTab == LibraryFilterTab.TRACKS -> isTrackFavorite(track)
            else -> true
        }
    }

    val artistAlbumSections: List<ArtistAlbumSection>
        get() {
            val artistName = selectedArtistFilter ?: return emptyList()
            val q = searchQuery.trim().lowercase()
            val matching = tracks.filter { track ->
                track.artist == artistName &&
                    matchesFavoritesScope(track) && (
                    q.isEmpty() ||
                        track.title.lowercase().contains(q) ||
                        track.album.lowercase().contains(q)
                    )
            }
            val grouped = matching.groupBy { it.album }.map { (albumName, albumTracks) ->
                val resolvedYear = albumTracks.map { it.year }.filter { it > 0 }.minOrNull() ?: 0
                val orderedTracks = albumTracks.sortedWith(
                    compareBy<LocalTrack> { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                )
                ArtistAlbumSection(
                    albumName = albumName,
                    year = resolvedYear,
                    tracks = orderedTracks
                )
            }
            return when (artistSortOrder) {
                ArtistSortOrder.YEAR_ALBUM -> grouped.sortedWith(
                    compareBy<ArtistAlbumSection> { if (it.year > 0) it.year else Int.MAX_VALUE }
                        .thenBy { it.albumName.lowercase() }
                )
                ArtistSortOrder.ALBUM_AZ -> grouped.sortedWith(
                    compareBy<ArtistAlbumSection> { it.albumName.lowercase() }
                        .thenBy { if (it.year > 0) it.year else Int.MAX_VALUE }
                )
                ArtistSortOrder.TRACKS_AZ -> grouped.sortedBy { it.albumName.lowercase() }
            }
        }

    val filteredTracks: List<LocalTrack>
        get() {
            if (
                selectedArtistFilter != null &&
                selectedAlbumFilter == null &&
                artistSortOrder != ArtistSortOrder.TRACKS_AZ
            ) {
                return artistAlbumSections.flatMap { it.tracks }
            }

            val q = searchQuery.trim().lowercase()
            val matching = tracks
                .asSequence()
                .filter { track ->
                    val matchesSearch = q.isEmpty() ||
                        track.title.lowercase().contains(q) ||
                        track.artist.lowercase().contains(q) ||
                        track.album.lowercase().contains(q)
                    val matchesArtist = selectedArtistFilter == null || track.artist == selectedArtistFilter
                    val matchesAlbum = selectedAlbumFilter == null || track.album == selectedAlbumFilter
                    matchesSearch && matchesArtist && matchesAlbum && matchesFavoritesScope(track)
                }

            if (selectedArtistFilter != null && artistSortOrder == ArtistSortOrder.TRACKS_AZ) {
                return matching.sortedBy { it.title.lowercase() }.toList()
            }

            if (selectedAlbumFilter != null) {
                return matching.sortedWith(
                    compareBy<LocalTrack> { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                ).toList()
            }

            return matching
                .let { seq ->
                    when (sortOrder) {
                        LibrarySortOrder.TITLE -> seq.sortedBy { it.title.lowercase() }
                        LibrarySortOrder.ARTIST -> seq.sortedWith(
                            compareBy<LocalTrack> { it.artist.lowercase() }
                                .thenBy { if (it.year > 0) it.year else Int.MAX_VALUE }
                                .thenBy { it.album.lowercase() }
                                .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                                .thenBy { it.title.lowercase() }
                        )
                        LibrarySortOrder.ALBUM -> seq.sortedWith(
                            compareBy<LocalTrack> { it.album.lowercase() }
                                .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                                .thenBy { it.title.lowercase() }
                        )
                        LibrarySortOrder.YEAR -> seq.sortedWith(
                            compareBy<LocalTrack> { if (it.year > 0) it.year else Int.MAX_VALUE }
                                .thenBy { it.album.lowercase() }
                                .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                                .thenBy { it.title.lowercase() }
                        )
                        LibrarySortOrder.DURATION -> seq.sortedByDescending { it.durationMs }
                    }
                }
                .toList()
        }
}

data class ArtistAlbumSection(
    val albumName: String,
    val year: Int,
    val tracks: List<LocalTrack>
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = LibraryPreferences(appContext)
    private val favoritesVault = FavoritesVault(appContext)
    private val playlistsVault = PlaylistsVault(appContext)
    private val nasCredentialStore = NasCredentialStore(appContext)
    private val nasMusicClient = NasMusicClient(nasCredentialStore)
    private val libraryRepository = Mp3LibraryRepository(appContext, nasMusicClient)
    private val artistLogoRepository = ArtistLogoRepository(appContext)
    private val audioPlayer = LocalAudioPlayer(appContext)
    private val localHttpAudioServer = LocalHttpAudioServer(appContext, nasMusicClient)
    private val sonosSoapClient = SonosSoapClient(appContext)
    private val sonosBridge = HybridSonosBridge(sonosSoapClient, localHttpAudioServer)

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            volumePercent = audioPlayer.getDeviceVolumePercent(),
            isMuted = audioPlayer.isDeviceMuted()
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var positionPollingJob: Job? = null
    private var libraryLoadJob: Job? = null
    private var logoFetchJob: Job? = null
    private var playTrackJob: Job? = null
    private var sonosScanJob: Job? = null
    private var sonosVolumeJob: Job? = null
    private var highlightColorSaveJob: Job? = null
    private var lastLoadedFolders: Set<String>? = null
    private var lastLoadedFiles: Set<String>? = null
    private var lastLoadedNasRepos: List<NasRepositoryConfig>? = null
    private var discoveredTrackLogoUris: Map<String, Uri> = emptyMap()
    private var discoveredFolderLogoUris: Map<String, Uri> = emptyMap()
    private var pendingSavedQueueIds: List<String> = emptyList()
    private var pendingSavedQueueIndex: Int = -1
    private var unshuffledQueue: List<LocalTrack> = emptyList()
    private var userModifiedQueue = false
    private var queueFullyRestored = false

    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refreshDeviceVolumeState()
        }
    }

    init {
        observePreferences()
        observeAudioPlayer()
        observeSonosBridge()
        observeMediaServiceCommands()
        observeWidgetSync()
        runCatching {
            appContext.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                volumeObserver
            )
        }
    }

    private fun refreshDeviceVolumeState() {
        if (_uiState.value.isSonosOutputActive) return
        val percent = audioPlayer.getDeviceVolumePercent()
        val muted = audioPlayer.isDeviceMuted()
        _uiState.update {
            it.copy(volumePercent = percent, isMuted = muted)
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            var initialPrefsHydrated = false
            preferences.preferencesFlow.collect { stored: StoredAppPreferences ->
                nasMusicClient.registerRepositories(stored.nasRepositories)
                if (!initialPrefsHydrated) {
                    initialPrefsHydrated = true
                    pendingSavedQueueIds = stored.savedQueueTrackIds
                    pendingSavedQueueIndex = stored.savedQueueIndex

                    val dataStoreSnapshot = FavoritesSnapshot(
                        artistKeys = stored.favoriteArtistKeys,
                        albumKeys = stored.favoriteAlbumKeys,
                        trackIds = stored.favoriteTrackIds,
                        trackSignatures = stored.favoriteTrackSignatures,
                        playlists = stored.playlists
                    )
                    val internalVaultSnapshot = favoritesVault.readInternalVault()
                    val internalPlaylistsVault = playlistsVault.readInternalVault().orEmpty()
                    val mergedFavorites = if (internalVaultSnapshot != null) {
                        FavoritesSerializer.merge(dataStoreSnapshot, internalVaultSnapshot)
                    } else {
                        dataStoreSnapshot
                    }
                    val mergedPlaylists = PlaylistsSerializer.merge(
                        mergedFavorites.playlists,
                        internalPlaylistsVault
                    )
                    val fullMergedSnapshot = mergedFavorites.copy(playlists = mergedPlaylists)

                    val dataStoreNeedsHeal = fullMergedSnapshot.artistKeys != dataStoreSnapshot.artistKeys ||
                        fullMergedSnapshot.albumKeys != dataStoreSnapshot.albumKeys ||
                        fullMergedSnapshot.trackIds != dataStoreSnapshot.trackIds ||
                        fullMergedSnapshot.trackSignatures != dataStoreSnapshot.trackSignatures
                    val playlistsDataStoreNeedsHeal = mergedPlaylists != stored.playlists
                    val vaultNeedsHeal = internalVaultSnapshot == null && !fullMergedSnapshot.isEmpty ||
                        (internalVaultSnapshot != null && (
                            fullMergedSnapshot.artistKeys != internalVaultSnapshot.artistKeys ||
                                fullMergedSnapshot.albumKeys != internalVaultSnapshot.albumKeys ||
                                fullMergedSnapshot.trackIds != internalVaultSnapshot.trackIds ||
                                fullMergedSnapshot.trackSignatures != internalVaultSnapshot.trackSignatures ||
                                fullMergedSnapshot.playlists != internalVaultSnapshot.playlists
                            ))
                    val playlistsVaultNeedsHeal = mergedPlaylists != internalPlaylistsVault && mergedPlaylists.isNotEmpty()

                    if (dataStoreNeedsHeal) {
                        preferences.saveAllFavorites(fullMergedSnapshot)
                    }
                    if (playlistsDataStoreNeedsHeal) {
                        preferences.savePlaylists(mergedPlaylists)
                    }
                    if (vaultNeedsHeal) {
                        favoritesVault.writeInternalVault(fullMergedSnapshot)
                    }
                    if (playlistsVaultNeedsHeal) {
                        playlistsVault.writeInternalVault(mergedPlaylists)
                    }

                    sonosBridge.setHybridSyncOffsetMs(stored.sonosHybridSyncOffsetMs)
                    _uiState.update { state ->
                        state.copy(
                            connectedFolderUris = stored.folderUris,
                            importedFileCount = stored.fileUris.size,
                            nasRepositories = stored.nasRepositories,
                            isShuffleEnabled = stored.isShuffleEnabled,
                            repeatMode = stored.repeatMode,
                            displayMode = stored.displayMode,
                            highlightColorArgb = stored.highlightColorArgb,
                            favoriteArtistKeys = fullMergedSnapshot.artistKeys,
                            favoriteAlbumKeys = fullMergedSnapshot.albumKeys,
                            favoriteTrackIds = fullMergedSnapshot.trackIds,
                            favoriteTrackSignatures = fullMergedSnapshot.trackSignatures,
                            favoritesBackupFileUri = stored.favoritesBackupFileUri,
                            playlists = mergedPlaylists,
                            sonosManualIps = stored.sonosManualIps,
                            sonosHybridSyncOffsetMs = stored.sonosHybridSyncOffsetMs
                        )
                    }
                } else {
                    sonosBridge.setHybridSyncOffsetMs(stored.sonosHybridSyncOffsetMs)
                    _uiState.update { state ->
                        state.copy(
                            connectedFolderUris = stored.folderUris,
                            importedFileCount = stored.fileUris.size,
                            nasRepositories = stored.nasRepositories,
                            favoriteArtistKeys = stored.favoriteArtistKeys,
                            favoriteAlbumKeys = stored.favoriteAlbumKeys,
                            favoriteTrackIds = stored.favoriteTrackIds,
                            favoriteTrackSignatures = stored.favoriteTrackSignatures,
                            favoritesBackupFileUri = stored.favoritesBackupFileUri,
                            playlists = stored.playlists,
                            sonosManualIps = stored.sonosManualIps,
                            sonosHybridSyncOffsetMs = stored.sonosHybridSyncOffsetMs
                        )
                    }
                }
                val sourcesChanged = stored.folderUris != lastLoadedFolders ||
                    stored.fileUris != lastLoadedFiles ||
                    stored.nasRepositories != lastLoadedNasRepos
                if (sourcesChanged) {
                    lastLoadedFolders = stored.folderUris
                    lastLoadedFiles = stored.fileUris
                    lastLoadedNasRepos = stored.nasRepositories
                    launchLibraryReload(stored.folderUris, stored.fileUris, stored.nasRepositories)
                }
            }
        }
    }

    private fun observeAudioPlayer() {
        viewModelScope.launch {
            audioPlayer.transportState.collect { transport ->
                if (_uiState.value.isSonosOutputActive) return@collect
                _uiState.update { state ->
                    state.copy(
                        transportState = transport,
                        isPreparingTrack = transport == TransportState.TRANSITIONING
                    )
                }
                if (transport == TransportState.PLAYING) {
                    startPositionPolling()
                } else {
                    stopPositionPolling()
                }
                syncRunningMediaNotification()
            }
        }

        viewModelScope.launch {
            audioPlayer.positionMs.collect { pos ->
                if (_uiState.value.isSonosOutputActive) return@collect
                _uiState.update { it.copy(positionMs = pos) }
            }
        }

        viewModelScope.launch {
            audioPlayer.durationMs.collect { dur ->
                if (_uiState.value.isSonosOutputActive) return@collect
                if (dur > 0L) {
                    _uiState.update { it.copy(durationMs = dur) }
                    syncRunningMediaNotification()
                }
            }
        }

        viewModelScope.launch {
            audioPlayer.trackCompleted.collect {
                if (_uiState.value.isSonosOutputActive) return@collect
                handleTrackCompleted()
            }
        }

        viewModelScope.launch {
            audioPlayer.playbackErrors.collect { errorMsg ->
                if (_uiState.value.isSonosOutputActive) return@collect
                postMessage(errorMsg)
            }
        }
    }

    private fun observeSonosBridge() {
        viewModelScope.launch {
            sonosBridge.snapshot.collect { snap ->
                if (!_uiState.value.isSonosOutputActive) return@collect
                _uiState.update { state ->
                    state.copy(
                        transportState = snap.transportState,
                        isPreparingTrack = snap.transportState == TransportState.TRANSITIONING,
                        positionMs = snap.positionMs,
                        durationMs = if (snap.durationMs > 0L) snap.durationMs else state.durationMs,
                        volumePercent = snap.masterVolumePercent,
                        isMuted = snap.isMuted,
                        sonosLastDriftMs = snap.lastDriftMs
                    )
                }
                syncRunningMediaNotification()
            }
        }

        viewModelScope.launch {
            sonosBridge.trackCompleted.collect {
                if (_uiState.value.isSonosOutputActive) {
                    handleTrackCompleted()
                }
            }
        }

        viewModelScope.launch {
            sonosBridge.bridgeErrors.collect { errorMsg ->
                postMessage(errorMsg)
            }
        }
    }

    private fun observeMediaServiceCommands() {
        viewModelScope.launch {
            MediaPlaybackService.controlCommands.collect { command ->
                when (command) {
                    MediaControlCommand.Play -> {
                        if (_uiState.value.transportState != TransportState.PLAYING) {
                            togglePlayPause()
                        }
                    }
                    MediaControlCommand.Pause -> {
                        if (_uiState.value.transportState == TransportState.PLAYING ||
                            _uiState.value.transportState == TransportState.TRANSITIONING
                        ) {
                            pausePlayback()
                        }
                    }
                    MediaControlCommand.TogglePlayPause -> togglePlayPause()
                    MediaControlCommand.SkipNext -> skipNext()
                    MediaControlCommand.SkipPrevious -> skipPrevious()
                    is MediaControlCommand.SeekTo -> seekTo(command.positionMs)
                    is MediaControlCommand.AdjustRemoteVolume -> adjustSonosMasterVolumeBySteps(command.deltaSteps)
                    is MediaControlCommand.SetRemoteVolume -> {
                        if (_uiState.value.isSonosOutputActive) {
                            setDeviceVolume(command.percent)
                            bumpSonosHardwareVolumeHud()
                        }
                    }
                    MediaControlCommand.ToggleRemoteMute -> {
                        if (_uiState.value.isSonosOutputActive) {
                            toggleDeviceMute()
                            bumpSonosHardwareVolumeHud()
                        }
                    }
                    MediaControlCommand.Stop -> stopPlayback(fromService = true)
                }
            }
        }
    }

    private fun observeWidgetSync() {
        viewModelScope.launch {
            var lastStaticFingerprint: String? = null
            var lastProgressBucket = -1
            _uiState.collect { state ->
                val track = state.currentTrack
                val durationMs = if (state.durationMs > 0L) state.durationMs else (track?.durationMs ?: 0L)
                val progressBucket = if (durationMs > 0L) {
                    ((state.positionMs.toDouble() / durationMs.toDouble()) * 50.0)
                        .toInt()
                        .coerceIn(0, 50)
                } else {
                    0
                }
                val staticFingerprint = listOf(
                    track?.id.orEmpty(),
                    track?.title.orEmpty(),
                    track?.artist.orEmpty(),
                    track?.album.orEmpty(),
                    track?.albumArtPath.orEmpty(),
                    state.transportState.name,
                    state.highlightColorArgb.toString()
                ).joinToString("|")

                if (staticFingerprint != lastStaticFingerprint || progressBucket != lastProgressBucket) {
                    lastStaticFingerprint = staticFingerprint
                    lastProgressBucket = progressBucket
                    MilioP3WidgetProvider.syncFromPlayer(
                        context = appContext,
                        title = track?.title,
                        artist = track?.artist,
                        album = track?.album,
                        albumArtPath = track?.albumArtPath,
                        transportState = state.transportState,
                        positionMs = state.positionMs,
                        durationMs = durationMs,
                        highlightColorArgb = state.highlightColorArgb
                    )
                }
            }
        }
    }

    private fun startPositionPolling() {
        if (positionPollingJob?.isActive == true) return
        positionPollingJob = viewModelScope.launch {
            while (isActive) {
                audioPlayer.pollCurrentPosition()
                delay(350L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionPollingJob?.cancel()
        positionPollingJob = null
    }

    private fun tryRestoreSavedQueue(availableTracks: List<LocalTrack>, isFinalDiscoveryPass: Boolean) {
        if (userModifiedQueue || queueFullyRestored || pendingSavedQueueIds.isEmpty()) return
        if (availableTracks.isEmpty()) return

        val byId = availableTracks.associateBy { it.id }
        val restoredQueue = pendingSavedQueueIds.mapNotNull { byId[it] }
        if (restoredQueue.isNotEmpty()) {
            val targetId = pendingSavedQueueIds.getOrNull(pendingSavedQueueIndex)
            val resolvedIndex = when {
                targetId != null -> {
                    val exactPos = restoredQueue.indexOfFirst { it.id == targetId }
                    if (exactPos >= 0) exactPos else pendingSavedQueueIndex.coerceIn(0, restoredQueue.lastIndex)
                }
                else -> 0
            }
            val currentTrack = restoredQueue.getOrNull(resolvedIndex)
            unshuffledQueue = restoredQueue
            _uiState.update { state ->
                state.copy(
                    queue = restoredQueue,
                    currentQueueIndex = resolvedIndex,
                    durationMs = currentTrack?.durationMs ?: state.durationMs
                )
            }
        }

        if (isFinalDiscoveryPass || restoredQueue.size == pendingSavedQueueIds.size) {
            queueFullyRestored = true
        }
    }

    private fun persistCurrentQueue() {
        val state = _uiState.value
        val ids = state.queue.map { it.id }
        val index = state.currentQueueIndex
        viewModelScope.launch {
            preferences.saveQueueState(ids, index)
        }
    }

    private fun persistPlaybackModes() {
        val state = _uiState.value
        viewModelScope.launch {
            preferences.savePlaybackModes(state.isShuffleEnabled, state.repeatMode)
        }
    }

    private fun buildCurrentMediaSnapshot(
        overrideTrack: LocalTrack? = null,
        overrideTransport: TransportState? = null
    ): MediaSessionSnapshot? {
        val state = _uiState.value
        val track = overrideTrack ?: state.currentTrack ?: return null
        return MediaSessionSnapshot(
            title = track.title,
            artist = track.artist,
            album = track.album,
            albumArtPath = track.albumArtPath,
            transportState = overrideTransport ?: state.transportState,
            positionMs = state.positionMs,
            durationMs = if (state.durationMs > 0L) state.durationMs else track.durationMs,
            isRemotePlayback = state.isSonosOutputActive,
            remoteVolumePercent = state.volumePercent
        )
    }

    private fun syncRunningMediaNotification() {
        buildCurrentMediaSnapshot()?.let { snapshot ->
            MediaPlaybackService.updateIfRunning(snapshot)
        }
    }

    fun setNowPlayingExpanded(expanded: Boolean) {
        if (expanded) refreshDeviceVolumeState()
        _uiState.update {
            it.copy(
                isNowPlayingExpanded = expanded,
                isSettingsVisible = if (expanded) false else it.isSettingsVisible
            )
        }
    }

    fun setQueueVisible(visible: Boolean) {
        val canShow = visible && _uiState.value.currentTrack != null
        _uiState.update { it.copy(isQueueVisible = canShow) }
    }

    fun setSettingsVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                isSettingsVisible = visible,
                isQueueVisible = if (visible) false else it.isQueueVisible
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setSortOrder(order: LibrarySortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun setArtistSortOrder(order: ArtistSortOrder) {
        _uiState.update { it.copy(artistSortOrder = order) }
    }

    fun setFilterTab(tab: LibraryFilterTab) {
        _uiState.update {
            it.copy(
                filterTab = tab,
                selectedArtistFilter = null,
                selectedAlbumFilter = null,
                selectedPlaylistId = null
            )
        }
    }

    fun selectPlaylist(playlistId: String?) {
        _uiState.update {
            it.copy(
                selectedPlaylistId = playlistId,
                selectedArtistFilter = null,
                selectedAlbumFilter = null
            )
        }
    }

    fun setPlaylistSortOrder(order: PlaylistSortOrder) {
        _uiState.update { it.copy(playlistSortOrder = order) }
    }

    fun setPlaylistTrackSortOrder(order: PlaylistTrackSortOrder) {
        _uiState.update { it.copy(playlistTrackSortOrder = order) }
    }

    fun createPlaylist(
        name: String,
        description: String = "",
        initialTracks: List<LocalTrack> = emptyList()
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val now = System.currentTimeMillis()
        val entries = initialTracks.map { PlaylistsSerializer.entryForTrack(it) }
        val newPlaylist = UserPlaylist(
            id = "pl_${UUID.randomUUID().toString().take(10)}",
            name = cleanName,
            description = description.trim(),
            entries = entries,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        val updated = _uiState.value.playlists + newPlaylist
        _uiState.update { it.copy(playlists = updated) }
        persistPlaylistsAndBackup(updated)
        postMessage("Created playlist \"$cleanName\"")
    }

    fun updatePlaylistDetails(playlistId: String, name: String, description: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        val now = System.currentTimeMillis()
        val updated = _uiState.value.playlists.map { playlist ->
            if (playlist.id == playlistId) {
                playlist.copy(
                    name = cleanName,
                    description = description.trim(),
                    updatedAtEpochMs = now
                )
            } else {
                playlist
            }
        }
        _uiState.update { it.copy(playlists = updated) }
        persistPlaylistsAndBackup(updated)
        postMessage("Playlist updated")
    }

    fun deletePlaylist(playlistId: String) {
        val existing = _uiState.value.playlists.firstOrNull { it.id == playlistId } ?: return
        val updated = _uiState.value.playlists.filterNot { it.id == playlistId }
        _uiState.update { state ->
            state.copy(
                playlists = updated,
                selectedPlaylistId = if (state.selectedPlaylistId == playlistId) null else state.selectedPlaylistId
            )
        }
        persistPlaylistsAndBackup(updated)
        postMessage("Deleted \"${existing.name}\"")
    }

    fun addTracksToPlaylist(playlistId: String, tracksToAdd: List<LocalTrack>) {
        if (tracksToAdd.isEmpty()) return
        val target = _uiState.value.playlists.firstOrNull { it.id == playlistId } ?: return
        val now = System.currentTimeMillis()
        val existingEntries = target.entries.toMutableList()
        var addedCount = 0
        for (track in tracksToAdd) {
            val alreadyPresent = existingEntries.any { PlaylistsSerializer.matchesTrack(it, track) }
            if (!alreadyPresent) {
                existingEntries.add(PlaylistsSerializer.entryForTrack(track))
                addedCount++
            }
        }
        if (addedCount == 0) {
            postMessage("Already in \"${target.name}\"")
            return
        }
        val updated = _uiState.value.playlists.map { playlist ->
            if (playlist.id == playlistId) {
                playlist.copy(entries = existingEntries, updatedAtEpochMs = now)
            } else {
                playlist
            }
        }
        _uiState.update { it.copy(playlists = updated) }
        persistPlaylistsAndBackup(updated)
        val label = if (addedCount == 1) "1 track" else "$addedCount tracks"
        postMessage("Added $label to \"${target.name}\"")
    }

    fun removeTrackFromPlaylist(playlistId: String, track: LocalTrack) {
        val now = System.currentTimeMillis()
        val updated = _uiState.value.playlists.map { playlist ->
            if (playlist.id == playlistId) {
                val filtered = playlist.entries.filterNot { PlaylistsSerializer.matchesTrack(it, track) }
                playlist.copy(entries = filtered, updatedAtEpochMs = now)
            } else {
                playlist
            }
        }
        _uiState.update { it.copy(playlists = updated) }
        persistPlaylistsAndBackup(updated)
    }

    fun moveTrackInPlaylist(playlistId: String, track: LocalTrack, moveUp: Boolean) {
        val target = _uiState.value.playlists.firstOrNull { it.id == playlistId } ?: return
        val entries = target.entries.toMutableList()
        val currentIdx = entries.indexOfFirst { PlaylistsSerializer.matchesTrack(it, track) }
        if (currentIdx == -1) return
        val newIdx = if (moveUp) currentIdx - 1 else currentIdx + 1
        if (newIdx !in entries.indices) return
        val item = entries.removeAt(currentIdx)
        entries.add(newIdx, item)
        val now = System.currentTimeMillis()
        val updated = _uiState.value.playlists.map { playlist ->
            if (playlist.id == playlistId) {
                playlist.copy(entries = entries, updatedAtEpochMs = now)
            } else {
                playlist
            }
        }
        _uiState.update { it.copy(playlists = updated) }
        persistPlaylistsAndBackup(updated)
    }

    private fun persistPlaylistsAndBackup(playlists: List<UserPlaylist>) {
        viewModelScope.launch {
            preferences.savePlaylists(playlists)
            playlistsVault.writeInternalVault(playlists)
            val snapshot = currentFavoritesSnapshot().copy(playlists = playlists)
            favoritesVault.writeInternalVault(snapshot)
            val backupUriStr = _uiState.value.favoritesBackupFileUri
            if (!backupUriStr.isNullOrBlank()) {
                runCatching {
                    favoritesVault.writeToExternalUri(Uri.parse(backupUriStr), snapshot)
                }
            }
        }
    }

    fun setDisplayMode(mode: LibraryDisplayMode) {
        _uiState.update { it.copy(displayMode = mode) }
        viewModelScope.launch {
            preferences.saveDisplayMode(mode)
        }
    }

    fun setHighlightColorArgb(argb: Int) {
        _uiState.update { it.copy(highlightColorArgb = argb) }
        highlightColorSaveJob?.cancel()
        highlightColorSaveJob = viewModelScope.launch {
            delay(150L)
            preferences.saveHighlightColorArgb(argb)
        }
    }

    fun resetHighlightColor() {
        setHighlightColorArgb(DEFAULT_HIGHLIGHT_COLOR_ARGB)
    }

    fun selectArtistFilter(artist: String?) {
        _uiState.update { it.copy(selectedArtistFilter = artist, selectedAlbumFilter = null) }
    }

    fun selectAlbumFilter(album: String?) {
        _uiState.update { it.copy(selectedAlbumFilter = album) }
    }

    fun navigateBackLibraryFilter() {
        _uiState.update { state ->
            when {
                state.selectedPlaylistId != null -> state.copy(selectedPlaylistId = null)
                state.selectedAlbumFilter != null -> state.copy(selectedAlbumFilter = null)
                state.selectedArtistFilter != null -> state.copy(selectedArtistFilter = null)
                else -> state
            }
        }
    }

    fun toggleFavoritesFilter() {
        _uiState.update { it.copy(showFavoritesOnly = !it.showFavoritesOnly) }
    }

    fun setShowFavoritesOnly(enabled: Boolean) {
        _uiState.update { it.copy(showFavoritesOnly = enabled) }
    }

    fun toggleFavoriteArtist(artistName: String) {
        val key = normalizeFavoriteKey(artistName)
        if (key.isEmpty()) return
        val state = _uiState.value
        val wasFavorite = key in state.favoriteArtistKeys
        val updatedArtists = if (wasFavorite) {
            state.favoriteArtistKeys - key
        } else {
            state.favoriteArtistKeys + key
        }
        val snapshot = FavoritesSnapshot(
            artistKeys = updatedArtists,
            albumKeys = state.favoriteAlbumKeys,
            trackIds = state.favoriteTrackIds,
            trackSignatures = state.favoriteTrackSignatures,
            playlists = state.playlists
        )
        _uiState.update {
            it.copy(
                favoriteArtistKeys = updatedArtists,
                statusMessage = if (wasFavorite) {
                    "Removed \"$artistName\" from Favourites"
                } else {
                    "Added \"$artistName\" to Favourites"
                }
            )
        }
        persistFavoritesSnapshot(snapshot)
    }

    fun toggleFavoriteAlbum(albumName: String) {
        val key = normalizeFavoriteKey(albumName)
        if (key.isEmpty()) return
        val state = _uiState.value
        val wasFavorite = key in state.favoriteAlbumKeys
        val updatedAlbums = if (wasFavorite) {
            state.favoriteAlbumKeys - key
        } else {
            state.favoriteAlbumKeys + key
        }
        val snapshot = FavoritesSnapshot(
            artistKeys = state.favoriteArtistKeys,
            albumKeys = updatedAlbums,
            trackIds = state.favoriteTrackIds,
            trackSignatures = state.favoriteTrackSignatures,
            playlists = state.playlists
        )
        _uiState.update {
            it.copy(
                favoriteAlbumKeys = updatedAlbums,
                statusMessage = if (wasFavorite) {
                    "Removed \"$albumName\" from Favourites"
                } else {
                    "Added \"$albumName\" to Favourites"
                }
            )
        }
        persistFavoritesSnapshot(snapshot)
    }

    fun toggleFavoriteTrack(trackId: String) {
        if (trackId.isBlank()) return
        val state = _uiState.value
        val matchedTrack = state.tracks.firstOrNull { it.id == trackId }
            ?: state.queue.firstOrNull { it.id == trackId }
        val signature = matchedTrack?.let { buildTrackFavoriteSignature(it) }
        val currentlyFavorite = state.isFavoriteTrack(trackId)

        val updatedTrackIds: Set<String>
        val updatedSignatures: Set<String>
        if (currentlyFavorite) {
            val idsSharingSignature = if (!signature.isNullOrEmpty()) {
                state.tracks
                    .filter { buildTrackFavoriteSignature(it) == signature }
                    .map { it.id }
                    .toSet()
            } else {
                emptySet()
            }
            updatedTrackIds = state.favoriteTrackIds - trackId - idsSharingSignature
            updatedSignatures = if (!signature.isNullOrEmpty()) {
                state.favoriteTrackSignatures - signature
            } else {
                state.favoriteTrackSignatures
            }
        } else {
            updatedTrackIds = state.favoriteTrackIds + trackId
            updatedSignatures = if (!signature.isNullOrEmpty()) {
                state.favoriteTrackSignatures + signature
            } else {
                state.favoriteTrackSignatures
            }
        }

        val trackLabel = matchedTrack?.title ?: "Track"
        val snapshot = FavoritesSnapshot(
            artistKeys = state.favoriteArtistKeys,
            albumKeys = state.favoriteAlbumKeys,
            trackIds = updatedTrackIds,
            trackSignatures = updatedSignatures,
            playlists = state.playlists
        )
        _uiState.update {
            it.copy(
                favoriteTrackIds = updatedTrackIds,
                favoriteTrackSignatures = updatedSignatures,
                statusMessage = if (currentlyFavorite) {
                    "Removed \"$trackLabel\" from Favourites"
                } else {
                    "Added \"$trackLabel\" to Favourites"
                }
            )
        }
        persistFavoritesSnapshot(snapshot)
    }

    fun exportAndLinkFavoritesBackup(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(uri, flags)
        }
        viewModelScope.launch {
            val snapshot = currentFavoritesSnapshot()
            val written = favoritesVault.writeToExternalUri(uri, snapshot)
            if (written) {
                favoritesVault.writeInternalVault(snapshot)
                val uriStr = uri.toString()
                preferences.saveFavoritesBackupFileUri(uriStr)
                _uiState.update { it.copy(favoritesBackupFileUri = uriStr) }
                postMessage("Favourites backed up & auto-sync enabled")
            } else {
                postMessage("Could not write favourites backup file")
            }
        }
    }

    fun importFavoritesBackup(uri: Uri) {
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        var hasWriteAccess = runCatching {
            appContext.contentResolver.takePersistableUriPermission(uri, rwFlags)
            true
        }.getOrDefault(false)
        if (!hasWriteAccess) {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        viewModelScope.launch {
            val incoming = favoritesVault.readFromExternalUri(uri)
            if (incoming == null) {
                postMessage("Invalid favourites backup file")
                return@launch
            }
            val merged = FavoritesSerializer.merge(currentFavoritesSnapshot(), incoming)
            _uiState.update {
                it.copy(
                    favoriteArtistKeys = merged.artistKeys,
                    favoriteAlbumKeys = merged.albumKeys,
                    favoriteTrackIds = merged.trackIds,
                    favoriteTrackSignatures = merged.trackSignatures,
                    playlists = merged.playlists
                )
            }
            preferences.saveAllFavorites(merged)
            preferences.savePlaylists(merged.playlists)
            favoritesVault.writeInternalVault(merged)
            playlistsVault.writeInternalVault(merged.playlists)

            // If we have write access to the imported file, mirror merged favourites back and link auto-sync
            val syncedBack = if (hasWriteAccess) {
                favoritesVault.writeToExternalUri(uri, merged)
            } else {
                false
            }
            if (syncedBack) {
                val uriStr = uri.toString()
                preferences.saveFavoritesBackupFileUri(uriStr)
                _uiState.update { it.copy(favoritesBackupFileUri = uriStr) }
            }

            backfillFavoriteTrackSignatures(_uiState.value.tracks)

            val trackCount = maxOf(merged.trackIds.size, merged.trackSignatures.size)
            val syncNote = if (syncedBack) " · auto-sync linked" else ""
            val playlistNote = if (merged.playlists.isNotEmpty()) ", ${merged.playlists.size} playlists" else ""
            postMessage(
                "Restored: ${merged.artistKeys.size} artists, ${merged.albumKeys.size} albums, $trackCount tracks$playlistNote$syncNote"
            )
        }
    }

    fun unlinkFavoritesBackup() {
        viewModelScope.launch {
            preferences.saveFavoritesBackupFileUri(null)
            _uiState.update { it.copy(favoritesBackupFileUri = null) }
            postMessage("Auto-sync backup unlinked (your backup file was kept)")
        }
    }

    private fun currentFavoritesSnapshot(): FavoritesSnapshot {
        val state = _uiState.value
        return FavoritesSnapshot(
            artistKeys = state.favoriteArtistKeys,
            albumKeys = state.favoriteAlbumKeys,
            trackIds = state.favoriteTrackIds,
            trackSignatures = state.favoriteTrackSignatures,
            playlists = state.playlists
        )
    }

    private fun persistFavoritesSnapshot(snapshot: FavoritesSnapshot) {
        val enrichedSnapshot = if (snapshot.playlists.isEmpty() && _uiState.value.playlists.isNotEmpty()) {
            snapshot.copy(playlists = _uiState.value.playlists)
        } else {
            snapshot
        }
        viewModelScope.launch {
            preferences.saveAllFavorites(enrichedSnapshot)
            favoritesVault.writeInternalVault(enrichedSnapshot)
            val backupUriStr = _uiState.value.favoritesBackupFileUri
            if (!backupUriStr.isNullOrBlank()) {
                runCatching {
                    favoritesVault.writeToExternalUri(Uri.parse(backupUriStr), enrichedSnapshot)
                }
            }
        }
    }

    private fun backfillFavoriteTrackSignatures(tracks: List<LocalTrack>) {
        if (tracks.isEmpty()) return
        val state = _uiState.value
        if (state.favoriteTrackIds.isEmpty() && state.favoriteTrackSignatures.isEmpty()) return

        var updatedIds = state.favoriteTrackIds
        var updatedSignatures = state.favoriteTrackSignatures
        var changed = false

        for (track in tracks) {
            val sig = buildTrackFavoriteSignature(track)
            val idMatched = track.id in updatedIds
            val sigMatched = sig.isNotEmpty() && sig in updatedSignatures
            if (idMatched && sig.isNotEmpty() && !sigMatched) {
                updatedSignatures = updatedSignatures + sig
                changed = true
            } else if (sigMatched && !idMatched) {
                updatedIds = updatedIds + track.id
                changed = true
            }
        }

        if (changed) {
            val snapshot = FavoritesSnapshot(
                artistKeys = state.favoriteArtistKeys,
                albumKeys = state.favoriteAlbumKeys,
                trackIds = updatedIds,
                trackSignatures = updatedSignatures
            )
            _uiState.update {
                it.copy(
                    favoriteTrackIds = updatedIds,
                    favoriteTrackSignatures = updatedSignatures
                )
            }
            persistFavoritesSnapshot(snapshot)
        }
    }

    fun exploreArtist(artist: String) {
        if (artist.isBlank()) return
        _uiState.update {
            it.copy(
                isNowPlayingExpanded = false,
                isQueueVisible = false,
                isSettingsVisible = false,
                filterTab = LibraryFilterTab.ARTISTS,
                selectedArtistFilter = artist,
                selectedAlbumFilter = null,
                searchQuery = ""
            )
        }
    }

    fun exploreAlbum(album: String) {
        if (album.isBlank()) return
        _uiState.update {
            it.copy(
                isNowPlayingExpanded = false,
                isQueueVisible = false,
                isSettingsVisible = false,
                filterTab = LibraryFilterTab.ALBUMS,
                selectedAlbumFilter = album,
                selectedArtistFilter = null,
                searchQuery = ""
            )
        }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun onMusicFolderSelected(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            preferences.addFolderUri(treeUri.toString())
            postMessage("Music folder connected. Scanning library & covers…")
        }
    }

    fun removeMusicFolder(uriString: String) {
        viewModelScope.launch {
            preferences.removeFolderUri(uriString)
            postMessage("Music folder removed")
        }
    }

    fun onAudioFilesSelected(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            uris.forEach { uri ->
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            preferences.addFileUris(uris.map { it.toString() })
            postMessage("Imported ${uris.size} audio ${if (uris.size == 1) "file" else "files"}")
        }
    }

    suspend fun testNasConnection(
        serverUrl: String,
        remotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol,
        existingRepoId: String? = null
    ): NasConnectionTestResult {
        val effectivePassword = if (password.isEmpty() && !existingRepoId.isNullOrBlank()) {
            nasCredentialStore.getPassword(existingRepoId).orEmpty()
        } else {
            password
        }
        return nasMusicClient.testConnection(
            rawServerUrl = serverUrl,
            rawRemotePath = remotePath,
            username = username,
            password = effectivePassword,
            protocol = protocol
        )
    }

    fun saveNasRepository(
        existingRepoId: String?,
        name: String,
        serverUrl: String,
        remotePath: String,
        username: String,
        password: String,
        protocol: NasProtocol
    ) {
        val formattedUrl = NasMusicClient.formatServerUrlForStorage(serverUrl).getOrElse { err ->
            postMessage(err.message ?: "Invalid NAS server address")
            return
        }
        val cleanPath = NasMusicClient.normalizeRemotePath(remotePath)
        val cleanUser = username.trim()
        if (cleanUser.isBlank()) {
            postMessage("Enter your NAS username")
            return
        }
        val repoId = existingRepoId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString().take(8)
        val cleanName = name.trim().ifBlank { NasMusicClient.defaultDisplayName(serverUrl) }
        val config = NasRepositoryConfig(
            id = repoId,
            name = cleanName,
            serverUrl = formattedUrl,
            remotePath = cleanPath,
            username = cleanUser,
            protocol = protocol
        )

        viewModelScope.launch {
            if (password.isNotEmpty()) {
                nasCredentialStore.savePassword(repoId, password)
            }
            nasMusicClient.invalidateSession(repoId)
            val previousRepos = _uiState.value.nasRepositories
            preferences.upsertNasRepository(config)
            postMessage(
                if (existingRepoId != null) {
                    "NAS repository updated. Scanning library…"
                } else {
                    "NAS repository connected. Scanning library…"
                }
            )
            // If only the encrypted password changed, DataStore config list is identical, so trigger reload explicitly
            if (existingRepoId != null && previousRepos.any { it == config }) {
                refreshLibrary()
            }
        }
    }

    fun removeNasRepository(repoId: String) {
        viewModelScope.launch {
            nasCredentialStore.removePassword(repoId)
            nasMusicClient.invalidateSession(repoId)
            preferences.removeNasRepository(repoId)
            postMessage("NAS repository removed")
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            val prefs = preferences.preferencesFlow.first()
            launchLibraryReload(prefs.folderUris, prefs.fileUris, prefs.nasRepositories)
        }
    }

    fun rescanLibraryAndCovers() {
        viewModelScope.launch {
            libraryLoadJob?.cancel()
            libraryRepository.clearMetadataAndArtworkCache()
            artistLogoRepository.clearMissCache()
            val prefs = preferences.preferencesFlow.first()
            postMessage("Rescanning library, covers & artist logos…")
            launchLibraryReload(prefs.folderUris, prefs.fileUris, prefs.nasRepositories)
        }
    }

    fun refreshArtistLogos() {
        viewModelScope.launch {
            artistLogoRepository.clearMissCache()
            val tracks = _uiState.value.tracks
            if (tracks.isEmpty()) {
                postMessage("Load music tracks first to fetch artist logos")
                return@launch
            }
            postMessage("Refreshing artist logos…")
            val prefs = preferences.preferencesFlow.first()
            if (prefs.folderUris.isNotEmpty() || prefs.nasRepositories.isNotEmpty()) {
                val scannedFolderLogos = libraryRepository.scanFolderArtistLogosOnly(
                    folderUris = prefs.folderUris,
                    nasRepos = prefs.nasRepositories
                )
                if (scannedFolderLogos.isNotEmpty()) {
                    discoveredFolderLogoUris = discoveredFolderLogoUris + scannedFolderLogos
                }
            }
            syncArtistLogosForTracks(tracks, overwriteLocalLogos = true)
        }
    }

    private fun syncArtistLogosForTracks(
        tracks: List<LocalTrack>,
        overwriteLocalLogos: Boolean = false
    ) {
        val artistNames = tracks.map { it.artist }.distinct()
        if (artistNames.isEmpty()) return
        val folderLogosByCompactKey = discoveredFolderLogoUris.entries.associate { (k, v) ->
            k.replace(Regex("[^a-z0-9]"), "") to v
        }
        val localLogoMap = LinkedHashMap<String, Uri>()
        for (track in tracks) {
            val key = normalizeArtistLogoKey(track.artist)
            if (key.isBlank() || localLogoMap.containsKey(key)) continue
            val compactKey = key.replace(Regex("[^a-z0-9]"), "")
            val directLogo = discoveredTrackLogoUris[track.id]
                ?: discoveredFolderLogoUris[key]
                ?: folderLogosByCompactKey[compactKey]
            if (directLogo != null) {
                localLogoMap[key] = directLogo
            }
        }
        logoFetchJob?.cancel()
        logoFetchJob = viewModelScope.launch {
            val cached = artistLogoRepository.loadCachedLogosInstant(artistNames)
            if (cached.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(artistLogoPaths = state.artistLogoPaths + cached)
                }
            }
            if (localLogoMap.isNotEmpty()) {
                artistLogoRepository.importLocalFolderLogos(
                    artistLogoUris = localLogoMap,
                    overwriteExisting = overwriteLocalLogos,
                    nasClient = nasMusicClient
                ) { key, filePath ->
                    _uiState.update { state ->
                        state.copy(artistLogoPaths = state.artistLogoPaths + (key to filePath))
                    }
                }
            }
            artistLogoRepository.fetchMissingLogosInBackground(artistNames) { key, filePath ->
                _uiState.update { state ->
                    state.copy(artistLogoPaths = state.artistLogoPaths + (key to filePath))
                }
            }
        }
    }

    fun disconnectAllSources() {
        viewModelScope.launch {
            libraryLoadJob?.cancel()
            stopPlayback()
            preferences.clearImportedSources()
            nasCredentialStore.clearAll()
            nasMusicClient.registerRepositories(emptyList())
            libraryRepository.clearMetadataAndArtworkCache()
            unshuffledQueue = emptyList()
            discoveredTrackLogoUris = emptyMap()
            discoveredFolderLogoUris = emptyMap()
            _uiState.update {
                it.copy(
                    tracks = emptyList(),
                    queue = emptyList(),
                    currentQueueIndex = -1,
                    isScanningLibrary = false,
                    isDiscoveringInBackground = false,
                    scanStatusText = null,
                    enrichmentCompleted = 0,
                    enrichmentTotal = 0,
                    selectedArtistFilter = null,
                    selectedAlbumFilter = null,
                    isQueueVisible = false,
                    isNowPlayingExpanded = false
                )
            }
            postMessage("Library sources cleared")
        }
    }

    fun syncLibraryInBackgroundIfIdle() {
        val state = _uiState.value
        if (state.isDiscoveringInBackground || state.enrichmentTotal > 0) return
        if (!state.hasAnyMusicSources) return
        refreshLibrary()
    }

    private fun launchLibraryReload(
        folderUris: Set<String>,
        fileUris: Set<String>,
        nasRepos: List<NasRepositoryConfig> = emptyList()
    ) {
        libraryLoadJob?.cancel()
        libraryLoadJob = viewModelScope.launch {
            if (folderUris.isEmpty() && fileUris.isEmpty() && nasRepos.isEmpty()) {
                _uiState.update {
                    it.copy(
                        tracks = emptyList(),
                        isScanningLibrary = false,
                        isDiscoveringInBackground = false,
                        scanStatusText = null,
                        isInitialHydrationComplete = true,
                        enrichmentCompleted = 0,
                        enrichmentTotal = 0
                    )
                }
                return@launch
            }

            val initialScanStatus = when {
                nasRepos.isNotEmpty() -> "Connecting to ${nasRepos.first().name}…"
                else -> "Scanning music folders…"
            }

            if (_uiState.value.tracks.isEmpty()) {
                val cachedTracks = libraryRepository.loadCachedTracksInstant()
                if (cachedTracks.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            tracks = cachedTracks,
                            isScanningLibrary = false,
                            isDiscoveringInBackground = true,
                            scanStatusText = initialScanStatus,
                            isInitialHydrationComplete = true
                        )
                    }
                    tryRestoreSavedQueue(cachedTracks, isFinalDiscoveryPass = false)
                } else {
                    _uiState.update {
                        it.copy(
                            isScanningLibrary = false,
                            isDiscoveringInBackground = true,
                            scanStatusText = initialScanStatus,
                            isInitialHydrationComplete = true
                        )
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        isScanningLibrary = false,
                        isDiscoveringInBackground = true,
                        scanStatusText = initialScanStatus,
                        isInitialHydrationComplete = true
                    )
                }
            }

            val hadCachedTracks = _uiState.value.tracks.isNotEmpty()
            val shouldStreamBatches = !hadCachedTracks || nasRepos.isNotEmpty()
            val fastResult = libraryRepository.discoverTracksInBackground(
                folderUris = folderUris,
                fileUris = fileUris,
                nasRepos = nasRepos,
                onDiscoveredBatch = if (shouldStreamBatches) {
                    { batch ->
                        _uiState.update { state ->
                            val existingById = state.tracks.associateBy { it.id }.toMutableMap()
                            batch.forEach { existingById[it.id] = it }
                            val merged = existingById.values.sortedBy { it.title.lowercase() }
                            state.copy(tracks = merged)
                        }
                    }
                } else {
                    null
                },
                onScanProgress = { statusText ->
                    _uiState.update { it.copy(scanStatusText = statusText) }
                }
            )

            discoveredTrackLogoUris = fastResult.trackArtistLogoUris
            discoveredFolderLogoUris = fastResult.folderNameLogoUris
            val uncachedTotal = fastResult.uncachedTrackIds.size
            _uiState.update {
                it.copy(
                    tracks = fastResult.tracks,
                    isScanningLibrary = false,
                    isDiscoveringInBackground = false,
                    scanStatusText = null,
                    enrichmentCompleted = 0,
                    enrichmentTotal = uncachedTotal
                )
            }
            tryRestoreSavedQueue(fastResult.tracks, isFinalDiscoveryPass = true)
            syncArtistLogosForTracks(fastResult.tracks)
            backfillFavoriteTrackSignatures(fastResult.tracks)

            if (fastResult.nasWarnings.isNotEmpty()) {
                postMessage(fastResult.nasWarnings.first())
            } else if (nasRepos.isNotEmpty() && fastResult.tracks.none { NasMusicClient.isNasUri(it.uri) }) {
                postMessage("Connected to NAS, but no MP3 files were found. Check your MP3 Folder Path in Settings.")
            }

            if (uncachedTotal > 0) {
                libraryRepository.enrichTracksInBackground(
                    allTracks = fastResult.tracks,
                    uncachedIds = fastResult.uncachedTrackIds,
                    folderCoverUris = fastResult.folderCoverUris
                ) { batchUpdates, completed, total ->
                    _uiState.update { state ->
                        val mergedRaw = state.tracks.map { track ->
                            batchUpdates[track.id] ?: track
                        }
                        val merged = libraryRepository.propagateSharedAlbumArtwork(mergedRaw)
                        val mergedById = merged.associateBy { it.id }
                        val mergedQueue = state.queue.map { track ->
                            mergedById[track.id] ?: track
                        }
                        unshuffledQueue = unshuffledQueue.map { track ->
                            mergedById[track.id] ?: track
                        }
                        state.copy(
                            tracks = merged,
                            queue = mergedQueue,
                            enrichmentCompleted = completed,
                            enrichmentTotal = total
                        )
                    }
                    syncRunningMediaNotification()
                }
                _uiState.update { it.copy(enrichmentCompleted = 0, enrichmentTotal = 0) }
                syncArtistLogosForTracks(_uiState.value.tracks)
                backfillFavoriteTrackSignatures(_uiState.value.tracks)
            }
        }
    }

    fun playTrackFromList(track: LocalTrack, contextList: List<LocalTrack>) {
        val list = if (contextList.isNotEmpty()) contextList else listOf(track)
        val index = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        userModifiedQueue = true
        unshuffledQueue = list

        val isShuffled = _uiState.value.isShuffleEnabled
        val activeQueue: List<LocalTrack>
        val activeIndex: Int
        if (isShuffled && list.size > 1) {
            val selected = list[index]
            val remaining = list.filterIndexed { i, _ -> i != index }.shuffled()
            activeQueue = listOf(selected) + remaining
            activeIndex = 0
        } else {
            activeQueue = list
            activeIndex = index
        }

        _uiState.update {
            it.copy(
                queue = activeQueue,
                currentQueueIndex = activeIndex
            )
        }
        persistCurrentQueue()
        startPlayingCurrentQueueTrack()
    }

    fun playFromQueueIndex(index: Int) {
        val queue = _uiState.value.queue
        if (index !in queue.indices) return
        userModifiedQueue = true
        _uiState.update { it.copy(currentQueueIndex = index) }
        persistCurrentQueue()
        startPlayingCurrentQueueTrack()
    }

    fun addToQueue(track: LocalTrack, playNext: Boolean = false) {
        userModifiedQueue = true
        val currentTrackId = _uiState.value.currentTrack?.id
        if (unshuffledQueue.isEmpty()) {
            unshuffledQueue = if (_uiState.value.queue.isEmpty()) {
                listOf(track)
            } else {
                _uiState.value.queue + track
            }
        } else if (playNext && currentTrackId != null) {
            val mutableUnshuffled = unshuffledQueue.toMutableList()
            val curPos = mutableUnshuffled.indexOfFirst { it.id == currentTrackId }
            if (curPos >= 0) {
                mutableUnshuffled.add((curPos + 1).coerceAtMost(mutableUnshuffled.size), track)
            } else {
                mutableUnshuffled.add(track)
            }
            unshuffledQueue = mutableUnshuffled
        } else {
            unshuffledQueue = unshuffledQueue + track
        }

        _uiState.update { state ->
            if (state.queue.isEmpty()) {
                state.copy(queue = listOf(track), currentQueueIndex = 0)
            } else if (playNext && state.currentQueueIndex in state.queue.indices) {
                val mutable = state.queue.toMutableList()
                mutable.add((state.currentQueueIndex + 1).coerceAtMost(mutable.size), track)
                state.copy(queue = mutable)
            } else {
                state.copy(queue = state.queue + track)
            }
        }
        persistCurrentQueue()
        postMessage(if (playNext) "Playing next: ${track.title}" else "Added to queue: ${track.title}")
    }

    fun removeFromQueue(index: Int) {
        val wasCurrent = index == _uiState.value.currentQueueIndex
        val wasPlaying = _uiState.value.transportState == TransportState.PLAYING
        val removedTrackId = _uiState.value.queue.getOrNull(index)?.id
        userModifiedQueue = true
        if (removedTrackId != null && unshuffledQueue.isNotEmpty()) {
            val mutableUnshuffled = unshuffledQueue.toMutableList()
            val pos = mutableUnshuffled.indexOfFirst { it.id == removedTrackId }
            if (pos >= 0) {
                mutableUnshuffled.removeAt(pos)
                unshuffledQueue = mutableUnshuffled
            }
        }
        _uiState.update { state ->
            if (index !in state.queue.indices) return@update state
            val mutable = state.queue.toMutableList()
            mutable.removeAt(index)
            val newIndex = when {
                mutable.isEmpty() -> -1
                index < state.currentQueueIndex -> state.currentQueueIndex - 1
                index == state.currentQueueIndex -> state.currentQueueIndex.coerceAtMost(mutable.lastIndex)
                else -> state.currentQueueIndex
            }
            state.copy(
                queue = mutable,
                currentQueueIndex = newIndex,
                isQueueVisible = if (mutable.isEmpty()) false else state.isQueueVisible,
                isNowPlayingExpanded = if (mutable.isEmpty()) false else state.isNowPlayingExpanded
            )
        }
        persistCurrentQueue()

        if (_uiState.value.queue.isEmpty()) {
            unshuffledQueue = emptyList()
            stopPlayback()
        } else if (wasCurrent && wasPlaying) {
            startPlayingCurrentQueueTrack()
        }
    }

    fun clearQueue() {
        userModifiedQueue = true
        unshuffledQueue = emptyList()
        stopPlayback()
        _uiState.update {
            it.copy(
                queue = emptyList(),
                currentQueueIndex = -1,
                positionMs = 0L,
                durationMs = 0L,
                isNowPlayingExpanded = false,
                isQueueVisible = false
            )
        }
        persistCurrentQueue()
    }

    fun toggleShuffle() {
        userModifiedQueue = true
        _uiState.update { state ->
            val enableShuffle = !state.isShuffleEnabled
            if (state.queue.size <= 1) {
                return@update state.copy(isShuffleEnabled = enableShuffle)
            }

            if (enableShuffle) {
                if (unshuffledQueue.isEmpty()) {
                    unshuffledQueue = state.queue
                }
                val currentTrack = state.queue.getOrNull(state.currentQueueIndex)
                if (currentTrack != null) {
                    val remaining = state.queue
                        .filterIndexed { idx, _ -> idx != state.currentQueueIndex }
                        .shuffled()
                    state.copy(
                        isShuffleEnabled = true,
                        queue = listOf(currentTrack) + remaining,
                        currentQueueIndex = 0
                    )
                } else {
                    state.copy(
                        isShuffleEnabled = true,
                        queue = state.queue.shuffled()
                    )
                }
            } else {
                val currentTrack = state.queue.getOrNull(state.currentQueueIndex)
                val restoredQueue = if (unshuffledQueue.isNotEmpty()) {
                    unshuffledQueue
                } else {
                    state.queue
                }
                val restoredIndex = if (currentTrack != null) {
                    restoredQueue.indexOfFirst { it.id == currentTrack.id }
                        .takeIf { it >= 0 }
                        ?: state.currentQueueIndex.coerceIn(0, restoredQueue.lastIndex)
                } else {
                    state.currentQueueIndex.coerceIn(-1, restoredQueue.lastIndex)
                }
                state.copy(
                    isShuffleEnabled = false,
                    queue = restoredQueue,
                    currentQueueIndex = restoredIndex
                )
            }
        }
        persistCurrentQueue()
        persistPlaybackModes()
    }

    fun cycleRepeatMode() {
        _uiState.update { state ->
            val next = when (state.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            state.copy(repeatMode = next)
        }
        persistPlaybackModes()
    }

    private fun startPlayingCurrentQueueTrack(startPositionMs: Long = 0L) {
        val stateBefore = _uiState.value
        val track = stateBefore.currentTrack ?: return
        playTrackJob?.cancel()
        playTrackJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPreparingTrack = true,
                    positionMs = startPositionMs.coerceAtLeast(0L),
                    durationMs = track.durationMs
                )
            }

            val currentState = _uiState.value
            if (currentState.isSonosOutputActive) {
                val selectedSpeakers = currentState.selectedSonosSpeakers
                if (selectedSpeakers.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isSonosOutputActive = false,
                            isPreparingTrack = false
                        )
                    }
                    refreshDeviceVolumeState()
                } else {
                    stopPositionPolling()
                    audioPlayer.stop()
                    buildCurrentMediaSnapshot(
                        overrideTrack = track,
                        overrideTransport = TransportState.TRANSITIONING
                    )?.let { snapshot ->
                        MediaPlaybackService.startOrUpdate(appContext, snapshot)
                    }

                    val started = sonosBridge.playTrack(
                        track = track,
                        selectedSpeakers = selectedSpeakers,
                        startPositionMs = startPositionMs
                    )
                    if (!started) {
                        _uiState.update {
                            it.copy(
                                isPreparingTrack = false,
                                transportState = TransportState.STOPPED
                            )
                        }
                        return@launch
                    }
                    enrichPlayingTrackMetadata(track)
                    return@launch
                }
            }

            if (NasMusicClient.isNasUri(track.uri)) {
                val playbackSource = nasMusicClient.resolvePlaybackSource(track.uri)
                if (playbackSource == null) {
                    _uiState.update {
                        it.copy(
                            isPreparingTrack = false,
                            transportState = TransportState.STOPPED
                        )
                    }
                    postMessage("Unable to reach NAS for playback. Check your NAS URL or credentials in Settings.")
                    return@launch
                }
                audioPlayer.playUri(
                    uri = playbackSource.streamUri,
                    fallbackDurationMs = track.durationMs,
                    headers = playbackSource.headers
                )
            } else {
                audioPlayer.playUri(track.uri, fallbackDurationMs = track.durationMs)
            }
            if (startPositionMs >= 2000L) {
                delay(450L)
                audioPlayer.seekTo(startPositionMs)
            }
            buildCurrentMediaSnapshot(
                overrideTrack = track,
                overrideTransport = TransportState.TRANSITIONING
            )?.let { snapshot ->
                MediaPlaybackService.startOrUpdate(appContext, snapshot)
            }

            enrichPlayingTrackMetadata(track)
        }
    }

    private suspend fun enrichPlayingTrackMetadata(track: LocalTrack) {
        val readyTrack = libraryRepository.extractAlbumArtAndDurationOnDemand(track)
        if (readyTrack != track) {
            _uiState.update { state ->
                val updatedTracks = libraryRepository.propagateSharedAlbumArtwork(
                    state.tracks.map { if (it.id == readyTrack.id) readyTrack else it }
                )
                val byId = updatedTracks.associateBy { it.id }
                unshuffledQueue = unshuffledQueue.map {
                    byId[it.id] ?: if (it.id == readyTrack.id) readyTrack else it
                }
                state.copy(
                    tracks = updatedTracks,
                    queue = state.queue.map { byId[it.id] ?: if (it.id == readyTrack.id) readyTrack else it },
                    durationMs = if (state.durationMs > 0L) state.durationMs else readyTrack.durationMs
                )
            }
            syncRunningMediaNotification()
        }
    }

    fun togglePlayPause() {
        val state = _uiState.value
        val track = state.currentTrack ?: return
        if (state.isSonosOutputActive) {
            when (state.transportState) {
                TransportState.PLAYING -> pausePlayback()
                TransportState.PAUSED_PLAYBACK -> {
                    if (sonosBridge.hasLoadedMedia()) {
                        viewModelScope.launch {
                            sonosBridge.resume()
                            buildCurrentMediaSnapshot(
                                overrideTrack = track,
                                overrideTransport = TransportState.PLAYING
                            )?.let { MediaPlaybackService.startOrUpdate(appContext, it) }
                        }
                    } else {
                        startPlayingCurrentQueueTrack(startPositionMs = state.positionMs)
                    }
                }
                TransportState.STOPPED, TransportState.UNKNOWN -> {
                    startPlayingCurrentQueueTrack()
                }
                TransportState.TRANSITIONING -> Unit
            }
            return
        }

        when (state.transportState) {
            TransportState.PLAYING -> pausePlayback()
            TransportState.PAUSED_PLAYBACK -> {
                if (audioPlayer.hasLoadedMedia()) {
                    audioPlayer.resume()
                    buildCurrentMediaSnapshot(
                        overrideTrack = track,
                        overrideTransport = TransportState.PLAYING
                    )?.let { MediaPlaybackService.startOrUpdate(appContext, it) }
                } else {
                    startPlayingCurrentQueueTrack()
                }
            }
            TransportState.STOPPED, TransportState.UNKNOWN -> {
                startPlayingCurrentQueueTrack()
            }
            TransportState.TRANSITIONING -> Unit
        }
    }

    private fun pausePlayback() {
        if (_uiState.value.isSonosOutputActive) {
            viewModelScope.launch {
                sonosBridge.pause()
                syncRunningMediaNotification()
            }
        } else {
            audioPlayer.pause()
            syncRunningMediaNotification()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        if (_uiState.value.isSonosOutputActive) {
            _uiState.update { it.copy(positionMs = clamped) }
            viewModelScope.launch {
                sonosBridge.seekTo(clamped)
                syncRunningMediaNotification()
            }
        } else {
            audioPlayer.seekTo(clamped)
            _uiState.update { it.copy(positionMs = clamped) }
            syncRunningMediaNotification()
        }
    }

    fun skipNext(autoAdvance: Boolean = false) {
        val state = _uiState.value
        val queue = state.queue
        if (queue.isEmpty()) return

        when {
            autoAdvance && state.repeatMode == RepeatMode.ONE -> {
                _uiState.update { it.copy(currentQueueIndex = state.currentQueueIndex) }
                startPlayingCurrentQueueTrack()
            }
            state.currentQueueIndex + 1 < queue.size -> {
                _uiState.update { it.copy(currentQueueIndex = state.currentQueueIndex + 1) }
                persistCurrentQueue()
                startPlayingCurrentQueueTrack()
            }
            state.repeatMode == RepeatMode.ALL -> {
                if (state.isShuffleEnabled && queue.size > 1) {
                    val lastTrackId = queue.lastOrNull()?.id
                    var reshuffled = queue.shuffled()
                    if (reshuffled.firstOrNull()?.id == lastTrackId) {
                        reshuffled = reshuffled.drop(1) + reshuffled.first()
                    }
                    _uiState.update {
                        it.copy(
                            queue = reshuffled,
                            currentQueueIndex = 0
                        )
                    }
                } else {
                    _uiState.update { it.copy(currentQueueIndex = 0) }
                }
                persistCurrentQueue()
                startPlayingCurrentQueueTrack()
            }
            else -> {
                stopPlayback()
            }
        }
    }

    fun skipPrevious() {
        val state = _uiState.value
        val queue = state.queue
        if (queue.isEmpty()) return

        val hasMedia = if (state.isSonosOutputActive) {
            sonosBridge.hasLoadedMedia()
        } else {
            audioPlayer.hasLoadedMedia()
        }
        if (state.positionMs > 3000L && hasMedia) {
            seekTo(0L)
            return
        }

        val prevIndex = when {
            state.currentQueueIndex - 1 >= 0 -> state.currentQueueIndex - 1
            state.repeatMode == RepeatMode.ALL -> queue.lastIndex
            else -> 0
        }

        _uiState.update { it.copy(currentQueueIndex = prevIndex) }
        persistCurrentQueue()
        startPlayingCurrentQueueTrack()
    }

    private fun handleTrackCompleted() {
        val state = _uiState.value
        if (state.queue.isEmpty()) {
            stopPlayback()
            return
        }
        skipNext(autoAdvance = true)
    }

    fun stopPlayback(fromService: Boolean = false) {
        playTrackJob?.cancel()
        stopPositionPolling()
        audioPlayer.stop()
        if (_uiState.value.isSonosOutputActive) {
            viewModelScope.launch { sonosBridge.stop() }
        }
        _uiState.update {
            it.copy(
                transportState = TransportState.STOPPED,
                positionMs = 0L,
                isPreparingTrack = false
            )
        }
        if (!fromService) {
            MediaPlaybackService.stop(appContext)
        }
    }

    fun setDeviceVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        if (_uiState.value.isSonosOutputActive) {
            _uiState.update { state ->
                val selectedIds = state.selectedSonosSpeakerIds
                state.copy(
                    volumePercent = clamped,
                    isMuted = clamped == 0,
                    sonosSpeakers = state.sonosSpeakers.map { sp ->
                        if (sp.id in selectedIds) sp.copy(volumePercent = clamped, isMuted = clamped == 0) else sp
                    }
                )
            }
            syncRunningMediaNotification()
            sonosVolumeJob?.cancel()
            sonosVolumeJob = viewModelScope.launch {
                delay(55L)
                val updated = sonosBridge.setMasterVolume(clamped)
                if (updated.isNotEmpty()) {
                    val byId = updated.associateBy { it.id }
                    _uiState.update { state ->
                        state.copy(sonosSpeakers = state.sonosSpeakers.map { byId[it.id] ?: it })
                    }
                }
            }
            return
        }

        val actual = audioPlayer.setDeviceVolumePercent(clamped)
        _uiState.update {
            it.copy(
                volumePercent = actual,
                isMuted = actual == 0
            )
        }
    }

    private fun adjustSonosMasterVolumeBySteps(deltaSteps: Int) {
        val state = _uiState.value
        if (!state.isSonosOutputActive || deltaSteps == 0) return
        val nextVolume = (state.volumePercent + (deltaSteps * 4)).coerceIn(0, 100)
        setDeviceVolume(nextVolume)
        bumpSonosHardwareVolumeHud()
    }

    private fun bumpSonosHardwareVolumeHud() {
        _uiState.update { it.copy(sonosHardwareVolumeHudTick = it.sonosHardwareVolumeHudTick + 1) }
    }

    fun toggleDeviceMute() {
        if (_uiState.value.isSonosOutputActive) {
            viewModelScope.launch {
                val updated = sonosBridge.toggleMasterMute()
                if (updated.isNotEmpty()) {
                    val byId = updated.associateBy { it.id }
                    _uiState.update { state ->
                        state.copy(
                            isMuted = updated.all { it.isMuted },
                            sonosSpeakers = state.sonosSpeakers.map { byId[it.id] ?: it }
                        )
                    }
                    syncRunningMediaNotification()
                }
            }
            return
        }

        val (vol, muted) = audioPlayer.toggleDeviceMute()
        _uiState.update {
            it.copy(
                volumePercent = vol,
                isMuted = muted
            )
        }
    }

    // -------------------------------------------------------------------------
    // Sonos S1 / S2 Discovery & Hybrid Cross-Generation Bridge Controls
    // -------------------------------------------------------------------------

    fun setSonosSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(isSonosSheetVisible = visible) }
        if (visible && !_uiState.value.isScanningSonos && _uiState.value.sonosSpeakers.isEmpty()) {
            scanSonosSpeakers()
        }
    }

    fun scanSonosSpeakers() {
        sonosScanJob?.cancel()
        sonosScanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningSonos = true, sonosScanError = null) }
            val lanIp = localHttpAudioServer.resolveDeviceLanIpv4()
            val discovered = sonosSoapClient.discoverSpeakers(
                manualIps = _uiState.value.sonosManualIps
            )
            _uiState.update { state ->
                val discoveredIds = discovered.map { it.id }.toSet()
                val keptSelection = state.selectedSonosSpeakerIds.filter { it in discoveredIds }.toSet()
                val errorText = when {
                    discovered.isEmpty() && lanIp == null ->
                        "Not connected to Wi-Fi. Connect to your home Wi-Fi to discover Sonos S1 & S2 speakers."
                    discovered.isEmpty() ->
                        "No Sonos S1 or S2 speakers responded on $lanIp. Verify Wi-Fi or add a speaker IP manually."
                    else -> null
                }
                val stillSonos = state.isSonosOutputActive && keptSelection.isNotEmpty()
                MediaPlaybackService.isSonosRemoteActive = stillSonos
                state.copy(
                    sonosSpeakers = discovered,
                    selectedSonosSpeakerIds = keptSelection,
                    isSonosOutputActive = stillSonos,
                    isScanningSonos = false,
                    sonosScanError = errorText
                )
            }
        }
    }

    fun addManualSonosIp(rawIp: String) {
        val cleanIp = rawIp.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore(':')
            .substringBefore('/')
        if (cleanIp.isBlank()) {
            postMessage("Enter a valid Sonos speaker IP address (e.g. 192.168.1.50)")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningSonos = true, sonosScanError = null) }
            val speaker = sonosSoapClient.probeSpeakerByIp(cleanIp, isManual = true)
            if (speaker == null) {
                _uiState.update {
                    it.copy(
                        isScanningSonos = false,
                        sonosScanError = "No Sonos speaker responded at $cleanIp:1400."
                    )
                }
                return@launch
            }
            preferences.addSonosManualIp(cleanIp)
            _uiState.update { state ->
                val updatedList = (state.sonosSpeakers.filterNot { it.id == speaker.id } + speaker)
                    .sortedWith(compareBy<SonosSpeaker> { it.roomName.lowercase() }.thenBy { it.generation.ordinal })
                state.copy(
                    sonosSpeakers = updatedList,
                    isScanningSonos = false,
                    sonosScanError = null
                )
            }
            postMessage("Found ${speaker.roomName} (${speaker.generation.badgeLabel})")
        }
    }

    fun removeManualSonosIp(ip: String) {
        viewModelScope.launch {
            preferences.removeSonosManualIp(ip)
            scanSonosSpeakers()
        }
    }

    fun selectPhoneOutput() {
        val state = _uiState.value
        if (!state.isSonosOutputActive) return
        val wasPlaying = state.transportState == TransportState.PLAYING ||
            state.transportState == TransportState.TRANSITIONING
        val resumePos = state.positionMs

        viewModelScope.launch {
            MediaPlaybackService.isSonosRemoteActive = false
            sonosBridge.stop()
            _uiState.update {
                it.copy(
                    isSonosOutputActive = false,
                    sonosLastDriftMs = 0L
                )
            }
            refreshDeviceVolumeState()
            syncRunningMediaNotification()
            if (wasPlaying && state.currentTrack != null) {
                startPlayingCurrentQueueTrack(startPositionMs = resumePos)
            }
            postMessage("Switched output to This Device")
        }
    }

    fun toggleSonosSpeakerSelection(speakerId: String) {
        val prevState = _uiState.value
        val nextIds = if (speakerId in prevState.selectedSonosSpeakerIds) {
            prevState.selectedSonosSpeakerIds - speakerId
        } else {
            prevState.selectedSonosSpeakerIds + speakerId
        }
        applySonosSpeakerSelection(nextIds)
    }

    fun selectAllSonosSpeakers() {
        val allIds = _uiState.value.sonosSpeakers.map { it.id }.toSet()
        if (allIds.isEmpty()) return
        applySonosSpeakerSelection(allIds)
    }

    private fun applySonosSpeakerSelection(nextIds: Set<String>) {
        val prevState = _uiState.value
        if (nextIds.isEmpty()) {
            _uiState.update { it.copy(selectedSonosSpeakerIds = emptySet()) }
            if (prevState.isSonosOutputActive) {
                selectPhoneOutput()
            }
            return
        }

        val nextSpeakers = prevState.sonosSpeakers.filter { it.id in nextIds }
        if (nextSpeakers.isEmpty()) return

        val prevSpeakers = prevState.selectedSonosSpeakers
        val prevHadS1 = prevSpeakers.any { it.generation == SonosGeneration.S1 }
        val prevHadS2 = prevSpeakers.any { it.generation == SonosGeneration.S2 }
        val nextHasS1 = nextSpeakers.any { it.generation == SonosGeneration.S1 }
        val nextHasS2 = nextSpeakers.any { it.generation == SonosGeneration.S2 }
        val addedNewGeneration = (nextHasS1 && !prevHadS1) || (nextHasS2 && !prevHadS2)

        val wasActiveOnSonos = prevState.isSonosOutputActive
        val wasPlaying = prevState.transportState == TransportState.PLAYING ||
            prevState.transportState == TransportState.TRANSITIONING
        val handoffPositionMs = prevState.positionMs
        val avgVol = nextSpeakers.map { it.volumePercent }.average().toInt().coerceIn(0, 100)

        MediaPlaybackService.isSonosRemoteActive = true
        _uiState.update {
            it.copy(
                selectedSonosSpeakerIds = nextIds,
                isSonosOutputActive = true,
                volumePercent = avgVol,
                isMuted = nextSpeakers.all { sp -> sp.isMuted }
            )
        }
        syncRunningMediaNotification()

        viewModelScope.launch {
            if (!wasActiveOnSonos) {
                stopPositionPolling()
                audioPlayer.stop()
            }

            sonosBridge.configureGroup(nextSpeakers)

            if (prevState.currentTrack != null && (wasPlaying || !wasActiveOnSonos || addedNewGeneration)) {
                if (wasPlaying || (addedNewGeneration && prevState.transportState == TransportState.PLAYING)) {
                    startPlayingCurrentQueueTrack(startPositionMs = handoffPositionMs)
                }
            }

            if (nextHasS1 && nextHasS2 && (!prevHadS1 || !prevHadS2 || !wasActiveOnSonos)) {
                postMessage("Hybrid S1 + S2 Bridge active (${nextSpeakers.size} rooms)")
            }
        }
    }

    fun setSonosSpeakerVolume(speakerId: String, percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        val target = _uiState.value.sonosSpeakers.firstOrNull { it.id == speakerId } ?: return
        _uiState.update { state ->
            val updatedList = state.sonosSpeakers.map {
                if (it.id == speakerId) it.copy(volumePercent = clamped) else it
            }
            val selected = updatedList.filter { it.id in state.selectedSonosSpeakerIds }
            val avg = if (selected.isNotEmpty()) selected.map { it.volumePercent }.average().toInt() else state.volumePercent
            state.copy(
                sonosSpeakers = updatedList,
                volumePercent = if (state.isSonosOutputActive) avg else state.volumePercent
            )
        }
        viewModelScope.launch {
            sonosBridge.setSpeakerVolume(target, clamped)
        }
    }

    fun toggleSonosSpeakerMute(speakerId: String) {
        val target = _uiState.value.sonosSpeakers.firstOrNull { it.id == speakerId } ?: return
        viewModelScope.launch {
            val updated = sonosBridge.toggleSpeakerMute(target)
            _uiState.update { state ->
                val updatedList = state.sonosSpeakers.map { if (it.id == speakerId) updated else it }
                val selected = updatedList.filter { it.id in state.selectedSonosSpeakerIds }
                state.copy(
                    sonosSpeakers = updatedList,
                    isMuted = if (state.isSonosOutputActive && selected.isNotEmpty()) {
                        selected.all { it.isMuted }
                    } else {
                        state.isMuted
                    }
                )
            }
        }
    }

    fun setSonosHybridSyncOffsetMs(offsetMs: Int) {
        val clamped = offsetMs.coerceIn(-500, 500)
        sonosBridge.setHybridSyncOffsetMs(clamped)
        _uiState.update { it.copy(sonosHybridSyncOffsetMs = clamped) }
        viewModelScope.launch {
            preferences.saveSonosHybridSyncOffsetMs(clamped)
        }
    }

    fun resyncHybridSonosNow() {
        viewModelScope.launch {
            val ok = sonosBridge.resyncHybridNow()
            if (ok) {
                postMessage("Re-synced Sonos S1 and S2 playback")
            }
        }
    }

    fun playIronMaidenChronological() {
        val maidenTracks = _uiState.value.tracks
            .filter { isIronMaidenArtist(it.artist) }
            .sortedWith(
                compareBy<LocalTrack> { if (it.year > 0) it.year else Int.MAX_VALUE }
                    .thenBy { it.album.lowercase() }
                    .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            )
        val first = maidenTracks.firstOrNull() ?: return
        if (_uiState.value.isShuffleEnabled) {
            _uiState.update { it.copy(isShuffleEnabled = false) }
            persistPlaybackModes()
        }
        playTrackFromList(first, maidenTracks)
        postMessage("Playing Iron Maiden chronologically (${maidenTracks.size} tracks)")
    }

    fun playIronMaidenEncoreSetlist() {
        val maidenTracks = _uiState.value.tracks
            .filter { isIronMaidenArtist(it.artist) }
            .shuffled()
        val first = maidenTracks.firstOrNull() ?: return
        playTrackFromList(first, maidenTracks)
        postMessage("Up The Irons! Encore setlist queued (${maidenTracks.size} tracks)")
    }

    private fun postMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    override fun onCleared() {
        super.onCleared()
        MediaPlaybackService.isSonosRemoteActive = false
        stopPositionPolling()
        sonosScanJob?.cancel()
        sonosVolumeJob?.cancel()
        runCatching { appContext.contentResolver.unregisterContentObserver(volumeObserver) }
        sonosBridge.release()
        audioPlayer.release()
        MediaPlaybackService.stop(appContext)
    }
}
