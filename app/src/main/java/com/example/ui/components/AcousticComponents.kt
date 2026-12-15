package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.QueueMusic
import androidx.compose.material.icons.sharp.Pause
import androidx.compose.material.icons.sharp.PlayArrow
import androidx.compose.material.icons.sharp.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.LocalTrack
import com.example.model.TransportState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

fun collectDistinctAlbumCoverPaths(tracks: List<LocalTrack>): List<String> {
    val byAlbum = LinkedHashMap<String, String>()
    tracks.forEach { track ->
        val art = track.albumArtPath?.takeIf(String::isNotBlank) ?: return@forEach
        val albumKey = "${track.artist.trim().lowercase()}::${track.album.trim().lowercase()}"
        if (!byAlbum.containsKey(albumKey)) {
            byAlbum[albumKey] = art
        }
    }
    return byAlbum.values.distinct()
}

private val CoverScrollEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun CyclingArtworkLayers(
    coverPaths: List<String>,
    seedKey: String = "",
    contentDescription: String,
    modifier: Modifier = Modifier,
    fallbackContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    val distinctPaths = remember(coverPaths) {
        coverPaths.mapNotNull { it.takeIf(String::isNotBlank) }.distinct()
    }

    if (distinctPaths.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            fallbackContent()
        }
        return
    }

    if (distinctPaths.size == 1) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(File(distinctPaths[0]))
                .crossfade(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            fallback = painterResource(R.drawable.img_album_fallback_1797030734400),
            error = painterResource(R.drawable.img_album_fallback_1797030734400),
            modifier = modifier
        )
        return
    }

    val initialIndex = remember(distinctPaths, seedKey) {
        val seed = (seedKey.hashCode().toLong() * 31L) xor distinctPaths.size.toLong()
        Random(seed).nextInt(distinctPaths.size)
    }

    var slotAPath by remember(distinctPaths) { mutableStateOf(distinctPaths[initialIndex]) }
    var slotBPath by remember(distinctPaths) { mutableStateOf<String?>(null) }
    var slotALoaded by remember(distinctPaths) { mutableStateOf(true) }
    var slotBLoaded by remember(distinctPaths) { mutableStateOf(false) }
    var frontIsB by remember(distinctPaths) { mutableStateOf(false) }
    val scrollProgress = remember(distinctPaths) { Animatable(1f) }

    LaunchedEffect(distinctPaths, seedKey) {
        val rng = Random((seedKey.hashCode().toLong() * 131L) xor System.nanoTime())
        // Stagger initial scroll so neighboring tiles glide at organic, unsynchronized rhythms
        delay(rng.nextLong(1000L, 3400L))

        val bag = mutableListOf<String>()
        while (true) {
            val activePath = if (frontIsB) slotBPath ?: slotAPath else slotAPath
            if (bag.isEmpty()) {
                bag.addAll(distinctPaths.shuffled(rng))
                if (bag.size > 1 && bag.first() == activePath) {
                    val swapIdx = rng.nextInt(1, bag.size)
                    val tmp = bag[0]
                    bag[0] = bag[swapIdx]
                    bag[swapIdx] = tmp
                }
            }
            val nextPath = bag.removeAt(0)
            if (nextPath != activePath) {
                if (!frontIsB) {
                    // Preload next cover into hidden Slot B while Slot A stays visible
                    if (slotBPath == nextPath) {
                        slotBLoaded = true
                    } else {
                        slotBLoaded = false
                        slotBPath = nextPath
                    }
                    val ready = withTimeoutOrNull(3000L) {
                        snapshotFlow { slotBLoaded }.first { it }
                    } == true
                    if (ready) {
                        scrollProgress.snapTo(0f)
                        frontIsB = true
                        scrollProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 740, easing = CoverScrollEasing)
                        )
                    }
                } else {
                    // Preload next cover into hidden Slot A while Slot B stays visible
                    if (slotAPath == nextPath) {
                        slotALoaded = true
                    } else {
                        slotALoaded = false
                        slotAPath = nextPath
                    }
                    val ready = withTimeoutOrNull(3000L) {
                        snapshotFlow { slotALoaded }.first { it }
                    } == true
                    if (ready) {
                        scrollProgress.snapTo(0f)
                        frontIsB = false
                        scrollProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 740, easing = CoverScrollEasing)
                        )
                    }
                }
            }
            delay(rng.nextLong(2600L, 4800L))
        }
    }

    Box(modifier = modifier.clipToBounds()) {
        val p = scrollProgress.value

        // Slot A
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(File(slotAPath))
                .crossfade(false)
                .build(),
            contentDescription = if (!frontIsB) contentDescription else null,
            contentScale = ContentScale.Crop,
            fallback = painterResource(R.drawable.img_album_fallback_1797030734400),
            error = painterResource(R.drawable.img_album_fallback_1797030734400),
            onSuccess = { slotALoaded = true },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(if (!frontIsB) 1f else 0f)
                .graphicsLayer {
                    if (!frontIsB) {
                        // Incoming / Active on top
                        translationX = size.width * (1f - p)
                        val scale = 1.05f - 0.05f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f
                    } else if (p < 1f) {
                        // Outgoing receding with smooth parallax depth
                        translationX = -size.width * 0.36f * p
                        val scale = 1f - 0.06f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.32f * p
                    } else {
                        // Resting hidden behind Slot B while preloading next cover
                        translationX = 0f
                        scaleX = 1f
                        scaleY = 1f
                        alpha = 0f
                    }
                }
        )

        // Slot B
        slotBPath?.let { pathB ->
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(pathB))
                    .crossfade(false)
                    .build(),
                contentDescription = if (frontIsB) contentDescription else null,
                contentScale = ContentScale.Crop,
                fallback = painterResource(R.drawable.img_album_fallback_1797030734400),
                error = painterResource(R.drawable.img_album_fallback_1797030734400),
                onSuccess = { slotBLoaded = true },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (frontIsB) 1f else 0f)
                    .graphicsLayer {
                        if (frontIsB) {
                            // Incoming / Active on top
                            translationX = size.width * (1f - p)
                            val scale = 1.05f - 0.05f * p
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f
                        } else if (p < 1f) {
                            // Outgoing receding with smooth parallax depth
                            translationX = -size.width * 0.36f * p
                            val scale = 1f - 0.06f * p
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - 0.32f * p
                        } else {
                            // Resting hidden behind Slot A while preloading next cover
                            translationX = 0f
                            scaleX = 1f
                            scaleY = 1f
                            alpha = 0f
                        }
                    }
            )
        }

        // Subtle moving leading-edge shadow during active cover scroll
        if (p > 0.01f && p < 0.99f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f)
                    .graphicsLayer {
                        translationX = size.width * (1f - p) - 14.dp.toPx()
                    }
            ) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.42f * (1f - p * 0.4f))
                                )
                            )
                        )
                )
            }
        }
    }
}

@Composable
fun AlbumArtworkImage(
    albumArtPath: String?,
    size: Dp,
    cornerRadius: Dp = 2.dp,
    modifier: Modifier = Modifier,
    albumArtPaths: List<String> = emptyList(),
    seedKey: String = ""
) {
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedPaths = remember(albumArtPath, albumArtPaths) {
        if (albumArtPaths.isNotEmpty()) {
            albumArtPaths
        } else {
            listOfNotNull(albumArtPath?.takeIf(String::isNotBlank))
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        CyclingArtworkLayers(
            coverPaths = resolvedPaths,
            seedKey = seedKey,
            contentDescription = stringResource(R.string.cd_album_art),
            modifier = Modifier.fillMaxSize()
        ) {
            Image(
                painter = painterResource(R.drawable.img_album_fallback_1797030734400),
                contentDescription = stringResource(R.string.cd_album_art),
                contentScale = ContentScale.Crop,
                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun AcousticLevelBars(
    isPlaying: Boolean,
    barCount: Int = 4,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    idleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "acoustic_bars")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "acoustic_phase"
    )

    Canvas(modifier = modifier) {
        val spacing = size.width * 0.14f
        val barWidth = ((size.width - spacing * (barCount - 1)) / barCount).coerceAtLeast(2f)
        for (i in 0 until barCount) {
            val fraction = if (isPlaying) {
                val wave = sin(phase + i * 1.15f)
                0.28f + 0.72f * ((wave + 1f) / 2f)
            } else {
                0.22f + (i % 2) * 0.12f
            }
            val barHeight = (size.height * fraction).coerceAtLeast(barWidth)
            val left = i * (barWidth + spacing)
            val top = size.height - barHeight
            drawRoundRect(
                color = if (isPlaying) activeColor else idleColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun MiniPlayerBar(
    track: LocalTrack,
    artistLogoPath: String? = null,
    transportState: TransportState,
    positionMs: Long,
    durationMs: Long,
    onExpand: () -> Unit,
    onOpenQueue: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPlaying = transportState == TransportState.PLAYING
    val progress = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val density = LocalDensity.current
    val openThresholdPx = with(density) { 32.dp.toPx() }
    val immediateOpenThresholdPx = with(density) { 78.dp.toPx() }
    val maxLiftPx = with(density) { 96.dp.toPx() }
    val flickDeltaThresholdPx = with(density) { 8.dp.toPx() }
    val flickMinDragPx = with(density) { 10.dp.toPx() }

    val coroutineScope = rememberCoroutineScope()
    val currentOnExpand by rememberUpdatedState(onExpand)
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var snapBackJob by remember { mutableStateOf<Job?>(null) }

    val pullProgress = (-dragOffsetPx / openThresholdPx).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.0f),
                    0.25f to MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                    1.0f to MaterialTheme.colorScheme.background
                )
            )
            .pointerInput(openThresholdPx, immediateOpenThresholdPx, maxLiftPx) {
                var lastDragAmount = 0f
                var expandedThisGesture = false

                fun animateSnapBack() {
                    val startValue = dragOffsetPx
                    if (startValue == 0f) return
                    snapBackJob?.cancel()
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

                detectVerticalDragGestures(
                    onDragStart = {
                        snapBackJob?.cancel()
                        dragOffsetPx = 0f
                        lastDragAmount = 0f
                        expandedThisGesture = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (expandedThisGesture) return@detectVerticalDragGestures
                        val nextOffset = (dragOffsetPx + dragAmount).coerceIn(-maxLiftPx, 0f)
                        if (nextOffset < 0f || dragOffsetPx < 0f) {
                            change.consume()
                            dragOffsetPx = nextOffset
                            lastDragAmount = dragAmount
                            if (dragOffsetPx <= -immediateOpenThresholdPx) {
                                expandedThisGesture = true
                                dragOffsetPx = 0f
                                currentOnExpand()
                            }
                        }
                    },
                    onDragEnd = {
                        if (expandedThisGesture) return@detectVerticalDragGestures
                        val shouldExpand = dragOffsetPx <= -openThresholdPx ||
                            (dragOffsetPx <= -flickMinDragPx && lastDragAmount <= -flickDeltaThresholdPx)
                        if (shouldExpand) {
                            expandedThisGesture = true
                            dragOffsetPx = 0f
                            currentOnExpand()
                        } else {
                            animateSnapBack()
                        }
                    },
                    onDragCancel = {
                        if (!expandedThisGesture) {
                            animateSnapBack()
                        }
                    }
                )
            }
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(3.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(
                width = if (isPlaying) 1.25.dp else 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = if (isPlaying) 0.52f else 0.30f),
                        MaterialTheme.colorScheme.primary.copy(alpha = if (isPlaying) 0.22f else 0.12f)
                    )
                )
            ),
            shadowElevation = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = dragOffsetPx * 0.55f
                }
                .clip(RoundedCornerShape(3.dp))
                .clickable(onClick = onExpand)
                .testTag("mini_player_bar")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.surfaceContainerHighest,
                                MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 5.dp)
                        .size(width = 28.dp, height = 3.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(
                            if (pullProgress >= 1f) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
                            }
                        )
                        .testTag("mini_player_drag_handle")
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                    ) {
                        AlbumArtworkImage(
                            albumArtPath = track.albumArtPath,
                            size = 50.dp,
                            cornerRadius = 2.dp
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(
                                        if (isPlaying) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                            )
                            if (!artistLogoPath.isNullOrBlank()) {
                                ArtistWordmarkOrTitle(
                                    artistName = track.artist,
                                    logoPath = artistLogoPath,
                                    logoHeight = 20.dp,
                                    maxLogoWidth = 140.dp
                                )
                                if (track.album.isNotBlank() && track.album != "Local Library") {
                                    Text(
                                        text = "· ${track.album}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Text(
                                    text = if (track.album.isNotBlank() && track.album != "Local Library") {
                                        "${track.artist} · ${track.album}"
                                    } else {
                                        track.artist
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onOpenQueue,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("mini_queue_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Sharp.QueueMusic,
                            contentDescription = stringResource(R.string.cd_queue),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("mini_play_pause_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            onClick = onTogglePlayPause,
                            shape = RoundedCornerShape(3.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.primary,
                            border = BorderStroke(
                                width = 0.9.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Sharp.Pause else Icons.Sharp.PlayArrow,
                                    contentDescription = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onSkipNext,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("mini_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Sharp.SkipNext,
                            contentDescription = stringResource(R.string.cd_next),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.background.copy(alpha = 0.65f)
                )
            }
        }
    }
}
