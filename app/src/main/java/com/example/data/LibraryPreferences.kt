package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.LibraryDisplayMode
import com.example.model.NasProtocol
import com.example.model.NasRepositoryConfig
import com.example.model.RepeatMode
import com.example.model.UserPlaylist
import com.example.ui.theme.DEFAULT_HIGHLIGHT_COLOR_ARGB
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.sonocastDataStore by preferencesDataStore(name = "sonocast_preferences")

data class StoredAppPreferences(
    val folderUris: Set<String> = emptySet(),
    val fileUris: Set<String> = emptySet(),
    val nasRepositories: List<NasRepositoryConfig> = emptyList(),
    val savedQueueTrackIds: List<String> = emptyList(),
    val savedQueueIndex: Int = -1,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val displayMode: LibraryDisplayMode = LibraryDisplayMode.LIST,
    val highlightColorArgb: Int = DEFAULT_HIGHLIGHT_COLOR_ARGB,
    val favoriteArtistKeys: Set<String> = emptySet(),
    val favoriteAlbumKeys: Set<String> = emptySet(),
    val favoriteTrackIds: Set<String> = emptySet(),
    val favoriteTrackSignatures: Set<String> = emptySet(),
    val favoritesBackupFileUri: String? = null,
    val playlists: List<UserPlaylist> = emptyList(),
    val sonosManualIps: Set<String> = emptySet(),
    val sonosHybridSyncOffsetMs: Int = 0
)

class LibraryPreferences(private val context: Context) {

    private object Keys {
        val FOLDER_URIS = stringSetPreferencesKey("connected_folder_uris")
        val FILE_URIS = stringSetPreferencesKey("imported_file_uris")
        val NAS_REPOSITORIES_JSON = stringPreferencesKey("connected_nas_repositories_json")
        val SAVED_QUEUE_TRACK_IDS = stringPreferencesKey("saved_queue_track_ids")
        val SAVED_QUEUE_INDEX = intPreferencesKey("saved_queue_index")
        val QUEUE_SHUFFLE_ENABLED = booleanPreferencesKey("queue_shuffle_enabled")
        val QUEUE_REPEAT_MODE = stringPreferencesKey("queue_repeat_mode")
        val LIBRARY_DISPLAY_MODE = stringPreferencesKey("library_display_mode")
        val HIGHLIGHT_COLOR_ARGB = intPreferencesKey("highlight_color_argb_v3")
        val FAVORITE_ARTIST_KEYS = stringSetPreferencesKey("favorite_artist_keys")
        val FAVORITE_ALBUM_KEYS = stringSetPreferencesKey("favorite_album_keys")
        val FAVORITE_TRACK_IDS = stringSetPreferencesKey("favorite_track_ids")
        val FAVORITE_TRACK_SIGNATURES = stringSetPreferencesKey("favorite_track_signatures")
        val FAVORITES_BACKUP_FILE_URI = stringPreferencesKey("favorites_backup_file_uri")
        val PLAYLISTS_JSON = stringPreferencesKey("user_playlists_json")
        val SONOS_MANUAL_IPS = stringSetPreferencesKey("sonos_manual_speaker_ips")
        val SONOS_HYBRID_SYNC_OFFSET_MS = intPreferencesKey("sonos_hybrid_sync_offset_ms")
    }

    val preferencesFlow: Flow<StoredAppPreferences> = context.sonocastDataStore.data.map { prefs: Preferences ->
        val rawQueueIds = prefs[Keys.SAVED_QUEUE_TRACK_IDS].orEmpty()
        val parsedQueueIds = if (rawQueueIds.isBlank()) {
            emptyList()
        } else {
            rawQueueIds.split('\n').filter { it.isNotBlank() }
        }
        val parsedRepeat = prefs[Keys.QUEUE_REPEAT_MODE]?.let { raw ->
            runCatching { RepeatMode.valueOf(raw) }.getOrNull()
        } ?: RepeatMode.OFF
        val parsedDisplayMode = prefs[Keys.LIBRARY_DISPLAY_MODE]?.let { raw ->
            runCatching { LibraryDisplayMode.valueOf(raw) }.getOrNull()
        } ?: LibraryDisplayMode.LIST
        val parsedNasRepos = parseNasRepositoriesJson(prefs[Keys.NAS_REPOSITORIES_JSON].orEmpty())
        val parsedPlaylists = PlaylistsSerializer.fromJson(prefs[Keys.PLAYLISTS_JSON].orEmpty()).orEmpty()

        StoredAppPreferences(
            folderUris = prefs[Keys.FOLDER_URIS] ?: emptySet(),
            fileUris = prefs[Keys.FILE_URIS] ?: emptySet(),
            nasRepositories = parsedNasRepos,
            savedQueueTrackIds = parsedQueueIds,
            savedQueueIndex = prefs[Keys.SAVED_QUEUE_INDEX] ?: -1,
            isShuffleEnabled = prefs[Keys.QUEUE_SHUFFLE_ENABLED] ?: false,
            repeatMode = parsedRepeat,
            displayMode = parsedDisplayMode,
            highlightColorArgb = prefs[Keys.HIGHLIGHT_COLOR_ARGB] ?: DEFAULT_HIGHLIGHT_COLOR_ARGB,
            favoriteArtistKeys = prefs[Keys.FAVORITE_ARTIST_KEYS] ?: emptySet(),
            favoriteAlbumKeys = prefs[Keys.FAVORITE_ALBUM_KEYS] ?: emptySet(),
            favoriteTrackIds = prefs[Keys.FAVORITE_TRACK_IDS] ?: emptySet(),
            favoriteTrackSignatures = prefs[Keys.FAVORITE_TRACK_SIGNATURES] ?: emptySet(),
            favoritesBackupFileUri = prefs[Keys.FAVORITES_BACKUP_FILE_URI]?.takeIf { it.isNotBlank() },
            playlists = parsedPlaylists,
            sonosManualIps = prefs[Keys.SONOS_MANUAL_IPS] ?: emptySet(),
            sonosHybridSyncOffsetMs = (prefs[Keys.SONOS_HYBRID_SYNC_OFFSET_MS] ?: 0).coerceIn(-500, 500)
        )
    }

    suspend fun addFolderUri(uriString: String) {
        context.sonocastDataStore.edit { prefs ->
            val current = prefs[Keys.FOLDER_URIS] ?: emptySet()
            prefs[Keys.FOLDER_URIS] = current + uriString
        }
    }

    suspend fun removeFolderUri(uriString: String) {
        context.sonocastDataStore.edit { prefs ->
            val current = prefs[Keys.FOLDER_URIS] ?: emptySet()
            prefs[Keys.FOLDER_URIS] = current - uriString
        }
    }

    suspend fun addFileUris(uriStrings: Collection<String>) {
        context.sonocastDataStore.edit { prefs ->
            val current = prefs[Keys.FILE_URIS] ?: emptySet()
            prefs[Keys.FILE_URIS] = current + uriStrings
        }
    }

    suspend fun upsertNasRepository(config: NasRepositoryConfig) {
        context.sonocastDataStore.edit { prefs ->
            val existing = parseNasRepositoriesJson(prefs[Keys.NAS_REPOSITORIES_JSON].orEmpty())
                .filterNot { it.id == config.id }
            val updated = existing + config
            prefs[Keys.NAS_REPOSITORIES_JSON] = serializeNasRepositoriesJson(updated)
        }
    }

    suspend fun removeNasRepository(repoId: String) {
        context.sonocastDataStore.edit { prefs ->
            val updated = parseNasRepositoriesJson(prefs[Keys.NAS_REPOSITORIES_JSON].orEmpty())
                .filterNot { it.id == repoId }
            prefs[Keys.NAS_REPOSITORIES_JSON] = serializeNasRepositoriesJson(updated)
        }
    }

    suspend fun clearImportedSources() {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.FOLDER_URIS] = emptySet()
            prefs[Keys.FILE_URIS] = emptySet()
            prefs[Keys.NAS_REPOSITORIES_JSON] = ""
            prefs[Keys.SAVED_QUEUE_TRACK_IDS] = ""
            prefs[Keys.SAVED_QUEUE_INDEX] = -1
        }
    }

    suspend fun saveQueueState(trackIds: List<String>, currentIndex: Int) {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.SAVED_QUEUE_TRACK_IDS] = trackIds.joinToString("\n")
            prefs[Keys.SAVED_QUEUE_INDEX] = currentIndex
        }
    }

    suspend fun savePlaybackModes(isShuffleEnabled: Boolean, repeatMode: RepeatMode) {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.QUEUE_SHUFFLE_ENABLED] = isShuffleEnabled
            prefs[Keys.QUEUE_REPEAT_MODE] = repeatMode.name
        }
    }

    suspend fun saveDisplayMode(mode: LibraryDisplayMode) {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.LIBRARY_DISPLAY_MODE] = mode.name
        }
    }

    suspend fun saveHighlightColorArgb(argb: Int) {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.HIGHLIGHT_COLOR_ARGB] = argb
        }
    }

    suspend fun saveAllFavorites(snapshot: FavoritesSnapshot) {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.FAVORITE_ARTIST_KEYS] = snapshot.artistKeys
            prefs[Keys.FAVORITE_ALBUM_KEYS] = snapshot.albumKeys
            prefs[Keys.FAVORITE_TRACK_IDS] = snapshot.trackIds
            prefs[Keys.FAVORITE_TRACK_SIGNATURES] = snapshot.trackSignatures
        }
    }

    suspend fun saveFavoritesBackupFileUri(uriString: String?) {
        context.sonocastDataStore.edit { prefs ->
            if (uriString.isNullOrBlank()) {
                prefs.remove(Keys.FAVORITES_BACKUP_FILE_URI)
            } else {
                prefs[Keys.FAVORITES_BACKUP_FILE_URI] = uriString
            }
        }
    }

    suspend fun savePlaylists(playlists: List<UserPlaylist>) {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.PLAYLISTS_JSON] = PlaylistsSerializer.toJson(playlists)
        }
    }

    suspend fun addSonosManualIp(ip: String) {
        val clean = ip.trim()
        if (clean.isEmpty()) return
        context.sonocastDataStore.edit { prefs ->
            val current = prefs[Keys.SONOS_MANUAL_IPS] ?: emptySet()
            prefs[Keys.SONOS_MANUAL_IPS] = current + clean
        }
    }

    suspend fun removeSonosManualIp(ip: String) {
        context.sonocastDataStore.edit { prefs ->
            val current = prefs[Keys.SONOS_MANUAL_IPS] ?: emptySet()
            prefs[Keys.SONOS_MANUAL_IPS] = current - ip.trim()
        }
    }

    suspend fun saveSonosHybridSyncOffsetMs(offsetMs: Int) {
        context.sonocastDataStore.edit { prefs ->
            prefs[Keys.SONOS_HYBRID_SYNC_OFFSET_MS] = offsetMs.coerceIn(-500, 500)
        }
    }

    private fun parseNasRepositoriesJson(raw: String): List<NasRepositoryConfig> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val result = ArrayList<NasRepositoryConfig>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val serverUrl = obj.optString("serverUrl").trim()
                if (id.isBlank() || serverUrl.isBlank()) continue
                val protocol = runCatching {
                    NasProtocol.valueOf(obj.optString("protocol", NasProtocol.AUTO.name))
                }.getOrDefault(NasProtocol.AUTO)
                result.add(
                    NasRepositoryConfig(
                        id = id,
                        name = obj.optString("name").trim().ifBlank { "Synology NAS" },
                        serverUrl = serverUrl,
                        remotePath = obj.optString("remotePath").trim().ifBlank { "/" },
                        username = obj.optString("username").trim(),
                        protocol = protocol
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun serializeNasRepositoriesJson(repos: List<NasRepositoryConfig>): String {
        val array = JSONArray()
        repos.forEach { repo ->
            val obj = JSONObject()
            obj.put("id", repo.id)
            obj.put("name", repo.name)
            obj.put("serverUrl", repo.serverUrl)
            obj.put("remotePath", repo.remotePath)
            obj.put("username", repo.username)
            obj.put("protocol", repo.protocol.name)
            array.put(obj)
        }
        return array.toString()
    }
}
