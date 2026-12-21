package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cv.CoordinateMapper
import com.example.cv.FrameDimensions
import com.example.engine.GestureFrameOutput
import com.example.engine.HandConnections
import com.example.engine.Vec3
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.SkeletonBone
import com.example.ui.theme.SkeletonGhost
import com.example.ui.theme.SkeletonPalm
import com.example.ui.theme.StatusOk
import com.example.ui.theme.TextPrimary

/**
 * Motion-capture studio grade 21-point hand skeleton overlay.
 * Restrained monochrome ivory geometry with crisp L-bracket ROI frame and
 * Signal Vermilion pinch caliper — inspired by OptiTrack / Vicon / Blackmagic overlays.
 */
@Composable
fun HandSkeletonCanvas(
    frame: GestureFrameOutput?,
    frameDimensions: FrameDimensions,
    useFillCenterCrop: Boolean,
    showSkeleton: Boolean,
    showBoundingBox: Boolean,
    showLandmarkIndices: Boolean,
    showRawGhost: Boolean,
    modifier: Modifier = Modifier,
    showGridBackdrop: Boolean = false
) {
    val indexPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(215, 243, 243, 241)
            textSize = 23f
            typeface = Typeface.MONOSPACE
        }
    }
    val caliperPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(255, 243, 243, 241)
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(4f, 0f, 1f, android.graphics.Color.argb(180, 0, 0, 0))
        }
    }
    val bracketLabelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(180, 200, 200, 208)
            textSize = 21f
            typeface = Typeface.MONOSPACE
        }
    }

    Canvas(
        modifier = modifier.semantics {
            contentDescription = "21-point hand tracking skeleton overlay"
        }
    ) {
        val w = size.width
        val h = size.height

        if (showGridBackdrop) {
            // Precision optical calibration plate grid (minimal hairline rules)
            val step = 52.dp.toPx()
            val gridLine = Color(0xFF1B1B20)
            var x = step
            while (x < w) {
                drawLine(gridLine, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = step
            while (y < h) {
                drawLine(gridLine, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }
            // Subtle center crosshair ticks
            val cx = w * 0.5f
            val cy = h * 0.52f
            val crossColor = Color(0xFF34343C)
            drawLine(crossColor, Offset(cx - 12f, cy), Offset(cx + 12f, cy), strokeWidth = 1.2f)
            drawLine(crossColor, Offset(cx, cy - 12f), Offset(cx, cy + 12f), strokeWidth = 1.2f)
        }

        if (frame == null || frame.smoothedLandmarks.size != 21) return@Canvas

        fun mapPt(pt: Vec3): Offset {
            return if (useFillCenterCrop) {
                CoordinateMapper.toCanvasOffset(pt, w, h, frameDimensions, applyMirror = false)
            } else {
                CoordinateMapper.toFitCanvasOffset(pt, w, h, paddingPx = 14.dp.toPx())
            }
        }

        // 1. Swipe motion trajectory (clean crisp hairline path)
        val trail = frame.swipe.trailPoints
        if (trail.size >= 2) {
            val path = Path()
            val start = mapPt(trail.first())
            path.moveTo(start.x, start.y)
            for (i in 1 until trail.size) {
                val p = mapPt(trail[i])
                path.lineTo(p.x, p.y)
            }
            drawPath(
                path = path,
                color = SignalAccent.copy(alpha = 0.72f),
                style = Stroke(width = 3.0f, cap = StrokeCap.Round)
            )
            // Start & end markers
            drawCircle(SignalAccent.copy(alpha = 0.35f), radius = 3.5f, center = start)
        }

        // 2. Clean viewfinder L-brackets ROI bounding box
        val metrics = frame.metrics
        if (showBoundingBox && metrics != null) {
            val b = metrics.bounds
            val tl = mapPt(Vec3(b.left, b.top))
            val br = mapPt(Vec3(b.right, b.bottom))
            val left = minOf(tl.x, br.x) - 18f
            val top = minOf(tl.y, br.y) - 18f
            val right = maxOf(tl.x, br.x) + 18f
            val bottom = maxOf(tl.y, br.y) + 18f
            val bracketColor = if (frame.isPinchLatched) SignalAccent else Color(0x88F3F3F1)
            val cLen = 16f
            val strokeW = 2.0f

            drawLine(bracketColor, Offset(left, top), Offset(left + cLen, top), strokeW)
            drawLine(bracketColor, Offset(left, top), Offset(left, top + cLen), strokeW)
            drawLine(bracketColor, Offset(right, top), Offset(right - cLen, top), strokeW)
            drawLine(bracketColor, Offset(right, top), Offset(right, top + cLen), strokeW)
            drawLine(bracketColor, Offset(left, bottom), Offset(left + cLen, bottom), strokeW)
            drawLine(bracketColor, Offset(left, bottom), Offset(left, bottom - cLen), strokeW)
            drawLine(bracketColor, Offset(right, bottom), Offset(right - cLen, bottom), strokeW)
            drawLine(bracketColor, Offset(right, bottom), Offset(right, bottom - cLen), strokeW)

            drawContext.canvas.nativeCanvas.drawText(
                "${frame.handedness.take(1)} · ${metrics.estimatedDistanceCm.toInt()}cm · ${metrics.extendedMask}",
                left,
                (top - 8f).coerceAtLeast(22f),
                bracketLabelPaint
            )
        }

        // 3. Optional raw noisy ghost skeleton (amber hairline for filter comparison)
        if (showRawGhost && frame.rawLandmarks.size == 21) {
            val ghost = frame.rawLandmarks.map { mapPt(it) }
            for ((_, edges) in HandConnections.BONE_GROUPS) {
                for ((a, b) in edges) {
                    drawLine(SkeletonGhost, ghost[a], ghost[b], strokeWidth = 1.6f)
                }
            }
            for (pt in ghost) {
                drawCircle(SkeletonGhost, radius = 2.2f, center = pt)
            }
        }

        val pts = frame.smoothedLandmarks.map { mapPt(it) }

        if (showSkeleton) {
            // 4. Precision monochrome skeletal segments (zero glowing halos)
            for ((finger, edges) in HandConnections.BONE_GROUPS) {
                val color = if (finger == null) SkeletonPalm else SkeletonBone
                val strokeWidth = if (finger == null) 1.8f else 2.6f
                for ((a, b) in edges) {
                    drawLine(
                        color = color,
                        start = pts[a],
                        end = pts[b],
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round
                    )
                }
            }

            // 5. Optical pinch caliper between thumb tip (4) & index tip (8)
            if (metrics != null) {
                val tPos = pts[4]
                val iPos = pts[8]
                val isLatched = frame.isPinchLatched
                val caliperColor = if (isLatched) SignalAccent else Color(0x88F3F3F1)
                drawLine(
                    color = caliperColor,
                    start = tPos,
                    end = iPos,
                    strokeWidth = if (isLatched) 3.2f else 1.5f,
                    pathEffect = if (isLatched) null else PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
                )
                val mid = Offset((tPos.x + iPos.x) * 0.5f, (tPos.y + iPos.y) * 0.5f)
                if (isLatched) {
                    drawCircle(SignalAccent, radius = 14f, center = mid, style = Stroke(width = 2f))
                }
                caliperPaint.color = if (isLatched) {
                    android.graphics.Color.rgb(240, 78, 35)
                } else {
                    android.graphics.Color.rgb(215, 215, 222)
                }
                drawContext.canvas.nativeCanvas.drawText(
                    "%.2f".format(metrics.pinchRatio),
                    mid.x + 12f,
                    mid.y - 8f,
                    caliperPaint
                )
            }

            // 6. Machined joint markers
            for (idx in pts.indices) {
                val pt = pts[idx]
                val isTip = idx in HandConnections.ALL_FINGERTIP_INDICES
                val isPinchTip = frame.isPinchLatched && (idx == 4 || idx == 8)
                if (isTip) {
                    val tipColor = when {
                        isPinchTip -> SignalAccent
                        idx == 8 -> TextPrimary
                        else -> StatusOk.takeIf { frame.metrics?.fingers?.getOrNull(idx / 4 - 1)?.isExtended == true } ?: TextPrimary
                    }
                    drawCircle(Color(0xFF0D0D0F), radius = 6.5f, center = pt)
                    drawCircle(tipColor, radius = 4.5f, center = pt)
                } else {
                    drawCircle(Color(0xFF0D0D0F), radius = 4.2f, center = pt)
                    drawCircle(SkeletonBone, radius = 2.6f, center = pt)
                }

                if (showLandmarkIndices) {
                    drawContext.canvas.nativeCanvas.drawText(
                        idx.toString(),
                        pt.x + 8f,
                        pt.y - 5f,
                        indexPaint
                    )
                }
            }
        }
    }
}
