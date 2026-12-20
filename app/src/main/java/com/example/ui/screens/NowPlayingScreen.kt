package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.sharp.QueueMusic
import androidx.compose.material.icons.automirrored.sharp.VolumeOff
import androidx.compose.material.icons.automirrored.sharp.VolumeUp
import androidx.compose.material.icons.sharp.Cast
import androidx.compose.material.icons.sharp.CastConnected
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.DeleteSweep
import androidx.compose.material.icons.sharp.KeyboardArrowDown
import androidx.compose.material.icons.sharp.KeyboardArrowUp
import androidx.compose.material.icons.sharp.Pause
import androidx.compose.material.icons.sharp.PlayArrow
import androidx.compose.material.icons.sharp.Repeat
import androidx.compose.material.icons.sharp.RepeatOne
import androidx.compose.material.icons.sharp.Shuffle
import androidx.compose.material.icons.sharp.SkipNext
import androidx.compose.material.icons.sharp.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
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
import com.example.ui.components.hasArtistWordmark
import com.example.ui.components.isIronMaidenArtist
import com.example.ui.components.resolveArtistLogoPath
import com.example.viewmodel.PlayerUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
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
    onOpenSonosCast: () -> Unit,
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

    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 112.dp.toPx() }
    val flingMinDragPx = with(density) { 24.dp.toPx() }
    val flingVelocityThresholdPx = with(density) { 620.dp.toPx() }

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var isDismissing by remember { mutableStateOf(false) }
    var snapBackJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(uiState.isNowPlayingExpanded) {
        if (uiState.isNowPlayingExpanded) {
            snapBackJob?.cancel()
            dragOffsetPx = 0f
            isDismissing = false
        }
    }

    val pullDownNestedScrollConnection = remember(listState, dismissThresholdPx, flingMinDragPx, flingVelocityThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isDismissing || isScrubbing) return Offset.Zero
                // If already pulled down and user drags back up, retract the sheet first
                if (source == NestedScrollSource.UserInput && dragOffsetPx > 0f && available.y < 0f) {
                    snapBackJob?.cancel()
                    val previous = dragOffsetPx
                    dragOffsetPx = (dragOffsetPx + available.y).coerceAtLeast(0f)
                    val consumedY = dragOffsetPx - previous
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (isDismissing || isScrubbing) return Offset.Zero
                // Only pull down when at the very top of the scroll container and user drags downward
                if (
                    source == NestedScrollSource.UserInput &&
                    available.y > 0f &&
                    !listState.canScrollBackward
                ) {
                    snapBackJob?.cancel()
                    dragOffsetPx = (dragOffsetPx + available.y).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragOffsetPx <= 0f || isDismissing) return Velocity.Zero

                val shouldDismiss = dragOffsetPx >= dismissThresholdPx ||
                    (dragOffsetPx >= flingMinDragPx && available.y >= flingVelocityThresholdPx)

                if (shouldDismiss) {
                    isDismissing = true
                    onCollapse()
                } else {
                    snapBackJob?.cancel()
                    val startValue = dragOffsetPx
                    snapBackJob = coroutineScope.launch {
                        animate(
                            initialValue = startValue,
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) { value, _ ->
                            dragOffsetPx = value
                        }
                    }
                }
                return available
            }
        }
    }

    val dragProgress = (dragOffsetPx / dismissThresholdPx).coerceIn(0f, 1f)
    val sheetCornerRadius = (24f * dragProgress).dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetPx
            }
            .then(
                if (dragOffsetPx > 0.5f) {
                    Modifier.clip(RoundedCornerShape(topStart = sheetCornerRadius, topEnd = sheetCornerRadius))
                } else {
                    Modifier.clipToBounds()
                }
            )
            .nestedScroll(pullDownNestedScrollConnection)
            .testTag("now_playing_root_container")
    ) {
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
                .widthIn(max = 580.dp)
                .align(Alignment.TopCenter)
                .testTag("now_playing_scroll_container"),
            contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // Main Now Playing Deck
            item(key = "now_playing_deck") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Subtle swipe-down grab handle
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp, bottom = 2.dp)
                            .size(width = 36.dp, height = 3.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(
                                if (dragProgress >= 1f) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                                }
                            )
                            .testTag("now_playing_drag_handle")
                    )

                    val isFavTrack = uiState.isFavoriteTrack(track.id)
                    val isFavArtist = uiState.isFavoriteArtist(track.artist)
                    val isFavAlbum = uiState.isFavoriteAlbum(track.album)
                    val haptic = LocalHapticFeedback.current

                    // Clean Top Header: collapse chevron + big centered band logo (no track count / format clutter)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    ) {
                        IconButton(
                            onClick = onCollapse,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .minimumInteractiveComponentSize()
                                .testTag("collapse_now_playing_button")
                        ) {
                            Icon(
                                imageVector = Icons.Sharp.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.cd_close),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        if (hasArtistLogo) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.Center)
                                    .padding(start = 48.dp, end = 48.dp, top = 2.dp, bottom = 4.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .combinedClickable(
                                        onClick = { onExploreArtist(track.artist) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onToggleFavoriteArtist(track.artist)
                                        }
                                    )
                                    .testTag("now_playing_top_artist_logo"),
                                contentAlignment = Alignment.Center
                            ) {
                                ArtistWordmarkOrTitle(
                                    artistName = track.artist,
                                    logoPath = artistLogoPath,
                                    logoHeight = 68.dp,
                                    maxLogoWidth = 420.dp,
                                    alignment = Alignment.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        IconButton(
                            onClick = onOpenSonosCast,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_sonos_cast_button")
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
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    // Maximized Full-Width Unobstructed Album Art
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val artSize = maxWidth.coerceIn(300.dp, 540.dp)
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            border = BorderStroke(
                                width = if (isFavTrack) 1.5.dp else 0.75.dp,
                                color = if (isFavTrack) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                }
                            ),
                            shadowElevation = coverElevation,
                            modifier = Modifier
                                .size(artSize)
                                .graphicsLayer {
                                    scaleX = coverScale
                                    scaleY = coverScale
                                }
                                .clip(RoundedCornerShape(3.dp))
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleFavoriteTrack(track.id)
                                    }
                                )
                                .testTag("now_playing_cover_art")
                        ) {
                            AlbumArtworkImage(
                                albumArtPath = track.albumArtPath,
                                size = artSize,
                                cornerRadius = 3.dp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Track Title (long-press to add/remove track favourite)
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleLarge.copy(
                            lineHeight = MaterialTheme.typography.titleLarge.fontSize * 1.25f
                        ),
                        color = if (isFavTrack) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onToggleFavoriteTrack(track.id)
                                }
                            )
                            .padding(vertical = 2.dp)
                            .testTag("now_playing_track_title")
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Single organized row: Artist · Album (Year) — tap to explore, long-press to favourite
                    val albumDisplay = if (track.year > 0) {
                        "${track.album} (${track.year})"
                    } else {
                        track.album
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isFavArtist) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(2.dp))
                                .combinedClickable(
                                    onClick = { onExploreArtist(track.artist) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onToggleFavoriteArtist(track.artist)
                                    }
                                )
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                                .testTag("now_playing_artist_link")
                        )

                        if (albumDisplay.isNotBlank() && albumDisplay != "Local Library") {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            )

                            Text(
                                text = albumDisplay,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isFavAlbum) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(2.dp))
                                    .combinedClickable(
                                        onClick = { onExploreAlbum(track.album) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onToggleFavoriteAlbum(track.album)
                                        }
                                    )
                                    .padding(horizontal = 4.dp, vertical = 3.dp)
                                    .testTag("now_playing_album_link")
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
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Narrower, slim Seek Scrubber with centered glowing thumb
                    val primaryAccent = MaterialTheme.colorScheme.primary
                    val inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
                    val seekFraction = (displayedPositionMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                    ) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 24.dp) {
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
                                thumb = {
                                    Box(
                                        modifier = Modifier.size(22.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        // Soft radial glow halo
                                        Box(
                                            modifier = Modifier
                                                .size(if (isScrubbing) 22.dp else 19.dp)
                                                .background(
                                                    brush = Brush.radialGradient(
                                                        0.0f to primaryAccent.copy(alpha = if (isScrubbing) 0.70f else 0.50f),
                                                        0.55f to primaryAccent.copy(alpha = if (isScrubbing) 0.28f else 0.18f),
                                                        1.0f to Color.Transparent
                                                    ),
                                                    shape = CircleShape
                                                )
                                        )
                                        // Crisp centered thumb dot
                                        Box(
                                            modifier = Modifier
                                                .size(if (isScrubbing) 12.dp else 10.dp)
                                                .background(
                                                    color = primaryAccent,
                                                    shape = CircleShape
                                                )
                                        )
                                    }
                                },
                                track = {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(22.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        // Inactive track
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.5.dp)
                                                .clip(CircleShape)
                                                .background(inactiveTrackColor)
                                        )
                                        // Subtle glow behind active progress
                                        if (seekFraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(seekFraction)
                                                    .height(7.dp)
                                                    .clip(CircleShape)
                                                    .background(primaryAccent.copy(alpha = 0.24f))
                                            )
                                            // Crisp active track
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(seekFraction)
                                                    .height(3.5.dp)
                                                    .clip(CircleShape)
                                                    .background(primaryAccent)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(24.dp)
                                    .testTag("now_playing_seek_slider")
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDurationMs(displayedPositionMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatDurationMs(effectiveDuration),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Transport Deck
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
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
                                imageVector = Icons.Sharp.Shuffle,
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
                                imageVector = Icons.Sharp.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Surface(
                            onClick = onTogglePlayPause,
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
                            contentColor = MaterialTheme.colorScheme.primary,
                            border = BorderStroke(
                                width = 1.1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.68f)
                            ),
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .size(58.dp)
                                .testTag("now_playing_play_pause_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (uiState.isPreparingTrack || uiState.transportState == TransportState.TRANSITIONING) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Sharp.Pause else Icons.Sharp.PlayArrow,
                                        contentDescription = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                                        tint = MaterialTheme.colorScheme.primary,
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
                                imageVector = Icons.Sharp.SkipNext,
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
                                    Icons.Sharp.RepeatOne
                                } else {
                                    Icons.Sharp.Repeat
                                },
                                contentDescription = stringResource(R.string.cd_repeat),
                                tint = if (uiState.repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Subtle Active Sonos / Hybrid S1+S2 Output Pill
                    uiState.activeSonosSummaryLabel?.let { outputLabel ->
                        Surface(
                            onClick = onOpenSonosCast,
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_sonos_status_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Sharp.CastConnected,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = outputLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Device / Sonos Master Volume Controls (transparent, floating over backdrop)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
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
                                    Icons.AutoMirrored.Sharp.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Sharp.VolumeUp
                                },
                                contentDescription = stringResource(R.string.cd_mute),
                                tint = if (uiState.isMuted || uiState.volumePercent == 0) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }

                        Slider(
                            value = uiState.volumePercent.toFloat(),
                            onValueChange = { onVolumeChange(it.toInt()) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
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

                    if (isMaidenTrack) {
                        Spacer(modifier = Modifier.height(12.dp))
                        IronMaidenNowPlayingPanel(
                            track = track,
                            onTriggerStagePulse = { stagePulseCounter++ },
                            modifier = Modifier.padding(horizontal = 16.dp)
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
                        shape = RoundedCornerShape(3.dp),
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
                                imageVector = Icons.AutoMirrored.Sharp.QueueMusic,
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
                                imageVector = Icons.Sharp.KeyboardArrowDown,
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
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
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
                                    shape = RoundedCornerShape(3.dp),
                                    modifier = Modifier.testTag("now_playing_clear_queue_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Sharp.DeleteSweep,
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
                                    imageVector = Icons.Sharp.KeyboardArrowUp,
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
                val isFirst = index == 0
                val isLast = index == uiState.queue.lastIndex
                val itemShape = RoundedCornerShape(
                    topStart = if (isFirst) 3.dp else 0.dp,
                    topEnd = if (isFirst) 3.dp else 0.dp,
                    bottomStart = if (isLast) 3.dp else 0.dp,
                    bottomEnd = if (isLast) 3.dp else 0.dp
                )

                Surface(
                    shape = itemShape,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f)
                    },
                    border = BorderStroke(
                        width = if (isCurrent) 1.dp else 0.5.dp,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(itemShape)
                        .clickable { onPlayQueueIndex(index) }
                        .testTag("now_playing_queue_item_$index")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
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
                            cornerRadius = 2.dp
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
                                imageVector = Icons.Sharp.Close,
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
