package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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

data class CoverShowcaseItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val badgeText: String? = null,
    val albumArtPath: String?,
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
        shape = RoundedCornerShape(10.dp),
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
                    LibraryDisplayMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                    LibraryDisplayMode.TILES -> Icons.Filled.GridView
                    LibraryDisplayMode.SLIDESHOW -> Icons.Filled.ViewCarousel
                }
                val contentDesc = when (mode) {
                    LibraryDisplayMode.LIST -> stringResource(R.string.cd_view_list)
                    LibraryDisplayMode.TILES -> stringResource(R.string.cd_view_tiles)
                    LibraryDisplayMode.SLIDESHOW -> stringResource(R.string.cd_view_slideshow)
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerLow
                        )
                        .clickable { onSelectMode(mode) }
                        .testTag("display_mode_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDesc,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ResponsiveAlbumArtwork(
    albumArtPath: String?,
    isArtistFallback: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        if (!albumArtPath.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(albumArtPath))
                    .crossfade(true)
                    .build(),
                contentDescription = stringResource(R.string.cd_album_art),
                contentScale = ContentScale.Crop,
                fallback = painterResource(R.drawable.img_album_fallback_1797030734400),
                error = painterResource(R.drawable.img_album_fallback_1797030734400),
                modifier = Modifier.fillMaxSize()
            )
        } else {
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
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isArtistFallback) Icons.Filled.Person else Icons.Filled.Album,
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

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        state = gridState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("library_tiles_grid"),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onPlayAll != null || onShuffleAll != null) {
            item(
                key = "tiles_quick_actions",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onPlayAll != null) {
                        Button(
                            onClick = onPlayAll,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minWidth = 1.dp, minHeight = 36.dp)
                                .testTag("tiles_play_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Play All",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    if (onShuffleAll != null) {
                        OutlinedButton(
                            onClick = onShuffleAll,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minWidth = 1.dp, minHeight = 36.dp)
                                .testTag("tiles_shuffle_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shuffle,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = shuffleAllLabel ?: "Shuffle",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }

        items(items = items, key = { it.key }) { item ->
            CoverTileCard(item = item)
        }
    }
}

@Composable
private fun CoverTileCard(
    item: CoverShowcaseItem
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (item.isCurrent) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = if (item.isCurrent) 1.25.dp else 0.75.dp,
            color = if (item.isCurrent) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = item.onOpenOrPlay)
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
                    isArtistFallback = item.isArtistFallback,
                    modifier = Modifier.fillMaxSize()
                )

                // Subtle bottom scrim so overlay action pills remain crisp on bright covers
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
                        shape = RoundedCornerShape(8.dp),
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

                // Compact year / track count / duration pill
                item.badgeText?.let { badge ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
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

                // Favourite toggle button at bottom-start with 48dp accessible touch target
                item.onToggleFavorite?.let { toggleFav ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(2.dp)
                            .minimumInteractiveComponentSize()
                            .clickable(onClick = toggleFav)
                            .testTag("tile_favorite_${item.key.hashCode()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.76f),
                            border = BorderStroke(
                                width = 0.75.dp,
                                color = if (item.isFavorite) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                }
                            ),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (item.isFavorite) {
                                        MetalHornsIcons.Filled
                                    } else {
                                        MetalHornsIcons.Outlined
                                    },
                                    contentDescription = stringResource(
                                        if (item.isFavorite) R.string.cd_favorite_remove
                                        else R.string.cd_favorite_add
                                    ),
                                    tint = if (item.isFavorite) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }

                // Quick Play circular button with 48dp accessible touch target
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
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                if (item.isArtistFallback && !item.artistLogoPath.isNullOrBlank()) {
                    ArtistWordmarkOrTitle(
                        artistName = item.title,
                        logoPath = item.artistLogoPath,
                        logoHeight = 18.dp,
                        maxLogoWidth = 148.dp,
                        textStyle = MaterialTheme.typography.titleSmall,
                        textColor = if (item.isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                } else {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (item.isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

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
            .clip(RoundedCornerShape(18.dp))
            .testTag("library_slideshow_view")
    ) {
        val availableWidth = maxWidth
        val availableHeight = maxHeight
        val reservedVerticalSpace = if (onShuffleAll != null) 236.dp else 196.dp
        val targetCoverSize = minOf(
            availableWidth - 76.dp,
            (availableHeight - reservedVerticalSpace).coerceAtLeast(168.dp),
            340.dp
        ).coerceAtLeast(156.dp)
        val horizontalPadding = ((availableWidth - targetCoverSize) / 2f).coerceAtLeast(24.dp)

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
                .padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = horizontalPadding),
                pageSpacing = 14.dp,
                beyondViewportPageCount = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("slideshow_pager")
            ) { page ->
                val item = items[page]
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                    .coerceIn(-1.5f, 1.5f)
                val absOffset = abs(pageOffset).coerceIn(0f, 1f)

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = lerp(4f, 18f, 1f - absOffset).dp,
                    border = BorderStroke(
                        width = if (item.isCurrent) 1.5.dp else 0.9.dp,
                        color = if (item.isCurrent) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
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
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            if (page != pagerState.currentPage) {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(page)
                                }
                            } else {
                                onPageChanged(page)
                                item.onOpenOrPlay()
                            }
                        }
                        .testTag("slideshow_card_$page")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ResponsiveAlbumArtwork(
                            albumArtPath = item.albumArtPath,
                            isArtistFallback = item.isArtistFallback,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (item.isCurrent) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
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
                                shape = RoundedCornerShape(8.dp),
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

                        if (item.isFavorite) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.background.copy(alpha = 0.80f),
                                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp)
                                    .size(30.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = MetalHornsIcons.Filled,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Left / Right slide navigation controls + counter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        if (activeIndex > 0) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(activeIndex - 1)
                            }
                        }
                    },
                    enabled = activeIndex > 0,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("slideshow_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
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
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${(activeIndex + 1).toString().padStart(2, '0')} / ${items.size.toString().padStart(2, '0')}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    val slideProgress = if (items.size <= 1) {
                        1f
                    } else {
                        (activeIndex.toFloat() / (items.size - 1).toFloat()).coerceIn(0f, 1f)
                    }
                    LinearProgressIndicator(
                        progress = { slideProgress },
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f)
                    )
                }

                IconButton(
                    onClick = {
                        if (activeIndex < items.lastIndex) {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(activeIndex + 1)
                            }
                        }
                    },
                    enabled = activeIndex < items.lastIndex,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("slideshow_next_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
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
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (activeItem.isArtistFallback && !activeItem.artistLogoPath.isNullOrBlank()) {
                    ArtistWordmarkOrTitle(
                        artistName = activeItem.title,
                        logoPath = activeItem.artistLogoPath,
                        logoHeight = 30.dp,
                        maxLogoWidth = 240.dp,
                        alignment = Alignment.Center,
                        textAlign = TextAlign.Center,
                        textStyle = MaterialTheme.typography.titleLarge,
                        textColor = if (activeItem.isCurrent) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(vertical = 2.dp)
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
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = activeItem.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Action row for the active slide
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = activeItem.onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 1.dp, minHeight = 42.dp)
                        .testTag("slideshow_play_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Play",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = activeItem.onShuffleOrQueue,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 1.dp, minHeight = 42.dp)
                        .testTag("slideshow_secondary_button")
                ) {
                    Icon(
                        imageVector = if (activeItem.secondaryIsQueue) {
                            Icons.AutoMirrored.Filled.QueueMusic
                        } else {
                            Icons.Filled.Shuffle
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (activeItem.secondaryIsQueue) "Queue" else "Shuffle",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (activeItem.canDrillDown) {
                    OutlinedButton(
                        onClick = {
                            onPageChanged(activeIndex)
                            activeItem.onOpenOrPlay()
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 1.dp, minHeight = 42.dp)
                            .testTag("slideshow_open_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LibraryMusic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Tracks",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                activeItem.onToggleFavorite?.let { toggleFav ->
                    Surface(
                        onClick = toggleFav,
                        shape = RoundedCornerShape(10.dp),
                        color = if (activeItem.isFavorite) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
                        },
                        border = BorderStroke(
                            width = 0.85.dp,
                            color = if (activeItem.isFavorite) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                            }
                        ),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 42.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("slideshow_favorite_button")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (activeItem.isFavorite) {
                                    MetalHornsIcons.Filled
                                } else {
                                    MetalHornsIcons.Outlined
                                },
                                contentDescription = stringResource(
                                    if (activeItem.isFavorite) R.string.cd_favorite_remove
                                    else R.string.cd_favorite_add
                                ),
                                tint = if (activeItem.isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            if (onShuffleAll != null) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onShuffleAll,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .padding(horizontal = 16.dp)
                        .defaultMinSize(minWidth = 1.dp, minHeight = 40.dp)
                        .testTag("slideshow_shuffle_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = shuffleAllLabel ?: "Shuffle All",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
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
            if (onClearFilter != null) {
                Icon(
                    imageVector = MetalHornsIcons.Outlined,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    modifier = Modifier.size(44.dp)
                )
            }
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
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("empty_favorites_show_all_button")
                ) {
                    Text("Show All")
                }
            }
        }
    }
}
