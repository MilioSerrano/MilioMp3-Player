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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.DEFAULT_HIGHLIGHT_COLOR_ARGB
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val QuickAccentPresets = listOf(
    DEFAULT_HIGHLIGHT_COLOR_ARGB,
    0xFFE53935.toInt(),
    0xFFFF8F00.toInt(),
    0xFF00C853.toInt(),
    0xFF00B8D4.toInt(),
    0xFF2979FF.toInt(),
    0xFF9C27B0.toInt()
)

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

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Interactive HSV Color Wheel
        Box(
            modifier = Modifier
                .size(216.dp)
                .semantics { contentDescription = "Highlight color wheel" }
                .testTag("highlight_color_wheel"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(212.dp)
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

                // Hue sweep ring scaled by current brightness (value)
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

                // Radial saturation blend from center (desaturated at current brightness) to edge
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

                // Subtle hairline border around wheel
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Floating selector knob at (hue, saturation)
                val rad = hue * PI / 180.0
                val knobX = cx + (cos(rad) * saturation * radius).toFloat()
                val knobY = cy + (sin(rad) * saturation * radius).toFloat()
                val knobCenter = Offset(knobX, knobY)
                val knobRadius = 11.dp.toPx()

                drawCircle(
                    color = Color.Black.copy(alpha = 0.55f),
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

        // Quick preset swatches
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickAccentPresets.forEach { presetArgb ->
                val isSelected = presetArgb == selectedColorArgb
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onColorChange(presetArgb) }
                        .testTag("color_preset_${formatColorHex(presetArgb).removePrefix("#")}"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 30.dp else 26.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(presetArgb))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                },
                                shape = RoundedCornerShape(3.dp)
                            )
                    )
                }
            }
        }

        // Active hex badge + Reset to #BC1140 button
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
                        text = formatColorHex(selectedColorArgb),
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
                        text = "Reset (#BC1140)",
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
