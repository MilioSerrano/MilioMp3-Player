package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom heavy-metal "sign of the horns" (🤘) vector icons used for Favourites
 * throughout the app (filled for active/favourited, outlined for inactive/unfavourited).
 */
object MetalHornsIcons {

    val Filled: ImageVector by lazy {
        ImageVector.Builder(
            name = "MetalHornsFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                // Outer hand silhouette with flared index & pinky metal horns,
                // curled middle & ring knuckles, and rounded palm/wrist.
                moveTo(7.7f, 10.9f)
                // Inner edge of index finger (left horn)
                lineTo(6.7f, 4.1f)
                // Rounded index fingertip
                curveTo(6.5f, 2.2f, 3.7f, 2.5f, 3.9f, 4.4f)
                // Outer edge of index finger down into left palm
                lineTo(4.9f, 14.2f)
                // Left heel of palm to wrist
                curveTo(5.0f, 18.0f, 6.7f, 20.8f, 9.6f, 21.2f)
                // Wrist base
                lineTo(14.4f, 21.2f)
                // Right heel of palm
                curveTo(17.3f, 20.8f, 19.0f, 18.0f, 19.1f, 14.2f)
                // Outer edge of pinky finger (right horn)
                lineTo(20.1f, 5.1f)
                // Rounded pinky fingertip
                curveTo(20.3f, 3.2f, 17.5f, 2.9f, 17.3f, 4.8f)
                // Inner edge of pinky finger down to ring knuckle valley
                lineTo(16.3f, 10.9f)
                // Curled ring finger knuckle
                curveTo(16.2f, 8.7f, 12.2f, 8.7f, 11.9f, 10.6f)
                // Curled middle finger knuckle
                curveTo(11.6f, 8.5f, 7.8f, 8.5f, 7.7f, 10.9f)
                close()

                // Negative-space groove defining the tucked thumb across the palm
                moveTo(8.2f, 12.3f)
                lineTo(13.4f, 12.3f)
                curveTo(15.5f, 12.3f, 16.0f, 14.9f, 14.1f, 16.0f)
                lineTo(8.6f, 16.1f)
                curveTo(7.7f, 16.1f, 7.7f, 14.9f, 8.6f, 14.9f)
                lineTo(13.3f, 14.8f)
                curveTo(14.2f, 14.7f, 14.1f, 13.5f, 13.2f, 13.5f)
                lineTo(8.2f, 13.5f)
                curveTo(7.4f, 13.5f, 7.4f, 12.3f, 8.2f, 12.3f)
                close()
            }
        }.build()
    }

    val Outlined: ImageVector by lazy {
        ImageVector.Builder(
            name = "MetalHornsOutlined",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Outer hand contour (index horn, palm, wrist, pinky horn)
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.7f, 11.1f)
                lineTo(6.7f, 4.1f)
                curveTo(6.5f, 2.2f, 3.7f, 2.5f, 3.9f, 4.4f)
                lineTo(4.9f, 14.2f)
                curveTo(5.0f, 18.0f, 6.7f, 20.8f, 9.6f, 21.2f)
                lineTo(14.4f, 21.2f)
                curveTo(17.3f, 20.8f, 19.0f, 18.0f, 19.1f, 14.2f)
                lineTo(20.1f, 5.1f)
                curveTo(20.3f, 3.2f, 17.5f, 2.9f, 17.3f, 4.8f)
                lineTo(16.3f, 11.1f)
            }

            // Curled middle & ring knuckles
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.7f, 11.1f)
                curveTo(7.8f, 8.6f, 11.6f, 8.6f, 11.9f, 10.9f)
                curveTo(12.2f, 8.8f, 16.2f, 8.8f, 16.3f, 11.1f)
            }

            // Knuckle divider between curled middle and ring fingers
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(11.9f, 10.9f)
                lineTo(11.9f, 12.6f)
            }

            // Tucked thumb crossing over the curled fingers
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.0f, 13.8f)
                curveTo(7.1f, 12.9f, 10.6f, 12.8f, 13.4f, 13.0f)
                curveTo(15.2f, 13.1f, 15.3f, 15.5f, 13.4f, 15.6f)
                lineTo(8.6f, 15.7f)
            }
        }.build()
    }
}
