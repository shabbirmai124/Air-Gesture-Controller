package com.airgesture.controller.core

/**
 * Top-level interaction mode for AirGesture Controller.
 */
enum class AppMode(val label: String) {
    MUSIC("Music"),
    SLIDES("Slides"),
    GAME("Game")
}

/**
 * Visual clutch / readiness state shown in the top control pill.
 */
enum class EngineStatus(val label: String) {
    SLEEPING("SLEEPING"),
    ARMING("ARMING"),
    ACTIVE("ACTIVE")
}

/**
 * Four-stage finite state machine node illuminated in the State Machine card.
 */
enum class StateMachinePhase(val label: String) {
    IDLE("IDLE"),
    ARMED("ARMED"),
    ACTIVE("ACTIVE"),
    COOLDOWN("COOLDOWN")
}

/**
 * Normalized 3D landmark matching MediaPipe's 21-point hand topology (0..20).
 */
data class LandmarkPoint(
    val x: Float,
    val y: Float,
    val z: Float = 0f
)

/**
 * Frame geometry and timing metadata supplied by the camera analyzer.
 */
data class FrameMeta(
    val width: Int,
    val height: Int,
    val timestampMs: Long,
    val isFrontCamera: Boolean,
    val rotationDegrees: Int = 0
)

/**
 * Single selected hand observation after multi-hand ownership resolution.
 */
data class HandObservation(
    val landmarks: List<LandmarkPoint>,
    val handedness: String,
    val confidence: Float,
    val frameMeta: FrameMeta,
    val handIndex: Int = 0
)

/**
 * Aspect-ratio corrected landmarks and palm-span scale factor.
 */
data class NormalizedHand(
    val correctedLandmarks: List<LandmarkPoint>,
    val rawLandmarks: List<LandmarkPoint>,
    val palmSpan: Float,
    val aspectRatio: Float,
    val palmCenterRaw: LandmarkPoint
)

/**
 * Ergonomic lower-center active zone box in normalized [0..1] viewport coordinates.
 */
data class ActiveZoneBox(
    val left: Float = 0.18f,
    val top: Float = 0.42f,
    val right: Float = 0.82f,
    val bottom: Float = 0.94f
) {
    fun contains(x: Float, y: Float): Boolean {
        return x in left..right && y in top..bottom
    }

    fun normalizeX(x: Float): Float {
        val width = (right - left).coerceAtLeast(0.05f)
        return ((x - left) / width).coerceIn(0f, 1f)
    }

    fun normalizeY(y: Float): Float {
        val height = (bottom - top).coerceAtLeast(0.05f)
        return ((y - top) / height).coerceIn(0f, 1f)
    }
}

/**
 * Per-frame extracted biomechanical feature vector driving pose & gesture logic.
 */
data class FeatureVector(
    val timestampMs: Long,
    val pinchRatio: Float,
    val pinchMidpointY: Float,
    val pinchMidpointX: Float,
    val palmCenterX: Float,
    val palmCenterY: Float,
    val wristX: Float,
    val wristY: Float,
    val palmSpan: Float,
    val palmVelocityX: Float,
    val palmVelocityY: Float,
    val twoFingerVelocityY: Float,
    val indexTipX: Float,
    val indexTipY: Float,
    val thumbExtended: Boolean,
    val indexExtended: Boolean,
    val middleExtended: Boolean,
    val ringExtended: Boolean,
    val pinkyExtended: Boolean,
    val inActiveZone: Boolean,
    val steerAxis: Float,
    val handedness: String
)

/**
 * Static hand pose classification.
 */
enum class StaticPose {
    NONE,
    PINCH,
    CLOSED_FIST,
    OPEN_PALM,
    INDEX_POINT,
    TWO_FINGER_UP
}

/**
 * Discrete & continuous gesture events dispatched across modes.
 */
sealed class GestureEvent(val id: String, val displayLabel: String) {
    data object PlayPause : GestureEvent("music_play_pause", "Play / Pause")
    data class SetVolumePercent(val percent: Int) : GestureEvent("music_volume", "Volume Slide")
    data object NextTrack : GestureEvent("music_next", "Next Track")
    data object PreviousTrack : GestureEvent("music_prev", "Previous Track")
    data object ToggleMute : GestureEvent("music_mute", "Mute / Unmute")

    data object NextSlide : GestureEvent("slides_next", "Next Slide")
    data object PreviousSlide : GestureEvent("slides_prev", "Previous Slide")
    data class LaserPointer(val x: Float, val y: Float, val visible: Boolean) :
        GestureEvent("slides_laser", "Laser Pointer")

    data object ToggleClutch : GestureEvent("clutch_toggle", "Toggle Clutch")

    data class GameSteer(val axis: Float) : GestureEvent("game_steer", "Steer Axis")
    data class GameAction(val pressed: Boolean) : GestureEvent("game_action", "Jump / Fire")
    data object GameBoost : GestureEvent("game_boost", "Boost Flick")
}

/**
 * User-configurable and calibrated thresholds persisted via DataStore.
 */
data class GestureConfig(
    val pinchEngageThreshold: Float = 0.28f,
    val pinchReleaseThreshold: Float = 0.38f,
    val pinchArmingMs: Long = 140L,
    val pinchCooldownMs: Long = 600L,
    val waveWindowMs: Long = 300L,
    val waveMinDistancePalm: Float = 1.15f,
    val waveRatioHV: Float = 2.0f,
    val waveCooldownMs: Long = 800L,
    val retractionLockoutMs: Long = 820L,
    val fistHoldMs: Long = 800L,
    val clutchHoldMs: Long = 1000L,
    val autoSleepIdleMs: Long = 15_000L,
    val volumeDeadbandPercent: Float = 2.5f,
    val volumeMaxUpdateHz: Int = 18,
    val gamePinchDebounceMs: Long = 20L,
    val gameSteerDeadZone: Float = 0.08f,
    val boostVelocityThreshold: Float = 1.45f,
    val boostCooldownMs: Long = 550L,
    val activeZoneGateEnabled: Boolean = true,
    val openPalmClutchEnabled: Boolean = true,
    val pointerMinCutoff: Float = 0.5f,
    val defaultMinCutoff: Float = 1.2f,
    val oneEuroBeta: Float = 0.04f,
    val remoteBridgeEnabled: Boolean = false,
    val remoteBridgeUrl: String = "ws://192.168.1.10:8765",
    val remoteBridgeToken: String = "airgesture-local",
    val activeZone: ActiveZoneBox = ActiveZoneBox(),
    val calibrationCompleted: Boolean = false,
    val showSkeleton: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false
) {
    /**
     * Clamps out-of-range or NaN values back into safe operational bounds.
     */
    fun sanitized(): GestureConfig {
        val safeEngage = if (pinchEngageThreshold.isFinite()) pinchEngageThreshold.coerceIn(0.12f, 0.50f) else 0.28f
        val safeRelease = if (pinchReleaseThreshold.isFinite()) {
            pinchReleaseThreshold.coerceIn(safeEngage + 0.06f, 0.70f)
        } else {
            (safeEngage + 0.10f).coerceAtMost(0.70f)
        }
        return copy(
            pinchEngageThreshold = safeEngage,
            pinchReleaseThreshold = safeRelease,
            pinchArmingMs = pinchArmingMs.coerceIn(40L, 400L),
            pinchCooldownMs = pinchCooldownMs.coerceIn(200L, 2000L),
            waveWindowMs = waveWindowMs.coerceIn(250L, 350L),
            waveRatioHV = if (waveRatioHV.isFinite()) waveRatioHV.coerceIn(1.5f, 4.0f) else 2.0f,
            waveCooldownMs = waveCooldownMs.coerceIn(400L, 2000L),
            retractionLockoutMs = retractionLockoutMs.coerceIn(500L, 2000L),
            fistHoldMs = fistHoldMs.coerceIn(400L, 2000L),
            clutchHoldMs = clutchHoldMs.coerceIn(500L, 2500L),
            autoSleepIdleMs = autoSleepIdleMs.coerceIn(5_000L, 60_000L),
            volumeDeadbandPercent = if (volumeDeadbandPercent.isFinite()) volumeDeadbandPercent.coerceIn(1f, 8f) else 2.5f,
            volumeMaxUpdateHz = volumeMaxUpdateHz.coerceIn(5, 20),
            pointerMinCutoff = if (pointerMinCutoff.isFinite()) pointerMinCutoff.coerceIn(0.2f, 2.5f) else 0.5f,
            defaultMinCutoff = if (defaultMinCutoff.isFinite()) defaultMinCutoff.coerceIn(0.5f, 4.0f) else 1.2f,
            oneEuroBeta = if (oneEuroBeta.isFinite()) oneEuroBeta.coerceIn(0.005f, 0.5f) else 0.04f,
            activeZone = ActiveZoneBox(
                left = if (activeZone.left.isFinite()) activeZone.left.coerceIn(0.05f, 0.40f) else 0.18f,
                top = if (activeZone.top.isFinite()) activeZone.top.coerceIn(0.15f, 0.60f) else 0.42f,
                right = if (activeZone.right.isFinite()) activeZone.right.coerceIn(0.60f, 0.95f) else 0.82f,
                bottom = if (activeZone.bottom.isFinite()) activeZone.bottom.coerceIn(0.70f, 0.98f) else 0.94f
            )
        )
    }
}

enum class LightingStatus(val label: String) {
    GOOD("Good Light"),
    LOW("Low Light"),
    BACKLIT("Too Bright");

    companion object {
        fun classify(averageLuma: Int): LightingStatus {
            return when {
                averageLuma < 55 -> LOW
                averageLuma > 215 -> BACKLIT
                else -> GOOD
            }
        }
    }
}

/**
 * Telemetry snapshot emitted to the UI.
 */
data class TelemetryState(
    val fps: Int = 0,
    val inferenceLatencyMs: Long = 0L,
    val cameraLabel: String = "Front Camera 640x480 @ 30 FPS",
    val delegateName: String = "CPU",
    val averageLuma: Int = 128,
    val lightingStatus: LightingStatus = LightingStatus.GOOD,
    val lastError: String? = null
)

/**
 * Live state for the built-in Sandbox Music Player and hardware media status.
 */
data class MediaUiState(
    val isPlaying: Boolean = false,
    val isMuted: Boolean = false,
    val volumePercent: Int = 55,
    val trackIndex: Int = 0,
    val tracks: List<TrackInfo> = defaultTracks
)

data class TrackInfo(
    val title: String,
    val artist: String,
    val durationLabel: String
)

private val defaultTracks = listOf(
    TrackInfo("Midnight Telemetry", "AirGesture Lab", "03:42"),
    TrackInfo("Cyan Vector Pulse", "Kinetics Audio", "04:08"),
    TrackInfo("Zero Latency Flow", "On-Device Ensemble", "02:56")
)

/**
 * Slide deck item rendered in Slides mode & Sandbox.
 */
data class SlideItem(
    val index: Int,
    val title: String,
    val subtitle: String,
    val bullets: List<String>
)

data class SlidesUiState(
    val currentSlide: Int = 0,
    val totalSlides: Int = 3,
    val laserVisible: Boolean = false,
    val laserX: Float = 0.5f,
    val laserY: Float = 0.5f,
    val slides: List<SlideItem> = defaultSlides
)

private val defaultSlides = listOf(
    SlideItem(
        index = 1,
        title = "AirGesture Architecture",
        subtitle = "100% On-Device Computer Vision",
        bullets = listOf(
            "CameraX RGBA_8888 stream with KEEP_ONLY_LATEST backpressure",
            "MediaPipe HandLandmarker LIVE_STREAM with GPU-to-CPU fallback",
            "Aspect-ratio corrected, palm-span normalized 21-point landmarks"
        )
    ),
    SlideItem(
        index = 2,
        title = "Zero-Chatter Gesture Math",
        subtitle = "Hysteresis, Filtering & Safety Gates",
        bullets = listOf(
            "Dual-threshold pinch hysteresis (0.28 engage / 0.38 release)",
            "One Euro Filter with >4-frame dropout state reset",
            "Active-zone gating, open-palm clutch & 15s idle auto-sleep"
        )
    ),
    SlideItem(
        index = 3,
        title = "Cross-Mode Dispatch",
        subtitle = "Music, Slides & 60 FPS Air Game",
        bullets = listOf(
            "AudioManager media keys with 18 Hz rate-capped volume slides",
            "Smooth 0.5 Hz laser pointer synced with built-in deck presenter",
            "Optional authenticated local WebSocket bridge for PC control"
        )
    )
)

/**
 * Immutable snapshot of the playable Air Game canvas state.
 */
data class GameEntity(
    val id: Long,
    val x: Float,
    val y: Float,
    val speed: Float,
    val radius: Float,
    val isEnergyOrb: Boolean
)

data class GameUiState(
    val playerX: Float = 0.5f,
    val playerY: Float = 0.84f,
    val steerAxis: Float = 0.5f,
    val isActionPressed: Boolean = false,
    val isBoosting: Boolean = false,
    val boostCharge: Float = 1f,
    val score: Int = 0,
    val highScore: Int = 0,
    val lives: Int = 3,
    val isGameOver: Boolean = false,
    val entities: List<GameEntity> = emptyList(),
    val projectTiles: List<GameProjectile> = emptyList()
)

data class GameProjectile(
    val id: Long,
    val x: Float,
    val y: Float
)

/**
 * Describes a single gesture row displayed in Active Mode Gestures card.
 */
data class GestureCatalogItem(
    val eventId: String,
    val title: String,
    val cue: String,
    val actionLabel: String
)

/**
 * Complete HUD UI state consumed by MainScreen and sub-screens.
 */
data class AirGestureUiState(
    val mode: AppMode = AppMode.MUSIC,
    val engineStatus: EngineStatus = EngineStatus.SLEEPING,
    val phase: StateMachinePhase = StateMachinePhase.IDLE,
    val isPausedKillSwitch: Boolean = false,
    val useFrontCamera: Boolean = true,
    val sandboxOpen: Boolean = false,
    val calibrationOpen: Boolean = false,
    val onboardingOpen: Boolean = false,
    val inMiniMode: Boolean = false,
    val config: GestureConfig = GestureConfig(),
    val telemetry: TelemetryState = TelemetryState(),
    val observation: HandObservation? = null,
    val features: FeatureVector? = null,
    val pinchRatio: Float = 1f,
    val holdProgress: Float = 0f,
    val holdLabel: String = "",
    val lastTriggeredEventId: String? = null,
    val lastTriggeredLabel: String = "Ready",
    val lastTriggeredTimestampMs: Long = 0L,
    val mediaState: MediaUiState = MediaUiState(),
    val slidesState: SlidesUiState = SlidesUiState(),
    val gameState: GameUiState = GameUiState(),
    val remoteConnected: Boolean = false,
    val remoteStatusText: String = "Disconnected"
)
