package com.example.engine

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Scale- and rotation-invariant geometric feature extractor for MediaPipe 21-point hand skeletons.
 */
object HandGeometry {

    /**
     * @param aspectRatio Frame width / height ratio (e.g. 0.75 for 480x640 portrait, 1.333 for 640x480 landscape,
     * 1.778 for 16:9). Multiplies horizontal deltas so distances and angles stay physically isotropic.
     */
    fun extract(landmarks: List<Vec3>, aspectRatio: Float = 1.0f): HandGeometryMetrics? {
        if (landmarks.size != 21) return null
        val ar = aspectRatio.coerceIn(0.4f, 2.6f)

        val wrist = landmarks[0]
        val thumbCmc = landmarks[1]
        val thumbMcp = landmarks[2]
        val thumbIp = landmarks[3]
        val thumbTip = landmarks[4]

        val indexMcp = landmarks[5]
        val middleMcp = landmarks[9]
        val ringMcp = landmarks[13]
        val pinkyMcp = landmarks[17]
        val indexTip = landmarks[8]

        // Reference palm length (wrist -> middle MCP) guarantees scale invariance across camera distances
        val palmScale = distance3D(wrist, middleMcp, ar).coerceAtLeast(0.04f)
        val palmWidth = distance3D(indexMcp, pinkyMcp, ar).coerceAtLeast(0.03f)

        // Approximate hand distance from camera assuming ~9.5 cm average wrist-to-middle-MCP length
        val estimatedDistanceCm = (12.8f / palmScale).coerceIn(18f, 160f)

        val palmCenter = Vec3(
            x = (wrist.x + indexMcp.x + middleMcp.x + ringMcp.x + pinkyMcp.x) / 5f,
            y = (wrist.y + indexMcp.y + middleMcp.y + ringMcp.y + pinkyMcp.y) / 5f,
            z = (wrist.z + indexMcp.z + middleMcp.z + ringMcp.z + pinkyMcp.z) / 5f
        )

        // Wrist roll angle relative to vertical axis (0° = fingers pointing straight up)
        val wristRollRad = atan2((middleMcp.x - wrist.x) * ar, wrist.y - middleMcp.y)
        val wristRollDeg = wristRollRad * (180f / PI.toFloat())

        // Pinch ratios normalized by aspect-corrected palmScale
        val pinchRatio = distance3D(thumbTip, indexTip, ar) / palmScale
        val middlePinchRatio = distance3D(thumbTip, landmarks[12], ar) / palmScale
        val ringPinchRatio = distance3D(thumbTip, landmarks[16], ar) / palmScale
        val pinkyPinchRatio = distance3D(thumbTip, landmarks[20], ar) / palmScale

        // Inter-finger abduction (spread) ratios normalized by palm width for split-pose detection (e.g., Vulcan)
        val indexMiddleSpread = distance2D(indexTip, landmarks[12], ar) / palmWidth
        val middleRingSpread = distance2D(landmarks[12], landmarks[16], ar) / palmWidth
        val ringPinkySpread = distance2D(landmarks[16], landmarks[20], ar) / palmWidth

        // Thumb vertical direction in image coordinates (-1 = pointing UP, +1 = pointing DOWN)
        val thumbDirY = (thumbTip.y - thumbCmc.y) / distance2D(thumbTip, thumbCmc, ar).coerceAtLeast(0.01f)

        val thumbTelemetry = computeThumbTelemetry(
            wrist = wrist,
            cmc = thumbCmc,
            mcp = thumbMcp,
            ip = thumbIp,
            tip = thumbTip,
            indexMcp = indexMcp,
            pinkyMcp = pinkyMcp,
            palmScale = palmScale,
            aspectRatio = ar
        )

        val indexTelemetry = computeFingerTelemetry(FingerName.INDEX, wrist, landmarks, 5, 6, 7, 8, palmScale, ar)
        val middleTelemetry = computeFingerTelemetry(FingerName.MIDDLE, wrist, landmarks, 9, 10, 11, 12, palmScale, ar)
        val ringTelemetry = computeFingerTelemetry(FingerName.RING, wrist, landmarks, 13, 14, 15, 16, palmScale, ar)
        val pinkyTelemetry = computeFingerTelemetry(FingerName.PINKY, wrist, landmarks, 17, 18, 19, 20, palmScale, ar)

        val fingers = listOf(thumbTelemetry, indexTelemetry, middleTelemetry, ringTelemetry, pinkyTelemetry)
        val extendedMask = fingers.joinToString("") { if (it.isExtended) "1" else "0" }
        val extendedCount = fingers.count { it.isExtended }

        var minX = 1f
        var maxX = 0f
        var minY = 1f
        var maxY = 0f
        for (p in landmarks) {
            minX = min(minX, p.x)
            maxX = max(maxX, p.x)
            minY = min(minY, p.y)
            maxY = max(maxY, p.y)
        }

        return HandGeometryMetrics(
            palmScale = palmScale,
            palmWidth = palmWidth,
            estimatedDistanceCm = estimatedDistanceCm,
            palmCenter = palmCenter,
            wristRollDeg = wristRollDeg,
            pinchRatio = pinchRatio,
            middlePinchRatio = middlePinchRatio,
            ringPinchRatio = ringPinchRatio,
            pinkyPinchRatio = pinkyPinchRatio,
            fingers = fingers,
            extendedMask = extendedMask,
            extendedCount = extendedCount,
            thumbVerticalDir = thumbDirY,
            bounds = BoundingBoxNorm(
                left = minX.coerceIn(0f, 1f),
                top = minY.coerceIn(0f, 1f),
                right = maxX.coerceIn(0f, 1f),
                bottom = maxY.coerceIn(0f, 1f)
            ),
            indexTip = indexTip,
            thumbTip = thumbTip,
            indexMiddleSpread = indexMiddleSpread,
            middleRingSpread = middleRingSpread,
            ringPinkySpread = ringPinkySpread
        )
    }

    private fun computeThumbTelemetry(
        wrist: Vec3,
        cmc: Vec3,
        mcp: Vec3,
        ip: Vec3,
        tip: Vec3,
        indexMcp: Vec3,
        pinkyMcp: Vec3,
        palmScale: Float,
        aspectRatio: Float
    ): FingerTelemetry {
        // Straightness angles: 180° = fully straight
        val mcpAngle = jointAngleDegrees(cmc, mcp, ip, aspectRatio)
        val ipAngle = jointAngleDegrees(mcp, ip, tip, aspectRatio)
        // Distance from thumb tip to pinky MCP normalized to palm scale detects thumb tucked across palm
        val spreadToPinky = distance3D(tip, pinkyMcp, aspectRatio) / palmScale
        val spreadToIndexMcp = distance3D(tip, indexMcp, aspectRatio) / palmScale
        val tipToWrist = distance3D(tip, wrist, aspectRatio) / palmScale

        val extensionScore = (spreadToPinky * 0.45f) + (spreadToIndexMcp * 0.35f) + (tipToWrist * 0.20f)
        val straightness = ((mcpAngle + ipAngle) / 360f).coerceIn(0f, 1f)

        val state = when {
            mcpAngle > 134f && ipAngle > 130f && spreadToIndexMcp > 0.38f && spreadToPinky > 0.80f -> FingerState.EXTENDED
            mcpAngle < 120f || ipAngle < 118f || spreadToIndexMcp < 0.28f -> FingerState.CURLED
            else -> FingerState.HALF
        }

        val curlNormalized = (1f - ((mcpAngle - 95f) / 85f) * 0.5f - ((ipAngle - 95f) / 85f) * 0.5f)
            .coerceIn(0f, 1f)

        return FingerTelemetry(
            name = FingerName.THUMB,
            state = state,
            mcpPipAngleDeg = mcpAngle,
            pipDipAngleDeg = ipAngle,
            extensionRatio = (extensionScore * straightness).coerceIn(0f, 1.5f),
            curlNormalized = curlNormalized
        )
    }

    private fun computeFingerTelemetry(
        name: FingerName,
        wrist: Vec3,
        landmarks: List<Vec3>,
        mcpIdx: Int,
        pipIdx: Int,
        dipIdx: Int,
        tipIdx: Int,
        palmScale: Float,
        aspectRatio: Float
    ): FingerTelemetry {
        val mcp = landmarks[mcpIdx]
        val pip = landmarks[pipIdx]
        val dip = landmarks[dipIdx]
        val tip = landmarks[tipIdx]

        // Vector interior angle: 180° = straight, ~60°-90° = tightly curled
        val pipAngle = jointAngleDegrees(mcp, pip, dip, aspectRatio)
        val dipAngle = jointAngleDegrees(pip, dip, tip, aspectRatio)

        val tipDist = distance3D(wrist, tip, aspectRatio)
        val pipDist = distance3D(wrist, pip, aspectRatio).coerceAtLeast(0.01f)
        val extensionRatio = tipDist / pipDist
        val mcpToTipRatio = distance3D(mcp, tip, aspectRatio) / palmScale

        val state = when {
            pipAngle >= 134f && dipAngle >= 130f && extensionRatio >= 1.10f -> FingerState.EXTENDED
            pipAngle <= 118f || extensionRatio <= 0.98f || mcpToTipRatio <= 0.42f -> FingerState.CURLED
            else -> FingerState.HALF
        }

        val avgAngle = (pipAngle + dipAngle) * 0.5f
        val curlNormalized = (1f - (avgAngle - 75f) / 105f).coerceIn(0f, 1f)

        return FingerTelemetry(
            name = name,
            state = state,
            mcpPipAngleDeg = pipAngle,
            pipDipAngleDeg = dipAngle,
            extensionRatio = extensionRatio,
            curlNormalized = curlNormalized
        )
    }

    fun jointAngleDegrees(a: Vec3, b: Vec3, c: Vec3, aspectRatio: Float = 1.0f): Float {
        val abx = (a.x - b.x) * aspectRatio
        val aby = a.y - b.y
        val abz = (a.z - b.z) * aspectRatio
        val cbx = (c.x - b.x) * aspectRatio
        val cby = c.y - b.y
        val cbz = (c.z - b.z) * aspectRatio
        val lenAb = sqrt(abx * abx + aby * aby + abz * abz)
        val lenCb = sqrt(cbx * cbx + cby * cby + cbz * cbz)
        if (lenAb < 1e-5f || lenCb < 1e-5f) return 180f
        val cosTheta = ((abx * cbx + aby * cby + abz * cbz) / (lenAb * lenCb)).coerceIn(-1f, 1f)
        return acos(cosTheta) * (180f / PI.toFloat())
    }

    fun distance2D(a: Vec3, b: Vec3, aspectRatio: Float = 1.0f): Float {
        val dx = (a.x - b.x) * aspectRatio
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    fun distance3D(a: Vec3, b: Vec3, aspectRatio: Float = 1.0f): Float {
        val dx = (a.x - b.x) * aspectRatio
        val dy = a.y - b.y
        val dz = (a.z - b.z) * aspectRatio * 0.45f // Dampen monocular z-depth noise
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}
