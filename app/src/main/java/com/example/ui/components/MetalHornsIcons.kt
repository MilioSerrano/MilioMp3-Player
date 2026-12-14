package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R

/**
 * Custom heavy-metal horns icon rendering the user's exact uploaded PNG.
 * - Active / favourited ([filled] = true): full opacity with multiplicative highlight tint
 *   so all original linework, shading, and details remain intact.
 * - Inactive / unfavourited ([filled] = false): exact PNG dimmed cleanly at low alpha.
 */
@Composable
fun MetalHornsIcon(
    filled: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    Image(
        painter = painterResource(id = R.drawable.ic_metal_horns),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        alpha = if (filled) 1f else 0.35f,
        colorFilter = if (filled && tint != Color.Unspecified) {
            ColorFilter.tint(tint, BlendMode.Modulate)
        } else {
            null
        },
        modifier = modifier
    )
}
