package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
 * Renders the M.P3 wide header banner with its aligned transparent accent overlay
 * dynamically tinted to the user's active highlight color.
 */
@Composable
fun BrandHeaderBanner(
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    Box(
        modifier = modifier,
        contentAlignment = alignment
    ) {
        Image(
            painter = painterResource(id = R.drawable.miliop3_player_logo),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            alignment = alignment,
            modifier = Modifier.fillMaxSize()
        )
        Image(
            painter = painterResource(id = R.drawable.miliop3_player_logo_overlay),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alignment = alignment,
            colorFilter = ColorFilter.tint(accentColor, BlendMode.SrcIn),
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Renders the M.P3 square app emblem with its aligned transparent accent overlay
 * dynamically tinted to the user's active highlight color.
 */
@Composable
fun BrandAppEmblem(
    contentDescription: String?,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_miliop3_emblem_base),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Image(
            painter = painterResource(id = R.drawable.ic_miliop3_emblem_overlay),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = ColorFilter.tint(accentColor, BlendMode.SrcIn),
            modifier = Modifier.fillMaxSize()
        )
    }
}
