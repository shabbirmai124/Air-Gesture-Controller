package com.example.engine

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Anatomically proportioned 21-point 3D hand skeletons for the Interactive Simulation Lab.
 * Every posture is calibrated to pass through the EXACT same HandGeometry + OneEuroFilter +
 * GestureClassifier math pipeline used by the live CameraX + MediaPipe HandLandmarker feed.
 */
object SyntheticHandPoses {

    val availablePoses: List<GestureType> = listOf(
        GestureType.OPEN_PALM,
        GestureType.FOUR_FINGERS,
        GestureType.VULCAN,
        GestureType.PINCH,
        GestureType.OK_SIGN,
        GestureType.FIST,
        GestureType.POINT,
        GestureType.FINGER_GUN,
        GestureType.PEACE,
        GestureType.THREE_FINGERS,
        GestureType.THUMB_UP,
        GestureType.THUMB_DOWN,
        GestureType.PINKY_UP,
        GestureType.CALL_ME,
        GestureType.ROCK_ON,
        GestureType.SPIDERMAN
    )

    fun poseFor(
        gesture: GestureType,
        pinchGapOverride: Float? = null
    ): List<Vec3> {
        val base = when (gesture) {
            GestureType.OPEN_PALM -> openPalm()
            GestureType.FOUR_FINGERS -> fourFingers()
            GestureType.VULCAN -> vulcan()
            GestureType.PINCH -> pinch(gap = pinchGapOverride ?: 0.03f)
            GestureType.OK_SIGN -> okSign(gap = pinchGapOverride ?: 0.03f)
            GestureType.FIST -> fist()
            GestureType.POINT -> point()
            GestureType.FINGER_GUN -> fingerGun()
            GestureType.PEACE -> peace()
            GestureType.THREE_FINGERS -> threeFingers()
            GestureType.THUMB_UP -> thumbUp()
            GestureType.THUMB_DOWN -> thumbDown()
            GestureType.PINKY_UP -> pinkyUp()
            GestureType.CALL_ME -> callMe()
            GestureType.ROCK_ON -> rockOn()
            GestureType.SPIDERMAN -> spiderman()
            else -> openPalm()
        }
        return if (pinchGapOverride != null &&
            gesture == GestureType.OPEN_PALM
        ) {
            applyPinchBlend(base, pinchGapOverride)
        } else {
            base
        }
    }

    /**
     * Smoothly morphs current landmarks toward target landmarks and applies optional palm offset + jitter noise.
     */
    fun morphAndTransform(
        current: List<Vec3>,
        target: List<Vec3>,
        morphAlpha: Float,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        scaleFactor: Float = 1.0f,
        jitterAmplitude: Float = 0f
    ): List<Vec3> {
        val morphed = if (current.size == 21 && target.size == 21) {
            List(21) { i -> current[i].lerp(target[i], morphAlpha) }
        } else {
            target
        }
        return transform(morphed, offsetX, offsetY, scaleFactor, jitterAmplitude)
    }

    fun transform(
        landmarks: List<Vec3>,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
        scaleFactor: Float = 1.0f,
        jitterAmplitude: Float = 0f
    ): List<Vec3> {
        val cx = 0.5f
        val cy = 0.55f
        return landmarks.map { p ->
            val sx = cx + (p.x - cx) * scaleFactor + offsetX
            val sy = cy + (p.y - cy) * scaleFactor + offsetY
            val jx = if (jitterAmplitude > 0f) (Random.nextFloat() * 2f - 1f) * jitterAmplitude else 0f
            val jy = if (jitterAmplitude > 0f) (Random.nextFloat() * 2f - 1f) * jitterAmplitude else 0f
            val jz = if (jitterAmplitude > 0f) (Random.nextFloat() * 2f - 1f) * jitterAmplitude * 0.5f else 0f
            Vec3(
                x = (sx + jx).coerceIn(0.02f, 0.98f),
                y = (sy + jy).coerceIn(0.02f, 0.98f),
                z = p.z + jz
            )
        }
    }

    private fun applyPinchBlend(base: List<Vec3>, gap: Float): List<Vec3> {
        // Blend thumb tip (4) and index tip (8) smoothly together when pinch gap approaches 0
        val factor = (1f - (gap / 0.22f)).coerceIn(0f, 1f)
        if (factor <= 0.01f) return base
        val meet = Vec3(0.41f, 0.36f, -0.04f)
        val out = base.toMutableList()
        out[4] = out[4].lerp(meet + Vec3(-gap * 0.45f, 0.008f, 0f), factor)
        out[3] = out[3].lerp(Vec3(0.36f, 0.43f, -0.03f), factor * 0.8f)
        out[8] = out[8].lerp(meet + Vec3(gap * 0.45f, -0.008f, 0f), factor)
        out[7] = out[7].lerp(Vec3(0.42f, 0.39f, -0.02f), factor * 0.8f)
        out[6] = out[6].lerp(Vec3(0.42f, 0.44f, -0.01f), factor * 0.5f)
        return out
    }

    private fun openPalm(): List<Vec3> = listOf(
        // 0: Wrist
        Vec3(0.50f, 0.80f, 0.00f),
        // 1..4: Thumb extended outward
        Vec3(0.41f, 0.75f, -0.02f),
        Vec3(0.34f, 0.67f, -0.03f),
        Vec3(0.28f, 0.58f, -0.04f),
        Vec3(0.23f, 0.50f, -0.05f),
        // 5..8: Index extended
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.39f, 0.43f, -0.01f),
        Vec3(0.37f, 0.33f, -0.02f),
        Vec3(0.36f, 0.24f, -0.03f),
        // 9..12: Middle extended
        Vec3(0.50f, 0.54f, 0.00f),
        Vec3(0.50f, 0.40f, -0.01f),
        Vec3(0.50f, 0.29f, -0.02f),
        Vec3(0.50f, 0.19f, -0.03f),
        // 13..16: Ring extended
        Vec3(0.58f, 0.56f, 0.00f),
        Vec3(0.60f, 0.42f, -0.01f),
        Vec3(0.61f, 0.32f, -0.02f),
        Vec3(0.62f, 0.23f, -0.03f),
        // 17..20: Pinky extended
        Vec3(0.65f, 0.60f, 0.00f),
        Vec3(0.69f, 0.49f, -0.01f),
        Vec3(0.71f, 0.41f, -0.02f),
        Vec3(0.73f, 0.33f, -0.03f)
    )

    private fun pinch(gap: Float): List<Vec3> {
        val g = gap.coerceIn(0.01f, 0.22f)
        return listOf(
            Vec3(0.50f, 0.80f, 0.00f),
            // Thumb curling to meet index tip
            Vec3(0.41f, 0.74f, -0.02f),
            Vec3(0.35f, 0.63f, -0.03f),
            Vec3(0.36f, 0.50f, -0.04f),
            Vec3(0.40f - g * 0.45f, 0.38f + g * 0.25f, -0.05f),
            // Index arching toward thumb
            Vec3(0.43f, 0.56f, 0.00f),
            Vec3(0.43f, 0.45f, -0.01f),
            Vec3(0.43f, 0.37f, -0.02f),
            Vec3(0.41f + g * 0.45f, 0.36f - g * 0.30f, -0.03f),
            // Middle curled gently
            Vec3(0.50f, 0.55f, 0.00f),
            Vec3(0.52f, 0.53f, -0.04f),
            Vec3(0.52f, 0.63f, -0.06f),
            Vec3(0.51f, 0.68f, -0.05f),
            // Ring curled
            Vec3(0.57f, 0.57f, 0.00f),
            Vec3(0.59f, 0.56f, -0.04f),
            Vec3(0.59f, 0.65f, -0.06f),
            Vec3(0.57f, 0.70f, -0.05f),
            // Pinky curled
            Vec3(0.64f, 0.61f, 0.00f),
            Vec3(0.65f, 0.60f, -0.04f),
            Vec3(0.65f, 0.68f, -0.06f),
            Vec3(0.63f, 0.72f, -0.05f)
        )
    }

    private fun okSign(gap: Float): List<Vec3> {
        val g = gap.coerceIn(0.01f, 0.14f)
        return listOf(
            Vec3(0.50f, 0.80f, 0.00f),
            // Thumb meeting index tip in clean circle
            Vec3(0.41f, 0.74f, -0.02f),
            Vec3(0.35f, 0.62f, -0.03f),
            Vec3(0.36f, 0.50f, -0.04f),
            Vec3(0.39f - g * 0.35f, 0.40f + g * 0.15f, -0.05f),
            // Index arched down to thumb tip
            Vec3(0.42f, 0.56f, 0.00f),
            Vec3(0.41f, 0.45f, -0.01f),
            Vec3(0.41f, 0.39f, -0.02f),
            Vec3(0.40f + g * 0.35f, 0.39f - g * 0.25f, -0.03f),
            // Middle extended
            Vec3(0.50f, 0.54f, 0.00f),
            Vec3(0.51f, 0.40f, -0.01f),
            Vec3(0.52f, 0.29f, -0.02f),
            Vec3(0.53f, 0.20f, -0.03f),
            // Ring extended
            Vec3(0.58f, 0.56f, 0.00f),
            Vec3(0.60f, 0.42f, -0.01f),
            Vec3(0.62f, 0.32f, -0.02f),
            Vec3(0.63f, 0.23f, -0.03f),
            // Pinky extended
            Vec3(0.65f, 0.60f, 0.00f),
            Vec3(0.69f, 0.49f, -0.01f),
            Vec3(0.72f, 0.41f, -0.02f),
            Vec3(0.74f, 0.33f, -0.03f)
        )
    }

    private fun fist(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb tucked across curled fingers
        Vec3(0.42f, 0.74f, -0.03f),
        Vec3(0.39f, 0.64f, -0.05f),
        Vec3(0.45f, 0.60f, -0.07f),
        Vec3(0.51f, 0.61f, -0.08f),
        // Index curled tightly
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.42f, 0.56f, -0.06f),
        Vec3(0.43f, 0.67f, -0.08f),
        Vec3(0.43f, 0.71f, -0.05f),
        // Middle curled tightly
        Vec3(0.50f, 0.55f, 0.00f),
        Vec3(0.50f, 0.55f, -0.06f),
        Vec3(0.50f, 0.67f, -0.08f),
        Vec3(0.50f, 0.72f, -0.05f),
        // Ring curled tightly
        Vec3(0.57f, 0.57f, 0.00f),
        Vec3(0.57f, 0.57f, -0.06f),
        Vec3(0.57f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky curled tightly
        Vec3(0.64f, 0.61f, 0.00f),
        Vec3(0.64f, 0.61f, -0.06f),
        Vec3(0.63f, 0.70f, -0.08f),
        Vec3(0.62f, 0.73f, -0.05f)
    )

    private fun point(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb tucked
        Vec3(0.42f, 0.74f, -0.02f),
        Vec3(0.40f, 0.64f, -0.04f),
        Vec3(0.46f, 0.61f, -0.06f),
        Vec3(0.51f, 0.62f, -0.07f),
        // Index straight up
        Vec3(0.43f, 0.56f, 0.00f),
        Vec3(0.42f, 0.42f, -0.01f),
        Vec3(0.41f, 0.31f, -0.02f),
        Vec3(0.40f, 0.21f, -0.03f),
        // Middle curled
        Vec3(0.50f, 0.55f, 0.00f),
        Vec3(0.51f, 0.56f, -0.06f),
        Vec3(0.51f, 0.67f, -0.08f),
        Vec3(0.50f, 0.72f, -0.05f),
        // Ring curled
        Vec3(0.57f, 0.57f, 0.00f),
        Vec3(0.58f, 0.58f, -0.06f),
        Vec3(0.58f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky curled
        Vec3(0.64f, 0.61f, 0.00f),
        Vec3(0.64f, 0.61f, -0.06f),
        Vec3(0.63f, 0.70f, -0.08f),
        Vec3(0.62f, 0.73f, -0.05f)
    )

    private fun peace(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb tucked
        Vec3(0.42f, 0.74f, -0.02f),
        Vec3(0.40f, 0.64f, -0.04f),
        Vec3(0.47f, 0.62f, -0.06f),
        Vec3(0.53f, 0.63f, -0.07f),
        // Index extended angled left
        Vec3(0.43f, 0.56f, 0.00f),
        Vec3(0.39f, 0.42f, -0.01f),
        Vec3(0.36f, 0.31f, -0.02f),
        Vec3(0.34f, 0.21f, -0.03f),
        // Middle extended angled right
        Vec3(0.50f, 0.54f, 0.00f),
        Vec3(0.53f, 0.40f, -0.01f),
        Vec3(0.56f, 0.29f, -0.02f),
        Vec3(0.58f, 0.19f, -0.03f),
        // Ring curled
        Vec3(0.58f, 0.57f, 0.00f),
        Vec3(0.58f, 0.58f, -0.06f),
        Vec3(0.58f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky curled
        Vec3(0.64f, 0.61f, 0.00f),
        Vec3(0.64f, 0.61f, -0.06f),
        Vec3(0.63f, 0.70f, -0.08f),
        Vec3(0.62f, 0.73f, -0.05f)
    )

    private fun threeFingers(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb tucked
        Vec3(0.42f, 0.74f, -0.02f),
        Vec3(0.41f, 0.65f, -0.04f),
        Vec3(0.48f, 0.63f, -0.06f),
        Vec3(0.55f, 0.64f, -0.07f),
        // Index extended
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.38f, 0.42f, -0.01f),
        Vec3(0.36f, 0.31f, -0.02f),
        Vec3(0.34f, 0.21f, -0.03f),
        // Middle extended
        Vec3(0.50f, 0.54f, 0.00f),
        Vec3(0.50f, 0.40f, -0.01f),
        Vec3(0.50f, 0.29f, -0.02f),
        Vec3(0.50f, 0.19f, -0.03f),
        // Ring extended
        Vec3(0.58f, 0.56f, 0.00f),
        Vec3(0.61f, 0.42f, -0.01f),
        Vec3(0.63f, 0.32f, -0.02f),
        Vec3(0.65f, 0.23f, -0.03f),
        // Pinky curled
        Vec3(0.65f, 0.61f, 0.00f),
        Vec3(0.65f, 0.61f, -0.06f),
        Vec3(0.64f, 0.70f, -0.08f),
        Vec3(0.62f, 0.73f, -0.05f)
    )

    private fun thumbUp(): List<Vec3> = listOf(
        // Wrist bottom-right, palm sideways, thumb straight UP
        Vec3(0.58f, 0.72f, 0.00f),
        // Thumb pointing straight UP
        Vec3(0.48f, 0.64f, -0.02f),
        Vec3(0.46f, 0.52f, -0.03f),
        Vec3(0.45f, 0.40f, -0.04f),
        Vec3(0.45f, 0.28f, -0.05f),
        // Index curled sideways
        Vec3(0.46f, 0.53f, 0.00f),
        Vec3(0.40f, 0.53f, -0.06f),
        Vec3(0.48f, 0.55f, -0.08f),
        Vec3(0.54f, 0.56f, -0.05f),
        // Middle curled sideways
        Vec3(0.47f, 0.60f, 0.00f),
        Vec3(0.40f, 0.60f, -0.06f),
        Vec3(0.49f, 0.62f, -0.08f),
        Vec3(0.55f, 0.63f, -0.05f),
        // Ring curled sideways
        Vec3(0.49f, 0.66f, 0.00f),
        Vec3(0.42f, 0.66f, -0.06f),
        Vec3(0.50f, 0.68f, -0.08f),
        Vec3(0.56f, 0.68f, -0.05f),
        // Pinky curled sideways
        Vec3(0.52f, 0.71f, 0.00f),
        Vec3(0.45f, 0.71f, -0.06f),
        Vec3(0.52f, 0.73f, -0.08f),
        Vec3(0.57f, 0.73f, -0.05f)
    )

    private fun thumbDown(): List<Vec3> = thumbUp().map { p ->
        Vec3(x = p.x, y = 1.0f - p.y, z = p.z)
    }

    private fun fourFingers(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb tucked tightly across palm
        Vec3(0.42f, 0.74f, -0.02f),
        Vec3(0.42f, 0.65f, -0.04f),
        Vec3(0.49f, 0.63f, -0.06f),
        Vec3(0.56f, 0.65f, -0.07f),
        // Index extended
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.39f, 0.43f, -0.01f),
        Vec3(0.37f, 0.33f, -0.02f),
        Vec3(0.36f, 0.24f, -0.03f),
        // Middle extended
        Vec3(0.50f, 0.54f, 0.00f),
        Vec3(0.50f, 0.40f, -0.01f),
        Vec3(0.50f, 0.29f, -0.02f),
        Vec3(0.50f, 0.19f, -0.03f),
        // Ring extended
        Vec3(0.58f, 0.56f, 0.00f),
        Vec3(0.60f, 0.42f, -0.01f),
        Vec3(0.61f, 0.32f, -0.02f),
        Vec3(0.62f, 0.23f, -0.03f),
        // Pinky extended
        Vec3(0.65f, 0.60f, 0.00f),
        Vec3(0.69f, 0.49f, -0.01f),
        Vec3(0.71f, 0.41f, -0.02f),
        Vec3(0.73f, 0.33f, -0.03f)
    )

    private fun pinkyUp(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb tucked
        Vec3(0.42f, 0.74f, -0.02f),
        Vec3(0.40f, 0.64f, -0.04f),
        Vec3(0.46f, 0.61f, -0.06f),
        Vec3(0.51f, 0.62f, -0.07f),
        // Index curled tightly
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.42f, 0.56f, -0.06f),
        Vec3(0.43f, 0.67f, -0.08f),
        Vec3(0.43f, 0.71f, -0.05f),
        // Middle curled tightly
        Vec3(0.50f, 0.55f, 0.00f),
        Vec3(0.50f, 0.55f, -0.06f),
        Vec3(0.50f, 0.67f, -0.08f),
        Vec3(0.50f, 0.72f, -0.05f),
        // Ring curled tightly
        Vec3(0.57f, 0.57f, 0.00f),
        Vec3(0.57f, 0.57f, -0.06f),
        Vec3(0.57f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky extended straight up
        Vec3(0.65f, 0.60f, 0.00f),
        Vec3(0.68f, 0.47f, -0.01f),
        Vec3(0.71f, 0.37f, -0.02f),
        Vec3(0.73f, 0.27f, -0.03f)
    )

    private fun vulcan(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb extended outward
        Vec3(0.41f, 0.75f, -0.02f),
        Vec3(0.34f, 0.67f, -0.03f),
        Vec3(0.28f, 0.58f, -0.04f),
        Vec3(0.23f, 0.50f, -0.05f),
        // Index extended angled left pair
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.37f, 0.43f, -0.01f),
        Vec3(0.33f, 0.33f, -0.02f),
        Vec3(0.29f, 0.24f, -0.03f),
        // Middle extended close to index
        Vec3(0.49f, 0.54f, 0.00f),
        Vec3(0.44f, 0.40f, -0.01f),
        Vec3(0.40f, 0.29f, -0.02f),
        Vec3(0.36f, 0.19f, -0.03f),
        // Ring extended far right (wide central V-gap from middle)
        Vec3(0.57f, 0.56f, 0.00f),
        Vec3(0.63f, 0.42f, -0.01f),
        Vec3(0.68f, 0.32f, -0.02f),
        Vec3(0.73f, 0.23f, -0.03f),
        // Pinky extended close to ring
        Vec3(0.65f, 0.60f, 0.00f),
        Vec3(0.71f, 0.49f, -0.01f),
        Vec3(0.76f, 0.40f, -0.02f),
        Vec3(0.81f, 0.31f, -0.03f)
    )

    private fun callMe(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb extended straight outward
        Vec3(0.41f, 0.74f, -0.02f),
        Vec3(0.33f, 0.65f, -0.03f),
        Vec3(0.26f, 0.56f, -0.04f),
        Vec3(0.20f, 0.47f, -0.05f),
        // Index curled tightly
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.42f, 0.56f, -0.06f),
        Vec3(0.43f, 0.67f, -0.08f),
        Vec3(0.43f, 0.71f, -0.05f),
        // Middle curled tightly
        Vec3(0.50f, 0.55f, 0.00f),
        Vec3(0.50f, 0.55f, -0.06f),
        Vec3(0.50f, 0.67f, -0.08f),
        Vec3(0.50f, 0.72f, -0.05f),
        // Ring curled tightly
        Vec3(0.57f, 0.57f, 0.00f),
        Vec3(0.57f, 0.57f, -0.06f),
        Vec3(0.57f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky extended outward
        Vec3(0.65f, 0.60f, 0.00f),
        Vec3(0.70f, 0.48f, -0.01f),
        Vec3(0.74f, 0.39f, -0.02f),
        Vec3(0.78f, 0.30f, -0.03f)
    )

    private fun fingerGun(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb extended straight outward (L-shape)
        Vec3(0.41f, 0.74f, -0.02f),
        Vec3(0.32f, 0.66f, -0.03f),
        Vec3(0.24f, 0.57f, -0.04f),
        Vec3(0.18f, 0.49f, -0.05f),
        // Index straight up
        Vec3(0.43f, 0.56f, 0.00f),
        Vec3(0.42f, 0.42f, -0.01f),
        Vec3(0.41f, 0.31f, -0.02f),
        Vec3(0.40f, 0.21f, -0.03f),
        // Middle curled tightly
        Vec3(0.50f, 0.55f, 0.00f),
        Vec3(0.51f, 0.56f, -0.06f),
        Vec3(0.51f, 0.67f, -0.08f),
        Vec3(0.50f, 0.72f, -0.05f),
        // Ring curled tightly
        Vec3(0.57f, 0.57f, 0.00f),
        Vec3(0.58f, 0.58f, -0.06f),
        Vec3(0.58f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky curled tightly
        Vec3(0.64f, 0.61f, 0.00f),
        Vec3(0.64f, 0.61f, -0.06f),
        Vec3(0.63f, 0.70f, -0.08f),
        Vec3(0.62f, 0.73f, -0.05f)
    )

    private fun spiderman(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb extended outward
        Vec3(0.41f, 0.74f, -0.02f),
        Vec3(0.33f, 0.65f, -0.03f),
        Vec3(0.26f, 0.56f, -0.04f),
        Vec3(0.20f, 0.48f, -0.05f),
        // Index extended straight up
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.39f, 0.42f, -0.01f),
        Vec3(0.37f, 0.31f, -0.02f),
        Vec3(0.35f, 0.21f, -0.03f),
        // Middle curled tightly
        Vec3(0.50f, 0.55f, 0.00f),
        Vec3(0.50f, 0.56f, -0.06f),
        Vec3(0.50f, 0.67f, -0.08f),
        Vec3(0.50f, 0.72f, -0.05f),
        // Ring curled tightly
        Vec3(0.57f, 0.57f, 0.00f),
        Vec3(0.57f, 0.58f, -0.06f),
        Vec3(0.57f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky extended straight up
        Vec3(0.65f, 0.60f, 0.00f),
        Vec3(0.68f, 0.47f, -0.01f),
        Vec3(0.71f, 0.37f, -0.02f),
        Vec3(0.73f, 0.27f, -0.03f)
    )

    private fun rockOn(): List<Vec3> = listOf(
        Vec3(0.50f, 0.80f, 0.00f),
        // Thumb tucked
        Vec3(0.42f, 0.74f, -0.02f),
        Vec3(0.41f, 0.64f, -0.04f),
        Vec3(0.48f, 0.62f, -0.06f),
        Vec3(0.54f, 0.63f, -0.07f),
        // Index extended
        Vec3(0.42f, 0.56f, 0.00f),
        Vec3(0.39f, 0.42f, -0.01f),
        Vec3(0.37f, 0.31f, -0.02f),
        Vec3(0.35f, 0.21f, -0.03f),
        // Middle curled
        Vec3(0.50f, 0.55f, 0.00f),
        Vec3(0.50f, 0.56f, -0.06f),
        Vec3(0.50f, 0.67f, -0.08f),
        Vec3(0.50f, 0.72f, -0.05f),
        // Ring curled
        Vec3(0.57f, 0.57f, 0.00f),
        Vec3(0.57f, 0.58f, -0.06f),
        Vec3(0.57f, 0.68f, -0.08f),
        Vec3(0.56f, 0.72f, -0.05f),
        // Pinky extended
        Vec3(0.65f, 0.60f, 0.00f),
        Vec3(0.68f, 0.47f, -0.01f),
        Vec3(0.71f, 0.37f, -0.02f),
        Vec3(0.73f, 0.27f, -0.03f)
    )

    /**
     * Generates a realistic circular motion path offset for continuous demo/calibration inspection.
     */
    fun idleBreathOffset(timeSec: Float): Pair<Float, Float> {
        return (sin(timeSec * 1.1f) * 0.018f) to (cos(timeSec * 1.5f) * 0.012f)
    }
}
