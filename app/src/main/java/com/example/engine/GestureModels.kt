package com.example.engine

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class GestureType(
    val displayName: String,
    val shortLabel: String,
    val ruleSummary: String,
    val isDirectionalSwipe: Boolean = false
) {
    NONE("No Gesture", "IDLE", "Awaiting hand"),
    OPEN_PALM("Open Palm", "PALM", "5/5 extended"),
    PINCH("Pinch", "PINCH", "Thumb–Index < engage"),
    OK_SIGN("OK Sign", "OK", "Pinch + 3–5 extended"),
    FIST("Fist", "FIST", "0/5 extended"),
    POINT("Air Point", "POINT", "Index only extended"),
    PEACE("Peace / Two", "PEACE", "Index + Middle ext"),
    THREE_FINGERS("Three Fingers", "THREE", "Idx + Mid + Ring ext"),
    THUMB_UP("Thumb Up", "THM+", "Thumb up, others curled"),
    THUMB_DOWN("Thumb Down", "THM-", "Thumb down, others curled"),
    ROCK_ON("Rock On", "ROCK", "Index + Pinky ext"),
    SWIPE_LEFT("Swipe Left", "SWP←", "Vx < -threshold", true),
    SWIPE_RIGHT("Swipe Right", "SWP→", "Vx > +threshold", true),
    SWIPE_UP("Swipe Up", "SWP↑", "Vy < -threshold", true),
    SWIPE_DOWN("Swipe Down", "SWP↓", "Vy > +threshold", true);

    companion object {
        val mappableGestures: List<GestureType> = listOf(
            OPEN_PALM,
            PINCH,
            OK_SIGN,
            FIST,
            POINT,
            PEACE,
            THREE_FINGERS,
            THUMB_UP,
            THUMB_DOWN,
            ROCK_ON,
            SWIPE_LEFT,
            SWIPE_RIGHT,
            SWIPE_UP,
            SWIPE_DOWN
        )
    }
}

@Serializable
enum class SystemAction(val displayName: String, val shortCode: String) {
    NONE("No Action", "—"),
    TOGGLE_PLAY_PAUSE("Play / Pause Media", "PLAY"),
    NEXT_TRACK("Next Track", "NEXT"),
    PREV_TRACK("Previous Track", "PREV"),
    VOLUME_UP("Volume +10%", "VOL+"),
    VOLUME_DOWN("Volume -10%", "VOL-"),
    TOGGLE_MUTE("Toggle Mute", "MUTE"),
    BRIGHTNESS_UP("Brightness +12%", "BRT+"),
    BRIGHTNESS_DOWN("Brightness -12%", "BRT-"),
    CURSOR_CLICK("Air Cursor Click", "CLK"),
    SCROLL_UP("Scroll Feed Up", "SCR↑"),
    SCROLL_DOWN("Scroll Feed Down", "SCR↓"),
    TOGGLE_ARM("Arm / Standby Toggle", "LOCK"),
    OPEN_MUSIC_APP("Open Music App", "MUS"),
    OPEN_DIALER("Open Phone Dialer", "CALL"),
    OPEN_CAMERA_APP("Open Camera App", "CAM"),
    OPEN_ASSISTANT("Voice Assistant", "VOX"),
    TOGGLE_FLASHLIGHT("Toggle Flashlight", "TORCH"),
    GO_HOME("Go to Home Screen", "HOME")
}

@Serializable
enum class ControlMode(val label: String) {
    MEDIA("Media"),
    VOLUME("Volume"),
    BRIGHTNESS("Bright"),
    CURSOR("Cursor")
}

enum class FingerName(val label: String, val shortLabel: String) {
    THUMB("Thumb", "THM"),
    INDEX("Index", "IDX"),
    MIDDLE("Middle", "MID"),
    RING("Ring", "RNG"),
    PINKY("Pinky", "PNK")
}

enum class FingerState(val label: String) {
    EXTENDED("EXT"),
    HALF("HLF"),
    CURLED("CRL")
}

enum class TrackingSource(val label: String) {
    CAMERA("ON-DEVICE CV"),
    SIMULATION("SIMULATION BENCH")
}

@Immutable
data class Vec3(val x: Float, val y: Float, val z: Float = 0f) {
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun times(scalar: Float) = Vec3(x * scalar, y * scalar, z * scalar)

    fun lerp(target: Vec3, t: Float): Vec3 {
        val c = t.coerceIn(0f, 1f)
        return Vec3(
            x = x + (target.x - x) * c,
            y = y + (target.y - y) * c,
            z = z + (target.z - z) * c
        )
    }
}

@Immutable
data class BoundingBoxNorm(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

@Immutable
data class FingerTelemetry(
    val name: FingerName,
    val state: FingerState,
    val mcpPipAngleDeg: Float,
    val pipDipAngleDeg: Float,
    val extensionRatio: Float,
    val curlNormalized: Float
) {
    val isExtended: Boolean get() = state == FingerState.EXTENDED
    val isCurled: Boolean get() = state == FingerState.CURLED
}

@Immutable
data class HandGeometryMetrics(
    val palmScale: Float,
    val palmWidth: Float,
    val estimatedDistanceCm: Float,
    val palmCenter: Vec3,
    val wristRollDeg: Float,
    val pinchRatio: Float,
    val middlePinchRatio: Float,
    val ringPinchRatio: Float,
    val pinkyPinchRatio: Float,
    val fingers: List<FingerTelemetry>,
    val extendedMask: String,
    val extendedCount: Int,
    val thumbVerticalDir: Float,
    val bounds: BoundingBoxNorm,
    val indexTip: Vec3,
    val thumbTip: Vec3
)

@Immutable
data class SwipeTelemetry(
    val vxPalmPerSec: Float = 0f,
    val vyPalmPerSec: Float = 0f,
    val speedPalmPerSec: Float = 0f,
    val linearity: Float = 0f,
    val lastDetectedSwipe: GestureType = GestureType.NONE,
    val trailPoints: List<Vec3> = emptyList()
)

@Immutable
data class GestureFrameOutput(
    val timestampMs: Long,
    val source: TrackingSource,
    val handedness: String,
    val rawLandmarks: List<Vec3>,
    val smoothedLandmarks: List<Vec3>,
    val metrics: HandGeometryMetrics?,
    val rawGesture: GestureType,
    val stableGesture: GestureType,
    val committedEvent: GestureType?,
    val confidence: Float,
    val isPinchLatched: Boolean,
    val debounceProgress: Float,
    val cooldownRemainingMs: Long,
    val swipe: SwipeTelemetry,
    val inferenceLatencyMs: Float,
    val fps: Float,
    val rawTipSpeed: Float,
    val filteredTipSpeed: Float
)

@Immutable
data class GestureEventEntry(
    val id: Long,
    val timestampFormatted: String,
    val gesture: GestureType,
    val action: SystemAction,
    val confidencePct: Int,
    val latencyMs: Float,
    val source: TrackingSource,
    val detail: String
)

@Serializable
data class GestureConfig(
    val isArmed: Boolean = true,
    val controlMode: ControlMode = ControlMode.VOLUME,
    val useFrontCamera: Boolean = true,
    val mirrorPreview: Boolean = true,
    val showSkeleton: Boolean = true,
    val showLandmarkIndices: Boolean = false,
    val showBoundingBox: Boolean = true,
    val showTelemetryHud: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val oneEuroMinCutoff: Float = 1.2f,
    val oneEuroBeta: Float = 0.04f,
    val detectionConfidence: Float = 0.50f,
    val trackingConfidence: Float = 0.45f,
    val pinchEngageThreshold: Float = 0.30f,
    val pinchReleaseThreshold: Float = 0.44f,
    val debounceFrames: Int = 4,
    val cooldownMs: Long = 450L,
    val swipeVelocityThreshold: Float = 1.75f,
    val screenPrivacySecure: Boolean = false,
    val quickDialNumber: String = "",
    val mappings: Map<GestureType, SystemAction> = defaultMappings()
) {
    companion object {
        fun defaultMappings(): Map<GestureType, SystemAction> = mapOf(
            GestureType.OPEN_PALM to SystemAction.TOGGLE_PLAY_PAUSE,
            GestureType.PINCH to SystemAction.CURSOR_CLICK,
            GestureType.OK_SIGN to SystemAction.TOGGLE_PLAY_PAUSE,
            GestureType.FIST to SystemAction.TOGGLE_MUTE,
            GestureType.POINT to SystemAction.NONE,
            GestureType.PEACE to SystemAction.NEXT_TRACK,
            GestureType.THREE_FINGERS to SystemAction.BRIGHTNESS_UP,
            GestureType.THUMB_UP to SystemAction.VOLUME_UP,
            GestureType.THUMB_DOWN to SystemAction.VOLUME_DOWN,
            GestureType.ROCK_ON to SystemAction.TOGGLE_ARM,
            GestureType.SWIPE_LEFT to SystemAction.PREV_TRACK,
            GestureType.SWIPE_RIGHT to SystemAction.NEXT_TRACK,
            GestureType.SWIPE_UP to SystemAction.SCROLL_UP,
            GestureType.SWIPE_DOWN to SystemAction.SCROLL_DOWN
        )
    }
}

object HandConnections {
    val BONE_GROUPS: List<Pair<FingerName?, List<Pair<Int, Int>>>> = listOf(
        // Palm frame
        null to listOf(0 to 5, 5 to 9, 9 to 13, 13 to 17, 0 to 17),
        // Thumb
        FingerName.THUMB to listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4),
        // Index
        FingerName.INDEX to listOf(5 to 6, 6 to 7, 7 to 8),
        // Middle
        FingerName.MIDDLE to listOf(9 to 10, 10 to 11, 11 to 12),
        // Ring
        FingerName.RING to listOf(13 to 14, 14 to 15, 15 to 16),
        // Pinky
        FingerName.PINKY to listOf(17 to 18, 18 to 19, 19 to 20)
    )

    val ALL_FINGERTIP_INDICES = listOf(4, 8, 12, 16, 20)
}
