package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R

/**
 * Custom heart & soundwave favourites icon with a transparent accent overlay.
 * - Active / favourited ([filled] = true): crisp dark heart with overlay tinted to the active accent color.
 * - Inactive / unfavourited ([filled] = false): muted charcoal & silver silhouette at soft alpha.
 */
@Composable
fun MetalHornsIcon(
    filled: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") tint: Color = LocalContentColor.current
) {
    val overlayColor = if (filled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_metal_horns),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            alpha = if (filled) 1f else 0.55f,
            modifier = Modifier.fillMaxSize()
        )
        Image(
            painter = painterResource(id = R.drawable.ic_metal_horns_overlay),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alpha = if (filled) 1f else 0.42f,
            colorFilter = ColorFilter.tint(overlayColor, BlendMode.SrcIn),
            modifier = Modifier.fillMaxSize()
        )
    }
}
