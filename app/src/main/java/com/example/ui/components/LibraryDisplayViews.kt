package com.example.ui.components

import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.sharp.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.sharp.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.sharp.QueueMusic
import androidx.compose.material.icons.automirrored.sharp.ViewList
import androidx.compose.material.icons.sharp.Album
import androidx.compose.material.icons.sharp.GridView
import androidx.compose.material.icons.sharp.Person
import androidx.compose.material.icons.sharp.PlayArrow
import androidx.compose.material.icons.sharp.Shuffle
import androidx.compose.material.icons.sharp.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.model.LibraryDisplayMode
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

data class CoverShowcaseItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val badgeText: String? = null,
    val albumArtPath: String?,
    val albumArtPaths: List<String> = listOfNotNull(albumArtPath?.takeIf(String::isNotBlank)),
    val isCurrent: Boolean,
    val isPlaying: Boolean,
    val isArtistFallback: Boolean = false,
    val artistLogoPath: String? = null,
    val canDrillDown: Boolean = false,
    val isFavorite: Boolean = false,
    val onToggleFavorite: (() -> Unit)? = null,
    val onOpenOrPlay: () -> Unit,
    val onPlay: () -> Unit,
    val onShuffleOrQueue: () -> Unit,
    val secondaryIsQueue: Boolean = false
)

@Composable
fun DisplayModeToggleRow(
    selectedMode: LibraryDisplayMode,
    onSelectMode: (LibraryDisplayMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(3.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            LibraryDisplayMode.entries.forEach { mode ->
                val selected = selectedMode == mode
                val icon: ImageVector = when (mode) {
                    LibraryDisplayMode.LIST -> Icons.AutoMirrored.Sharp.ViewList
                    LibraryDisplayMode.TILES -> Icons.Sharp.GridView
                    LibraryDisplayMode.SLIDESHOW -> Icons.Sharp.ViewCarousel
                }
                val contentDesc = when (mode) {
                    LibraryDisplayMode.LIST -> stringResource(R.string.cd_view_list)
                    LibraryDisplayMode.TILES -> stringResource(R.string.cd_view_tiles)
                    LibraryDisplayMode.SLIDESHOW -> stringResource(R.string.cd_view_slideshow)
                }

                Surface(
                    onClick = { onSelectMode(mode) },
                    shape = RoundedCornerShape(2.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = if (selected) {
                        BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f))
                    } else {
                        null
                    },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 30.dp, minHeight = 30.dp)
                        .testTag("display_mode_${mode.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = contentDesc,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .padding(horizontal = 7.dp, vertical = 5.dp)
                                .size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ResponsiveAlbumArtwork(
    albumArtPath: String?,
    isArtistFallback: Boolean = false,
    modifier: Modifier = Modifier,
    albumArtPaths: List<String> = emptyList(),
    seedKey: String = ""
) {
    val resolvedPaths = remember(albumArtPath, albumArtPaths) {
        if (albumArtPaths.isNotEmpty()) {
            albumArtPaths
        } else {
            listOfNotNull(albumArtPath?.takeIf(String::isNotBlank))
        }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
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
                alpha = 0.72f,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.2f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.65f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isArtistFallback) Icons.Sharp.Person else Icons.Sharp.Album,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CoverTileGridView(
    items: List<CoverShowcaseItem>,
    bottomPadding: Dp,
    onPlayAll: (() -> Unit)? = null,
    shuffleAllLabel: String? = null,
    onShuffleAll: (() -> Unit)? = null,
    emptyTitle: String = "No matching items found",
    emptySubtitle: String? = null,
    onClearEmptyFilter: (() -> Unit)? = null,
    gridState: LazyGridState = rememberLazyGridState(),
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) {
        ShowcaseEmptyState(
            title = emptyTitle,
            subtitle = emptySubtitle,
            onClearFilter = onClearEmptyFilter,
            modifier = modifier
        )
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (onPlayAll != null || onShuffleAll != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onPlayAll != null) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 28.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .clickable(onClick = onPlayAll)
                            .testTag("tiles_play_all_button")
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
                }
                if (onShuffleAll != null) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 28.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .clickable(onClick = onShuffleAll)
                            .testTag("tiles_shuffle_all_button")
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
                                text = shuffleAllLabel ?: "Shuffle",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 156.dp),
            state = gridState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("library_tiles_grid"),
            contentPadding = PaddingValues(top = 0.dp, bottom = bottomPadding),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(items = items, key = { it.key }) { item ->
                CoverTileCard(item = item)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverTileCard(
    item: CoverShowcaseItem
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(3.dp),
        color = if (item.isCurrent) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (item.isCurrent || item.isFavorite) 1.25.dp else 0.75.dp,
            color = when {
                item.isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                item.isFavorite -> MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(3.dp))
            .combinedClickable(
                onClick = item.onOpenOrPlay,
                onLongClick = item.onToggleFavorite?.let { toggleFav ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        toggleFav()
                    }
                }
            )
            .testTag("tile_card_${item.key.hashCode()}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            ) {
                ResponsiveAlbumArtwork(
                    albumArtPath = item.albumArtPath,
                    albumArtPaths = item.albumArtPaths,
                    seedKey = item.key,
                    isArtistFallback = item.isArtistFallback,
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle bottom scrim so overlay action badges remain crisp on bright covers
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.14f),
                                0.55f to MaterialTheme.colorScheme.background.copy(alpha = 0.0f),
                                1.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.62f)
                            )
                        )
                )

                // Active playing acoustic bars badge
                if (item.isCurrent) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.80f),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        AcousticLevelBars(
                            isPlaying = item.isPlaying,
                            barCount = 4,
                            modifier = Modifier
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                                .size(width = 16.dp, height = 12.dp)
                        )
                    }
                }

                // Compact year / track count / duration badge
                item.badgeText?.let { badge ->
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.76f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }

                // Quick Play squared button with 48dp accessible touch target
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(2.dp)
                        .minimumInteractiveComponentSize()
                        .clickable(onClick = item.onPlay)
                        .testTag("tile_play_${item.key.hashCode()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.68f)),
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 8.dp,
                        vertical = if (item.subtitle.isNotBlank()) 7.dp else 6.dp
                    )
            ) {
                if (item.isArtistFallback && !item.artistLogoPath.isNullOrBlank()) {
                    ArtistWordmarkOrTitle(
                        artistName = item.title,
                        logoPath = item.artistLogoPath,
                        logoHeight = 32.dp,
                        maxLogoWidth = 220.dp,
                        alignment = Alignment.Center,
                        textAlign = TextAlign.Center,
                        textStyle = MaterialTheme.typography.titleSmall,
                        textColor = if (item.isCurrent || item.isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                    )
                } else {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (item.isCurrent || item.isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CoverSlideshowView(
    items: List<CoverShowcaseItem>,
    bottomPadding: Dp,
    shuffleAllLabel: String? = null,
    onShuffleAll: (() -> Unit)? = null,
    emptyTitle: String = "No matching items found",
    emptySubtitle: String? = null,
    onClearEmptyFilter: (() -> Unit)? = null,
    initialPage: Int = 0,
    onPageChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) {
        ShowcaseEmptyState(
            title = emptyTitle,
            subtitle = emptySubtitle,
            onClearFilter = onClearEmptyFilter,
            modifier = modifier
        )
        return
    }

    val safeInitialPage = initialPage.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(
        initialPage = safeInitialPage,
        pageCount = { items.size }
    )
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                onPageChanged(page)
            }
    }

    LaunchedEffect(items.size) {
        if (items.isNotEmpty() && pagerState.currentPage >= items.size) {
            pagerState.scrollToPage(items.lastIndex)
        }
    }

    val activeIndex = pagerState.currentPage.coerceIn(0, items.lastIndex)
    val activeItem = items[activeIndex]

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = bottomPadding)
            .clip(RoundedCornerShape(4.dp))
            .testTag("library_slideshow_view")
    ) {
        val availableWidth = maxWidth
        val availableHeight = maxHeight
        val reservedVerticalSpace = 132.dp
        val targetCoverSize = minOf(
            availableWidth - 28.dp,
            (availableHeight - reservedVerticalSpace).coerceAtLeast(220.dp),
            460.dp
        ).coerceAtLeast(200.dp)
        val horizontalPadding = ((availableWidth - targetCoverSize) / 2f).coerceAtLeast(14.dp)

        // Atmospheric blurred ambient cover glow behind the slideshow
        BlurredArtworkBackdrop(
            albumArtPath = activeItem.albumArtPath,
            isPlaying = activeItem.isPlaying,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle dark veil to ensure crisp edge integration and high text contrast
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.42f),
                        0.5f to MaterialTheme.colorScheme.background.copy(alpha = 0.28f),
                        1.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.86f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val pagerFlingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(12)
            )
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = horizontalPadding),
                pageSpacing = 10.dp,
                beyondViewportPageCount = 2,
                flingBehavior = pagerFlingBehavior,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("slideshow_pager")
            ) { page ->
                val item = items[page]
                val haptic = LocalHapticFeedback.current
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                    .coerceIn(-1.5f, 1.5f)
                val absOffset = abs(pageOffset).coerceIn(0f, 1f)

                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = lerp(4f, 18f, 1f - absOffset).dp,
                    border = BorderStroke(
                        width = if (item.isCurrent || item.isFavorite) 1.5.dp else 0.9.dp,
                        color = when {
                            item.isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            item.isFavorite -> MaterialTheme.colorScheme.primary.copy(alpha = 0.68f)
                            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .graphicsLayer {
                            val scale = lerp(0.84f, 1.0f, 1f - absOffset)
                            scaleX = scale
                            scaleY = scale
                            alpha = lerp(0.48f, 1.0f, 1f - absOffset)
                            rotationY = (pageOffset * -14f).coerceIn(-18f, 18f)
                            cameraDistance = 14f * density
                        }
                        .clip(RoundedCornerShape(3.dp))
                        .combinedClickable(
                            onClick = {
                                if (page != pagerState.currentPage) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(page)
                                    }
                                } else {
                                    onPageChanged(page)
                                    item.onOpenOrPlay()
                                }
                            },
                            onLongClick = item.onToggleFavorite?.let { toggleFav ->
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toggleFav()
                                }
                            }
                        )
                        .testTag("slideshow_card_$page")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ResponsiveAlbumArtwork(
                            albumArtPath = item.albumArtPath,
                            albumArtPaths = item.albumArtPaths,
                            seedKey = item.key,
                            isArtistFallback = item.isArtistFallback,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (item.isCurrent) {
                            Surface(
                                shape = RoundedCornerShape(2.dp),
                                color = MaterialTheme.colorScheme.background.copy(alpha = 0.82f),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AcousticLevelBars(
                                        isPlaying = item.isPlaying,
                                        barCount = 4,
                                        modifier = Modifier.size(width = 16.dp, height = 12.dp)
                                    )
                                    Text(
                                        text = if (item.isPlaying) "PLAYING" else "ACTIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        item.badgeText?.let { badge ->
                            Surface(
                                shape = RoundedCornerShape(2.dp),
                                color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Left / Right slide navigation controls + fast finger-drag scrubber timeline
            var isScrubbing by remember { mutableStateOf(false) }
            var scrubFraction by remember { mutableFloatStateOf(0f) }
            val currentItemCount by rememberUpdatedState(items.size)

            val livePagerFraction = if (items.size <= 1) {
                1f
            } else {
                ((pagerState.currentPage + pagerState.currentPageOffsetFraction) / (items.size - 1).toFloat())
                    .coerceIn(0f, 1f)
            }
            val displayedFraction = if (isScrubbing) scrubFraction else livePagerFraction
            val displayedIndex = if (isScrubbing && items.size > 1) {
                (scrubFraction * (items.size - 1)).roundToInt().coerceIn(0, items.lastIndex)
            } else {
                activeIndex
            }
            val primaryColor = MaterialTheme.colorScheme.primary
            val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
            val trackBgColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        if (activeIndex > 0) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(
                                    page = activeIndex - 1,
                                    animationSpec = tween(durationMillis = 150)
                                )
                            }
                        }
                    },
                    enabled = activeIndex > 0,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("slideshow_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Sharp.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_previous_slide),
                        tint = if (activeIndex > 0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
                        },
                        modifier = Modifier.size(28.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val quickInitial = items.getOrNull(displayedIndex)?.title
                        ?.firstOrNull { it.isLetterOrDigit() }
                        ?.uppercaseChar()
                    val counterText = buildString {
                        append((displayedIndex + 1).toString().padStart(2, '0'))
                        append(" / ")
                        append(items.size.toString().padStart(2, '0'))
                        if (isScrubbing && quickInitial != null) {
                            append("  ·  ")
                            append(quickInitial)
                        }
                    }
                    Text(
                        text = counterText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isScrubbing) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Interactive fast-scrub timeline (tap or drag finger side-to-side)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .pointerInput(Unit) {
                                fun scrubToX(xPos: Float) {
                                    val count = currentItemCount
                                    if (count <= 1 || size.width <= 0) return
                                    val edgePadPx = 6.dp.toPx()
                                    val usableWidth = (size.width - edgePadPx * 2f).coerceAtLeast(1f)
                                    val fraction = ((xPos - edgePadPx) / usableWidth).coerceIn(0f, 1f)
                                    scrubFraction = fraction
                                    val targetPage = (fraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
                                    if (targetPage != pagerState.currentPage) {
                                        coroutineScope.launch {
                                            pagerState.scrollToPage(targetPage)
                                        }
                                    }
                                }

                                detectTapGestures { offset ->
                                    scrubToX(offset.x)
                                }
                            }
                            .pointerInput(Unit) {
                                fun scrubToX(xPos: Float) {
                                    val count = currentItemCount
                                    if (count <= 1 || size.width <= 0) return
                                    val edgePadPx = 6.dp.toPx()
                                    val usableWidth = (size.width - edgePadPx * 2f).coerceAtLeast(1f)
                                    val fraction = ((xPos - edgePadPx) / usableWidth).coerceIn(0f, 1f)
                                    scrubFraction = fraction
                                    val targetPage = (fraction * (count - 1)).roundToInt().coerceIn(0, count - 1)
                                    if (targetPage != pagerState.currentPage) {
                                        coroutineScope.launch {
                                            pagerState.scrollToPage(targetPage)
                                        }
                                    }
                                }

                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        isScrubbing = true
                                        scrubToX(offset.x)
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        scrubToX(change.position.x)
                                    },
                                    onDragEnd = {
                                        isScrubbing = false
                                    },
                                    onDragCancel = {
                                        isScrubbing = false
                                    }
                                )
                            }
                            .testTag("slideshow_timeline_scrubber"),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val edgePad = 6.dp.toPx()
                            val trackWidth = (size.width - edgePad * 2f).coerceAtLeast(1f)
                            val centerY = size.height / 2f
                            val trackHeight = if (isScrubbing) 5.dp.toPx() else 3.5.dp.toPx()
                            val trackRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())

                            // Background track
                            drawRoundRect(
                                color = trackBgColor,
                                topLeft = Offset(edgePad, centerY - trackHeight / 2f),
                                size = Size(trackWidth, trackHeight),
                                cornerRadius = trackRadius
                            )

                            // Active filled track
                            val activeWidth = (trackWidth * displayedFraction).coerceIn(0f, trackWidth)
                            drawRoundRect(
                                color = primaryColor,
                                topLeft = Offset(edgePad, centerY - trackHeight / 2f),
                                size = Size(activeWidth, trackHeight),
                                cornerRadius = trackRadius
                            )

                            // Squared centered scrub handle
                            val thumbX = edgePad + activeWidth
                            val thumbW = if (isScrubbing) 10.dp.toPx() else 6.dp.toPx()
                            val thumbH = if (isScrubbing) 18.dp.toPx() else 13.dp.toPx()

                            if (isScrubbing) {
                                drawRoundRect(
                                    color = primaryColor.copy(alpha = 0.28f),
                                    topLeft = Offset(
                                        thumbX - thumbW / 2f - 4.dp.toPx(),
                                        centerY - thumbH / 2f - 4.dp.toPx()
                                    ),
                                    size = Size(thumbW + 8.dp.toPx(), thumbH + 8.dp.toPx()),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                )
                            }

                            drawRoundRect(
                                color = primaryColor,
                                topLeft = Offset(thumbX - thumbW / 2f, centerY - thumbH / 2f),
                                size = Size(thumbW, thumbH),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )

                            // Subtle center notch inside the squared handle
                            drawRoundRect(
                                color = onPrimaryColor.copy(alpha = 0.85f),
                                topLeft = Offset(thumbX - 1.dp.toPx(), centerY - thumbH * 0.26f),
                                size = Size(2.dp.toPx(), thumbH * 0.52f),
                                cornerRadius = CornerRadius(0.5.dp.toPx(), 0.5.dp.toPx())
                            )
                        }
                    }
                }

                IconButton(
                    onClick = {
                        if (activeIndex < items.lastIndex) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(
                                    page = activeIndex + 1,
                                    animationSpec = tween(durationMillis = 150)
                                )
                            }
                        }
                    },
                    enabled = activeIndex < items.lastIndex,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("slideshow_next_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Sharp.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.cd_next_slide),
                        tint = if (activeIndex < items.lastIndex) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
                        },
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Active cover title & subtitle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (activeItem.isArtistFallback && !activeItem.artistLogoPath.isNullOrBlank()) {
                    ArtistWordmarkOrTitle(
                        artistName = activeItem.title,
                        logoPath = activeItem.artistLogoPath,
                        logoHeight = 52.dp,
                        maxLogoWidth = 340.dp,
                        alignment = Alignment.Center,
                        textAlign = TextAlign.Center,
                        textStyle = MaterialTheme.typography.titleLarge,
                        textColor = if (activeItem.isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                    )
                } else {
                    Text(
                        text = activeItem.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = if (activeItem.isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (activeItem.subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = activeItem.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Single compact row: Play · Shuffle/Queue · Shuffle All
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 380.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 28.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .clickable(onClick = activeItem.onPlay)
                        .testTag("slideshow_play_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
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
                            text = "Play",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(3.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.9f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 28.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .clickable(onClick = activeItem.onShuffleOrQueue)
                        .testTag("slideshow_secondary_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (activeItem.secondaryIsQueue) {
                                Icons.AutoMirrored.Sharp.QueueMusic
                            } else {
                                Icons.Sharp.Shuffle
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (activeItem.secondaryIsQueue) "Queue" else "Shuffle",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (onShuffleAll != null) {
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 28.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .clickable(onClick = onShuffleAll)
                            .testTag("slideshow_shuffle_all_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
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
                                text = "Shuffle All",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowcaseEmptyState(
    title: String,
    subtitle: String?,
    onClearFilter: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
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
