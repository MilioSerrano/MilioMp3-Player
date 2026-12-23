package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.ArrowBack
import androidx.compose.material.icons.automirrored.sharp.PlaylistAdd
import androidx.compose.material.icons.automirrored.sharp.QueueMusic
import androidx.compose.material.icons.automirrored.sharp.Sort
import androidx.compose.material.icons.sharp.Add
import androidx.compose.material.icons.sharp.Album
import androidx.compose.material.icons.sharp.AudioFile
import androidx.compose.material.icons.sharp.Cast
import androidx.compose.material.icons.sharp.CastConnected
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.Dns
import androidx.compose.material.icons.sharp.FolderOpen
import androidx.compose.material.icons.sharp.KeyboardArrowDown
import androidx.compose.material.icons.sharp.LibraryMusic
import androidx.compose.material.icons.sharp.MoreVert
import androidx.compose.material.icons.sharp.Person
import androidx.compose.material.icons.sharp.PlayArrow
import androidx.compose.material.icons.sharp.Search
import androidx.compose.material.icons.sharp.Settings
import androidx.compose.material.icons.sharp.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ArtistSortOrder
import com.example.model.LibraryDisplayMode
import com.example.model.LibraryFilterTab
import com.example.model.LibrarySortOrder
import com.example.model.LocalTrack
import com.example.model.PlaylistSortOrder
import com.example.model.PlaylistTrackSortOrder
import com.example.model.TransportState
import com.example.model.UserPlaylist
import com.example.model.formatDurationMs
import com.example.ui.components.AcousticLevelBars
import com.example.ui.components.AddToPlaylistPickerDialog
import com.example.ui.components.AddTracksToPlaylistDialog
import com.example.ui.components.AlbumArtworkImage
import com.example.ui.components.ArtistWordmarkOrTitle
import com.example.ui.components.CoverShowcaseItem
import com.example.ui.components.collectDistinctAlbumCoverPaths
import com.example.ui.components.CoverSlideshowView
import com.example.ui.components.CoverTileGridView
import com.example.ui.components.DeletePlaylistConfirmDialog
import com.example.ui.components.DisplayModeToggleRow
import com.example.ui.components.IronMaidenArtistHubBanner
import com.example.ui.components.BrandHeaderBanner
import com.example.ui.components.MetalHornsIcon
import com.example.ui.components.PlaylistDetailSection
import com.example.ui.components.PlaylistEditorDialog
import com.example.ui.components.PlaylistsOverviewSection
import com.example.ui.components.isIronMaidenArtist
import com.example.ui.components.resolveArtistLogoPath
import com.example.viewmodel.ArtistAlbumSection
import com.example.viewmodel.PlayerUiState

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    uiState: PlayerUiState,
    onConnectFolder: () -> Unit,
    onConnectNas: () -> Unit,
    onImportFiles: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenSonosCast: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    onArtistSortOrderChange: (ArtistSortOrder) -> Unit,
    onDisplayModeChange: (LibraryDisplayMode) -> Unit,
    onFilterTabChange: (LibraryFilterTab) -> Unit,
    onSelectArtist: (String?) -> Unit,
    onSelectAlbum: (String?) -> Unit,
    onSelectPlaylist: (String?) -> Unit,
    onPlaylistSortOrderChange: (PlaylistSortOrder) -> Unit,
    onPlaylistTrackSortOrderChange: (PlaylistTrackSortOrder) -> Unit,
    onCreatePlaylist: (String, String, List<LocalTrack>) -> Unit,
    onUpdatePlaylist: (String, String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onAddTracksToPlaylist: (String, List<LocalTrack>) -> Unit,
    onRemoveTrackFromPlaylist: (String, LocalTrack) -> Unit,
    onMoveTrackInPlaylist: (String, LocalTrack, Boolean) -> Unit,
    onToggleFavoritesFilter: () -> Unit,
    onToggleFavoriteArtist: (String) -> Unit,
    onToggleFavoriteAlbum: (String) -> Unit,
    onToggleFavoriteTrack: (String) -> Unit,
    onPlayTrack: (LocalTrack, List<LocalTrack>) -> Unit,
    onAddToQueue: (LocalTrack, Boolean) -> Unit,
    onPlayIronMaidenChronological: () -> Unit,
    onPlayIronMaidenEncoreSetlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showArtistSortMenu by remember { mutableStateOf(false) }
    var showPlaylistSortMenu by remember { mutableStateOf(false) }
    var showPlaylistTrackSortMenu by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var expandedArtistAlbums by remember(uiState.selectedArtistFilter) {
        mutableStateOf(emptySet<String>())
    }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var deletingPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var addingTracksToPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var pickingPlaylistForTrack by remember { mutableStateOf<LocalTrack?>(null) }
    var pendingTrackForNewPlaylist by remember { mutableStateOf<LocalTrack?>(null) }

    // Persistent scroll and slideshow positions per category and drill-down level
    val artistsListState = rememberLazyListState()
    val artistsGridState = rememberLazyGridState()
    var artistsSlideshowPage by rememberSaveable { mutableIntStateOf(0) }

    val albumsListState = rememberLazyListState()
    val albumsGridState = rememberLazyGridState()
    var albumsSlideshowPage by rememberSaveable { mutableIntStateOf(0) }

    val tracksListState = rememberLazyListState()
    val tracksGridState = rememberLazyGridState()
    var tracksSlideshowPage by rememberSaveable { mutableIntStateOf(0) }

    val playlistsListState = rememberLazyListState()
    val playlistDetailListState = remember(uiState.selectedPlaylistId) {
        LazyListState()
    }

    val artistContentListState = remember(uiState.selectedArtistFilter, uiState.artistSortOrder) {
        LazyListState()
    }
    val artistContentGridState = remember(uiState.selectedArtistFilter, uiState.artistSortOrder) {
        LazyGridState()
    }
    var artistContentSlideshowPage by remember(uiState.selectedArtistFilter, uiState.artistSortOrder) {
        mutableIntStateOf(0)
    }

    val selectedAlbumListState = remember(uiState.selectedArtistFilter, uiState.selectedAlbumFilter) {
        LazyListState()
    }

    val searchActive = uiState.tracks.isNotEmpty() && (isSearchExpanded || uiState.searchQuery.isNotEmpty())
    val searchFocusRequester = remember { FocusRequester() }
    val listBottomPadding = if (uiState.currentTrack != null) 20.dp else 16.dp
    val showDiscoverySync = uiState.tracks.isNotEmpty() && uiState.isDiscoveringInBackground
    val showTagSync = uiState.tracks.isNotEmpty() &&
        !showDiscoverySync &&
        uiState.enrichmentTotal > 0 &&
        uiState.enrichmentCompleted < uiState.enrichmentTotal
    val isSyncingInLogo = showDiscoverySync || showTagSync
    val logoHeight by animateDpAsState(
        targetValue = if (isSyncingInLogo) 26.dp else 42.dp,
        animationSpec = tween(durationMillis = 200),
        label = "top_logo_height"
    )

    if (searchActive) {
        BackHandler {
            onSearchChange("")
            isSearchExpanded = false
        }
        LaunchedEffect(isSearchExpanded) {
            if (isSearchExpanded) {
                runCatching { searchFocusRequester.requestFocus() }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp)
    ) {
        // Tier 1: Fixed-height Top Header Bar with integrated search & background sync indicator
        AnimatedContent(
            targetState = searchActive,
            transitionSpec = {
                fadeIn(animationSpec = tween(160)) togetherWith fadeOut(animationSpec = tween(120))
            },
            label = "top_header_search_transition",
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 4.dp)
        ) { isSearching ->
            if (isSearching) {
                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                onSearchChange("")
                                isSearchExpanded = false
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("close_search_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Sharp.ArrowBack,
                                contentDescription = stringResource(R.string.cd_close),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (uiState.searchQuery.isEmpty()) {
                                Text(
                                    text = if (uiState.filterTab == LibraryFilterTab.PLAYLISTS) {
                                        "Search playlists or tracks"
                                    } else {
                                        "Search MP3s, artists, or albums"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = uiState.searchQuery,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                                    .testTag("library_search_input")
                            )
                        }

                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchChange("") },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("clear_search_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(end = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(3.dp))
                                    .clickable(
                                        onClickLabel = stringResource(R.string.cd_about_app),
                                        onClick = onOpenAbout
                                    )
                                    .padding(horizontal = 2.dp)
                                    .testTag("app_top_logo"),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    BrandHeaderBanner(
                                        contentDescription = stringResource(R.string.cd_about_app),
                                        alignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .widthIn(max = 260.dp)
                                            .height(logoHeight)
                                    )
                                    AnimatedVisibility(
                                        visible = isSyncingInLogo,
                                        enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                                        exit = fadeOut(tween(150)) + shrinkVertically(tween(150))
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            modifier = Modifier
                                                .padding(top = 2.dp, bottom = 2.dp)
                                                .testTag("logo_sync_status")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .background(
                                                        color = MaterialTheme.colorScheme.primary,
                                                        shape = RoundedCornerShape(1.dp)
                                                    )
                                            )
                                            Text(
                                                text = if (showDiscoverySync) {
                                                    val base = uiState.scanStatusText ?: "Syncing library"
                                                    "$base · ${uiState.tracks.size}"
                                                } else {
                                                    "Loading covers & tags · ${uiState.enrichmentCompleted}/${uiState.enrichmentTotal}"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.sp,
                                                    lineHeight = 12.sp
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (uiState.tracks.isNotEmpty()) {
                            IconButton(
                                onClick = { isSearchExpanded = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_search_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.Search,
                                    contentDescription = stringResource(R.string.cd_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onOpenSonosCast,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_sonos_cast_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.isSonosOutputActive) {
                                    Icons.Sharp.CastConnected
                                } else {
                                    Icons.Sharp.Cast
                                },
                                contentDescription = stringResource(R.string.cd_sonos_cast),
                                tint = if (uiState.isSonosOutputActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.Settings,
                                contentDescription = stringResource(R.string.cd_settings),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    // Hairline sync progress pinned inside the fixed 48.dp logo bar (zero layout shift)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSyncingInLogo,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(220)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                    ) {
                        if (showDiscoverySync) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(1.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            )
                        } else {
                            val progress = if (uiState.enrichmentTotal > 0) {
                                (uiState.enrichmentCompleted.toFloat() / uiState.enrichmentTotal.toFloat())
                                    .coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(1.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            )
                        }
                    }
                }
            }
        }

        if (!uiState.isInitialHydrationComplete && uiState.tracks.isEmpty()) {
            Spacer(modifier = Modifier.weight(1f))
        } else if (uiState.tracks.isEmpty() && uiState.isDiscoveringInBackground) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = uiState.scanStatusText ?: "Discovering MP3 library in background…",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Tracks will appear automatically as folders are indexed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (uiState.tracks.isEmpty()) {
            EmptyLibraryOnboarding(
                onConnectFolder = onConnectFolder,
                onConnectNas = onConnectNas,
                onImportFiles = onImportFiles,
                modifier = Modifier.weight(1f)
            )
        } else {
            // Tier 2: Compact single-row segmented Artists | Albums | Tracks | Playlists tabs
            Surface(
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibraryFilterTab.entries.forEach { tab ->
                        val selected = uiState.filterTab == tab
                        Surface(
                            onClick = { onFilterTabChange(tab) },
                            shape = RoundedCornerShape(2.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                Color.Transparent
                            },
                            border = if (selected) {
                                BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f))
                            } else {
                                null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 32.dp)
                                .testTag("filter_tab_${tab.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Tier 3: Compact utility row tailored to active section
            val activePlaylist = if (uiState.filterTab == LibraryFilterTab.PLAYLISTS) {
                uiState.selectedPlaylist
            } else {
                null
            }

            if (activePlaylist != null) {
                // Playlist detail compact breadcrumb + track sort + horns filter
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = { onSelectPlaylist(null) },
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .defaultMinSize(minHeight = 30.dp)
                            .testTag("playlist_breadcrumb_back_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Sharp.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Playlists",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Box {
                        Surface(
                            onClick = { showPlaylistTrackSortMenu = true },
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 30.dp)
                                .testTag("playlist_track_sort_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Sharp.Sort,
                                    contentDescription = stringResource(R.string.cd_sort),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = uiState.playlistTrackSortOrder.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showPlaylistTrackSortMenu,
                            onDismissRequest = { showPlaylistTrackSortMenu = false }
                        ) {
                            PlaylistTrackSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (order == uiState.playlistTrackSortOrder) {
                                                "Sort by ${order.label} •"
                                            } else {
                                                "Sort by ${order.label}"
                                            }
                                        )
                                    },
                                    onClick = {
                                        onPlaylistTrackSortOrderChange(order)
                                        showPlaylistTrackSortMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onToggleFavoritesFilter,
                        shape = RoundedCornerShape(3.dp),
                        color = if (uiState.showFavoritesOnly) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            width = if (uiState.showFavoritesOnly) 1.dp else 0.75.dp,
                            color = if (uiState.showFavoritesOnly) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 30.dp)
                            .testTag("favorites_filter_chip")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MetalHornsIcon(
                                filled = uiState.showFavoritesOnly,
                                contentDescription = stringResource(R.string.cd_filter_favorites),
                                tint = if (uiState.showFavoritesOnly) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.width(30.dp).height(18.dp)
                            )
                        }
                    }
                }
            } else if (uiState.filterTab == LibraryFilterTab.PLAYLISTS) {
                // Playlists root compact utility strip: Sort + Count on left, + New button on right
                val playlistCount = uiState.sortedPlaylists.size
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Surface(
                                onClick = { showPlaylistSortMenu = true },
                                shape = RoundedCornerShape(3.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 30.dp)
                                    .testTag("playlist_sort_order_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Sharp.Sort,
                                        contentDescription = stringResource(R.string.cd_sort),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = uiState.playlistSortOrder.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showPlaylistSortMenu,
                                onDismissRequest = { showPlaylistSortMenu = false }
                            ) {
                                PlaylistSortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (order == uiState.playlistSortOrder) {
                                                    "Sort by ${order.label} •"
                                                } else {
                                                    "Sort by ${order.label}"
                                                }
                                            )
                                        },
                                        onClick = {
                                            onPlaylistSortOrderChange(order)
                                            showPlaylistSortMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        Text(
                            text = "$playlistCount ${if (playlistCount == 1) "PLAYLIST" else "PLAYLISTS"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Surface(
                        onClick = {
                            pendingTrackForNewPlaylist = null
                            showCreatePlaylistDialog = true
                        },
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f),
                        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 30.dp)
                            .testTag("create_playlist_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.Add,
                                contentDescription = stringResource(R.string.cd_create_playlist),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "New",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                // Artists / Albums / Tracks compact utility strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Surface(
                                onClick = { showSortMenu = true },
                                shape = RoundedCornerShape(3.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 30.dp)
                                    .testTag("sort_order_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Sharp.Sort,
                                        contentDescription = stringResource(R.string.cd_sort),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = uiState.sortOrder.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                LibrarySortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (order == uiState.sortOrder) {
                                                    "Sort by ${order.label} •"
                                                } else {
                                                    "Sort by ${order.label}"
                                                }
                                            )
                                        },
                                        onClick = {
                                            onSortOrderChange(order)
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = onToggleFavoritesFilter,
                            shape = RoundedCornerShape(3.dp),
                            color = if (uiState.showFavoritesOnly) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = BorderStroke(
                                width = if (uiState.showFavoritesOnly) 1.dp else 0.75.dp,
                                color = if (uiState.showFavoritesOnly) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                }
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 30.dp)
                                .testTag("favorites_filter_chip")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                MetalHornsIcon(
                                    filled = uiState.showFavoritesOnly,
                                    contentDescription = stringResource(R.string.cd_filter_favorites),
                                    tint = if (uiState.showFavoritesOnly) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.width(30.dp).height(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    DisplayModeToggleRow(
                        selectedMode = uiState.displayMode,
                        onSelectMode = onDisplayModeChange
                    )
                }

                // Active sub-filter breadcrumb (when drilling into an Artist or Album)
                val activeSubFilter = when {
                    uiState.selectedArtistFilter != null && uiState.selectedAlbumFilter != null ->
                        "${uiState.selectedArtistFilter} · ${uiState.selectedAlbumFilter}"
                    uiState.selectedAlbumFilter != null -> uiState.selectedAlbumFilter
                    else -> uiState.selectedArtistFilter
                }
                if (activeSubFilter != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 5.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            onClick = {
                                if (uiState.selectedAlbumFilter != null) {
                                    onSelectAlbum(null)
                                } else {
                                    onSelectArtist(null)
                                }
                            },
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .defaultMinSize(minHeight = 30.dp)
                                .testTag("library_breadcrumb_back_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Sharp.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = activeSubFilter,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (uiState.selectedArtistFilter != null && uiState.selectedAlbumFilter == null) {
                            Spacer(modifier = Modifier.weight(1f))
                            Box {
                                Surface(
                                    onClick = { showArtistSortMenu = true },
                                    shape = RoundedCornerShape(3.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 30.dp)
                                        .testTag("artist_sort_order_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Sharp.Sort,
                                            contentDescription = "Sort artist tracks",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = uiState.artistSortOrder.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = showArtistSortMenu,
                                    onDismissRequest = { showArtistSortMenu = false }
                                ) {
                                    ArtistSortOrder.entries.forEach { order ->
                                        DropdownMenuItem(
                                            text = { Text(order.label) },
                                            onClick = {
                                                onArtistSortOrderChange(order)
                                                showArtistSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val selectedArtist = uiState.selectedArtistFilter
            val showArtistBanner = selectedArtist != null && uiState.selectedAlbumFilter == null
            if (showArtistBanner && isIronMaidenArtist(selectedArtist)) {
                val maidenTracks = uiState.tracks.filter {
                    it.artist.equals(selectedArtist, ignoreCase = true)
                }.ifEmpty {
                    uiState.tracks.filter { isIronMaidenArtist(it.artist) }
                }
                val maidenAlbumCount = maidenTracks.map { it.album }.distinct().size
                val maidenLogo = resolveArtistLogoPath(selectedArtist, uiState.artistLogoPaths)
                Spacer(modifier = Modifier.height(6.dp))
                IronMaidenArtistHubBanner(
                    trackCount = maidenTracks.size,
                    albumCount = maidenAlbumCount,
                    artistName = selectedArtist,
                    logoPath = maidenLogo,
                    isFavorite = uiState.isFavoriteArtist(selectedArtist),
                    onToggleFavorite = { onToggleFavoriteArtist(selectedArtist) },
                    onPlayChronological = onPlayIronMaidenChronological,
                    onPlayEncoreSetlist = onPlayIronMaidenEncoreSetlist
                )
            } else if (showArtistBanner && selectedArtist != null) {
                val artistLogo = resolveArtistLogoPath(selectedArtist, uiState.artistLogoPaths)
                val isArtistFav = uiState.isFavoriteArtist(selectedArtist)
                val haptic = LocalHapticFeedback.current
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = if (isArtistFav) 1.25.dp else 0.85.dp,
                        color = if (isArtistFav) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                        } else if (artistLogo != null) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(3.dp))
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onToggleFavoriteArtist(selectedArtist)
                            }
                        )
                        .testTag("artist_banner_card")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (artistLogo != null) {
                            ArtistWordmarkOrTitle(
                                artistName = selectedArtist,
                                logoPath = artistLogo,
                                logoHeight = 96.dp,
                                maxLogoWidth = 520.dp,
                                alignment = Alignment.Center,
                                textAlign = TextAlign.Center,
                                textStyle = MaterialTheme.typography.headlineMedium,
                                textColor = if (isArtistFav) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("artist_banner_logo")
                            )
                        } else {
                            Text(
                                text = selectedArtist,
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (isArtistFav) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("artist_banner_title")
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            when {
                uiState.filterTab == LibraryFilterTab.PLAYLISTS -> {
                    if (activePlaylist != null) {
                        PlaylistDetailSection(
                            uiState = uiState,
                            playlist = activePlaylist,
                            listState = playlistDetailListState,
                            bottomPadding = listBottomPadding,
                            onPlayTrack = onPlayTrack,
                            onAddToQueue = onAddToQueue,
                            onToggleFavoriteTrack = onToggleFavoriteTrack,
                            onAddTracksClick = { addingTracksToPlaylist = activePlaylist },
                            onEditPlaylistClick = { editingPlaylist = activePlaylist },
                            onDeletePlaylistClick = { deletingPlaylist = activePlaylist },
                            onRemoveTrack = { track -> onRemoveTrackFromPlaylist(activePlaylist.id, track) },
                            onMoveTrack = { track, moveUp ->
                                onMoveTrackInPlaylist(activePlaylist.id, track, moveUp)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        PlaylistsOverviewSection(
                            uiState = uiState,
                            listState = playlistsListState,
                            bottomPadding = listBottomPadding,
                            onOpenPlaylist = onSelectPlaylist,
                            onCreatePlaylistClick = {
                                pendingTrackForNewPlaylist = null
                                showCreatePlaylistDialog = true
                            },
                            onEditPlaylistClick = { editingPlaylist = it },
                            onDeletePlaylistClick = { deletingPlaylist = it },
                            onAddTracksClick = { addingTracksToPlaylist = it },
                            onPlayPlaylist = { tracks ->
                                tracks.firstOrNull()?.let { first -> onPlayTrack(first, tracks) }
                            },
                            onShufflePlaylist = { tracks ->
                                val shuffled = tracks.shuffled()
                                shuffled.firstOrNull()?.let { first -> onPlayTrack(first, shuffled) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                uiState.filterTab == LibraryFilterTab.ARTISTS &&
                    uiState.selectedArtistFilter == null &&
                    uiState.selectedAlbumFilter == null -> {
                    val artistGroups = uiState.filteredTracks.groupBy { it.artist }.toList()
                        .let { groups ->
                            if (uiState.sortOrder == LibrarySortOrder.YEAR) {
                                groups.sortedWith(
                                    compareBy<Pair<String, List<LocalTrack>>> { (_, list) ->
                                        list.map { it.year }.filter { it > 0 }.minOrNull() ?: Int.MAX_VALUE
                                    }.thenBy { it.first.lowercase() }
                                )
                            } else {
                                groups.sortedBy { it.first.lowercase() }
                            }
                        }
                    val emptyFavTitle = if (uiState.showFavoritesOnly) "No favourite artists yet" else "No matching artists found"
                    val emptyFavSubtitle = if (uiState.showFavoritesOnly) {
                        "Hold your finger on any artist to add or remove it from favourites."
                    } else {
                        null
                    }
                    val clearFavAction = if (uiState.showFavoritesOnly) onToggleFavoritesFilter else null
                    val playArtistGroup: (List<LocalTrack>) -> Unit = { groupTracks ->
                        val ordered = groupTracks.sortedWith(
                            compareBy<LocalTrack> { if (it.year > 0) it.year else Int.MAX_VALUE }
                                .thenBy { it.album.lowercase() }
                                .thenBy { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                                .thenBy { it.title.lowercase() }
                        )
                        ordered.firstOrNull()?.let { onPlayTrack(it, ordered) }
                    }
                    val shuffleGroup: (List<LocalTrack>) -> Unit = { groupTracks ->
                        val shuffled = groupTracks.shuffled()
                        shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                    }
                    val shuffleAll: () -> Unit = {
                        val shuffled = uiState.filteredTracks.shuffled()
                        shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                    }

                    when (uiState.displayMode) {
                        LibraryDisplayMode.LIST -> {
                            GroupedCollectionList(
                                groups = artistGroups,
                                isArtist = true,
                                artistLogoPaths = uiState.artistLogoPaths,
                                isFavoriteGroup = uiState::isFavoriteArtist,
                                onToggleFavoriteGroup = onToggleFavoriteArtist,
                                onSelectGroup = onSelectArtist,
                                onPlayGroup = playArtistGroup,
                                onShuffleGroup = shuffleGroup,
                                onShuffleAll = shuffleAll,
                                emptyTitle = emptyFavTitle,
                                emptySubtitle = emptyFavSubtitle,
                                onClearEmptyFilter = clearFavAction,
                                listState = artistsListState,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        LibraryDisplayMode.TILES, LibraryDisplayMode.SLIDESHOW -> {
                            val currentTrackId = uiState.currentTrack?.id
                            val showcaseItems = artistGroups.map { (name, groupTracks) ->
                                val hasCurrent = currentTrackId != null &&
                                    groupTracks.any { it.id == currentTrackId }
                                val coverPaths = collectDistinctAlbumCoverPaths(groupTracks)
                                CoverShowcaseItem(
                                    key = "artist_$name",
                                    title = name,
                                    subtitle = "",
                                    badgeText = null,
                                    albumArtPath = coverPaths.firstOrNull(),
                                    albumArtPaths = coverPaths,
                                    isCurrent = hasCurrent,
                                    isPlaying = hasCurrent && uiState.transportState == TransportState.PLAYING,
                                    isArtistFallback = true,
                                    artistLogoPath = resolveArtistLogoPath(name, uiState.artistLogoPaths),
                                    canDrillDown = true,
                                    isFavorite = uiState.isFavoriteArtist(name),
                                    onToggleFavorite = { onToggleFavoriteArtist(name) },
                                    onOpenOrPlay = { onSelectArtist(name) },
                                    onPlay = { playArtistGroup(groupTracks) },
                                    onShuffleOrQueue = { shuffleGroup(groupTracks) },
                                    secondaryIsQueue = false
                                )
                            }
                            if (uiState.displayMode == LibraryDisplayMode.TILES) {
                                CoverTileGridView(
                                    items = showcaseItems,
                                    bottomPadding = listBottomPadding,
                                    shuffleAllLabel = "Shuffle All Artists",
                                    onShuffleAll = shuffleAll,
                                    emptyTitle = emptyFavTitle,
                                    emptySubtitle = emptyFavSubtitle,
                                    onClearEmptyFilter = clearFavAction,
                                    gridState = artistsGridState,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                CoverSlideshowView(
                                    items = showcaseItems,
                                    bottomPadding = listBottomPadding,
                                    shuffleAllLabel = "Shuffle All Artists",
                                    onShuffleAll = shuffleAll,
                                    emptyTitle = emptyFavTitle,
                                    emptySubtitle = emptyFavSubtitle,
                                    onClearEmptyFilter = clearFavAction,
                                    initialPage = artistsSlideshowPage,
                                    onPageChanged = { artistsSlideshowPage = it },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                uiState.filterTab == LibraryFilterTab.ALBUMS &&
                    uiState.selectedAlbumFilter == null &&
                    uiState.selectedArtistFilter == null -> {
                    val albumGroups = uiState.filteredTracks.groupBy { it.album }.toList().let { list ->
                        if (uiState.sortOrder == LibrarySortOrder.YEAR) {
                            list.sortedWith(
                                compareBy<Pair<String, List<LocalTrack>>> { (_, gTracks) ->
                                    val yr = gTracks.map { it.year }.filter { it > 0 }.minOrNull() ?: 0
                                    if (yr > 0) yr else Int.MAX_VALUE
                                }.thenBy { it.first.lowercase() }
                            )
                        } else {
                            list.sortedBy { it.first.lowercase() }
                        }
                    }
                    val emptyFavTitle = if (uiState.showFavoritesOnly) "No favourite albums yet" else "No matching albums found"
                    val emptyFavSubtitle = if (uiState.showFavoritesOnly) {
                        "Hold your finger on any album to add or remove it from favourites."
                    } else {
                        null
                    }
                    val clearFavAction = if (uiState.showFavoritesOnly) onToggleFavoritesFilter else null
                    val playAlbumGroup: (List<LocalTrack>) -> Unit = { groupTracks ->
                        val ordered = groupTracks.sortedWith(
                            compareBy<LocalTrack> { if (it.trackNumber > 0) it.trackNumber else Int.MAX_VALUE }
                                .thenBy { it.title.lowercase() }
                        )
                        ordered.firstOrNull()?.let { onPlayTrack(it, ordered) }
                    }
                    val shuffleGroup: (List<LocalTrack>) -> Unit = { groupTracks ->
                        val shuffled = groupTracks.shuffled()
                        shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                    }
                    val shuffleAll: () -> Unit = {
                        val shuffled = uiState.filteredTracks.shuffled()
                        shuffled.firstOrNull()?.let { onPlayTrack(it, shuffled) }
                    }

                    when (uiState.displayMode) {
                        LibraryDisplayMode.LIST -> {
                            GroupedCollectionList(
                                groups = albumGroups,
                                isArtist = false,
                                artistLogoPaths = emptyMap(),
                                isFavoriteGroup = uiState::isFavoriteAlbum,
                                onToggleFavoriteGroup = onToggleFavoriteAlbum,
                                onSelectGroup = onSelectAlbum,
                                onPlayGroup = playAlbumGroup,
                                onShuffleGroup = shuffleGroup,
                                onShuffleAll = shuffleAll,
                                emptyTitle = emptyFavTitle,
                                emptySubtitle = emptyFavSubtitle,
                                onClearEmptyFilter = clearFavAction,
                                listState = albumsListState,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        LibraryDisplayMode.TILES, LibraryDisplayMode.SLIDESHOW -> {
                            val currentTrackId = uiState.currentTrack?.id
                            val showcaseItems = albumGroups.map { (name, groupTracks) ->
                                val albumYear = groupTracks.map { it.year }.filter { it > 0 }.minOrNull() ?: 0
                                val primaryArtist = groupTracks.firstOrNull()?.artist.orEmpty()
                                val hasCurrent = currentTrackId != null &&
                                    groupTracks.any { it.id == currentTrackId }
                                val subtitle = buildString {
                                    if (primaryArtist.isNotBlank()) {
                                        append(primaryArtist)
                                        append(" - ")
                                    }
                                    append("${groupTracks.size} ${if (groupTracks.size == 1) "track" else "tracks"}")
                                    if (albumYear > 0) {
                                        append(" - ")
                                        append(albumYear)
                                    }
                                }
                                CoverShowcaseItem(
                                    key = "album_$name",
                                    title = name,
                                    subtitle = subtitle,
                                    badgeText = null,
                                    albumArtPath = groupTracks.firstNotNullOfOrNull { it.albumArtPath },
                                    isCurrent = hasCurrent,
                                    isPlaying = hasCurrent && uiState.transportState == TransportState.PLAYING,
                                    isArtistFallback = false,
                                    canDrillDown = true,
                                    isFavorite = uiState.isFavoriteAlbum(name),
                                    onToggleFavorite = { onToggleFavoriteAlbum(name) },
                                    onOpenOrPlay = { onSelectAlbum(name) },
                                    onPlay = { playAlbumGroup(groupTracks) },
                                    onShuffleOrQueue = { shuffleGroup(groupTracks) },
                                    secondaryIsQueue = false
                                )
                            }
                            if (uiState.displayMode == LibraryDisplayMode.TILES) {
                                CoverTileGridView(
                                    items = showcaseItems,
                                    bottomPadding = listBottomPadding,
                                    shuffleAllLabel = "Shuffle All Albums",
                                    onShuffleAll = shuffleAll,
                                    emptyTitle = emptyFavTitle,
                                    emptySubtitle = emptyFavSubtitle,
                                    onClearEmptyFilter = clearFavAction,
                                    gridState = albumsGridState,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                CoverSlideshowView(
                                    items = showcaseItems,
                                    bottomPadding = listBottomPadding,
                                    shuffleAllLabel = "Shuffle All Albums",
                                    onShuffleAll = shuffleAll,
                                    emptyTitle = emptyFavTitle,
                                    emptySubtitle = emptyFavSubtitle,
                                    onClearEmptyFilter = clearFavAction,
                                    initialPage = albumsSlideshowPage,
                                    onPageChanged = { albumsSlideshowPage = it },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                else -> {
                    val tracks = uiState.filteredTracks
                    val showArtistAlbumGroups = uiState.selectedArtistFilter != null &&
                        uiState.selectedAlbumFilter == null &&
                        uiState.artistSortOrder != ArtistSortOrder.TRACKS_AZ
                    val albumSections = if (showArtistAlbumGroups) uiState.artistAlbumSections else emptyList()
                    val forceAlbumTrackList = uiState.selectedAlbumFilter != null
                    val emptyFavTitle = if (uiState.showFavoritesOnly) {
                        if (showArtistAlbumGroups) "No favourite albums or tracks here" else "No favourite tracks yet"
                    } else {
                        "No matching tracks found"
                    }
                    val emptyFavSubtitle = if (uiState.showFavoritesOnly) {
                        "Hold your finger on any track or album to add or remove it from favourites."
                    } else {
                        null
                    }
                    val clearFavAction = if (uiState.showFavoritesOnly) onToggleFavoritesFilter else null

                    when (if (forceAlbumTrackList) LibraryDisplayMode.LIST else uiState.displayMode) {
                        LibraryDisplayMode.LIST -> {
                            val activeListState = when {
                                forceAlbumTrackList -> selectedAlbumListState
                                uiState.selectedArtistFilter != null -> artistContentListState
                                else -> tracksListState
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                if (tracks.isNotEmpty() && !forceAlbumTrackList) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 2.dp, bottom = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(3.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f),
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 28.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .clickable { onPlayTrack(tracks.first(), tracks) }
                                                .testTag("play_all_tracks_button")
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
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(
                                                    text = "Play All",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(3.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 28.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .clickable {
                                                    val shuffled = tracks.shuffled()
                                                    onPlayTrack(shuffled.first(), shuffled)
                                                }
                                                .testTag("shuffle_all_tracks_button")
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
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(
                                                    text = "Shuffle",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                                LazyColumn(
                                    state = activeListState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(top = 0.dp, bottom = listBottomPadding),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (forceAlbumTrackList && tracks.isNotEmpty()) {
                                        item(key = "selected_album_header") {
                                            val albumName = uiState.selectedAlbumFilter.orEmpty()
                                            val isAlbumFav = uiState.isFavoriteAlbum(albumName)
                                            val albumArtist = uiState.selectedArtistFilter
                                                ?: tracks.firstOrNull()?.artist.orEmpty()
                                            val albumYear = tracks.map { it.year }.filter { it > 0 }.minOrNull() ?: 0
                                            val totalMs = tracks.sumOf { it.durationMs }
                                            val albumArt = tracks.firstNotNullOfOrNull { it.albumArtPath }
                                            val artistLogo = resolveArtistLogoPath(albumArtist, uiState.artistLogoPaths)
                                            val haptic = LocalHapticFeedback.current
                                            Surface(
                                                shape = RoundedCornerShape(3.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainer,
                                                border = BorderStroke(
                                                    width = if (isAlbumFav) 1.25.dp else 0.75.dp,
                                                    color = if (isAlbumFav) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 2.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .combinedClickable(
                                                        onClick = {},
                                                        onLongClick = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onToggleFavoriteAlbum(albumName)
                                                        }
                                                    )
                                                    .testTag("selected_album_header_card")
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    AlbumArtworkImage(
                                                        albumArtPath = albumArt,
                                                        size = 92.dp,
                                                        cornerRadius = 2.dp
                                                    )
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Text(
                                                            text = albumName,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            color = if (isAlbumFav) {
                                                                MaterialTheme.colorScheme.primary
                                                            } else {
                                                                MaterialTheme.colorScheme.onSurface
                                                            },
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        if (albumArtist.isNotBlank()) {
                                                            ArtistWordmarkOrTitle(
                                                                artistName = albumArtist,
                                                                logoPath = artistLogo,
                                                                logoHeight = 28.dp,
                                                                maxLogoWidth = 220.dp,
                                                                textStyle = MaterialTheme.typography.labelMedium,
                                                                textColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        val meta = buildString {
                                                            if (albumYear > 0) {
                                                                append(albumYear)
                                                                append(" · ")
                                                            }
                                                            append("${tracks.size} ${if (tracks.size == 1) "track" else "tracks"}")
                                                            if (totalMs > 0L) {
                                                                append(" · ")
                                                                append(formatDurationMs(totalMs))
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
                                                }
                                            }
                                        }
                                        item(key = "quick_actions_row") {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 1.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(3.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f),
                                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .defaultMinSize(minHeight = 28.dp)
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .clickable { onPlayTrack(tracks.first(), tracks) }
                                                        .testTag("play_all_tracks_button")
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
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                        Text(
                                                            text = "Play All",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(3.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .defaultMinSize(minHeight = 28.dp)
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .clickable {
                                                            val shuffled = tracks.shuffled()
                                                            onPlayTrack(shuffled.first(), shuffled)
                                                        }
                                                        .testTag("shuffle_all_tracks_button")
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
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(3.dp))
                                                        Text(
                                                            text = "Shuffle",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (tracks.isEmpty()) {
                                        item(key = "no_search_matches") {
                                            LibraryEmptyFilterCard(
                                                title = emptyFavTitle,
                                                subtitle = emptyFavSubtitle,
                                                onClearFilter = clearFavAction
                                            )
                                        }
                                    } else if (showArtistAlbumGroups) {
                                        items(
                                            items = albumSections,
                                            key = { "artist_album_section_${it.albumName}" }
                                        ) { section ->
                                            val isExpanded = uiState.searchQuery.isNotBlank() ||
                                                section.albumName in expandedArtistAlbums
                                            ExpandableArtistAlbumCard(
                                                section = section,
                                                isExpanded = isExpanded,
                                                isFavoriteAlbum = uiState.isFavoriteAlbum(section.albumName),
                                                onToggleFavoriteAlbum = { onToggleFavoriteAlbum(section.albumName) },
                                                isFavoriteTrack = uiState::isFavoriteTrack,
                                                onToggleFavoriteTrack = onToggleFavoriteTrack,
                                                currentTrackId = uiState.currentTrack?.id,
                                                isTransportPlaying = uiState.transportState == TransportState.PLAYING,
                                                onToggleExpand = {
                                                    expandedArtistAlbums = if (section.albumName in expandedArtistAlbums) {
                                                        expandedArtistAlbums - section.albumName
                                                    } else {
                                                        expandedArtistAlbums + section.albumName
                                                    }
                                                },
                                                onPlayAlbum = {
                                                    section.tracks.firstOrNull()?.let { first ->
                                                        onPlayTrack(first, section.tracks)
                                                    }
                                                },
                                                onShuffleAlbum = {
                                                    val shuffled = section.tracks.shuffled()
                                                    shuffled.firstOrNull()?.let { first ->
                                                        onPlayTrack(first, shuffled)
                                                    }
                                                },
                                                onPlayTrack = { track -> onPlayTrack(track, tracks) },
                                                onPlayNext = { track -> onAddToQueue(track, true) },
                                                onAddToQueue = { track -> onAddToQueue(track, false) },
                                                onAddToPlaylist = { track -> pickingPlaylistForTrack = track }
                                            )
                                        }
                                    } else {
                                        items(items = tracks, key = { it.id }) { track ->
                                            val isCurrent = uiState.currentTrack?.id == track.id
                                            val isPlayingThis = isCurrent && uiState.transportState == TransportState.PLAYING
                                            TrackListCard(
                                                track = track,
                                                isCurrent = isCurrent,
                                                isPlaying = isPlayingThis,
                                                isFavorite = uiState.isFavoriteTrack(track.id),
                                                onToggleFavorite = { onToggleFavoriteTrack(track.id) },
                                                onPlay = { onPlayTrack(track, tracks) },
                                                onPlayNext = { onAddToQueue(track, true) },
                                                onAddToQueue = { onAddToQueue(track, false) },
                                                onAddToPlaylist = { pickingPlaylistForTrack = track }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        LibraryDisplayMode.TILES, LibraryDisplayMode.SLIDESHOW -> {
                            val currentTrackId = uiState.currentTrack?.id
                            val showcaseItems = if (showArtistAlbumGroups) {
                                albumSections.map { section ->
                                    val primaryArtist = section.tracks.firstOrNull()?.artist
                                        ?: uiState.selectedArtistFilter.orEmpty()
                                    val hasCurrent = currentTrackId != null &&
                                        section.tracks.any { it.id == currentTrackId }
                                    val subtitle = buildString {
                                        if (primaryArtist.isNotBlank()) {
                                            append(primaryArtist)
                                            append(" - ")
                                        }
                                        append("${section.tracks.size} ${if (section.tracks.size == 1) "track" else "tracks"}")
                                        if (section.year > 0) {
                                            append(" - ")
                                            append(section.year)
                                        }
                                    }
                                    CoverShowcaseItem(
                                        key = "artist_album_${section.albumName}",
                                        title = section.albumName,
                                        subtitle = subtitle,
                                        badgeText = null,
                                        albumArtPath = section.tracks.firstNotNullOfOrNull { it.albumArtPath },
                                        isCurrent = hasCurrent,
                                        isPlaying = hasCurrent && uiState.transportState == TransportState.PLAYING,
                                        isArtistFallback = false,
                                        canDrillDown = true,
                                        isFavorite = uiState.isFavoriteAlbum(section.albumName),
                                        onToggleFavorite = { onToggleFavoriteAlbum(section.albumName) },
                                        onOpenOrPlay = { onSelectAlbum(section.albumName) },
                                        onPlay = {
                                            section.tracks.firstOrNull()?.let { first ->
                                                onPlayTrack(first, section.tracks)
                                            }
                                        },
                                        onShuffleOrQueue = {
                                            val shuffled = section.tracks.shuffled()
                                            shuffled.firstOrNull()?.let { first ->
                                                onPlayTrack(first, shuffled)
                                            }
                                        },
                                        secondaryIsQueue = false
                                    )
                                }
                            } else {
                                tracks.map { track ->
                                    val isCurrent = uiState.currentTrack?.id == track.id
                                    CoverShowcaseItem(
                                        key = "track_${track.id}",
                                        title = track.title,
                                        subtitle = "${track.artist} · ${track.album}",
                                        badgeText = if (track.durationMs > 0L) formatDurationMs(track.durationMs) else null,
                                        albumArtPath = track.albumArtPath,
                                        isCurrent = isCurrent,
                                        isPlaying = isCurrent && uiState.transportState == TransportState.PLAYING,
                                        isArtistFallback = false,
                                        canDrillDown = false,
                                        isFavorite = uiState.isFavoriteTrack(track.id),
                                        onToggleFavorite = { onToggleFavoriteTrack(track.id) },
                                        onOpenOrPlay = { onPlayTrack(track, tracks) },
                                        onPlay = { onPlayTrack(track, tracks) },
                                        onShuffleOrQueue = { onAddToQueue(track, false) },
                                        secondaryIsQueue = true
                                    )
                                }
                            }

                            val isArtistScoped = uiState.selectedArtistFilter != null
                            if (uiState.displayMode == LibraryDisplayMode.TILES) {
                                CoverTileGridView(
                                    items = showcaseItems,
                                    bottomPadding = listBottomPadding,
                                    onPlayAll = if (tracks.isNotEmpty()) {
                                        { onPlayTrack(tracks.first(), tracks) }
                                    } else {
                                        null
                                    },
                                    shuffleAllLabel = "Shuffle",
                                    onShuffleAll = if (tracks.isNotEmpty()) {
                                        {
                                            val shuffled = tracks.shuffled()
                                            onPlayTrack(shuffled.first(), shuffled)
                                        }
                                    } else {
                                        null
                                    },
                                    emptyTitle = emptyFavTitle,
                                    emptySubtitle = emptyFavSubtitle,
                                    onClearEmptyFilter = clearFavAction,
                                    gridState = if (isArtistScoped) artistContentGridState else tracksGridState,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                val slideshowScopeKey = if (isArtistScoped) {
                                    "artist_${uiState.selectedArtistFilter}_${uiState.artistSortOrder.name}"
                                } else {
                                    "tracks_root"
                                }
                                key(slideshowScopeKey) {
                                    CoverSlideshowView(
                                        items = showcaseItems,
                                        bottomPadding = listBottomPadding,
                                        shuffleAllLabel = if (showArtistAlbumGroups) {
                                            "Shuffle All"
                                        } else {
                                            "Shuffle All Tracks"
                                        },
                                        onShuffleAll = if (tracks.isNotEmpty()) {
                                            {
                                                val shuffled = tracks.shuffled()
                                                onPlayTrack(shuffled.first(), shuffled)
                                            }
                                        } else {
                                            null
                                        },
                                        emptyTitle = emptyFavTitle,
                                        emptySubtitle = emptyFavSubtitle,
                                        onClearEmptyFilter = clearFavAction,
                                        initialPage = if (isArtistScoped) {
                                            artistContentSlideshowPage
                                        } else {
                                            tracksSlideshowPage
                                        },
                                        onPageChanged = { page ->
                                            if (isArtistScoped) {
                                                artistContentSlideshowPage = page
                                            } else {
                                                tracksSlideshowPage = page
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        PlaylistEditorDialog(
            existingPlaylist = null,
            onDismiss = {
                showCreatePlaylistDialog = false
                pendingTrackForNewPlaylist = null
            },
            onSave = { name, description ->
                val seed = listOfNotNull(pendingTrackForNewPlaylist)
                onCreatePlaylist(name, description, seed)
                pendingTrackForNewPlaylist = null
            }
        )
    }

    editingPlaylist?.let { target ->
        PlaylistEditorDialog(
            existingPlaylist = target,
            onDismiss = { editingPlaylist = null },
            onSave = { name, description ->
                onUpdatePlaylist(target.id, name, description)
            }
        )
    }

    deletingPlaylist?.let { target ->
        DeletePlaylistConfirmDialog(
            playlist = target,
            onDismiss = { deletingPlaylist = null },
            onConfirmDelete = { onDeletePlaylist(target.id) }
        )
    }

    addingTracksToPlaylist?.let { target ->
        val freshTarget = uiState.playlists.firstOrNull { it.id == target.id } ?: target
        AddTracksToPlaylistDialog(
            playlist = freshTarget,
            allTracks = uiState.tracks,
            isFavoriteTrack = uiState::isTrackFavorite,
            onDismiss = { addingTracksToPlaylist = null },
            onConfirmAdd = { chosen ->
                onAddTracksToPlaylist(freshTarget.id, chosen)
            }
        )
    }

    pickingPlaylistForTrack?.let { track ->
        AddToPlaylistPickerDialog(
            track = track,
            playlists = uiState.playlists,
            onDismiss = { pickingPlaylistForTrack = null },
            onSelectPlaylist = { playlist ->
                onAddTracksToPlaylist(playlist.id, listOf(track))
            },
            onCreateNewWithTrack = {
                pendingTrackForNewPlaylist = track
                showCreatePlaylistDialog = true
            }
        )
    }
}

@Composable
private fun EmptyLibraryOnboarding(
    onConnectFolder: () -> Unit,
    onConnectNas: () -> Unit,
    onImportFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Your MP3 Library",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Connect a local folder, link your Synology NAS over dynamic DNS / WebDAV, or pick individual tracks to play.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    Button(
                        onClick = onConnectFolder,
                        shape = RoundedCornerShape(3.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = 1.dp, minHeight = 40.dp)
                            .testTag("connect_folder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = stringResource(R.string.action_connect_folder),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = onConnectNas,
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                            .testTag("connect_nas_button")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = stringResource(R.string.action_connect_nas),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = onImportFiles,
                        shape = RoundedCornerShape(3.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = 1.dp, minHeight = 48.dp)
                            .testTag("import_files_button")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.AudioFile,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = stringResource(R.string.action_import_files),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "HOW IT WORKS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SignalStepRow(
                        number = "01",
                        title = "Choose your music folder",
                        subtitle = "Point M.P3 Player to your local MP3, FLAC, M4A, or WAV files."
                    )
                    SignalStepRow(
                        number = "02",
                        title = "Browse your collection",
                        subtitle = "Fast ID3 tag indexing organizes artists, albums, and tracks automatically."
                    )
                    SignalStepRow(
                        number = "03",
                        title = "Press play anywhere",
                        subtitle = "Listen offline with background playback, queues, and lock-screen controls."
                    )
                }
            }
        }
    }
}

@Composable
private fun SignalStepRow(
    number: String,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(2.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LibraryEmptyFilterCard(
    title: String,
    subtitle: String?,
    onClearFilter: (() -> Unit)?
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            if (onClearFilter != null) {
                Spacer(modifier = Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onClearFilter,
                    shape = RoundedCornerShape(3.dp),
                    modifier = Modifier.testTag("empty_favorites_show_all_button")
                ) {
                    Text("Show All")
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackListCard(
    track: LocalTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(3.dp),
        color = if (isCurrent) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (isCurrent || isFavorite) 1.dp else 0.75.dp,
            color = when {
                isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                isFavorite -> MaterialTheme.colorScheme.primary.copy(alpha = 0.52f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(3.dp))
            .combinedClickable(
                onClick = onPlay,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleFavorite()
                }
            )
            .testTag("track_card_${track.streamToken}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center) {
                AlbumArtworkImage(
                    albumArtPath = track.albumArtPath,
                    size = 52.dp,
                    cornerRadius = 2.dp
                )
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AcousticLevelBars(
                            isPlaying = isPlaying,
                            barCount = 4,
                            modifier = Modifier.size(width = 18.dp, height = 14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCurrent || isFavorite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${track.artist} · ${track.album}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (track.durationMs > 0L) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatDurationMs(track.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("track_options_${track.streamToken}")
                ) {
                    Icon(
                        imageVector = Icons.Sharp.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                            onPlay()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Playlist") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Sharp.PlaylistAdd, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Play Next") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Sharp.QueueMusic, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to Queue") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Sharp.QueueMusic, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddToQueue()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupedCollectionList(
    groups: List<Pair<String, List<LocalTrack>>>,
    isArtist: Boolean,
    artistLogoPaths: Map<String, String>,
    isFavoriteGroup: (String) -> Boolean,
    onToggleFavoriteGroup: (String) -> Unit,
    onSelectGroup: (String) -> Unit,
    onPlayGroup: (List<LocalTrack>) -> Unit,
    onShuffleGroup: (List<LocalTrack>) -> Unit,
    onShuffleAll: () -> Unit,
    emptyTitle: String = "No matching items found",
    emptySubtitle: String? = null,
    onClearEmptyFilter: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    if (groups.isEmpty()) {
        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            LibraryEmptyFilterCard(
                title = emptyTitle,
                subtitle = emptySubtitle,
                onClearFilter = onClearEmptyFilter
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (groups.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 6.dp)
                    .defaultMinSize(minHeight = 28.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .clickable(onClick = onShuffleAll)
                    .testTag(if (isArtist) "shuffle_all_artists_button" else "shuffle_all_albums_button")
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
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isArtist) "Shuffle All Artists" else "Shuffle All Albums",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(top = 0.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (isArtist) 3.dp else 5.dp)
        ) {

        items(items = groups, key = { it.first }) { (name, groupTracks) ->
            val coverArt = groupTracks.firstNotNullOfOrNull { it.albumArtPath }
            val totalMs = groupTracks.sumOf { it.durationMs }
            val isMaidenArtistRow = isArtist && isIronMaidenArtist(name)
            val isFavorite = isFavoriteGroup(name)
            val resolvedLogoPath = if (isArtist) resolveArtistLogoPath(name, artistLogoPaths) else null
            val hasRowLogo = isArtist && (resolvedLogoPath != null || isMaidenArtistRow)
            val haptic = LocalHapticFeedback.current
            val cardCorner = 3.dp
            val thumbSize = if (isArtist) 46.dp else 56.dp

            Surface(
                shape = RoundedCornerShape(cardCorner),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = if (isMaidenArtistRow || isFavorite) 1.dp else 0.75.dp,
                    color = when {
                        isFavorite -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                        isMaidenArtistRow -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        hasRowLogo -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(cardCorner))
                    .combinedClickable(
                        onClick = { onSelectGroup(name) },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleFavoriteGroup(name)
                        }
                    )
                    .testTag(if (isMaidenArtistRow) "iron_maiden_artist_row" else "group_row_${name.hashCode()}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (isArtist) 6.dp else 8.dp,
                            end = if (isArtist) 2.dp else 4.dp,
                            top = if (isArtist) 2.dp else 6.dp,
                            bottom = if (isArtist) 2.dp else 6.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val artistCoverPaths = if (isArtist) {
                        collectDistinctAlbumCoverPaths(groupTracks)
                    } else {
                        listOfNotNull(coverArt)
                    }
                    if (artistCoverPaths.isNotEmpty()) {
                        AlbumArtworkImage(
                            albumArtPath = artistCoverPaths.first(),
                            albumArtPaths = artistCoverPaths,
                            seedKey = "group_${isArtist}_$name",
                            size = thumbSize,
                            cornerRadius = 2.dp
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(thumbSize)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isArtist) Icons.Sharp.Person else Icons.Sharp.Album,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (isArtist) 22.dp else 24.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(if (isArtist) 10.dp else 12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        if (hasRowLogo) {
                            ArtistWordmarkOrTitle(
                                artistName = name,
                                logoPath = resolvedLogoPath,
                                logoHeight = 36.dp,
                                maxLogoWidth = 220.dp,
                                textStyle = MaterialTheme.typography.titleMedium,
                                textColor = if (isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        } else {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isArtist) {
                            Spacer(modifier = Modifier.height(3.dp))
                            val primaryArtist = groupTracks.firstOrNull()?.artist.orEmpty()
                            val albumYear = groupTracks.map { it.year }.filter { it > 0 }.minOrNull() ?: 0
                            val subtitleText = buildString {
                                if (primaryArtist.isNotBlank()) {
                                    append(primaryArtist)
                                    append(" - ")
                                }
                                append("${groupTracks.size} ${if (groupTracks.size == 1) "track" else "tracks"}")
                                if (albumYear > 0) {
                                    append(" - ")
                                    append(albumYear)
                                }
                            }
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { onShuffleGroup(groupTracks) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shuffle_group_${name.hashCode()}")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.Shuffle,
                            contentDescription = stringResource(R.string.cd_shuffle),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = { onPlayGroup(groupTracks) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("play_group_${name.hashCode()}")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.PlayArrow,
                            contentDescription = stringResource(R.string.cd_play),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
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
private fun ExpandableArtistAlbumCard(
    section: ArtistAlbumSection,
    isExpanded: Boolean,
    isFavoriteAlbum: Boolean,
    onToggleFavoriteAlbum: () -> Unit,
    isFavoriteTrack: (String) -> Boolean,
    onToggleFavoriteTrack: (String) -> Unit,
    currentTrackId: String?,
    isTransportPlaying: Boolean,
    onToggleExpand: () -> Unit,
    onPlayAlbum: () -> Unit,
    onShuffleAlbum: () -> Unit,
    onPlayTrack: (LocalTrack) -> Unit,
    onPlayNext: (LocalTrack) -> Unit,
    onAddToQueue: (LocalTrack) -> Unit,
    onAddToPlaylist: (LocalTrack) -> Unit
) {
    val coverArt = section.tracks.firstNotNullOfOrNull { it.albumArtPath }
    val totalMs = section.tracks.sumOf { it.durationMs }
    val hasCurrentTrack = currentTrackId != null && section.tracks.any { it.id == currentTrackId }
    val haptic = LocalHapticFeedback.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "album_chevron_rotation"
    )

    Surface(
        shape = RoundedCornerShape(3.dp),
        color = if (isExpanded || hasCurrentTrack) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (hasCurrentTrack || isFavoriteAlbum) 1.dp else 0.75.dp,
            color = when {
                isFavoriteAlbum -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                hasCurrentTrack -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                isExpanded -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("artist_album_card_${section.albumName.hashCode()}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = onToggleExpand,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleFavoriteAlbum()
                        }
                    )
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (coverArt != null) {
                    AlbumArtworkImage(
                        albumArtPath = coverArt,
                        size = 56.dp,
                        cornerRadius = 2.dp
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.Album,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = section.albumName,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (hasCurrentTrack) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val meta = buildString {
                        if (section.year > 0) {
                            append(section.year)
                            append(" · ")
                        }
                        append("${section.tracks.size} ${if (section.tracks.size == 1) "track" else "tracks"}")
                        if (totalMs > 0L) {
                            append(" · ")
                            append(formatDurationMs(totalMs))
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

                IconButton(
                    onClick = onShuffleAlbum,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("shuffle_artist_album_${section.albumName.hashCode()}")
                ) {
                    Icon(
                        imageVector = Icons.Sharp.Shuffle,
                        contentDescription = stringResource(R.string.cd_shuffle),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = onPlayAlbum,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("play_artist_album_${section.albumName.hashCode()}")
                ) {
                    Icon(
                        imageVector = Icons.Sharp.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Icon(
                    imageVector = Icons.Sharp.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse album" else "Expand album",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(20.dp)
                        .rotate(chevronRotation)
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) + fadeIn(),
                exit = shrinkVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                    section.tracks.forEachIndexed { index, track ->
                        val isCurrent = currentTrackId == track.id
                        val isPlayingThis = isCurrent && isTransportPlaying
                        ArtistAlbumTrackRow(
                            track = track,
                            displayTrackNumber = if (track.trackNumber > 0) track.trackNumber else index + 1,
                            isCurrent = isCurrent,
                            isPlaying = isPlayingThis,
                            isFavorite = isFavoriteTrack(track.id),
                            onToggleFavorite = { onToggleFavoriteTrack(track.id) },
                            onPlay = { onPlayTrack(track) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) }
                        )
                        if (index < section.tracks.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 46.dp, end = 12.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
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
private fun ArtistAlbumTrackRow(
    track: LocalTrack,
    displayTrackNumber: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onPlay,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleFavorite()
                }
            )
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .testTag("artist_album_track_${track.streamToken}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.width(28.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isCurrent) {
                AcousticLevelBars(
                    isPlaying = isPlaying,
                    barCount = 3,
                    modifier = Modifier.size(width = 14.dp, height = 12.dp)
                )
            } else {
                Text(
                    text = displayTrackNumber.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isFavorite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent || isFavorite) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (track.durationMs > 0L) {
                Text(
                    text = formatDurationMs(track.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("artist_album_track_options_${track.streamToken}")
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
                        onPlay()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to Playlist") },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Sharp.PlaylistAdd, contentDescription = null)
                    },
                    onClick = {
                        menuExpanded = false
                        onAddToPlaylist()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Play Next") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Sharp.QueueMusic, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onPlayNext()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Add to Queue") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Sharp.QueueMusic, contentDescription = null) },
                    onClick = {
                        menuExpanded = false
                        onAddToQueue()
                    }
                )
            }
        }
    }
}
