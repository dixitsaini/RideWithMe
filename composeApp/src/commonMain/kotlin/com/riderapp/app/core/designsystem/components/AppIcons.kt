package com.riderapp.app.core.designsystem.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Minimal in-app icon set (Material icon geometry on the 24dp grid) so the
 * shell avoids a separate icon dependency. Add icons here — never inline raw
 * vectors in features — and always pair [ImageVector] rendering with a
 * content description on the interactive parent.
 */
object AppIcons {
    /** "About / information" affordance. */
    val Info: ImageVector by lazy { info() }

    /** Toolbar/system back affordance. */
    val ArrowBack: ImageVector by lazy { arrowBack() }

    /** Map recenter / "my location" affordance (explicit action only). */
    val MyLocation: ImageVector by lazy { myLocation() }

    private fun info(): ImageVector {
        val builder =
            ImageVector.Builder(
                name = "Info",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
        // Single path with even-odd fill: the "i" sub-shapes punch
        // transparent cut-outs out of the filled circle.
        builder.path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd,
        ) {
            // Outer circle.
            moveTo(12f, 2f)
            curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
            curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f)
            close()
            // Dot over the stem.
            moveTo(13f, 7f)
            lineTo(11f, 7f)
            lineTo(11f, 9f)
            lineTo(13f, 9f)
            close()
            // Stem.
            moveTo(13f, 11f)
            lineTo(11f, 11f)
            lineTo(11f, 17f)
            lineTo(13f, 17f)
            close()
        }
        return builder.build()
    }

    private fun arrowBack(): ImageVector {
        val builder =
            ImageVector.Builder(
                name = "ArrowBack",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
        builder.path(fill = SolidColor(Color.Black)) {
            moveTo(20f, 11f)
            lineTo(7.83f, 11f)
            lineTo(13.42f, 5.41f)
            lineTo(12f, 4f)
            lineTo(4f, 12f)
            lineTo(12f, 20f)
            lineTo(13.41f, 18.59f)
            lineTo(7.83f, 13f)
            lineTo(20f, 13f)
            close()
        }
        return builder.build()
    }

    private fun myLocation(): ImageVector {
        val builder =
            ImageVector.Builder(
                name = "MyLocation",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            )
        // Center ring.
        builder.path(fill = SolidColor(Color.Black)) {
            moveTo(12f, 8f)
            curveTo(9.79f, 8f, 8f, 9.79f, 8f, 12f)
            curveTo(8f, 14.21f, 9.79f, 16f, 12f, 16f)
            curveTo(14.21f, 16f, 16f, 14.21f, 16f, 12f)
            curveTo(16f, 9.79f, 14.21f, 8f, 12f, 8f)
            close()
        }
        // Four corner crosshair arcs + ticks (single path).
        builder.path(fill = SolidColor(Color.Black)) {
            moveTo(20.94f, 11f)
            curveTo(20.48f, 6.83f, 17.17f, 3.52f, 13f, 3.06f)
            lineTo(13f, 1f)
            lineTo(11f, 1f)
            lineTo(11f, 3.06f)
            curveTo(6.83f, 3.52f, 3.52f, 6.83f, 3.06f, 11f)
            lineTo(1f, 11f)
            lineTo(1f, 13f)
            lineTo(3.06f, 13f)
            curveTo(3.52f, 17.17f, 6.83f, 20.48f, 11f, 20.94f)
            lineTo(11f, 23f)
            lineTo(13f, 23f)
            lineTo(13f, 20.94f)
            curveTo(17.17f, 20.48f, 20.48f, 17.17f, 20.94f, 13f)
            lineTo(23f, 13f)
            lineTo(23f, 11f)
            close()
            moveTo(12f, 19f)
            curveTo(8.13f, 19f, 5f, 15.87f, 5f, 12f)
            curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f)
            curveTo(15.87f, 5f, 19f, 8.13f, 19f, 12f)
            curveTo(19f, 15.87f, 15.87f, 19f, 12f, 19f)
            close()
        }
        return builder.build()
    }
}
