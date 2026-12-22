package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.example.ui.AirPointerTarget
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.SkeletonBone
import com.example.ui.theme.SkeletonGhost
import com.example.ui.theme.SkeletonPalm
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn
import com.example.ui.theme.TextPrimary
import kotlin.math.roundToInt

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
    showGridBackdrop: Boolean = false,
    activeZoneEnabled: Boolean = false,
    activeZoneLeft: Float = 0.12f,
    activeZoneTop: Float = 0.28f,
    activeZoneRight: Float = 0.88f,
    activeZoneBottom: Float = 0.94f,
    showAirPointer: Boolean = false,
    cursorX: Float = 0.5f,
    cursorY: Float = 0.5f,
    isPointerClicking: Boolean = false,
    clickRippleProgress: Float = 0f,
    activeControlLabel: String? = null,
    activeControlPercent: Int? = null,
    airTargets: List<AirPointerTarget> = emptyList(),
    hoveredAirTargetIndex: Int? = null,
    airTargetDwellProgress: Float = 0f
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
    val reusablePath = remember { Path() }
    val zoneDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) }
    val caliperDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) }
    val spanDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) }
    val zoneStroke = remember(zoneDashEffect) { Stroke(width = 2.0f, pathEffect = zoneDashEffect) }
    val trailStroke = remember { Stroke(width = 3.0f, cap = StrokeCap.Round) }
    val pinchRingStroke = remember { Stroke(width = 2f) }
    val debounceBgStroke = remember { Stroke(width = 5f, cap = StrokeCap.Round) }
    val debounceFgStroke = remember { Stroke(width = 4.5f, cap = StrokeCap.Round) }
    val targetHoverStroke = remember { Stroke(width = 2.6f) }
    val targetIdleStroke = remember { Stroke(width = 1.4f) }
    val rippleStroke = remember { Stroke(width = 3.0f) }
    val reticleShadowStroke = remember { Stroke(width = 4.5f) }
    val reticleStroke = remember { Stroke(width = 2.2f) }
    val smoothedPts = remember { Array(21) { Offset.Zero } }
    val ghostPts = remember { Array(21) { Offset.Zero } }
    val secPts = remember { Array(21) { Offset.Zero } }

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

        fun mapPt(pt: Vec3): Offset {
            return if (useFillCenterCrop) {
                CoordinateMapper.toCanvasOffset(pt, w, h, frameDimensions, applyMirror = false)
            } else {
                CoordinateMapper.toFitCanvasOffset(pt, w, h, paddingPx = 14.dp.toPx())
            }
        }

        // 0. Optional ergonomic Spatial Active Zone dashed frame
        if (activeZoneEnabled) {
            val zTl = mapPt(Vec3(activeZoneLeft, activeZoneTop))
            val zBr = mapPt(Vec3(activeZoneRight, activeZoneBottom))
            val zLeft = minOf(zTl.x, zBr.x).coerceIn(4f, w - 12f)
            val zTop = minOf(zTl.y, zBr.y).coerceIn(4f, h - 12f)
            val zRight = maxOf(zTl.x, zBr.x).coerceIn(zLeft + 16f, w - 4f)
            val zBottom = maxOf(zTl.y, zBr.y).coerceIn(zTop + 16f, h - 4f)
            val hasHand = frame?.metrics != null
            val inZone = frame?.isInActiveZone ?: true
            val zoneColor = when {
                hasHand && inZone -> StatusOk.copy(alpha = 0.65f)
                hasHand && !inZone -> StatusWarn.copy(alpha = 0.80f)
                else -> Color(0x559A9AA3)
            }
            drawRoundRect(
                color = zoneColor,
                topLeft = Offset(zLeft, zTop),
                size = Size(zRight - zLeft, zBottom - zTop),
                cornerRadius = CornerRadius(12f, 12f),
                style = zoneStroke
            )
            bracketLabelPaint.color = when {
                hasHand && inZone -> android.graphics.Color.argb(210, 47, 168, 110)
                hasHand && !inZone -> android.graphics.Color.argb(230, 212, 154, 26)
                else -> android.graphics.Color.argb(150, 154, 154, 163)
            }
            val zoneLabel = when {
                hasHand && !inZone -> "OUT OF ZONE"
                else -> "ACTIVE ZONE"
            }
            drawContext.canvas.nativeCanvas.drawText(
                zoneLabel,
                zLeft + 10f,
                (zTop + 22f).coerceAtMost(h - 8f),
                bracketLabelPaint
            )
            bracketLabelPaint.color = android.graphics.Color.argb(180, 200, 200, 208)
        }

        if (frame == null || frame.smoothedLandmarks.size != 21) return@Canvas

        // 1. Swipe motion trajectory (clean crisp hairline path)
        val trail = frame.swipe.trailPoints
        if (trail.size >= 2) {
            reusablePath.reset()
            val start = mapPt(trail.first())
            reusablePath.moveTo(start.x, start.y)
            for (i in 1 until trail.size) {
                val p = mapPt(trail[i])
                reusablePath.lineTo(p.x, p.y)
            }
            drawPath(
                path = reusablePath,
                color = SignalAccent.copy(alpha = 0.72f),
                style = trailStroke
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
            for (i in 0 until 21) {
                ghostPts[i] = mapPt(frame.rawLandmarks[i])
            }
            for ((_, edges) in HandConnections.BONE_GROUPS) {
                for ((a, b) in edges) {
                    drawLine(SkeletonGhost, ghostPts[a], ghostPts[b], strokeWidth = 1.6f)
                }
            }
            for (i in 0 until 21) {
                drawCircle(SkeletonGhost, radius = 2.2f, center = ghostPts[i])
            }
        }

        for (i in 0 until 21) {
            smoothedPts[i] = mapPt(frame.smoothedLandmarks[i])
        }
        val pts = smoothedPts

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
                    pathEffect = if (isLatched) null else caliperDashEffect
                )
                val mid = Offset((tPos.x + iPos.x) * 0.5f, (tPos.y + iPos.y) * 0.5f)
                if (isLatched) {
                    drawCircle(SignalAccent, radius = 14f, center = mid, style = pinchRingStroke)
                }
                caliperPaint.color = if (isLatched) {
                    android.graphics.Color.rgb(240, 78, 35)
                } else {
                    android.graphics.Color.rgb(215, 215, 222)
                }
                val hundredths = (metrics.pinchRatio * 100f).roundToInt().coerceAtLeast(0)
                val frac = hundredths % 100
                val pinchLabel = if (frac < 10) "${hundredths / 100}.0$frac" else "${hundredths / 100}.$frac"
                drawContext.canvas.nativeCanvas.drawText(
                    pinchLabel,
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

            // 7. Radial hold/debounce progress ring centered on Middle_MCP (landmark 9)
            if (frame.debounceProgress in 0.12f..0.99f && frame.rawGesture != frame.stableGesture && frame.isInActiveZone) {
                val anchor = pts[9]
                val ringRadius = 24.dp.toPx()
                val ringTopLeft = Offset(anchor.x - ringRadius, anchor.y - ringRadius)
                val ringSize = Size(ringRadius * 2f, ringRadius * 2f)
                drawArc(
                    color = Color(0x660D0D0F),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = ringTopLeft,
                    size = ringSize,
                    style = debounceBgStroke
                )
                drawArc(
                    color = if (frame.debounceProgress >= 0.75f) StatusOk else StatusWarn,
                    startAngle = -90f,
                    sweepAngle = frame.debounceProgress * 360f,
                    useCenter = false,
                    topLeft = ringTopLeft,
                    size = ringSize,
                    style = debounceFgStroke
                )
            }

            // 8. Secondary hand 21-point skeleton + dual-palm span readout when both hands are visible
            if (frame.secondaryLandmarks.size == 21) {
                for (i in 0 until 21) {
                    secPts[i] = mapPt(frame.secondaryLandmarks[i])
                }
                // Delicate span line connecting both hands' Middle_MCP (landmark 9)
                drawLine(
                    color = StatusOk.copy(alpha = 0.55f),
                    start = pts[9],
                    end = secPts[9],
                    strokeWidth = 1.8f,
                    pathEffect = spanDashEffect
                )
                for ((finger, edges) in HandConnections.BONE_GROUPS) {
                    val secColor = if (finger == null) StatusOk.copy(alpha = 0.45f) else StatusOk.copy(alpha = 0.85f)
                    val secStroke = if (finger == null) 1.6f else 2.2f
                    for ((a, b) in edges) {
                        drawLine(
                            color = secColor,
                            start = secPts[a],
                            end = secPts[b],
                            strokeWidth = secStroke,
                            cap = StrokeCap.Round
                        )
                    }
                }
                for (idx in secPts.indices) {
                    val sp = secPts[idx]
                    val isTip = idx in HandConnections.ALL_FINGERTIP_INDICES
                    drawCircle(Color(0xFF0D0D0F), radius = if (isTip) 5.5f else 3.6f, center = sp)
                    drawCircle(StatusOk.copy(alpha = if (isTip) 0.95f else 0.75f), radius = if (isTip) 3.8f else 2.2f, center = sp)
                }
                if (frame.secondaryHandedness.isNotBlank()) {
                    bracketLabelPaint.color = android.graphics.Color.argb(220, 47, 168, 110)
                    drawContext.canvas.nativeCanvas.drawText(
                        frame.secondaryHandedness.take(1),
                        secPts[0].x - 6f,
                        (secPts[0].y + 22f).coerceAtMost(h - 8f),
                        bracketLabelPaint
                    )
                    bracketLabelPaint.color = android.graphics.Color.argb(180, 200, 200, 208)
                }
            }
        }

        // 8.5 Interactive Air Pointer command targets (pixel-exact with mapPt hit-testing)
        if (airTargets.isNotEmpty()) {
            val targetPaint = caliperPaint
            airTargets.forEachIndexed { idx, target ->
                val tl = mapPt(Vec3(target.left, target.top))
                val br = mapPt(Vec3(target.right, target.bottom))
                val left = minOf(tl.x, br.x)
                val top = minOf(tl.y, br.y)
                val rectW = (maxOf(tl.x, br.x) - left).coerceAtLeast(24f)
                val rectH = (maxOf(tl.y, br.y) - top).coerceAtLeast(28f)
                val isHovered = idx == hoveredAirTargetIndex

                drawRoundRect(
                    color = if (isHovered) Color(0xE6221614) else Color(0xBD0D0D0F),
                    topLeft = Offset(left, top),
                    size = Size(rectW, rectH),
                    cornerRadius = CornerRadius(10f, 10f)
                )
                drawRoundRect(
                    color = if (isHovered) SignalAccent else Color(0x669A9AA3),
                    topLeft = Offset(left, top),
                    size = Size(rectW, rectH),
                    cornerRadius = CornerRadius(10f, 10f),
                    style = if (isHovered) targetHoverStroke else targetIdleStroke
                )
                if (isHovered && airTargetDwellProgress > 0.01f) {
                    val fillW = (rectW - 6f) * airTargetDwellProgress.coerceIn(0f, 1f)
                    drawRoundRect(
                        color = SignalAccent,
                        topLeft = Offset(left + 3f, top + rectH - 7f),
                        size = Size(fillW, 4f),
                        cornerRadius = CornerRadius(2f, 2f)
                    )
                }
                targetPaint.color = if (isHovered) {
                    android.graphics.Color.rgb(255, 255, 255)
                } else {
                    android.graphics.Color.rgb(215, 215, 222)
                }
                val prevSize = targetPaint.textSize
                targetPaint.textSize = (rectH * 0.34f).coerceIn(18f, 26f)
                val tw = targetPaint.measureText(target.label)
                drawContext.canvas.nativeCanvas.drawText(
                    target.label,
                    left + (rectW - tw) * 0.5f,
                    top + rectH * 0.58f,
                    targetPaint
                )
                targetPaint.textSize = prevSize
            }
        }

        // 9. Live Air Pointer crosshair reticle & expanding click ripple (Pointer mode)
        if (showAirPointer) {
            val pointerPos = mapPt(Vec3(cursorX.coerceIn(0.02f, 0.98f), cursorY.coerceIn(0.02f, 0.98f)))
            val reticleColor = if (isPointerClicking) SignalAccent else TextPrimary
            val outerR = if (isPointerClicking) 14.dp.toPx() else 18.dp.toPx()
            val tickLen = 7.dp.toPx()

            if (clickRippleProgress in 0.01f..0.99f) {
                val rippleR = outerR + clickRippleProgress * 34.dp.toPx()
                drawCircle(
                    color = SignalAccent.copy(alpha = (1f - clickRippleProgress) * 0.85f),
                    radius = rippleR,
                    center = pointerPos,
                    style = rippleStroke
                )
            }

            drawCircle(
                color = Color(0x990D0D0F),
                radius = outerR + 2f,
                center = pointerPos,
                style = reticleShadowStroke
            )
            drawCircle(
                color = reticleColor,
                radius = outerR,
                center = pointerPos,
                style = reticleStroke
            )
            drawLine(reticleColor, Offset(pointerPos.x - outerR - tickLen, pointerPos.y), Offset(pointerPos.x - outerR + 4f, pointerPos.y), strokeWidth = 2.0f)
            drawLine(reticleColor, Offset(pointerPos.x + outerR - 4f, pointerPos.y), Offset(pointerPos.x + outerR + tickLen, pointerPos.y), strokeWidth = 2.0f)
            drawLine(reticleColor, Offset(pointerPos.x, pointerPos.y - outerR - tickLen), Offset(pointerPos.x, pointerPos.y - outerR + 4f), strokeWidth = 2.0f)
            drawLine(reticleColor, Offset(pointerPos.x, pointerPos.y + outerR - 4f), Offset(pointerPos.x, pointerPos.y + outerR + tickLen), strokeWidth = 2.0f)
            drawCircle(
                color = if (isPointerClicking) SignalAccent else StatusOk,
                radius = 4.dp.toPx(),
                center = pointerPos
            )
        }

        // 10. Live vertical drag level gauge on left edge when pinching in Volume / Brightness mode
        if (activeControlLabel != null && activeControlPercent != null) {
            val pct = activeControlPercent.coerceIn(0, 100)
            val barW = 14.dp.toPx()
            val barH = 136.dp.toPx().coerceAtMost(h * 0.45f)
            val barLeft = 14.dp.toPx()
            val barTop = (h - barH) * 0.5f

            drawRoundRect(
                color = Color(0xCC0D0D0F),
                topLeft = Offset(barLeft - 4f, barTop - 4f),
                size = Size(barW + 8f, barH + 8f),
                cornerRadius = CornerRadius(10f, 10f)
            )
            drawRoundRect(
                color = Color(0xFF2B2B32),
                topLeft = Offset(barLeft, barTop),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            val fillH = barH * (pct / 100f)
            drawRoundRect(
                color = SignalAccent,
                topLeft = Offset(barLeft, barTop + (barH - fillH)),
                size = Size(barW, fillH),
                cornerRadius = CornerRadius(6f, 6f)
            )
            caliperPaint.color = android.graphics.Color.rgb(243, 243, 241)
            drawContext.canvas.nativeCanvas.drawText(
                "$activeControlLabel $pct%",
                barLeft,
                (barTop - 12f).coerceAtLeast(24f),
                caliperPaint
            )
        }
    }
}
