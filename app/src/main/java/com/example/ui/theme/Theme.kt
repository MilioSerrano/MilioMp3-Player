package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

private fun buildHighlightDarkColorScheme(
    accent: Color,
    isIronMaidenMode: Boolean
): ColorScheme {
    val luminance = 0.299f * accent.red + 0.587f * accent.green + 0.114f * accent.blue
    val onAccent = if (luminance > 0.58f) VoidCharcoal else OnFeatureAccent
    val accentContainer = lerp(VoidCharcoal, accent, 0.24f)
    val accentSoft = lerp(accent, InkWhite, 0.22f)

    return darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = InkWhite,
        secondary = BrushedSilver,
        onSecondary = VoidCharcoal,
        secondaryContainer = BrushedSilverContainer,
        onSecondaryContainer = InkWhite,
        tertiary = if (isIronMaidenMode) MaidenSteelGold else accentSoft,
        onTertiary = if (isIronMaidenMode) VoidCharcoal else onAccent,
        background = VoidCharcoal,
        onBackground = InkWhite,
        surface = MatteGraphite,
        onSurface = InkWhite,
        surfaceVariant = SlateSurface,
        onSurfaceVariant = MutedSilver,
        surfaceContainerLowest = VoidCharcoal,
        surfaceContainerLow = MatteGraphite,
        surfaceContainer = SlateSurface,
        surfaceContainerHigh = ElevatedAsh,
        surfaceContainerHighest = HairlineSteel,
        outline = HairlineSteel,
        outlineVariant = SubtleDivider,
        error = if (isIronMaidenMode) MaidenCrimsonBright else NeutralAlert,
        onError = OnFeatureAccent,
        errorContainer = NeutralAlertContainer,
        onErrorContainer = InkWhite
    )
}

val SonoCastShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun SonoCastTheme(
    isIronMaidenMode: Boolean = false,
    highlightColor: Color = FeatureAccent,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(highlightColor, isIronMaidenMode) {
        buildHighlightDarkColorScheme(
            accent = highlightColor,
            isIronMaidenMode = isIronMaidenMode
        )
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SonoCastTypography,
        shapes = SonoCastShapes,
        content = content
    )
}
