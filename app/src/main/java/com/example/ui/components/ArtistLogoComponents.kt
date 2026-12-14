package com.example.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.normalizeArtistLogoKey
import java.io.File

fun resolveArtistLogoPath(
    artistName: String?,
    artistLogoPaths: Map<String, String>
): String? {
    val key = normalizeArtistLogoKey(artistName)
    if (key.isEmpty()) return null
    return artistLogoPaths[key]?.takeIf { it.isNotBlank() }
}

fun hasArtistWordmark(
    artistName: String?,
    artistLogoPaths: Map<String, String>
): Boolean {
    return resolveArtistLogoPath(artistName, artistLogoPaths) != null || isIronMaidenArtist(artistName)
}

/**
 * Displays an artist's cached/custom PNG logo (or the bundled Iron Maiden logo) when available,
 * gracefully falling back to clean styled text otherwise.
 */
@Composable
fun ArtistWordmarkOrTitle(
    artistName: String,
    logoPath: String?,
    logoHeight: Dp,
    textStyle: TextStyle = LocalTextStyle.current,
    textColor: Color = Color.Unspecified,
    maxLogoWidth: Dp = 220.dp,
    alignment: Alignment = Alignment.CenterStart,
    textAlign: TextAlign? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    when {
        !logoPath.isNullOrBlank() -> {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(logoPath))
                    .crossfade(true)
                    .build(),
                contentDescription = artistName,
                contentScale = ContentScale.Fit,
                alignment = alignment,
                modifier = modifier
                    .height(logoHeight)
                    .widthIn(max = maxLogoWidth)
            )
        }
        isIronMaidenArtist(artistName) -> {
            IronMaidenLogoWordmark(
                height = logoHeight,
                modifier = modifier.widthIn(max = maxLogoWidth)
            )
        }
        else -> {
            Text(
                text = artistName,
                style = textStyle,
                color = textColor,
                textAlign = textAlign,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = modifier
            )
        }
    }
}
