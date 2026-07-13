package com.vvasilev.f1race.util

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import com.vvasilev.f1race.domain.model.TrackPoint

object TrackPathBuilder {

    /** Padding that keeps the track away from canvas edges. Applies to the
     *  track path AND driver dots so they stay on the same transform. */
    const val PADDING = 0.05f

    /**
     * Map a normalized [0,1] coordinate into padded canvas space.
     */
    fun normalizedToCanvas(x: Float, y: Float, width: Float, height: Float): Offset {
        val scaleX = width * (1f - 2f * PADDING)
        val scaleY = height * (1f - 2f * PADDING)
        return Offset(
            x = x * scaleX + width * PADDING,
            y = y * scaleY + height * PADDING
        )
    }

    /**
     * Build a closed Compose Path from a track polyline, scaled to the canvas.
     */
    fun buildPath(points: List<TrackPoint>, width: Float, height: Float): Path {
        if (points.isEmpty()) return Path()

        return Path().apply {
            val first = normalizedToCanvas(points.first().x, points.first().y, width, height)
            moveTo(first.x, first.y)
            for (i in 1 until points.size) {
                val p = normalizedToCanvas(points[i].x, points[i].y, width, height)
                lineTo(p.x, p.y)
            }
            close()
        }
    }
}
