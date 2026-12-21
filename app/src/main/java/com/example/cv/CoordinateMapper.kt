package com.example.cv

import androidx.compose.ui.geometry.Offset
import com.example.engine.Vec3
import kotlin.math.max

/**
 * Exact coordinate mapper for transforming normalized [0..1] MediaPipe image landmarks
 * onto a Compose Canvas overlaying a CameraX PreviewView using ScaleType.FILL_CENTER.
 */
data class FrameDimensions(
    val width: Int = 480,
    val height: Int = 640,
    val isFrontCamera: Boolean = true,
    val mirrorHorizontal: Boolean = true
)

object CoordinateMapper {
    fun toCanvasOffset(
        point: Vec3,
        canvasWidth: Float,
        canvasHeight: Float,
        frame: FrameDimensions,
        applyMirror: Boolean = frame.isFrontCamera && frame.mirrorHorizontal
    ): Offset {
        if (canvasWidth <= 0f || canvasHeight <= 0f || frame.width <= 0 || frame.height <= 0) {
            return Offset(point.x * canvasWidth, point.y * canvasHeight)
        }
        val nx = if (applyMirror) 1f - point.x else point.x
        val ny = point.y

        val scale = max(canvasWidth / frame.width.toFloat(), canvasHeight / frame.height.toFloat())
        val scaledW = frame.width * scale
        val scaledH = frame.height * scale
        val offsetX = (canvasWidth - scaledW) * 0.5f
        val offsetY = (canvasHeight - scaledH) * 0.5f

        return Offset(
            x = offsetX + nx * scaledW,
            y = offsetY + ny * scaledH
        )
    }

    /**
     * Inverse mapping for interactive Lab canvas dragging (normalized [0..1] canvas coordinates).
     */
    fun toFitCanvasOffset(
        point: Vec3,
        canvasWidth: Float,
        canvasHeight: Float,
        paddingPx: Float = 0f
    ): Offset {
        val usableW = (canvasWidth - paddingPx * 2f).coerceAtLeast(1f)
        val usableH = (canvasHeight - paddingPx * 2f).coerceAtLeast(1f)
        return Offset(
            x = paddingPx + point.x * usableW,
            y = paddingPx + point.y * usableH
        )
    }
}
