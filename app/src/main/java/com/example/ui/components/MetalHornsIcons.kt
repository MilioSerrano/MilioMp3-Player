package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R

/**
 * Custom brushed-steel & molten-ember heavy-metal horns icon rendering the user's exact PNG.
 * - Active / favourited ([filled] = true): full-color metallic & ember glow at full opacity.
 * - Inactive / unfavourited ([filled] = false): desaturated cool-steel silhouette at muted alpha.
 */
@Composable
fun MetalHornsIcon(
    filled: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") tint: Color = LocalContentColor.current
) {
    val inactiveFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }
    Image(
        painter = painterResource(id = R.drawable.ic_metal_horns),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        alpha = if (filled) 1f else 0.42f,
        colorFilter = if (filled) null else inactiveFilter,
        modifier = modifier
    )
}
