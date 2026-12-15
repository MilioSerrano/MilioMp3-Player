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
    val luminance = 0.2126f * accent.red + 0.7152f * accent.green + 0.0722f * accent.blue
    val onAccent = if (luminance > 0.44f) VoidCharcoal else OnFeatureAccent

    // Subtle accent-harmonized dark obsidian surfaces for modern studio depth
    val bg = lerp(VoidCharcoal, accent, 0.025f)
    val surfLow = lerp(MatteGraphite, accent, 0.035f)
    val surf = lerp(SlateSurface, accent, 0.045f)
    val surfHigh = lerp(ElevatedAsh, accent, 0.06f)
    val surfHighest = lerp(HairlineSteel, accent, 0.08f)
    val outlineColor = lerp(HairlineSteel, accent, 0.14f)
    val outlineVariantColor = lerp(SubtleDivider, accent, 0.08f)

    val accentContainer = lerp(surf, accent, 0.22f)
    val onAccentContainer = lerp(accent, InkWhite, 0.68f)
    val accentSoft = lerp(accent, InkWhite, 0.28f)
    val harmonizedSecondary = lerp(BrushedSilver, accent, 0.16f)
    val harmonizedSecondaryContainer = lerp(BrushedSilverContainer, accent, 0.08f)

    return darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = onAccentContainer,
        secondary = harmonizedSecondary,
        onSecondary = VoidCharcoal,
        secondaryContainer = harmonizedSecondaryContainer,
        onSecondaryContainer = InkWhite,
        tertiary = if (isIronMaidenMode) MaidenSteelGold else accentSoft,
        onTertiary = if (isIronMaidenMode) VoidCharcoal else onAccent,
        background = bg,
        onBackground = InkWhite,
        surface = surfLow,
        onSurface = InkWhite,
        surfaceVariant = surf,
        onSurfaceVariant = MutedSilver,
        surfaceContainerLowest = bg,
        surfaceContainerLow = surfLow,
        surfaceContainer = surf,
        surfaceContainerHigh = surfHigh,
        surfaceContainerHighest = surfHighest,
        outline = outlineColor,
        outlineVariant = outlineVariantColor,
        error = if (isIronMaidenMode) MaidenCrimsonBright else NeutralAlert,
        onError = OnFeatureAccent,
        errorContainer = NeutralAlertContainer,
        onErrorContainer = InkWhite
    )
}

val SonoCastShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(3.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(4.dp)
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
