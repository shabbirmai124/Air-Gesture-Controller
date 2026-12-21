package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.cv.CoordinateMapper
import com.example.engine.FingerName
import com.example.engine.GestureFrameOutput
import com.example.engine.GestureType
import com.example.engine.HandConnections
import com.example.engine.Vec3
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn
import com.example.ui.theme.TextPrimary
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Lab-only anatomical human hand skeleton & gesture guidance renderer.
 * Renders sculpted bone capsules (metacarpals & phalanges), carpal wrist cuff,
 * translucent anatomical tissue contour, joint sockets, finger posture cues,
 * optional joint-anatomy labels, and optional dual-hand mirror preview.
 */
@Composable
fun AnatomicalHandGuideCanvas(
    frame: GestureFrameOutput?,
    showAnatomyShell: Boolean,
    showAnatomyLabels: Boolean,
    showBoundingBox: Boolean,
    showLandmarkIndices: Boolean,
    showRawGhost: Boolean,
    showDualHandPreview: Boolean,
    activePose: GestureType,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(220, 210, 212, 220)
            textSize = 21f
            typeface = Typeface.MONOSPACE
        }
    }
    val boldTagPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(245, 243, 243, 241)
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(4f, 0f, 1f, android.graphics.Color.argb(190, 0, 0, 0))
        }
    }
    val subtleLabelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(155, 165, 167, 176)
            textSize = 18f
            typeface = Typeface.MONOSPACE
        }
    }

    Canvas(
        modifier = modifier.semantics {
            contentDescription = "Anatomical human hand skeleton gesture guidance view"
        }
    ) {
        val w = size.width
        val h = size.height

        // 1. Subtle anatomical optical calibration plate grid
        val step = 44.dp.toPx()
        val gridMinor = Color(0xFF16161B)
        var gx = step
        while (gx < w) {
            drawLine(gridMinor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += step
        }
        var gy = step
        while (gy < h) {
            drawLine(gridMinor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += step
        }
        // Soft center radial vignette spotlight behind the anatomical hand
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF1C1E26), Color.Transparent),
                center = Offset(w * 0.5f, h * 0.52f),
                radius = minOf(w, h) * 0.55f
            ),
            radius = minOf(w, h) * 0.55f,
            center = Offset(w * 0.5f, h * 0.52f)
        )
        // Crosshair ticks
        val cx = w * 0.5f
        val cy = h * 0.52f
        val crossCol = Color(0xFF2F313B)
        drawLine(crossCol, Offset(cx - 14f, cy), Offset(cx + 14f, cy), strokeWidth = 1.2f)
        drawLine(crossCol, Offset(cx, cy - 14f), Offset(cx, cy + 14f), strokeWidth = 1.2f)

        if (frame == null || frame.smoothedLandmarks.size != 21) return@Canvas

        fun mapPt(pt: Vec3): Offset =
            CoordinateMapper.toFitCanvasOffset(pt, w, h, paddingPx = 28.dp.toPx())

        val pts = frame.smoothedLandmarks.map { mapPt(it) }
        val metrics = frame.metrics

        // Optional Dual-Hand mirror preview (shows how 2-hand Pinch-Spread works)
        if (showDualHandPreview) {
            val mirrored = frame.smoothedLandmarks.map { Vec3((1f - it.x).coerceIn(0.02f, 0.98f), it.y, it.z) }
            // Shift primary gently right and mirror gently left so both hands frame cleanly
            val rightShifted = frame.smoothedLandmarks.map {
                mapPt(Vec3((it.x + 0.16f).coerceIn(0.04f, 0.96f), it.y, it.z))
            }
            val leftShifted = mirrored.map {
                mapPt(Vec3((it.x - 0.16f).coerceIn(0.04f, 0.96f), it.y, it.z))
            }
            drawLine(
                color = StatusOk.copy(alpha = 0.65f),
                start = leftShifted[9],
                end = rightShifted[9],
                strokeWidth = 2.0f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 6f))
            )
            val midSpan = Offset((leftShifted[9].x + rightShifted[9].x) * 0.5f, (leftShifted[9].y + rightShifted[9].y) * 0.5f)
            boldTagPaint.color = android.graphics.Color.argb(235, 47, 168, 110)
            drawContext.canvas.nativeCanvas.drawText("2-HAND SPAN", midSpan.x - 62f, midSpan.y - 12f, boldTagPaint)
            boldTagPaint.color = android.graphics.Color.argb(245, 243, 243, 241)

            drawAnatomicalHandInstance(
                pts = leftShifted,
                frame = frame,
                showShell = showAnatomyShell,
                alphaScale = 0.62f,
                tintOverride = StatusOk,
                isSecondary = true
            )
            drawAnatomicalHandInstance(
                pts = rightShifted,
                frame = frame,
                showShell = showAnatomyShell,
                alphaScale = 1.0f,
                tintOverride = null,
                isSecondary = false
            )
            drawPinchAndAnnotations(
                pts = rightShifted,
                frame = frame,
                showAnatomyLabels = showAnatomyLabels,
                showLandmarkIndices = showLandmarkIndices,
                showBoundingBox = false,
                activePose = activePose,
                labelPaint = labelPaint,
                boldTagPaint = boldTagPaint,
                subtleLabelPaint = subtleLabelPaint
            )
            return@Canvas
        }

        // 2. Motion trail for swipes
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
                style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // 3. Optional noisy raw skeleton ghost (amber wireframe behind anatomical shell)
        if (showRawGhost && frame.rawLandmarks.size == 21) {
            val ghost = frame.rawLandmarks.map { mapPt(it) }
            for ((_, edges) in HandConnections.BONE_GROUPS) {
                for ((a, b) in edges) {
                    drawLine(StatusWarn.copy(alpha = 0.45f), ghost[a], ghost[b], strokeWidth = 1.6f)
                }
            }
            ghost.forEach { drawCircle(StatusWarn.copy(alpha = 0.45f), radius = 2.4f, center = it) }
        }

        // 4. Main sculpted anatomical human hand skeleton
        drawAnatomicalHandInstance(
            pts = pts,
            frame = frame,
            showShell = showAnatomyShell,
            alphaScale = 1.0f,
            tintOverride = null,
            isSecondary = false
        )

        // 5. Pinch caliper, L-brackets, curl cues & anatomical callout labels
        drawPinchAndAnnotations(
            pts = pts,
            frame = frame,
            showAnatomyLabels = showAnatomyLabels,
            showLandmarkIndices = showLandmarkIndices,
            showBoundingBox = showBoundingBox,
            activePose = activePose,
            labelPaint = labelPaint,
            boldTagPaint = boldTagPaint,
            subtleLabelPaint = subtleLabelPaint
        )

        // Subtle posture badge near wrist
        if (metrics != null && showAnatomyLabels) {
            subtleLabelPaint.color = android.graphics.Color.argb(175, 180, 185, 196)
            drawContext.canvas.nativeCanvas.drawText(
                "CARPAL / WRIST",
                pts[0].x - 56f,
                (pts[0].y + 34.dp.toPx()).coerceAtMost(h - 10f),
                subtleLabelPaint
            )
        }
    }
}

private fun DrawScope.drawAnatomicalHandInstance(
    pts: List<Offset>,
    frame: GestureFrameOutput,
    showShell: Boolean,
    alphaScale: Float,
    tintOverride: Color?,
    isSecondary: Boolean
) {
    val metrics = frame.metrics
    val palmScalePx = hypot(pts[9].x - pts[0].x, pts[9].y - pts[0].y).coerceAtLeast(36f)
    val fingerUnit = (palmScalePx * 0.14f).coerceIn(7f, 22f)

    // Translucent soft-tissue human hand silhouette shell
    if (showShell) {
        val shellFill = (tintOverride ?: Color(0xFF23262F)).copy(alpha = 0.42f * alphaScale)
        val shellStroke = (tintOverride ?: Color(0xFF8C92A4)).copy(alpha = 0.48f * alphaScale)

        // Soft forearm / wrist cuff descending beneath landmark 0
        val wristDir = Offset(pts[0].x - pts[9].x, pts[0].y - pts[9].y)
        val wristLen = hypot(wristDir.x, wristDir.y).coerceAtLeast(1f)
        val wNorm = Offset(wristDir.x / wristLen, wristDir.y / wristLen)
        val wPerp = Offset(-wNorm.y, wNorm.x)
        val cuffHalfW = palmScalePx * 0.30f
        val cuffBottom = Offset(pts[0].x + wNorm.x * palmScalePx * 0.36f, pts[0].y + wNorm.y * palmScalePx * 0.36f)

        val palmPath = Path().apply {
            moveTo(pts[0].x - wPerp.x * cuffHalfW * 0.9f, pts[0].y - wPerp.y * cuffHalfW * 0.9f)
            lineTo(cuffBottom.x - wPerp.x * cuffHalfW, cuffBottom.y - wPerp.y * cuffHalfW)
            lineTo(cuffBottom.x + wPerp.x * cuffHalfW, cuffBottom.y + wPerp.y * cuffHalfW)
            lineTo(pts[0].x + wPerp.x * cuffHalfW * 0.9f, pts[0].y + wPerp.y * cuffHalfW * 0.9f)
            lineTo(pts[17].x + wPerp.x * fingerUnit * 0.85f, pts[17].y + wPerp.y * fingerUnit * 0.85f)
            quadraticTo(pts[13].x, pts[13].y - fingerUnit * 0.9f, pts[9].x, pts[9].y - fingerUnit * 1.15f)
            lineTo(pts[5].x - wPerp.x * fingerUnit * 0.75f, pts[5].y - wPerp.y * fingerUnit * 0.75f)
            quadraticTo(pts[1].x - wPerp.x * fingerUnit * 0.5f, pts[1].y, pts[0].x - wPerp.x * cuffHalfW * 0.9f, pts[0].y - wPerp.y * cuffHalfW * 0.9f)
            close()
        }
        drawPath(palmPath, color = shellFill)
        drawPath(palmPath, color = shellStroke, style = Stroke(width = 1.6f, join = StrokeJoin.Round))

        // Rounded translucent tissue sheath around every finger bone
        val fingerChains = listOf(
            listOf(1, 2, 3, 4),
            listOf(5, 6, 7, 8),
            listOf(9, 10, 11, 12),
            listOf(13, 14, 15, 16),
            listOf(17, 18, 19, 20)
        )
        fingerChains.forEachIndexed { fIdx, chain ->
            val widths = when (fIdx) {
                0 -> floatArrayOf(1.25f, 1.05f, 0.90f)
                4 -> floatArrayOf(0.82f, 0.70f, 0.58f)
                else -> floatArrayOf(1.00f, 0.84f, 0.70f)
            }
            for (i in 0 until chain.size - 1) {
                val a = pts[chain[i]]
                val b = pts[chain[i + 1]]
                drawLine(
                    color = shellFill,
                    start = a,
                    end = b,
                    strokeWidth = fingerUnit * widths[i] * 1.65f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    // Radiating sculpted metacarpal bones across palm (from carpal base 0 -> MCP knuckles 1,5,9,13,17)
    val mcpTargets = listOf(1, 5, 9, 13, 17)
    val metacarpalCol = (tintOverride ?: Color(0xFFD6D8DE)).copy(alpha = 0.58f * alphaScale)
    for (idx in mcpTargets) {
        drawSculptedBone(
            a = pts[0],
            b = pts[idx],
            shaftWidth = fingerUnit * 0.34f,
            condyleRadius = fingerUnit * 0.28f,
            fillColor = metacarpalCol,
            outlineColor = Color(0xFF0A0A0D).copy(alpha = 0.65f * alphaScale)
        )
    }
    // Transverse carpal arch ligament line connecting knuckles 5-9-13-17
    for (pair in listOf(5 to 9, 9 to 13, 13 to 17)) {
        drawLine(
            color = (tintOverride ?: Color(0xFF8C92A4)).copy(alpha = 0.55f * alphaScale),
            start = pts[pair.first],
            end = pts[pair.second],
            strokeWidth = 2.0f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f))
        )
    }

    // Carpal bone cluster mosaic inside wrist base (visual realism!)
    val carpalBase = pts[0]
    val carpalColor = (tintOverride ?: Color(0xFFDADCE2)).copy(alpha = 0.65f * alphaScale)
    for (off in listOf(
        Offset(-fingerUnit * 0.6f, -fingerUnit * 0.35f),
        Offset(0f, -fingerUnit * 0.45f),
        Offset(fingerUnit * 0.6f, -fingerUnit * 0.35f),
        Offset(-fingerUnit * 0.35f, fingerUnit * 0.1f),
        Offset(fingerUnit * 0.35f, fingerUnit * 0.1f)
    )) {
        drawCircle(carpalColor, radius = fingerUnit * 0.24f, center = carpalBase + off)
        drawCircle(Color(0xFF0D0D10).copy(alpha = 0.55f), radius = fingerUnit * 0.24f, center = carpalBase + off, style = Stroke(width = 1.0f))
    }

    // Sculpted phalanx bone capsules for all 5 fingers
    val fingerDefs = listOf(
        FingerName.THUMB to listOf(1, 2, 3, 4),
        FingerName.INDEX to listOf(5, 6, 7, 8),
        FingerName.MIDDLE to listOf(9, 10, 11, 12),
        FingerName.RING to listOf(13, 14, 15, 16),
        FingerName.PINKY to listOf(17, 18, 19, 20)
    )

    fingerDefs.forEachIndexed { fIdx, (_, chain) ->
        val fTel = metrics?.fingers?.getOrNull(fIdx)
        val isExt = fTel?.isExtended == true
        val isCrl = fTel?.isCurled == true
        val isPinchFinger = !isSecondary && frame.isPinchLatched && (fIdx == 0 || fIdx == 1)

        val boneFill = when {
            tintOverride != null -> tintOverride.copy(alpha = 0.80f * alphaScale)
            isPinchFinger -> SignalAccent.copy(alpha = 0.92f)
            isExt -> Color(0xFFF0F0EE).copy(alpha = 0.94f)
            isCrl -> Color(0xFF606370).copy(alpha = 0.82f)
            else -> Color(0xFFBFC3CE).copy(alpha = 0.88f)
        }
        val outlineCol = Color(0xFF0B0B0E).copy(alpha = 0.85f * alphaScale)

        val scales = when (fIdx) {
            0 -> floatArrayOf(0.56f, 0.48f, 0.42f)
            4 -> floatArrayOf(0.38f, 0.31f, 0.26f)
            else -> floatArrayOf(0.46f, 0.38f, 0.31f)
        }

        for (i in 0 until chain.size - 1) {
            drawSculptedBone(
                a = pts[chain[i]],
                b = pts[chain[i + 1]],
                shaftWidth = fingerUnit * scales[i],
                condyleRadius = fingerUnit * (scales[i] * 0.72f),
                fillColor = boneFill,
                outlineColor = outlineCol
            )
        }

        // Articulated joint capsule rings
        for (j in chain.indices) {
            val jp = pts[chain[j]]
            val isTip = j == chain.lastIndex
            if (isTip) {
                val tipCol = when {
                    tintOverride != null -> tintOverride.copy(alpha = alphaScale)
                    isPinchFinger -> SignalAccent
                    isExt -> StatusOk
                    else -> TextPrimary.copy(alpha = 0.80f)
                }
                drawCircle(Color(0xFF0A0A0D), radius = fingerUnit * 0.56f, center = jp)
                drawCircle(tipCol, radius = fingerUnit * 0.40f, center = jp)
                if (isExt || isPinchFinger) {
                    drawCircle(tipCol.copy(alpha = 0.30f), radius = fingerUnit * 0.88f, center = jp, style = Stroke(width = 1.6f))
                }
            } else {
                drawCircle(Color(0xFF101116), radius = fingerUnit * 0.30f, center = jp)
                drawCircle(
                    color = if (isPinchFinger) SignalAccent else Color(0xFFE5E7EC).copy(alpha = 0.9f * alphaScale),
                    radius = fingerUnit * 0.17f,
                    center = jp
                )
            }
        }
    }
}

/**
 * Draws an anatomical dog-bone shaped phalanx/metacarpal with flared condyle heads at both joints.
 */
private fun DrawScope.drawSculptedBone(
    a: Offset,
    b: Offset,
    shaftWidth: Float,
    condyleRadius: Float,
    fillColor: Color,
    outlineColor: Color
) {
    val len = hypot(b.x - a.x, b.y - a.y)
    if (len < 2f) return
    val angle = atan2(b.y - a.y, b.x - a.x)
    val nx = -sin(angle)
    val ny = cos(angle)
    val ux = cos(angle)
    val uy = sin(angle)

    val inset = (len * 0.16f).coerceAtMost(condyleRadius * 1.4f)
    val sA = Offset(a.x + ux * inset, a.y + uy * inset)
    val sB = Offset(b.x - ux * inset, b.y - uy * inset)

    // Bone shaft
    drawLine(outlineColor, sA, sB, strokeWidth = shaftWidth + 2.4f, cap = StrokeCap.Round)
    drawLine(fillColor, sA, sB, strokeWidth = shaftWidth, cap = StrokeCap.Round)

    // Flared joint condyles at ends
    val cOff = condyleRadius * 0.42f
    for (end in listOf(sA, sB)) {
        val left = Offset(end.x + nx * cOff, end.y + ny * cOff)
        val right = Offset(end.x - nx * cOff, end.y - ny * cOff)
        drawCircle(outlineColor, radius = condyleRadius * 0.72f + 1.1f, center = left)
        drawCircle(outlineColor, radius = condyleRadius * 0.72f + 1.1f, center = right)
        drawCircle(fillColor, radius = condyleRadius * 0.72f, center = left)
        drawCircle(fillColor, radius = condyleRadius * 0.72f, center = right)
    }

    // Subtle specular marrow highlight ridge along bone centerline
    drawLine(
        color = Color.White.copy(alpha = 0.22f),
        start = sA + Offset(nx * shaftWidth * 0.18f, ny * shaftWidth * 0.18f),
        end = sB + Offset(nx * shaftWidth * 0.18f, ny * shaftWidth * 0.18f),
        strokeWidth = (shaftWidth * 0.22f).coerceAtLeast(1f),
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawPinchAndAnnotations(
    pts: List<Offset>,
    frame: GestureFrameOutput,
    showAnatomyLabels: Boolean,
    showLandmarkIndices: Boolean,
    showBoundingBox: Boolean,
    activePose: GestureType,
    labelPaint: Paint,
    boldTagPaint: Paint,
    subtleLabelPaint: Paint
) {
    val metrics = frame.metrics

    // Optical corner ROI brackets
    if (showBoundingBox && metrics != null) {
        val minX = pts.minOf { it.x } - 16f
        val minY = pts.minOf { it.y } - 16f
        val maxX = pts.maxOf { it.x } + 16f
        val maxY = pts.maxOf { it.y } + 16f
        val bc = if (frame.isPinchLatched) SignalAccent else Color(0x66F3F3F1)
        val cLen = 14f
        drawLine(bc, Offset(minX, minY), Offset(minX + cLen, minY), 1.8f)
        drawLine(bc, Offset(minX, minY), Offset(minX, minY + cLen), 1.8f)
        drawLine(bc, Offset(maxX, minY), Offset(maxX - cLen, minY), 1.8f)
        drawLine(bc, Offset(maxX, minY), Offset(maxX, minY + cLen), 1.8f)
        drawLine(bc, Offset(minX, maxY), Offset(minX + cLen, maxY), 1.8f)
        drawLine(bc, Offset(minX, maxY), Offset(minX, maxY - cLen), 1.8f)
        drawLine(bc, Offset(maxX, maxY), Offset(maxX - cLen, maxY), 1.8f)
        drawLine(bc, Offset(maxX, maxY), Offset(maxX, maxY - cLen), 1.8f)
    }

    // Precision pinch caliper between thumb (4) and index (8)
    if (metrics != null) {
        val tPos = pts[4]
        val iPos = pts[8]
        val latched = frame.isPinchLatched
        val calCol = if (latched) SignalAccent else Color(0x99F3F3F1)
        drawLine(
            color = calCol,
            start = tPos,
            end = iPos,
            strokeWidth = if (latched) 3.2f else 1.6f,
            pathEffect = if (latched) null else PathEffect.dashPathEffect(floatArrayOf(6f, 5f))
        )
        val mid = Offset((tPos.x + iPos.x) * 0.5f, (tPos.y + iPos.y) * 0.5f)
        if (latched) {
            drawCircle(SignalAccent, radius = 16f, center = mid, style = Stroke(width = 2.0f))
        }
        boldTagPaint.color = if (latched) {
            android.graphics.Color.rgb(240, 78, 35)
        } else {
            android.graphics.Color.rgb(225, 225, 232)
        }
        drawContext.canvas.nativeCanvas.drawText(
            "%.2f".format(metrics.pinchRatio),
            mid.x + 12f,
            mid.y - 8f,
            boldTagPaint
        )
    }

    // Clean anatomical callout labels (only when enabled inside Lab)
    if (showAnatomyLabels) {
        val callouts = listOf(
            4 to "THUMB",
            8 to "INDEX",
            12 to "MID",
            16 to "RING",
            20 to "PINKY"
        )
        for ((idx, title) in callouts) {
            val pt = pts[idx]
            labelPaint.color = android.graphics.Color.argb(215, 220, 224, 232)
            drawContext.canvas.nativeCanvas.drawText(
                title,
                pt.x - 18f,
                (pt.y - 16f).coerceAtLeast(24f),
                labelPaint
            )
        }
        // Key bone-joint tags on the index finger column for anatomy guidance
        subtleLabelPaint.color = android.graphics.Color.argb(175, 47, 168, 110)
        drawContext.canvas.nativeCanvas.drawText("MCP", pts[5].x - 48f, pts[5].y + 4f, subtleLabelPaint)
        drawContext.canvas.nativeCanvas.drawText("PIP", pts[6].x - 46f, pts[6].y + 4f, subtleLabelPaint)
        drawContext.canvas.nativeCanvas.drawText("DIP", pts[7].x - 46f, pts[7].y + 4f, subtleLabelPaint)
    }

    // Optional numeric landmark indices 0–20
    if (showLandmarkIndices) {
        for (idx in pts.indices) {
            val pt = pts[idx]
            labelPaint.color = android.graphics.Color.argb(215, 243, 243, 241)
            drawContext.canvas.nativeCanvas.drawText(idx.toString(), pt.x + 9f, pt.y - 6f, labelPaint)
        }
    }

    // Directional guidance arrow for Thumb Up / Thumb Down
    if (activePose == GestureType.THUMB_UP || activePose == GestureType.THUMB_DOWN) {
        val dirY = if (activePose == GestureType.THUMB_UP) -1f else 1f
        val base = pts[4] + Offset(0f, dirY * 20f)
        val tip = base + Offset(0f, dirY * 26f)
        drawLine(StatusOk, base, tip, strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(StatusOk, tip, tip + Offset(-9f, -dirY * 9f), strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(StatusOk, tip, tip + Offset(9f, -dirY * 9f), strokeWidth = 3f, cap = StrokeCap.Round)
    }
}
