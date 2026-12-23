package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.PlaylistAdd
import androidx.compose.material.icons.automirrored.sharp.QueueMusic
import androidx.compose.material.icons.sharp.Add
import androidx.compose.material.icons.sharp.Check
import androidx.compose.material.icons.sharp.CheckBox
import androidx.compose.material.icons.sharp.CheckBoxOutlineBlank
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.Delete
import androidx.compose.material.icons.sharp.Edit
import androidx.compose.material.icons.sharp.KeyboardArrowDown
import androidx.compose.material.icons.sharp.KeyboardArrowUp
import androidx.compose.material.icons.sharp.MoreVert
import androidx.compose.material.icons.sharp.PlayArrow
import androidx.compose.material.icons.sharp.Search
import androidx.compose.material.icons.sharp.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.PlaylistsSerializer
import com.example.model.LocalTrack
import com.example.model.PlaylistTrackSortOrder
import com.example.model.TransportState
import com.example.model.UserPlaylist
import com.example.model.formatDurationMs
import com.example.viewmodel.PlayerUiState

@Composable
fun PlaylistsOverviewSection(
    uiState: PlayerUiState,
    listState: LazyListState,
    bottomPadding: Dp,
    onOpenPlaylist: (String) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onEditPlaylistClick: (UserPlaylist) -> Unit,
    onDeletePlaylistClick: (UserPlaylist) -> Unit,
    onAddTracksClick: (UserPlaylist) -> Unit,
    onPlayPlaylist: (List<LocalTrack>) -> Unit,
    onShufflePlaylist: (List<LocalTrack>) -> Unit,
    modifier: Modifier = Modifier
) {
    val playlists = uiState.sortedPlaylists

    if (playlists.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Sharp.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Text(
                    text = if (uiState.playlists.isEmpty()) {
                        "No playlists yet"
                    } else {
                        "No matching playlists"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                if (uiState.playlists.isNotEmpty()) {
                    Text(
                        text = "Try a different search query.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                if (uiState.playlists.isEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onCreatePlaylistClick,
                        shape = RoundedCornerShape(3.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .testTag("empty_create_playlist_button")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create Playlist")
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(items = playlists, key = { it.id }) { playlist ->
            val resolvedTracks = uiState.resolvePlaylistTracks(playlist)
            val totalMs = resolvedTracks.sumOf { it.durationMs }
            val yearSpan = uiState.resolvePlaylistYearSpan(playlist)
            val coverPaths = collectDistinctAlbumCoverPaths(resolvedTracks)
            var menuExpanded by remember { mutableStateOf(false) }

            Surface(
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(3.dp))
                    .clickable { onOpenPlaylist(playlist.id) }
                    .testTag("playlist_card_${playlist.id}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlaylistCoverMosaic(
                        coverPaths = coverPaths,
                        size = 50.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (playlist.description.isNotBlank()) {
                            Text(
                                text = playlist.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        val meta = buildString {
                            append("${resolvedTracks.size} ${if (resolvedTracks.size == 1) "track" else "tracks"}")
                            if (totalMs > 0L) {
                                append(" · ")
                                append(formatDurationMs(totalMs))
                            }
                            if (!yearSpan.isNullOrBlank()) {
                                append(" · ")
                                append(yearSpan)
                            }
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (resolvedTracks.isNotEmpty()) {
                        IconButton(
                            onClick = { onPlayPlaylist(resolvedTracks) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("play_playlist_${playlist.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("playlist_menu_${playlist.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            if (resolvedTracks.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Play") },
                                    leadingIcon = { Icon(Icons.Sharp.PlayArrow, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onPlayPlaylist(resolvedTracks)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Shuffle") },
                                    leadingIcon = { Icon(Icons.Sharp.Shuffle, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onShufflePlaylist(resolvedTracks)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Add Tracks") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Sharp.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onAddTracksClick(playlist)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit Playlist") },
                                leadingIcon = { Icon(Icons.Sharp.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onEditPlaylistClick(playlist)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Sharp.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeletePlaylistClick(playlist)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistDetailSection(
    uiState: PlayerUiState,
    playlist: UserPlaylist,
    listState: LazyListState,
    bottomPadding: Dp,
    onPlayTrack: (LocalTrack, List<LocalTrack>) -> Unit,
    onAddToQueue: (LocalTrack, Boolean) -> Unit,
    onToggleFavoriteTrack: (String) -> Unit,
    onAddTracksClick: () -> Unit,
    onEditPlaylistClick: () -> Unit,
    onDeletePlaylistClick: () -> Unit,
    onRemoveTrack: (LocalTrack) -> Unit,
    onMoveTrack: (LocalTrack, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val tracks = uiState.selectedPlaylistTracks
    val allResolvedTracks = uiState.resolvePlaylistTracks(playlist)
    val totalMs = allResolvedTracks.sumOf { it.durationMs }
    val yearSpan = uiState.resolvePlaylistYearSpan(playlist)
    val coverPaths = collectDistinctAlbumCoverPaths(allResolvedTracks)
    val canReorder = uiState.playlistTrackSortOrder == PlaylistTrackSortOrder.CUSTOM &&
        uiState.searchQuery.isBlank() &&
        !uiState.showFavoritesOnly

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "playlist_detail_header") {
            Surface(
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PlaylistCoverMosaic(
                            coverPaths = coverPaths,
                            size = 64.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (playlist.description.isNotBlank()) {
                                Text(
                                    text = playlist.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            val meta = buildString {
                                append("${allResolvedTracks.size} ${if (allResolvedTracks.size == 1) "track" else "tracks"}")
                                if (totalMs > 0L) {
                                    append(" · ")
                                    append(formatDurationMs(totalMs))
                                }
                                if (!yearSpan.isNullOrBlank()) {
                                    append(" · ")
                                    append(yearSpan)
                                }
                            }
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = if (tracks.isNotEmpty()) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (tracks.isNotEmpty()) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                            border = BorderStroke(
                                width = 0.85.dp,
                                color = if (tracks.isNotEmpty()) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 28.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .clickable(enabled = tracks.isNotEmpty()) {
                                    tracks.firstOrNull()?.let { onPlayTrack(it, tracks) }
                                }
                                .testTag("playlist_detail_play_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.PlayArrow,
                                    contentDescription = null,
                                    tint = if (tracks.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    },
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Play", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (tracks.isNotEmpty()) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 28.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .clickable(enabled = tracks.isNotEmpty()) {
                                    val shuffled = tracks.shuffled()
                                    shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                                }
                                .testTag("playlist_detail_shuffle_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Shuffle,
                                    contentDescription = null,
                                    tint = if (tracks.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    },
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Shuffle", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 28.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .clickable(onClick = onAddTracksClick)
                                .testTag("playlist_detail_add_tracks_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Add", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }

                        IconButton(
                            onClick = onEditPlaylistClick,
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("playlist_detail_edit_button")
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.Edit,
                                contentDescription = stringResource(R.string.cd_edit_playlist),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = onDeletePlaylistClick,
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("playlist_detail_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.Delete,
                                contentDescription = stringResource(R.string.cd_delete_playlist),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "playlist_detail_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (allResolvedTracks.isEmpty()) {
                                "This playlist is empty"
                            } else {
                                "No matching tracks in this playlist"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        if (allResolvedTracks.isEmpty()) {
                            Button(
                                onClick = onAddTracksClick,
                                shape = RoundedCornerShape(3.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                modifier = Modifier.testTag("playlist_empty_add_tracks_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Sharp.PlaylistAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Tracks")
                            }
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = tracks,
                key = { idx, track -> "${track.id}_$idx" }
            ) { index, track ->
                val isCurrent = uiState.currentTrack?.id == track.id
                val isPlayingThis = isCurrent && uiState.transportState == TransportState.PLAYING
                val isFav = uiState.isTrackFavorite(track)
                var menuExpanded by remember { mutableStateOf(false) }

                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    border = BorderStroke(
                        width = if (isCurrent || isFav) 1.dp else 0.75.dp,
                        color = when {
                            isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            isFav -> MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(3.dp))
                        .let { mod ->
                            val haptic = LocalHapticFeedback.current
                            mod.combinedClickable(
                                onClick = { onPlayTrack(track, tracks) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onToggleFavoriteTrack(track.id)
                                }
                            )
                        }
                        .testTag("playlist_track_${track.streamToken}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AlbumArtworkImage(
                                albumArtPath = track.albumArtPath,
                                size = 42.dp,
                                cornerRadius = 2.dp
                            )
                            if (isCurrent) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color.Black.copy(alpha = 0.55f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AcousticLevelBars(
                                        isPlaying = isPlayingThis,
                                        barCount = 4,
                                        modifier = Modifier.size(width = 16.dp, height = 13.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildString {
                                append(track.artist)
                                if (track.year > 0) {
                                    append(" · ")
                                    append(track.year)
                                }
                                if (track.durationMs > 0L) {
                                    append(" · ")
                                    append(formatDurationMs(track.durationMs))
                                }
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (canReorder && tracks.size > 1) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                IconButton(
                                    onClick = { onMoveTrack(track, true) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.KeyboardArrowUp,
                                        contentDescription = "Move track up",
                                        tint = if (index > 0) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveTrack(track, false) },
                                    enabled = index < tracks.lastIndex,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.KeyboardArrowDown,
                                        contentDescription = "Move track down",
                                        tint = if (index < tracks.lastIndex) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                        },
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.MoreVert,
                                    contentDescription = stringResource(R.string.cd_more_options),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Play Now") },
                                    leadingIcon = { Icon(Icons.Sharp.PlayArrow, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onPlayTrack(track, tracks)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Play Next") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Sharp.QueueMusic, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onAddToQueue(track, true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Add to Queue") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Sharp.QueueMusic, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onAddToQueue(track, false)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove from Playlist", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Sharp.Close,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRemoveTrack(track)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistCoverMosaic(
    coverPaths: List<String>,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (coverPaths.isEmpty()) {
            Icon(
                imageVector = Icons.AutoMirrored.Sharp.QueueMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                modifier = Modifier.size(size * 0.48f)
            )
        } else {
            AlbumArtworkImage(
                albumArtPath = coverPaths.first(),
                albumArtPaths = coverPaths,
                seedKey = "playlist_${coverPaths.joinToString("|")}",
                size = size,
                cornerRadius = 2.dp
            )
        }
    }
}

@Composable
private fun StudioDialogShell(
    kicker: String,
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
    footer: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(4.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.9.dp, accentColor.copy(alpha = 0.45f)),
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 440.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.0f to accentColor.copy(alpha = 0.09f),
                            0.28f to MaterialTheme.colorScheme.surfaceContainerLow,
                            1.0f to MaterialTheme.colorScheme.background
                        )
                    )
            ) {
                // Crisp top accent hairline bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    accentColor.copy(alpha = 0.85f),
                                    accentColor.copy(alpha = 0.25f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                // Integrated Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = accentColor.copy(alpha = 0.14f),
                        border = BorderStroke(0.85.dp, accentColor.copy(alpha = 0.55f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = kicker,
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    content()
                }

                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    footer()
                }
            }
        }
    }
}

@Composable
private fun studioTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
)

@Composable
fun PlaylistEditorDialog(
    existingPlaylist: UserPlaylist?,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String) -> Unit
) {
    var name by remember(existingPlaylist) { mutableStateOf(existingPlaylist?.name.orEmpty()) }
    var description by remember(existingPlaylist) { mutableStateOf(existingPlaylist?.description.orEmpty()) }
    val isEditing = existingPlaylist != null
    val canSave = name.trim().isNotEmpty()

    StudioDialogShell(
        kicker = if (isEditing) "EDIT PLAYLIST" else "NEW PLAYLIST",
        title = if (isEditing) "Edit Playlist" else "New Playlist",
        subtitle = if (isEditing) "Update name or notes" else "Organize your tracks & albums",
        icon = if (isEditing) Icons.Sharp.Edit else Icons.AutoMirrored.Sharp.PlaylistAdd,
        onDismiss = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "PLAYLIST NAME",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = {
                            Text(
                                text = "e.g. 80s Heavy Metal, Late Night Drive",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(3.dp),
                        colors = studioTextFieldColors(),
                        textStyle = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playlist_name_input")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = "DESCRIPTION · OPTIONAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        placeholder = {
                            Text(
                                text = "Short note or mood",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        maxLines = 2,
                        shape = RoundedCornerShape(3.dp),
                        colors = studioTextFieldColors(),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("playlist_description_input")
                    )
                }
            }
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = {
                        val trimmed = name.trim()
                        if (trimmed.isNotEmpty()) {
                            onSave(trimmed, description.trim())
                            onDismiss()
                        }
                    },
                    enabled = canSave,
                    shape = RoundedCornerShape(3.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(
                        width = 0.9.dp,
                        color = if (canSave) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .defaultMinSize(minHeight = 40.dp)
                        .testTag("save_playlist_confirm_button")
                ) {
                    Icon(
                        imageVector = if (isEditing) Icons.Sharp.Check else Icons.Sharp.Add,
                        contentDescription = null,
                        tint = if (canSave) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isEditing) "Save Changes" else "Create Playlist",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }
    )
}

@Composable
fun AddTracksToPlaylistDialog(
    playlist: UserPlaylist,
    allTracks: List<LocalTrack>,
    isFavoriteTrack: (LocalTrack) -> Boolean,
    onDismiss: () -> Unit,
    onConfirmAdd: (List<LocalTrack>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }

    val filtered = remember(allTracks, query, favoritesOnly) {
        val q = query.trim().lowercase()
        allTracks.filter { track ->
            val matchesQuery = q.isEmpty() ||
                track.title.lowercase().contains(q) ||
                track.artist.lowercase().contains(q) ||
                track.album.lowercase().contains(q)
            val matchesFav = !favoritesOnly || isFavoriteTrack(track)
            matchesQuery && matchesFav
        }.sortedWith(
            compareBy<LocalTrack> { it.artist.lowercase() }
                .thenBy { if (it.year > 0) it.year else Int.MAX_VALUE }
                .thenBy { it.album.lowercase() }
                .thenBy { it.title.lowercase() }
        )
    }

    StudioDialogShell(
        kicker = if (selectedIds.isEmpty()) "SELECT TRACKS" else "${selectedIds.size} SELECTED",
        title = "Add to \"${playlist.name}\"",
        icon = Icons.AutoMirrored.Sharp.PlaylistAdd,
        onDismiss = onDismiss,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search tracks…", maxLines = 1) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Sharp.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(3.dp),
                        colors = studioTextFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_tracks_search_input")
                    )
                    Surface(
                        onClick = { favoritesOnly = !favoritesOnly },
                        shape = RoundedCornerShape(3.dp),
                        color = if (favoritesOnly) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            width = 0.85.dp,
                            color = if (favoritesOnly) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("add_tracks_favorites_filter")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            MetalHornsIcon(
                                filled = favoritesOnly,
                                contentDescription = stringResource(R.string.cd_filter_favorites),
                                tint = if (favoritesOnly) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.width(32.dp).height(20.dp)
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(items = filtered, key = { it.id }) { track ->
                        val alreadyIn = playlist.entries.any { PlaylistsSerializer.matchesTrack(it, track) }
                        val isSelected = track.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                    else Color.Transparent
                                )
                                .clickable(enabled = !alreadyIn) {
                                    selectedIds = if (isSelected) {
                                        selectedIds - track.id
                                    } else {
                                        selectedIds + track.id
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (alreadyIn || isSelected) {
                                    Icons.Sharp.CheckBox
                                } else {
                                    Icons.Sharp.CheckBoxOutlineBlank
                                },
                                contentDescription = null,
                                tint = when {
                                    alreadyIn -> MaterialTheme.colorScheme.outline
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (alreadyIn) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (alreadyIn) {
                                        "${track.artist} · Already added"
                                    } else {
                                        "${track.artist} · ${track.album}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = {
                        val chosen = allTracks.filter { it.id in selectedIds }
                        onConfirmAdd(chosen)
                        onDismiss()
                    },
                    enabled = selectedIds.isNotEmpty(),
                    shape = RoundedCornerShape(3.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(
                        width = 0.9.dp,
                        color = if (selectedIds.isNotEmpty()) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        }
                    ),
                    modifier = Modifier
                        .weight(1.25f)
                        .defaultMinSize(minHeight = 40.dp)
                        .testTag("confirm_add_tracks_to_playlist")
                ) {
                    Text(
                        text = "Add (${selectedIds.size})",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    )
}

@Composable
fun AddToPlaylistPickerDialog(
    track: LocalTrack,
    playlists: List<UserPlaylist>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (UserPlaylist) -> Unit,
    onCreateNewWithTrack: () -> Unit
) {
    StudioDialogShell(
        kicker = "ADD TRACK",
        title = "Add to Playlist",
        subtitle = "${track.title} · ${track.artist}",
        icon = Icons.AutoMirrored.Sharp.QueueMusic,
        onDismiss = onDismiss,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = {
                        onDismiss()
                        onCreateNewWithTrack()
                    },
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 42.dp)
                        .testTag("picker_new_playlist_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "New Playlist",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (playlists.isNotEmpty()) {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(items = playlists.sortedBy { it.name.lowercase() }, key = { it.id }) { playlist ->
                            val alreadyIn = playlist.entries.any { PlaylistsSerializer.matchesTrack(it, track) }
                            Surface(
                                onClick = {
                                    onSelectPlaylist(playlist)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(3.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(
                                    0.75.dp,
                                    if (alreadyIn) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = if (alreadyIn) "Added" else "${playlist.entries.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (alreadyIn) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(3.dp)
                ) {
                    Text(
                        text = "Close",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    )
}

@Composable
fun DeletePlaylistConfirmDialog(
    playlist: UserPlaylist,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    StudioDialogShell(
        kicker = "DELETE PLAYLIST",
        title = "Delete \"${playlist.name}\"?",
        icon = Icons.Sharp.Delete,
        accentColor = MaterialTheme.colorScheme.error,
        onDismiss = onDismiss,
        content = {
            Text(
                text = "This removes the playlist from M.P3 Player. Your MP3 files will not be deleted.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(3.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = {
                        onConfirmDelete()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(3.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .testTag("confirm_delete_playlist_button")
                ) {
                    Text(
                        text = "Delete",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    )
}
