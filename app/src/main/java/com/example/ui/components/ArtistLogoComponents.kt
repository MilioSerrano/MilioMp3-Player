package com.example.ui.components

import androidx.compose.foundation.Image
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.normalizeArtistLogoKey
import java.io.File

private const val BUNDLED_IRON_MAIDEN_LOGO_MARKER = "bundled://iron_maiden_logo"
private const val BUNDLED_IRON_MAIDEN_SINGLES_LOGO_MARKER = "bundled://iron_maiden_singles_logo"

fun resolveArtistLogoPath(
    artistName: String?,
    artistLogoPaths: Map<String, String>
): String? {
    if (isIronMaidenSinglesArtist(artistName)) return BUNDLED_IRON_MAIDEN_SINGLES_LOGO_MARKER
    if (isIronMaidenArtist(artistName)) return BUNDLED_IRON_MAIDEN_LOGO_MARKER
    val key = normalizeArtistLogoKey(artistName)
    if (key.isEmpty()) return null
    return artistLogoPaths[key]?.takeIf { it.isNotBlank() }
}

fun hasArtistWordmark(
    artistName: String?,
    artistLogoPaths: Map<String, String>
): Boolean {
    if (isIronMaidenSinglesArtist(artistName) || isIronMaidenArtist(artistName)) return true
    return resolveArtistLogoPath(artistName, artistLogoPaths) != null
}

/**
 * Displays the bundled custom logos for Iron Maiden and Iron Maiden Singles, or an artist's
 * cached/folder PNG logo when available, gracefully falling back to clean styled text.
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
    if (isIronMaidenSinglesArtist(artistName) || logoPath == BUNDLED_IRON_MAIDEN_SINGLES_LOGO_MARKER) {
        Image(
            painter = painterResource(id = R.drawable.iron_maiden_singles_logo),
            contentDescription = artistName,
            contentScale = ContentScale.Fit,
            alignment = alignment,
            modifier = modifier
                .height(logoHeight)
                .widthIn(max = maxLogoWidth)
        )
        return
    }

    if (isIronMaidenArtist(artistName) || logoPath == BUNDLED_IRON_MAIDEN_LOGO_MARKER) {
        Image(
            painter = painterResource(id = R.drawable.iron_maiden_logo),
            contentDescription = artistName,
            contentScale = ContentScale.Fit,
            alignment = alignment,
            modifier = modifier
                .height(logoHeight)
                .widthIn(max = maxLogoWidth)
        )
        return
    }

    val context = LocalContext.current
    if (!logoPath.isNullOrBlank()) {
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
    } else {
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
