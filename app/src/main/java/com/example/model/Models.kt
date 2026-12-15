package com.example.model

import android.net.Uri

data class LocalTrack(
    val id: String,
    val streamToken: String,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val year: Int = 0,
    val trackNumber: Int = 0,
    val durationMs: Long,
    val bitrateKbps: Int,
    val mimeType: String,
    val fileSizeBytes: Long,
    val fileName: String,
    val albumArtPath: String? = null
) {
    val fileExtension: String
        get() = when {
            mimeType.contains("mpeg", ignoreCase = true) || fileName.endsWith(".mp3", ignoreCase = true) -> "mp3"
            mimeType.contains("flac", ignoreCase = true) || fileName.endsWith(".flac", ignoreCase = true) -> "flac"
            mimeType.contains("mp4", ignoreCase = true) || fileName.endsWith(".m4a", ignoreCase = true) -> "m4a"
            mimeType.contains("wav", ignoreCase = true) || fileName.endsWith(".wav", ignoreCase = true) -> "wav"
            mimeType.contains("ogg", ignoreCase = true) || fileName.endsWith(".ogg", ignoreCase = true) -> "ogg"
            else -> "mp3"
        }

    val formatLabel: String
        get() = buildString {
            append(fileExtension.uppercase())
            if (bitrateKbps > 0) {
                append(" · ")
                append(bitrateKbps)
                append("K")
            }
        }
}

enum class TransportState {
    STOPPED,
    PLAYING,
    PAUSED_PLAYBACK,
    TRANSITIONING,
    UNKNOWN
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

enum class LibrarySortOrder(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    YEAR("Year"),
    DURATION("Length")
}

enum class ArtistSortOrder(val label: String) {
    YEAR_ALBUM("Year & Album"),
    ALBUM_AZ("Album A–Z"),
    TRACKS_AZ("Tracks A–Z")
}

enum class LibraryFilterTab(val label: String) {
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    TRACKS("Tracks"),
    PLAYLISTS("Playlists")
}

enum class PlaylistSortOrder(val label: String) {
    NAME_AZ("A–Z"),
    YEAR("Year"),
    RECENT("Recent"),
    TRACK_COUNT("Tracks")
}

enum class PlaylistTrackSortOrder(val label: String) {
    CUSTOM("Custom"),
    TITLE_AZ("A–Z"),
    YEAR("Year"),
    ARTIST("Artist")
}

data class PlaylistTrackEntry(
    val trackId: String,
    val signature: String
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val description: String = "",
    val entries: List<PlaylistTrackEntry> = emptyList(),
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

enum class LibraryDisplayMode(val label: String) {
    LIST("List"),
    TILES("Tiles"),
    SLIDESHOW("Slideshow")
}

enum class NasProtocol(val label: String) {
    AUTO("Auto"),
    SYNOLOGY_DSM("Synology DSM"),
    WEBDAV("WebDAV")
}

data class NasRepositoryConfig(
    val id: String,
    val name: String,
    val serverUrl: String,
    val remotePath: String,
    val username: String,
    val protocol: NasProtocol = NasProtocol.AUTO
)

fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%d:%02d", minutes, seconds)
    }
}
