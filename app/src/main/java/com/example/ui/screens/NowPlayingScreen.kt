package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import com.example.R
import com.example.model.RepeatMode
import com.example.model.TransportState
import com.example.model.formatDurationMs
import com.example.ui.components.AcousticLevelBars
import com.example.ui.components.AlbumArtworkImage
import com.example.ui.components.ArtistWordmarkOrTitle
import com.example.ui.components.BlurredArtworkBackdrop
import com.example.ui.components.IronMaidenLoreCatalog
import com.example.ui.components.IronMaidenNowPlayingPanel
import com.example.ui.components.IronMaidenStageBackdropOverlay
import com.example.ui.components.MetalHornsIcons
import com.example.ui.components.hasArtistWordmark
import com.example.ui.components.isIronMaidenArtist
import com.example.ui.components.resolveArtistLogoPath
import com.example.viewmodel.PlayerUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun NowPlayingScreen(
    uiState: PlayerUiState,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onStopPlayback: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onExploreArtist: (String) -> Unit,
    onExploreAlbum: (String) -> Unit,
    onToggleFavoriteTrack: (String) -> Unit,
    onToggleFavoriteArtist: (String) -> Unit,
    onToggleFavoriteAlbum: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCollapse)

    val track = uiState.currentTrack ?: return
    val isPlaying = uiState.transportState == TransportState.PLAYING
    val isMaidenTrack = isIronMaidenArtist(track.artist)
    val artistLogoPath = resolveArtistLogoPath(track.artist, uiState.artistLogoPaths)
    val hasArtistLogo = hasArtistWordmark(track.artist, uiState.artistLogoPaths)
    val stageFlashAlpha = remember { Animatable(0f) }
    var stagePulseCounter by remember { mutableIntStateOf(0) }
    var activeStageShout by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(stagePulseCounter) {
        if (stagePulseCounter > 0) {
            activeStageShout = IronMaidenLoreCatalog.shoutForPulse(stagePulseCounter - 1)
            stageFlashAlpha.snapTo(1f)
            stageFlashAlpha.animateTo(0f, animationSpec = tween(durationMillis = 850))
            delay(1300L)
            activeStageShout = null
        }
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val isScrolledToQueue by remember {
        derivedStateOf { listState.firstVisibleItemIndex >= 1 }
    }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(uiState.positionMs.toFloat()) }
    val effectiveDuration = (if (uiState.durationMs > 0L) uiState.durationMs else track.durationMs).coerceAtLeast(1L)
    val displayedPositionMs = if (isScrubbing) scrubPositionMs.toLong() else uiState.positionMs

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.955f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "main_cover_scale"
    )
    val coverElevation by animateDpAsState(
        targetValue = if (isPlaying) 22.dp else 10.dp,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "main_cover_elevation"
    )

    val deckSubtitle = remember(uiState.currentQueueIndex, uiState.queue.size, track.formatLabel) {
        buildString {
            if (uiState.queue.size > 1 && uiState.currentQueueIndex >= 0) {
                append("TRACK ${uiState.currentQueueIndex + 1} OF ${uiState.queue.size} · ")
            }
            append(track.formatLabel)
        }
    }

    val scrollToQueueOrTop: () -> Unit = {
        coroutineScope.launch {
            if (isScrolledToQueue) {
                listState.animateScrollToItem(0)
            } else {
                listState.animateScrollToItem(1)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        BlurredArtworkBackdrop(
            albumArtPath = track.albumArtPath,
            isPlaying = isPlaying,
            modifier = Modifier.fillMaxSize()
        )

        if (isMaidenTrack) {
            IronMaidenStageBackdropOverlay(
                isPlaying = isPlaying,
                lightningFlashProgress = stageFlashAlpha.value,
                modifier = Modifier.fillMaxSize()
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .testTag("now_playing_scroll_container"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Main Now Playing Deck
            item(key = "now_playing_deck") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Compact Top Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onCollapse,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("collapse_now_playing_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.cd_close),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = when (uiState.transportState) {
                                    TransportState.PLAYING -> "NOW PLAYING"
                                    TransportState.PAUSED_PLAYBACK -> "PAUSED"
                                    TransportState.TRANSITIONING -> "LOADING"
                                    else -> "MILIOP3 PLAYER"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = deckSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = scrollToQueueOrTop,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_queue_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = stringResource(R.string.cd_queue),
                                    tint = if (isScrolledToQueue) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                            IconButton(
                                onClick = {
                                    onStopPlayback()
                                    onCollapse()
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_stop_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = stringResource(R.string.cd_stop),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Prominent Main Album Art
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        val artSize = (maxWidth * 0.96f).coerceIn(256.dp, 400.dp)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(
                                width = 0.75.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                            ),
                            shadowElevation = coverElevation,
                            modifier = Modifier.graphicsLayer {
                                scaleX = coverScale
                                scaleY = coverScale
                            }
                        ) {
                            AlbumArtworkImage(
                                albumArtPath = track.albumArtPath,
                                size = artSize,
                                cornerRadius = 6.dp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Track Title + Track Favourite Toggle
                    val isFavTrack = uiState.isFavoriteTrack(track.id)
                    val isFavArtist = uiState.isFavoriteArtist(track.artist)
                    val isFavAlbum = uiState.isFavoriteAlbum(track.album)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                lineHeight = MaterialTheme.typography.titleLarge.fontSize * 1.35f
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { onToggleFavoriteTrack(track.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_favorite_track_button")
                        ) {
                            Icon(
                                imageVector = if (isFavTrack) {
                                    MetalHornsIcons.Filled
                                } else {
                                    MetalHornsIcons.Outlined
                                },
                                contentDescription = stringResource(
                                    if (isFavTrack) R.string.cd_favorite_remove
                                    else R.string.cd_favorite_add
                                ),
                                tint = if (isFavTrack) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // Compact Clickable Artist & Album Links with Favourite Toggles
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onExploreArtist(track.artist) }
                                    .padding(vertical = 4.dp, horizontal = 2.dp)
                                    .testTag("now_playing_artist_link"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (hasArtistLogo) {
                                    ArtistWordmarkOrTitle(
                                        artistName = track.artist,
                                        logoPath = artistLogoPath,
                                        logoHeight = 22.dp,
                                        maxLogoWidth = 195.dp
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Explore artist ${track.artist}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = track.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Explore artist ${track.artist}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onToggleFavoriteArtist(track.artist) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_favorite_artist_button")
                            ) {
                                Icon(
                                    imageVector = if (isFavArtist) {
                                        MetalHornsIcons.Filled
                                    } else {
                                        MetalHornsIcons.Outlined
                                    },
                                    contentDescription = stringResource(
                                        if (isFavArtist) R.string.cd_favorite_remove
                                        else R.string.cd_favorite_add
                                    ),
                                    tint = if (isFavArtist) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = isMaidenTrack && activeStageShout != null,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Text(
                                text = activeStageShout.orEmpty(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onExploreAlbum(track.album) }
                                    .padding(vertical = 3.dp, horizontal = 2.dp)
                                    .testTag("now_playing_album_link"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Album,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                val albumDisplay = if (track.year > 0) {
                                    "${track.album} · ${track.year}"
                                } else {
                                    track.album
                                }
                                Text(
                                    text = albumDisplay,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Explore album ${track.album}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            IconButton(
                                onClick = { onToggleFavoriteAlbum(track.album) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_favorite_album_button")
                            ) {
                                Icon(
                                    imageVector = if (isFavAlbum) {
                                        MetalHornsIcons.Filled
                                    } else {
                                        MetalHornsIcons.Outlined
                                    },
                                    contentDescription = stringResource(
                                        if (isFavAlbum) R.string.cd_favorite_remove
                                        else R.string.cd_favorite_add
                                    ),
                                    tint = if (isFavAlbum) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Seek Scrubber
                    Slider(
                        value = displayedPositionMs.toFloat().coerceIn(0f, effectiveDuration.toFloat()),
                        onValueChange = { value ->
                            isScrubbing = true
                            scrubPositionMs = value
                        },
                        onValueChangeFinished = {
                            isScrubbing = false
                            onSeekTo(scrubPositionMs.toLong())
                        },
                        valueRange = 0f..effectiveDuration.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("now_playing_seek_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(displayedPositionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatDurationMs(effectiveDuration),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Transport Deck
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_shuffle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shuffle,
                                contentDescription = stringResource(R.string.cd_shuffle),
                                tint = if (uiState.isShuffleEnabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = onSkipPrevious,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("now_playing_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Surface(
                            onClick = onTogglePlayPause,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .size(60.dp)
                                .testTag("now_playing_play_pause_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (uiState.isPreparingTrack || uiState.transportState == TransportState.TRANSITIONING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.5.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onSkipNext,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("now_playing_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = stringResource(R.string.cd_next),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        IconButton(
                            onClick = onCycleRepeat,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_repeat_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.repeatMode == RepeatMode.ONE) {
                                    Icons.Filled.RepeatOne
                                } else {
                                    Icons.Filled.Repeat
                                },
                                contentDescription = stringResource(R.string.cd_repeat),
                                tint = if (uiState.repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Device Media Volume Deck
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.74f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(
                                onClick = onToggleMute,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("now_playing_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (uiState.isMuted || uiState.volumePercent == 0) {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    },
                                    contentDescription = stringResource(R.string.cd_mute),
                                    tint = if (uiState.isMuted) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Slider(
                                value = uiState.volumePercent.toFloat(),
                                onValueChange = { onVolumeChange(it.toInt()) },
                                valueRange = 0f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("now_playing_volume_slider")
                            )

                            Text(
                                text = "${uiState.volumePercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(38.dp)
                            )
                        }
                    }

                    if (isMaidenTrack) {
                        Spacer(modifier = Modifier.height(12.dp))
                        IronMaidenNowPlayingPanel(
                            track = track,
                            onTriggerStagePulse = { stagePulseCounter++ }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Subtle scroll-to-queue handle cue at bottom of deck
                    Surface(
                        onClick = {
                            coroutineScope.launch {
                                listState.animateScrollToItem(1)
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.62f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("scroll_to_queue_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "UP NEXT · ${uiState.queue.size} ${if (uiState.queue.size == 1) "TRACK" else "TRACKS"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.cd_queue),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Embedded Queue Section Header
            item(key = "now_playing_queue_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp)
                ) {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Up Next",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${uiState.queue.size} ${if (uiState.queue.size == 1) "TRACK" else "TRACKS"} IN QUEUE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (uiState.queue.isNotEmpty()) {
                                TextButton(
                                    onClick = onClearQueue,
                                    modifier = Modifier.testTag("now_playing_clear_queue_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteSweep,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Clear")
                                }
                            }
                            IconButton(
                                onClick = {
                                    coroutineScope.launch {
                                        listState.animateScrollToItem(0)
                                    }
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("scroll_back_to_player_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowUp,
                                    contentDescription = "Back to player",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Queue Track Rows
            itemsIndexed(
                items = uiState.queue,
                key = { index, queueTrack -> "np_queue_${queueTrack.id}_$index" }
            ) { index, queueTrack ->
                val isCurrent = index == uiState.currentQueueIndex
                val isPlayingThis = isCurrent && isPlaying

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
                    },
                    border = BorderStroke(
                        width = 0.75.dp,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPlayQueueIndex(index) }
                        .testTag("now_playing_queue_item_$index")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = String.format("%02d", index + 1),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(26.dp)
                        )

                        AlbumArtworkImage(
                            albumArtPath = queueTrack.albumArtPath,
                            size = 44.dp,
                            cornerRadius = 4.dp
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = queueTrack.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${queueTrack.artist} · ${formatDurationMs(queueTrack.durationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (isCurrent) {
                            AcousticLevelBars(
                                isPlaying = isPlayingThis,
                                barCount = 3,
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .size(width = 16.dp, height = 14.dp)
                            )
                        }

                        IconButton(
                            onClick = { onRemoveFromQueue(index) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_queue_remove_$index")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_remove_from_queue),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
