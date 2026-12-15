package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DEFAULT_HIGHLIGHT_COLOR_ARGB
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

data class ModernAccentPreset(
    val name: String,
    val argb: Int
)

val ModernAccentPresets: List<ModernAccentPreset> = listOf(
    ModernAccentPreset("Glacier", DEFAULT_HIGHLIGHT_COLOR_ARGB),
    ModernAccentPreset("Cobalt", 0xFF5B8CFF.toInt()),
    ModernAccentPreset("Mint", 0xFF2DD4BF.toInt()),
    ModernAccentPreset("Volt", 0xFFA3E635.toInt()),
    ModernAccentPreset("Amber", 0xFFF59E0B.toInt()),
    ModernAccentPreset("Signal", 0xFFFF5C35.toInt()),
    ModernAccentPreset("Rose", 0xFFF43F5E.toInt()),
    ModernAccentPreset("Platinum", 0xFFE2E8F0.toInt())
)

fun resolveAccentPresetName(argb: Int): String? {
    return ModernAccentPresets.firstOrNull { it.argb == argb }?.name
}

fun formatColorHex(argb: Int): String {
    return String.format("#%06X", 0xFFFFFF and argb)
}

@Composable
fun HighlightColorWheelPicker(
    selectedColorArgb: Int,
    onColorChange: (Int) -> Unit,
    onResetDefault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initialHsv = remember {
        FloatArray(3).also { AndroidColor.colorToHSV(selectedColorArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2].coerceIn(0.28f, 1f)) }

    // Sync wheel knob whenever the color is changed externally (e.g., preset tap or Reset)
    LaunchedEffect(selectedColorArgb) {
        val currentArgb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))
        if (currentArgb != selectedColorArgb) {
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(selectedColorArgb, hsv)
            hue = hsv[0]
            saturation = hsv[1]
            value = hsv[2].coerceIn(0.28f, 1f)
        }
    }

    fun emitCurrentColor() {
        val argb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))
        onColorChange(argb)
    }

    val liveColor = Color(selectedColorArgb)
    val isDefault = selectedColorArgb == DEFAULT_HIGHLIGHT_COLOR_ARGB
    val matchedPresetName = resolveAccentPresetName(selectedColorArgb)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Curated Modern Accent Grid (2 rows x 4 squared studio swatches)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "MODERN PALETTES",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ModernAccentPresets.chunked(4).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val isSelected = preset.argb == selectedColorArgb
                        val presetColor = Color(preset.argb)
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 0.75.dp,
                                color = if (isSelected) {
                                    presetColor
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(3.dp))
                                .clickable { onColorChange(preset.argb) }
                                .testTag("color_preset_${formatColorHex(preset.argb).removePrefix("#")}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 7.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(presetColor)
                                )
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
        )

        // Custom Spectrum Wheel
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CUSTOM SPECTRUM",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = matchedPresetName?.let { "$it · ${formatColorHex(selectedColorArgb)}" }
                    ?: formatColorHex(selectedColorArgb),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Box(
            modifier = Modifier
                .size(192.dp)
                .semantics { contentDescription = "Highlight color wheel" }
                .testTag("highlight_color_wheel"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(188.dp)
                    .pointerInput(Unit) {
                        fun updateFromOffset(offset: Offset) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val radius = (min(size.width, size.height) / 2f) - 10f
                            if (radius <= 0f) return
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val dist = hypot(dx, dy).coerceAtMost(radius)
                            val angleDeg = ((atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI) + 360.0) % 360.0
                            hue = angleDeg.toFloat()
                            saturation = (dist / radius).coerceIn(0f, 1f)
                            emitCurrentColor()
                        }

                        detectTapGestures { offset ->
                            updateFromOffset(offset)
                        }
                    }
                    .pointerInput(Unit) {
                        fun updateFromOffset(offset: Offset) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val radius = (min(size.width, size.height) / 2f) - 10f
                            if (radius <= 0f) return
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val dist = hypot(dx, dy).coerceAtMost(radius)
                            val angleDeg = ((atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI) + 360.0) % 360.0
                            hue = angleDeg.toFloat()
                            saturation = (dist / radius).coerceIn(0f, 1f)
                            emitCurrentColor()
                        }

                        detectDragGestures(
                            onDragStart = { offset -> updateFromOffset(offset) },
                            onDrag = { change, _ ->
                                change.consume()
                                updateFromOffset(change.position)
                            }
                        )
                    }
            ) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val radius = (min(size.width, size.height) / 2f) - 10f
                val center = Offset(cx, cy)

                val sweepColors = listOf(
                    Color(AndroidColor.HSVToColor(floatArrayOf(0f, 1f, value))),
                    Color(AndroidColor.HSVToColor(floatArrayOf(60f, 1f, value))),
                    Color(AndroidColor.HSVToColor(floatArrayOf(120f, 1f, value))),
                    Color(AndroidColor.HSVToColor(floatArrayOf(180f, 1f, value))),
                    Color(AndroidColor.HSVToColor(floatArrayOf(240f, 1f, value))),
                    Color(AndroidColor.HSVToColor(floatArrayOf(300f, 1f, value))),
                    Color(AndroidColor.HSVToColor(floatArrayOf(360f, 1f, value)))
                )
                drawCircle(
                    brush = Brush.sweepGradient(colors = sweepColors, center = center),
                    radius = radius,
                    center = center
                )

                val centerNeutral = Color(AndroidColor.HSVToColor(floatArrayOf(0f, 0f, value)))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(centerNeutral, centerNeutral.copy(alpha = 0f)),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )

                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )

                val rad = hue * PI / 180.0
                val knobX = cx + (cos(rad) * saturation * radius).toFloat()
                val knobY = cy + (sin(rad) * saturation * radius).toFloat()
                val knobCenter = Offset(knobX, knobY)
                val knobRadius = 10.dp.toPx()

                drawCircle(
                    color = Color.Black.copy(alpha = 0.6f),
                    radius = knobRadius + 2.5.dp.toPx(),
                    center = knobCenter
                )
                drawCircle(
                    color = Color.White,
                    radius = knobRadius + 1.dp.toPx(),
                    center = knobCenter
                )
                drawCircle(
                    color = liveColor,
                    radius = knobRadius - 2.dp.toPx(),
                    center = knobCenter
                )
            }
        }

        // Brightness slider
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "BRIGHTNESS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${(value * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Slider(
                value = value,
                onValueChange = { newValue ->
                    value = newValue.coerceIn(0.28f, 1f)
                    emitCurrentColor()
                },
                valueRange = 0.28f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = liveColor,
                    activeTrackColor = liveColor,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("highlight_brightness_slider")
            )
        }

        // Active hex badge + Reset button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(3.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.75.dp, liveColor.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(liveColor)
                    )
                    Text(
                        text = matchedPresetName?.let { "$it · ${formatColorHex(selectedColorArgb)}" }
                            ?: formatColorHex(selectedColorArgb),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (!isDefault) {
                TextButton(
                    onClick = onResetDefault,
                    shape = RoundedCornerShape(3.dp),
                    modifier = Modifier.testTag("reset_highlight_color_button")
                ) {
                    Text(
                        text = "Reset (Glacier)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(1.dp))
            }
        }
    }
}
