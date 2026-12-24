package com.example.ui

import android.app.Application
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.control.SystemActionExecutor
import com.example.control.SystemControlSnapshot
import com.example.cv.EmptyFrameTelemetry
import com.example.cv.FrameDimensions
import com.example.cv.RawHandDetection
import com.example.data.GesturePreferencesRepository
import com.example.engine.ControlMode
import com.example.engine.GestureClassifier
import com.example.engine.GestureConfig
import com.example.engine.GestureEventEntry
import com.example.engine.GestureFrameOutput
import com.example.engine.GestureType
import com.example.engine.HandGeometry
import com.example.engine.HandLandmarkSmoother
import com.example.engine.SwipeTelemetry
import com.example.engine.SyntheticHandPoses
import com.example.engine.SystemAction
import com.example.engine.TrackingSource
import com.example.engine.Vec3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

enum class CalibrationPhase {
    IDLE,
    OPEN_PALM,
    PINCH_CLOSE,
    REST_STABILITY,
    COMPLETE
}

@Immutable
data class CalibrationState(
    val phase: CalibrationPhase = CalibrationPhase.IDLE,
    val progress: Float = 0f,
    val openPinchRatioAvg: Float = 0f,
    val closedPinchRatioAvg: Float = 0f,
    val restJitterAvg: Float = 0f,
    val recommendedEngage: Float = 0.30f,
    val recommendedRelease: Float = 0.44f,
    val recommendedMinCutoff: Float = 1.2f
)

@Immutable
data class LabSimControls(
    val selectedPose: GestureType = GestureType.OPEN_PALM,
    val pinchGapOverride: Float? = null,
    val jitterNoise: Float = 0.004f,
    val handScale: Float = 1.0f,
    val palmOffsetX: Float = 0f,
    val palmOffsetY: Float = 0f,
    val autoSequence: Boolean = false,
    val isDraggingPalm: Boolean = false,
    val showRawOverlay: Boolean = false
)

@Immutable
data class VelocitySample(val raw: Float, val filtered: Float)

@Immutable
data class AirGestureUiState(
    val config: GestureConfig = GestureConfig(),
    val latestCameraFrame: GestureFrameOutput? = null,
    val latestSimFrame: GestureFrameOutput? = null,
    val frameDimensions: FrameDimensions = FrameDimensions(),
    val systemSnapshot: SystemControlSnapshot = SystemControlSnapshot(),
    val simControls: LabSimControls = LabSimControls(),
    val velocityHistory: List<VelocitySample> = emptyList(),
    val eventLog: List<GestureEventEntry> = emptyList(),
    val lastBannerMessage: String = "",
    val lastBannerTimestampMs: Long = 0L,
    val cameraError: String? = null,
    val activeDelegate: String = "CPU",
    val calibration: CalibrationState = CalibrationState(),
    val isLabActive: Boolean = false,
    val useSimInTrack: Boolean = false,
    val windowBrightness: Float? = null,
    val clickRippleCounter: Int = 0,
    val hoveredAirTargetIndex: Int? = null,
    val airTargetDwellProgress: Float = 0f,
    val isIndexPointerVisible: Boolean = false,
    val screenPointerX: Float = 0.5f,
    val screenPointerY: Float = 0.5f,
    val screenPointerDwellProgress: Float = 0f,
    val screenPointerClickEventId: Int = 0,
    val screenPointerLastClickLabel: String = "",
    val isPalmHeightVolumeActive: Boolean = false,
    val isSpanControlActive: Boolean = false
)

@Immutable
data class AirPointerTarget(
    val label: String,
    val action: SystemAction,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

class GestureViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val CONTINUOUS_DEADBAND_PCT = 2.5f
        const val CONTINUOUS_UPDATE_MIN_INTERVAL_MS = 55L // ~18 Hz cap to avoid AudioManager flooding
        const val IDLE_AUTO_SLEEP_MS = 15_000L
        const val AIR_TARGET_DWELL_MS = 700L
        const val AIR_TARGET_COOLDOWN_MS = 900L
        const val GLOBAL_POINTER_DWELL_MS = 750L
        const val GLOBAL_POINTER_COOLDOWN_MS = 1_050L
        const val GLOBAL_POINTER_STEADY_RADIUS = 0.048f

        fun mapIndexTipToScreen(tipX: Float, tipY: Float, sensitivity: Float): Pair<Float, Float> {
            val s = sensitivity.coerceIn(1.0f, 2.2f)
            val sx = (0.5f + (tipX - 0.5f) * s).coerceIn(0.01f, 0.99f)
            val sy = (0.5f + (tipY - 0.5f) * s).coerceIn(0.01f, 0.99f)
            return sx to sy
        }

        val AIR_POINTER_TARGETS: List<AirPointerTarget> = run {
            val specs = listOf(
                "PREV" to SystemAction.PREV_TRACK,
                "PLAY" to SystemAction.TOGGLE_PLAY_PAUSE,
                "NEXT" to SystemAction.NEXT_TRACK,
                "MUTE" to SystemAction.TOGGLE_MUTE,
                "VOL+" to SystemAction.VOLUME_UP,
                "BRT+" to SystemAction.BRIGHTNESS_UP
            )
            val margin = 0.04f
            val gap = 0.016f
            val totalW = 1f - margin * 2f - gap * (specs.size - 1)
            val itemW = totalW / specs.size
            specs.mapIndexed { idx, (label, action) ->
                val l = margin + idx * (itemW + gap)
                AirPointerTarget(
                    label = label,
                    action = action,
                    left = l,
                    top = 0.14f,
                    right = l + itemW,
                    bottom = 0.27f
                )
            }
        }
    }

    private val repo = GesturePreferencesRepository(application)
    private val executor = SystemActionExecutor(application)
    private val cameraClassifier = GestureClassifier()
    private val simClassifier = GestureClassifier()
    private val secondarySmoother = HandLandmarkSmoother(minCutoff = 2.2f, beta = 0.12f)

    private val _uiState = MutableStateFlow(
        AirGestureUiState(systemSnapshot = executor.currentSnapshot())
    )
    val uiState: StateFlow<AirGestureUiState> = _uiState.asStateFlow()

    // Strictly main-thread serialized state (all camera callbacks marshal onto Main.immediate)
    private var eventIdCounter = 1L
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    // Smooth morphing state for Simulation Lab
    private var currentSimLandmarks: List<Vec3> = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
    private var simSwipeAnimType: GestureType? = null
    private var simSwipeAnimStartMs: Long = 0L
    private var autoSeqLastSwitchMs: Long = 0L
    private var autoSeqIndex: Int = 0

    // Calibration sample accumulators
    private val calibOpenPinchSamples = mutableListOf<Float>()
    private val calibClosedPinchSamples = mutableListOf<Float>()
    private val calibJitterSamples = mutableListOf<Float>()
    private var calibPhaseStartMs: Long = 0L

    // Continuous pinch control tracking (deadband + 18 Hz rate-limiter)
    private var lastPinchControlY: Float? = null
    private var lastPinchVolumeAccum: Float = 0f
    private var lastPinchBrightnessAccum: Float = 0f
    private var lastAppliedVolumePct: Float = -1f
    private var lastAppliedBrightnessPct: Float = -1f
    private var lastThumbIndexRatio: Float? = null
    private var lastContinuousUpdateMs: Long = 0L
    private var lastTwoHandSpread: Float? = null
    private var lastHandSeenMs: Long = 0L
    private var hasSeenHandInSession: Boolean = false
    private var hoveredTargetIdx: Int? = null
    private var hoverStartMs: Long = 0L
    private var lastAirTargetFireMs: Long = 0L
    private var screenDwellAnchorX: Float? = null
    private var screenDwellAnchorY: Float? = null
    private var screenDwellStartMs: Long = 0L
    private var lastScreenPointerClickMs: Long = 0L
    private var torchToggleHandler: ((Boolean) -> Boolean)? = null

    init {
        viewModelScope.launch {
            repo.configFlow.collect { loaded ->
                cameraClassifier.updateConfig(loaded)
                simClassifier.updateConfig(loaded)
                secondarySmoother.updateParams(loaded.oneEuroMinCutoff, loaded.oneEuroBeta)
                _uiState.update { it.copy(config = loaded) }
            }
        }
        startSimulationLoop()
    }

    private var lastFrameDelayQueryMs: Long = 0L
    private var cachedFrameDelayMs: Long = 16L
    private val velocityHistoryDeque = ArrayDeque<VelocitySample>(48)

    private fun resolveDeviceFrameDelayMs(nowMs: Long = SystemClock.uptimeMillis()): Long {
        if (lastFrameDelayQueryMs > 0L && (nowMs - lastFrameDelayQueryMs) < 2000L) {
            return cachedFrameDelayMs
        }
        val hz = runCatching {
            val dm = getApplication<Application>().getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
        }.getOrNull() ?: 60f
        val clampedHz = hz.coerceIn(30f, 120f)
        val delayMs = (1000f / clampedHz).toLong().coerceIn(8L, 33L)
        cachedFrameDelayMs = delayMs
        lastFrameDelayQueryMs = nowMs
        return delayMs
    }

    private fun startSimulationLoop() {
        viewModelScope.launch {
            val startTime = SystemClock.uptimeMillis()
            while (true) {
                val cur = _uiState.value
                val shouldTickSim = cur.isLabActive ||
                    cur.useSimInTrack ||
                    (cur.calibration.phase != CalibrationPhase.IDLE &&
                        cur.calibration.phase != CalibrationPhase.COMPLETE &&
                        cur.latestCameraFrame?.metrics == null)

                val loopNowMs = SystemClock.uptimeMillis()
                val frameDelayMs = resolveDeviceFrameDelayMs(loopNowMs)
                if (shouldTickSim) {
                    tickSimulation(loopNowMs, startTime)
                    delay(frameDelayMs)
                } else {
                    checkIdleAutoSleep(loopNowMs)
                    delay(33L)
                }
            }
        }
    }

    private fun checkIdleAutoSleep(nowMs: Long) {
        val state = _uiState.value
        val cfg = state.config
        if (cfg.autoSleepEnabled && cfg.isArmed && cfg.commandsEnabled && !state.isLabActive && !state.useSimInTrack &&
            hasSeenHandInSession && (nowMs - lastHandSeenMs) >= IDLE_AUTO_SLEEP_MS
        ) {
            hasSeenHandInSession = false
            lastPinchControlY = null
            updateConfig { it.copy(isArmed = false) }
            _uiState.update {
                it.copy(
                    lastBannerMessage = "Auto-Sleep → STANDBY (15s idle)",
                    lastBannerTimestampMs = nowMs
                )
            }
        }
    }

    private fun tickSimulation(nowMs: Long, startMs: Long) {
        val controls = _uiState.value.simControls

        // Handle auto-sequence showcase cycle across all 10 static poses
        if (controls.autoSequence && nowMs - autoSeqLastSwitchMs >= 2100L) {
            autoSeqLastSwitchMs = nowMs
            autoSeqIndex = (autoSeqIndex + 1) % SyntheticHandPoses.availablePoses.size
            val nextPose = SyntheticHandPoses.availablePoses[autoSeqIndex]
            _uiState.update {
                it.copy(simControls = it.simControls.copy(selectedPose = nextPose, pinchGapOverride = null))
            }
        }

        val activeControls = _uiState.value.simControls
        val target = SyntheticHandPoses.poseFor(
            gesture = activeControls.selectedPose,
            pinchGapOverride = activeControls.pinchGapOverride
        )

        // Check active swipe animation trajectory
        var swipeOffX = 0f
        var swipeOffY = 0f
        val activeSwipe = simSwipeAnimType
        if (activeSwipe != null) {
            val elapsed = (nowMs - simSwipeAnimStartMs) / 360f
            if (elapsed >= 1f) {
                simSwipeAnimType = null
            } else {
                val wave = sin(elapsed * Math.PI).toFloat() * 0.28f
                when (activeSwipe) {
                    GestureType.SWIPE_RIGHT -> swipeOffX = (elapsed - 0.5f) * 0.52f
                    GestureType.SWIPE_LEFT -> swipeOffX = (0.5f - elapsed) * 0.52f
                    GestureType.SWIPE_UP -> swipeOffY = (0.5f - elapsed) * 0.44f
                    GestureType.SWIPE_DOWN -> swipeOffY = (elapsed - 0.5f) * 0.44f
                    else -> {}
                }
                if (wave > 0f && (activeSwipe == GestureType.SWIPE_LEFT || activeSwipe == GestureType.SWIPE_RIGHT)) {
                    swipeOffY -= wave * 0.04f
                }
            }
        }

        val (breathX, breathY) = if (!activeControls.isDraggingPalm && activeSwipe == null) {
            SyntheticHandPoses.idleBreathOffset((nowMs - startMs) / 1000f)
        } else 0f to 0f

        val morphed = SyntheticHandPoses.morphAndTransform(
            current = currentSimLandmarks,
            target = target,
            morphAlpha = 0.28f,
            offsetX = (activeControls.palmOffsetX + swipeOffX + breathX).coerceIn(-0.38f, 0.38f),
            offsetY = (activeControls.palmOffsetY + swipeOffY + breathY).coerceIn(-0.32f, 0.32f),
            scaleFactor = activeControls.handScale,
            jitterAmplitude = 0f
        )
        currentSimLandmarks = morphed

        // Inject configurable sensor jitter noise before feeding One-Euro filter
        val noisyFrame = SyntheticHandPoses.transform(
            landmarks = morphed,
            jitterAmplitude = activeControls.jitterNoise
        )

        val simLatency = 6.2f + (activeControls.jitterNoise * 90f)
        val output = simClassifier.processFrame(
            rawLandmarks = noisyFrame,
            handedness = "Right",
            timestampMs = nowMs,
            inferenceLatencyMs = simLatency,
            source = TrackingSource.SIMULATION
        )

        handleFrameOutput(output)
    }

    /**
     * Thread-safe entrypoint from MediaPipe LIVE_STREAM callback thread.
     * Marshals onto Main.immediate so all state, classifier, and calibration mutations stay serialized.
     */
    fun onCameraDetection(detection: RawHandDetection) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            val newDims = FrameDimensions(
                width = detection.frameWidth,
                height = detection.frameHeight,
                isFrontCamera = detection.isFrontCamera,
                mirrorHorizontal = detection.mirrorHorizontal
            )
            val aspectRatio = if (detection.frameHeight > 0) {
                detection.frameWidth.toFloat() / detection.frameHeight.toFloat()
            } else 1.0f
            val cfg = _uiState.value.config
            val allHands = detection.allHands.ifEmpty {
                listOf(com.example.cv.DetectedHandData(detection.landmarks, detection.handedness))
            }

            // Smart active-zone selection: if 2 hands are visible, prefer whichever hand is inside the active zone
            val primaryIdx = if (allHands.size >= 2 && cfg.activeZoneEnabled) {
                val found = allHands.indexOfFirst { h ->
                    val wrist = h.landmarks.getOrNull(0)
                    val mcp = h.landmarks.getOrNull(9)
                    if (wrist != null && mcp != null) {
                        val px = (wrist.x + mcp.x) * 0.5f
                        val py = (wrist.y + mcp.y) * 0.5f
                        px in cfg.activeZoneLeft..cfg.activeZoneRight && py in cfg.activeZoneTop..cfg.activeZoneBottom
                    } else false
                }
                if (found >= 0) found else 0
            } else 0

            val primaryHand = allHands[primaryIdx]
            val secondaryHand = if (allHands.size >= 2) allHands[1 - primaryIdx] else null
            val smoothedSecondary = if (secondaryHand != null) {
                secondarySmoother.smooth(secondaryHand.landmarks, detection.timestampMs)
            } else {
                secondarySmoother.reset()
                emptyList()
            }

            lastHandSeenMs = SystemClock.uptimeMillis()
            hasSeenHandInSession = true
            val rawOutput = cameraClassifier.processFrame(
                rawLandmarks = primaryHand.landmarks,
                handedness = primaryHand.handedness,
                timestampMs = detection.timestampMs,
                inferenceLatencyMs = detection.latencyMs,
                source = TrackingSource.CAMERA,
                aspectRatio = aspectRatio
            )
            val output = rawOutput.copy(
                secondaryLandmarks = smoothedSecondary,
                secondaryHandedness = secondaryHand?.handedness.orEmpty(),
                handCount = if (secondaryHand != null) 2 else 1
            )

            // Optional Two-Hand Pinch-Spread Volume / Brightness control when BOTH hands actively pinch
            val isCameraPrimary = !_uiState.value.isLabActive && !_uiState.value.useSimInTrack
            if (isCameraPrimary && cfg.isArmed && cfg.commandsEnabled && smoothedSecondary.size == 21 && output.isPinchLatched && output.metrics != null &&
                (cfg.controlMode == ControlMode.VOLUME || cfg.controlMode == ControlMode.BRIGHTNESS)
            ) {
                val secMetrics = HandGeometry.extract(smoothedSecondary, aspectRatio)
                val secPinched = secMetrics != null && secMetrics.pinchRatio < cfg.pinchReleaseThreshold
                if (secPinched) {
                    val spread = HandGeometry.distance2D(output.metrics.palmCenter, secMetrics!!.palmCenter, aspectRatio)
                    val prevSpread = lastTwoHandSpread
                    val nowUptime = SystemClock.uptimeMillis()
                    if (prevSpread != null) {
                        val delta = (spread - prevSpread) * 210f
                        if (kotlin.math.abs(delta) >= CONTINUOUS_DEADBAND_PCT &&
                            (nowUptime - lastContinuousUpdateMs) >= CONTINUOUS_UPDATE_MIN_INTERVAL_MS
                        ) {
                            lastContinuousUpdateMs = nowUptime
                            lastTwoHandSpread = spread
                            if (cfg.controlMode == ControlMode.VOLUME) {
                                lastPinchVolumeAccum = (lastPinchVolumeAccum + delta).coerceIn(0f, 100f)
                                val applied = executor.setVolumePercent(lastPinchVolumeAccum.toInt())
                                _uiState.update {
                                    it.copy(
                                        systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY)
                                            .copy(volumePercent = applied),
                                        lastBannerMessage = "2-Hand Volume → $applied%",
                                        lastBannerTimestampMs = nowUptime
                                    )
                                }
                            } else {
                                lastPinchBrightnessAccum = (lastPinchBrightnessAccum + delta).coerceIn(5f, 100f)
                                val b = executor.setBrightnessPercent(lastPinchBrightnessAccum.toInt())
                                _uiState.update {
                                    it.copy(
                                        windowBrightness = b,
                                        systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY),
                                        lastBannerMessage = "2-Hand Brightness → ${(b * 100).toInt()}%",
                                        lastBannerTimestampMs = nowUptime
                                    )
                                }
                            }
                        }
                    } else {
                        val snap = _uiState.value.systemSnapshot
                        lastPinchVolumeAccum = snap.volumePercent.toFloat()
                        lastPinchBrightnessAccum = snap.brightnessPercent.toFloat()
                        lastTwoHandSpread = spread
                    }
                } else {
                    lastTwoHandSpread = null
                }
            } else {
                lastTwoHandSpread = null
            }

            handleFrameOutput(output, incomingFrameDims = newDims, clearCameraError = true)
        }
    }

    /**
     * Thread-safe entrypoint for empty camera frames so FPS & latency stay live even without a hand in view.
     */
    fun onCameraNoHand(telemetry: EmptyFrameTelemetry) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            val newDims = FrameDimensions(
                width = telemetry.frameWidth,
                height = telemetry.frameHeight,
                isFrontCamera = telemetry.isFrontCamera,
                mirrorHorizontal = telemetry.mirrorHorizontal
            )
            secondarySmoother.reset()
            lastTwoHandSpread = null
            val output = cameraClassifier.processNoHand(
                timestampMs = telemetry.timestampMs,
                inferenceLatencyMs = telemetry.latencyMs,
                source = TrackingSource.CAMERA
            )
            handleFrameOutput(output, incomingFrameDims = newDims)
        }
    }

    private fun handleFrameOutput(
        output: GestureFrameOutput,
        incomingFrameDims: FrameDimensions? = null,
        clearCameraError: Boolean = false
    ) {
        val state = _uiState.value
        val cfg = state.config

        // Feed live calibration wizard if running
        if (state.calibration.phase != CalibrationPhase.IDLE && state.calibration.phase != CalibrationPhase.COMPLETE) {
            val sourceMatches = if (state.isLabActive || state.useSimInTrack || state.latestCameraFrame?.metrics == null) {
                output.source == TrackingSource.SIMULATION
            } else {
                output.source == TrackingSource.CAMERA
            }
            if (sourceMatches) {
                advanceCalibration(output)
            }
        }

        // Only execute system actions from active primary stream
        val isPrimary = if (state.isLabActive || state.useSimInTrack) {
            output.source == TrackingSource.SIMULATION
        } else {
            output.source == TrackingSource.CAMERA
        }

        var pendingPointerUpdate = false
        var pendingClearPointer = false
        var pendingCx = state.systemSnapshot.cursorX
        var pendingCy = state.systemSnapshot.cursorY
        var pendingHovered: Int? = null
        var pendingDwell = 0f
        var pendingShowGlobalPtr = false
        var pendingSx = state.screenPointerX
        var pendingSy = state.screenPointerY
        var pendingGlobalDwell = 0f
        var pendingGlobalClickBump = 0
        var pendingGlobalClickLabel = ""

        if (isPrimary) {
            val nowMs = SystemClock.uptimeMillis()
            // Update air cursor coordinates smoothly from index tip when hand present
            val tip = output.metrics?.indexTip
            if (tip != null) {
                val cx = tip.x.coerceIn(0.02f, 0.98f)
                val cy = tip.y.coerceIn(0.02f, 0.98f)
                val (sx, sy) = mapIndexTipToScreen(tip.x, tip.y, cfg.pointerSensitivity)
                var nextHovered: Int? = null
                var nextDwell = 0f
                val showGlobalPtr = cfg.isArmed && cfg.commandsEnabled && cfg.globalIndexPointerEnabled
                var nextGlobalDwell = 0f
                var globalClickBump = 0
                var globalClickLabel = ""

                if (cfg.isArmed && cfg.commandsEnabled && cfg.controlMode == ControlMode.CURSOR && !cfg.globalIndexPointerEnabled) {
                    val hitIdx = AIR_POINTER_TARGETS.indexOfFirst { t ->
                        cx in t.left..t.right && cy in t.top..t.bottom
                    }.takeIf { it >= 0 }
                    nextHovered = hitIdx
                    if (hitIdx != null) {
                        if (hoveredTargetIdx != hitIdx) {
                            hoveredTargetIdx = hitIdx
                            hoverStartMs = nowMs
                            nextDwell = 0f
                        } else if (cfg.pointerDwellClickEnabled && (nowMs - lastAirTargetFireMs) >= AIR_TARGET_COOLDOWN_MS) {
                            val elapsed = nowMs - hoverStartMs
                            nextDwell = (elapsed.toFloat() / AIR_TARGET_DWELL_MS.toFloat()).coerceIn(0f, 1f)
                            if (elapsed >= AIR_TARGET_DWELL_MS) {
                                val target = AIR_POINTER_TARGETS[hitIdx]
                                lastAirTargetFireMs = nowMs
                                hoverStartMs = nowMs
                                nextDwell = 0f
                                fireAirPointerTarget(target, output)
                            }
                        } else {
                            hoverStartMs = nowMs
                            nextDwell = 0f
                        }
                    } else {
                        hoveredTargetIdx = null
                        hoverStartMs = 0L
                    }
                } else {
                    hoveredTargetIdx = null
                    hoverStartMs = 0L
                }

                // Global index-finger hover-dwell click across any button on screen
                val canDwellGlobal = showGlobalPtr && cfg.pointerDwellClickEnabled &&
                    nextHovered == null &&
                    (output.stableGesture == GestureType.POINT ||
                        output.stableGesture == GestureType.FINGER_GUN ||
                        cfg.controlMode == ControlMode.CURSOR)
                if (canDwellGlobal) {
                    val ax = screenDwellAnchorX
                    val ay = screenDwellAnchorY
                    if (ax == null || ay == null || kotlin.math.hypot(sx - ax, sy - ay) > GLOBAL_POINTER_STEADY_RADIUS) {
                        screenDwellAnchorX = sx
                        screenDwellAnchorY = sy
                        screenDwellStartMs = nowMs
                        nextGlobalDwell = 0f
                    } else if ((nowMs - lastScreenPointerClickMs) >= GLOBAL_POINTER_COOLDOWN_MS) {
                        val elapsed = nowMs - screenDwellStartMs
                        nextGlobalDwell = (elapsed.toFloat() / GLOBAL_POINTER_DWELL_MS.toFloat()).coerceIn(0f, 1f)
                        if (elapsed >= GLOBAL_POINTER_DWELL_MS) {
                            lastScreenPointerClickMs = nowMs
                            screenDwellStartMs = nowMs
                            nextGlobalDwell = 0f
                            globalClickBump = 1
                            globalClickLabel = "DWELL TAP"
                            if (cfg.hapticsEnabled) executor.pulseHaptic(isStrong = false)
                        }
                    }
                } else {
                    screenDwellAnchorX = null
                    screenDwellAnchorY = null
                    screenDwellStartMs = 0L
                }

                pendingPointerUpdate = true
                pendingCx = cx
                pendingCy = cy
                pendingHovered = nextHovered
                pendingDwell = nextDwell
                pendingShowGlobalPtr = showGlobalPtr
                pendingSx = sx
                pendingSy = sy
                pendingGlobalDwell = nextGlobalDwell
                pendingGlobalClickBump = globalClickBump
                pendingGlobalClickLabel = globalClickLabel
            } else {
                hoveredTargetIdx = null
                hoverStartMs = 0L
                screenDwellAnchorX = null
                screenDwellAnchorY = null
                screenDwellStartMs = 0L
                pendingClearPointer = state.hoveredAirTargetIndex != null ||
                    state.airTargetDwellProgress > 0f ||
                    state.isIndexPointerVisible ||
                    state.isPalmHeightVolumeActive ||
                    state.isSpanControlActive
                lastThumbIndexRatio = null
            }

            // Continuous Thumb-Index Span modulation (expand = UP, contract = DOWN) in Volume / Brightness mode
            val canSpanDial = cfg.isArmed && cfg.commandsEnabled && lastTwoHandSpread == null && output.isInActiveZone && output.metrics != null &&
                !cfg.globalIndexPointerEnabled &&
                (cfg.controlMode == ControlMode.VOLUME || cfg.controlMode == ControlMode.BRIGHTNESS) &&
                (output.stableGesture == GestureType.PINCH ||
                    output.stableGesture == GestureType.FINGER_GUN ||
                    output.stableGesture == GestureType.OPEN_PALM)
            var spanDroveUpdate = false
            if (canSpanDial) {
                val curPinch = output.metrics!!.pinchRatio
                val prevPinch = lastThumbIndexRatio
                if (prevPinch == null) {
                    lastThumbIndexRatio = curPinch
                } else {
                    val dPinch = curPinch - prevPinch
                    if (abs(dPinch) >= 0.028f) {
                        val spanDeltaPct = dPinch * 125f
                        spanDroveUpdate = true
                        if (cfg.controlMode == ControlMode.VOLUME) {
                            val baseVol = if (lastAppliedVolumePct >= 0f) lastAppliedVolumePct else _uiState.value.systemSnapshot.volumePercent.toFloat()
                            lastPinchVolumeAccum = (baseVol + spanDeltaPct).coerceIn(0f, 100f)
                            if ((nowMs - lastContinuousUpdateMs) >= CONTINUOUS_UPDATE_MIN_INTERVAL_MS &&
                                (lastAppliedVolumePct < 0f || abs(lastPinchVolumeAccum - lastAppliedVolumePct) >= CONTINUOUS_DEADBAND_PCT)
                            ) {
                                lastContinuousUpdateMs = nowMs
                                lastAppliedVolumePct = lastPinchVolumeAccum
                                lastThumbIndexRatio = curPinch
                                val applied = executor.setVolumePercent(lastPinchVolumeAccum.toInt())
                                _uiState.update {
                                    it.copy(
                                        isSpanControlActive = true,
                                        systemSnapshot = executor.currentSnapshot(
                                            it.systemSnapshot.cursorX,
                                            it.systemSnapshot.cursorY
                                        ).copy(volumePercent = applied)
                                    )
                                }
                            } else if ((nowMs - lastContinuousUpdateMs) >= CONTINUOUS_UPDATE_MIN_INTERVAL_MS) {
                                lastThumbIndexRatio = curPinch
                            }
                        } else {
                            val baseBrt = if (lastAppliedBrightnessPct >= 0f) lastAppliedBrightnessPct else _uiState.value.systemSnapshot.brightnessPercent.toFloat()
                            lastPinchBrightnessAccum = (baseBrt + spanDeltaPct).coerceIn(5f, 100f)
                            if ((nowMs - lastContinuousUpdateMs) >= CONTINUOUS_UPDATE_MIN_INTERVAL_MS &&
                                (lastAppliedBrightnessPct < 0f || abs(lastPinchBrightnessAccum - lastAppliedBrightnessPct) >= CONTINUOUS_DEADBAND_PCT)
                            ) {
                                lastContinuousUpdateMs = nowMs
                                lastAppliedBrightnessPct = lastPinchBrightnessAccum
                                lastThumbIndexRatio = curPinch
                                val b = executor.setBrightnessPercent(lastPinchBrightnessAccum.toInt())
                                _uiState.update {
                                    it.copy(
                                        isSpanControlActive = true,
                                        windowBrightness = b,
                                        systemSnapshot = executor.currentSnapshot(
                                            it.systemSnapshot.cursorX,
                                            it.systemSnapshot.cursorY
                                        )
                                    )
                                }
                            } else if ((nowMs - lastContinuousUpdateMs) >= CONTINUOUS_UPDATE_MIN_INTERVAL_MS) {
                                lastThumbIndexRatio = curPinch
                            }
                        }
                    }
                }
                if (spanDroveUpdate) {
                    lastPinchControlY = if (output.isPinchLatched) output.metrics!!.indexTip.y else output.metrics!!.palmCenter.y
                }
            } else {
                lastThumbIndexRatio = null
                if (_uiState.value.isSpanControlActive) {
                    _uiState.update { it.copy(isSpanControlActive = false) }
                }
            }

            // Continuous Volume / Brightness modulation: pinch-drag OR open-palm up/down in Volume mode
            val isPalmHeightActive = cfg.controlMode == ControlMode.VOLUME &&
                cfg.palmHeightVolumeEnabled &&
                !cfg.globalIndexPointerEnabled &&
                output.stableGesture == GestureType.OPEN_PALM
            val isContinuousDragActive = !spanDroveUpdate && cfg.isArmed && cfg.commandsEnabled && lastTwoHandSpread == null && output.isInActiveZone && output.metrics != null &&
                (cfg.controlMode == ControlMode.VOLUME || cfg.controlMode == ControlMode.BRIGHTNESS) &&
                (output.isPinchLatched || isPalmHeightActive)

            if (isContinuousDragActive) {
                val curY = if (output.isPinchLatched) output.metrics!!.indexTip.y else output.metrics!!.palmCenter.y
                val prevY = lastPinchControlY
                val nowUptime = SystemClock.uptimeMillis()
                if (prevY != null) {
                    val sensitivityScale = if (output.isPinchLatched) 165f else 185f
                    val deltaUp = (prevY - curY) * sensitivityScale // moving hand UP increases value
                    if (cfg.controlMode == ControlMode.VOLUME) {
                        lastPinchVolumeAccum = (lastPinchVolumeAccum + deltaUp).coerceIn(0f, 100f)
                        val changedEnough = lastAppliedVolumePct < 0f ||
                            abs(lastPinchVolumeAccum - lastAppliedVolumePct) >= CONTINUOUS_DEADBAND_PCT
                        if (changedEnough && (nowUptime - lastContinuousUpdateMs) >= CONTINUOUS_UPDATE_MIN_INTERVAL_MS) {
                            lastContinuousUpdateMs = nowUptime
                            lastAppliedVolumePct = lastPinchVolumeAccum
                            val applied = executor.setVolumePercent(lastPinchVolumeAccum.toInt())
                            _uiState.update {
                                it.copy(
                                    isPalmHeightVolumeActive = !output.isPinchLatched,
                                    isSpanControlActive = false,
                                    systemSnapshot = executor.currentSnapshot(
                                        it.systemSnapshot.cursorX,
                                        it.systemSnapshot.cursorY
                                    ).copy(volumePercent = applied)
                                )
                            }
                        }
                    } else {
                        lastPinchBrightnessAccum = (lastPinchBrightnessAccum + deltaUp).coerceIn(5f, 100f)
                        val changedEnough = lastAppliedBrightnessPct < 0f ||
                            abs(lastPinchBrightnessAccum - lastAppliedBrightnessPct) >= CONTINUOUS_DEADBAND_PCT
                        if (changedEnough && (nowUptime - lastContinuousUpdateMs) >= CONTINUOUS_UPDATE_MIN_INTERVAL_MS) {
                            lastContinuousUpdateMs = nowUptime
                            lastAppliedBrightnessPct = lastPinchBrightnessAccum
                            val b = executor.setBrightnessPercent(lastPinchBrightnessAccum.toInt())
                            _uiState.update {
                                it.copy(
                                    isSpanControlActive = false,
                                    windowBrightness = b,
                                    systemSnapshot = executor.currentSnapshot(
                                        it.systemSnapshot.cursorX,
                                        it.systemSnapshot.cursorY
                                    )
                                )
                            }
                        }
                    }
                } else {
                    val latestSnap = _uiState.value.systemSnapshot
                    lastPinchVolumeAccum = latestSnap.volumePercent.toFloat()
                    lastPinchBrightnessAccum = latestSnap.brightnessPercent.toFloat()
                    lastAppliedVolumePct = lastPinchVolumeAccum
                    lastAppliedBrightnessPct = lastPinchBrightnessAccum
                }
                lastPinchControlY = curY
                if (_uiState.value.isPalmHeightVolumeActive != (!output.isPinchLatched && cfg.controlMode == ControlMode.VOLUME)) {
                    _uiState.update { it.copy(isPalmHeightVolumeActive = !output.isPinchLatched && cfg.controlMode == ControlMode.VOLUME) }
                }
            } else if (!spanDroveUpdate) {
                lastPinchControlY = null
                lastAppliedVolumePct = -1f
                lastAppliedBrightnessPct = -1f
                if (_uiState.value.isPalmHeightVolumeActive) {
                    _uiState.update { it.copy(isPalmHeightVolumeActive = false) }
                }
            }

            // Discrete committed gesture action execution
            val committed = output.committedEvent
            if (committed != null) {
                dispatchGestureEvent(committed, output)
            }
        }

        // Coalesce pointer state, frame dims, frame output, and velocity ring buffer into ONE StateFlow emission
        if (isPrimary) {
            if (velocityHistoryDeque.size >= 48) {
                velocityHistoryDeque.removeFirst()
            }
            velocityHistoryDeque.addLast(VelocitySample(output.rawTipSpeed, output.filteredTipSpeed))
        }
        val shouldEmitHistory = isPrimary && state.isLabActive
        val historySnapshot = if (shouldEmitHistory) velocityHistoryDeque.toList() else null

        _uiState.update { current ->
            var next = current
            if (incomingFrameDims != null && incomingFrameDims != current.frameDimensions) {
                next = next.copy(frameDimensions = incomingFrameDims)
            }
            if (clearCameraError && next.cameraError != null) {
                next = next.copy(cameraError = null)
            }
            if (pendingPointerUpdate) {
                next = next.copy(
                    systemSnapshot = next.systemSnapshot.copy(cursorX = pendingCx, cursorY = pendingCy),
                    hoveredAirTargetIndex = pendingHovered,
                    airTargetDwellProgress = pendingDwell,
                    isIndexPointerVisible = pendingShowGlobalPtr,
                    screenPointerX = pendingSx,
                    screenPointerY = pendingSy,
                    screenPointerDwellProgress = pendingGlobalDwell,
                    screenPointerClickEventId = next.screenPointerClickEventId + pendingGlobalClickBump,
                    screenPointerLastClickLabel = if (pendingGlobalClickBump > 0) pendingGlobalClickLabel else next.screenPointerLastClickLabel
                )
            } else if (pendingClearPointer) {
                next = next.copy(
                    hoveredAirTargetIndex = null,
                    airTargetDwellProgress = 0f,
                    isIndexPointerVisible = false,
                    screenPointerDwellProgress = 0f,
                    isPalmHeightVolumeActive = false,
                    isSpanControlActive = false
                )
            }
            val newHistory = historySnapshot ?: next.velocityHistory
            if (output.source == TrackingSource.CAMERA) {
                next.copy(latestCameraFrame = output, velocityHistory = newHistory)
            } else {
                next.copy(latestSimFrame = output, velocityHistory = newHistory)
            }
        }
    }

    private fun dispatchGestureEvent(gesture: GestureType, output: GestureFrameOutput) {
        val cfg = _uiState.value.config
        val mappedAction = cfg.mappings[gesture] ?: SystemAction.NONE

        // Safety gate: when commandsEnabled is OFF, no gesture (including TOGGLE_ARM) can execute commands.
        // When commandsEnabled is ON, ROCK_ON (TOGGLE_ARM) can still toggle armed state while in Standby.
        val canRun = cfg.commandsEnabled && (cfg.isArmed || mappedAction == SystemAction.TOGGLE_ARM)
        val detail: String
        var rippleBump = 0

        val isContinuousPinchDragMode = gesture == GestureType.PINCH &&
            mappedAction == SystemAction.CURSOR_CLICK &&
            (cfg.controlMode == ControlMode.VOLUME || cfg.controlMode == ControlMode.BRIGHTNESS)

        val activeHoverTarget = if (cfg.controlMode == ControlMode.CURSOR &&
            !cfg.globalIndexPointerEnabled &&
            gesture == GestureType.PINCH
        ) {
            _uiState.value.hoveredAirTargetIndex?.let { AIR_POINTER_TARGETS.getOrNull(it) }
        } else null

        var globalClickBump = 0
        var globalClickLabel = ""

        val shouldGlobalPinchClick = cfg.globalIndexPointerEnabled && gesture == GestureType.PINCH && activeHoverTarget == null

        if (!canRun) {
            detail = if (!cfg.commandsEnabled) "View Only (CMD OFF)" else "Standby (Disarmed)"
        } else if (activeHoverTarget != null) {
            lastAirTargetFireMs = SystemClock.uptimeMillis()
            hoverStartMs = lastAirTargetFireMs
            detail = executor.executeAction(
                action = activeHoverTarget.action,
                hapticsEnabled = cfg.hapticsEnabled,
                quickDialNumber = cfg.quickDialNumber,
                onToggleTorchRequest = torchToggleHandler,
                onBrightnessChanged = { b -> _uiState.update { it.copy(windowBrightness = b) } }
            )
            rippleBump = 1
        } else if (shouldGlobalPinchClick) {
            val nowMs = SystemClock.uptimeMillis()
            if ((nowMs - lastScreenPointerClickMs) >= 350L) {
                lastScreenPointerClickMs = nowMs
                globalClickBump = 1
                globalClickLabel = "PINCH TAP"
                rippleBump = 1
                if (cfg.hapticsEnabled) executor.pulseHaptic(isStrong = false)
                detail = "Air Pointer Tap"
            } else {
                detail = "Tap Cooldown"
            }
        } else if (mappedAction == SystemAction.TOGGLE_ARM) {
            val nextArmed = !cfg.isArmed
            updateConfig { it.copy(isArmed = nextArmed) }
            if (cfg.hapticsEnabled) executor.pulseHaptic(isStrong = true)
            detail = if (nextArmed) "System ARMED" else "System STANDBY"
        } else if (isContinuousPinchDragMode) {
            if (cfg.hapticsEnabled) executor.pulseHaptic(isStrong = false)
            detail = if (cfg.controlMode == ControlMode.VOLUME) {
                "Pinch Volume Drag Active"
            } else {
                "Pinch Brightness Drag Active"
            }
        } else {
            detail = executor.executeAction(
                action = mappedAction,
                hapticsEnabled = cfg.hapticsEnabled,
                quickDialNumber = cfg.quickDialNumber,
                onToggleTorchRequest = torchToggleHandler,
                onBrightnessChanged = { b ->
                    _uiState.update { it.copy(windowBrightness = b) }
                }
            )
            if (mappedAction == SystemAction.CURSOR_CLICK) rippleBump = 1
        }

        val entry = GestureEventEntry(
            id = eventIdCounter++,
            timestampFormatted = LocalTime.now().format(timeFormatter),
            gesture = gesture,
            action = mappedAction,
            confidencePct = (output.confidence * 100f).toInt().coerceIn(0, 100),
            latencyMs = output.inferenceLatencyMs,
            source = output.source,
            detail = detail
        )

        _uiState.update {
            val updatedLog = (listOf(entry) + it.eventLog).take(60)
            it.copy(
                eventLog = updatedLog,
                lastBannerMessage = "${gesture.shortLabel} → $detail",
                lastBannerTimestampMs = SystemClock.uptimeMillis(),
                clickRippleCounter = it.clickRippleCounter + rippleBump,
                screenPointerClickEventId = it.screenPointerClickEventId + globalClickBump,
                screenPointerLastClickLabel = if (globalClickBump > 0) globalClickLabel else it.screenPointerLastClickLabel,
                systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY)
            )
        }
    }

    private fun fireAirPointerTarget(target: AirPointerTarget, output: GestureFrameOutput) {
        val cfg = _uiState.value.config
        val detail = executor.executeAction(
            action = target.action,
            hapticsEnabled = cfg.hapticsEnabled,
            quickDialNumber = cfg.quickDialNumber,
            onToggleTorchRequest = torchToggleHandler,
            onBrightnessChanged = { b -> _uiState.update { it.copy(windowBrightness = b) } }
        )
        val entry = GestureEventEntry(
            id = eventIdCounter++,
            timestampFormatted = LocalTime.now().format(timeFormatter),
            gesture = GestureType.POINT,
            action = target.action,
            confidencePct = (output.confidence * 100f).toInt().coerceIn(0, 100),
            latencyMs = output.inferenceLatencyMs,
            source = output.source,
            detail = "PTR ${target.label} → $detail"
        )
        _uiState.update {
            val updatedLog = (listOf(entry) + it.eventLog).take(60)
            it.copy(
                eventLog = updatedLog,
                lastBannerMessage = "PTR ${target.label} → $detail",
                lastBannerTimestampMs = SystemClock.uptimeMillis(),
                clickRippleCounter = it.clickRippleCounter + 1,
                airTargetDwellProgress = 0f,
                systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY)
            )
        }
    }

    // --- Public UI Controls ---

    fun registerTorchHandler(handler: ((Boolean) -> Boolean)?) {
        torchToggleHandler = handler
    }

    fun syncTorchState(enabled: Boolean) {
        executor.syncTorchState(enabled)
        _uiState.update {
            it.copy(systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY))
        }
    }

    fun resetCameraTracker() {
        cameraClassifier.reset()
        secondarySmoother.reset()
        lastPinchControlY = null
        lastThumbIndexRatio = null
        lastTwoHandSpread = null
        lastAppliedVolumePct = -1f
        lastAppliedBrightnessPct = -1f
        screenDwellAnchorX = null
        screenDwellAnchorY = null
        screenDwellStartMs = 0L
        hoveredTargetIdx = null
        hoverStartMs = 0L
        hasSeenHandInSession = false
        _uiState.update {
            it.copy(
                latestCameraFrame = null,
                hoveredAirTargetIndex = null,
                airTargetDwellProgress = 0f,
                isIndexPointerVisible = false,
                screenPointerDwellProgress = 0f,
                isPalmHeightVolumeActive = false,
                isSpanControlActive = false
            )
        }
    }

    /**
     * Immediately disarms control, resets both classifiers, clears pinch latches, and switches off torch.
     */
    fun emergencyPause() {
        cameraClassifier.reset()
        simClassifier.reset()
        secondarySmoother.reset()
        lastPinchControlY = null
        lastThumbIndexRatio = null
        lastTwoHandSpread = null
        lastAppliedVolumePct = -1f
        lastAppliedBrightnessPct = -1f
        hasSeenHandInSession = false
        screenDwellAnchorX = null
        screenDwellAnchorY = null
        screenDwellStartMs = 0L
        hoveredTargetIdx = null
        hoverStartMs = 0L
        torchToggleHandler?.invoke(false)
        executor.syncTorchState(false)
        updateConfig { it.copy(isArmed = false) }
        _uiState.update {
            it.copy(
                hoveredAirTargetIndex = null,
                airTargetDwellProgress = 0f,
                isIndexPointerVisible = false,
                screenPointerDwellProgress = 0f,
                isPalmHeightVolumeActive = false,
                isSpanControlActive = false,
                systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY),
                lastBannerMessage = "Emergency Pause → STANDBY",
                lastBannerTimestampMs = SystemClock.uptimeMillis()
            )
        }
    }

    fun setLabActive(active: Boolean) {
        lastPinchControlY = null
        lastThumbIndexRatio = null
        screenDwellAnchorX = null
        screenDwellAnchorY = null
        screenDwellStartMs = 0L
        val snapshot = if (active) velocityHistoryDeque.toList() else null
        _uiState.update {
            it.copy(
                isLabActive = active,
                velocityHistory = snapshot ?: it.velocityHistory,
                screenPointerDwellProgress = 0f,
                isPalmHeightVolumeActive = false,
                isSpanControlActive = false
            )
        }
    }

    fun setUseSimInTrack(useSim: Boolean) {
        cameraClassifier.reset()
        simClassifier.reset()
        lastPinchControlY = null
        lastThumbIndexRatio = null
        screenDwellAnchorX = null
        screenDwellAnchorY = null
        screenDwellStartMs = 0L
        _uiState.update {
            it.copy(
                useSimInTrack = useSim,
                latestCameraFrame = if (useSim) null else it.latestCameraFrame,
                isIndexPointerVisible = false,
                screenPointerDwellProgress = 0f,
                isPalmHeightVolumeActive = false,
                isSpanControlActive = false
            )
        }
    }

    fun setActiveDelegate(delegate: String) {
        _uiState.update { it.copy(activeDelegate = delegate) }
    }

    fun setCameraError(message: String?) {
        _uiState.update { it.copy(cameraError = message) }
    }

    fun toggleFullHandsFreeAutomation() {
        val cur = _uiState.value.config
        val isAutoOn = cur.isArmed && cur.commandsEnabled && cur.globalIndexPointerEnabled && cur.pointerDwellClickEnabled && !cur.autoSleepEnabled
        updateConfig { cfg ->
            if (isAutoOn) {
                cfg.copy(
                    globalIndexPointerEnabled = false,
                    autoSleepEnabled = true
                )
            } else {
                cfg.copy(
                    isArmed = true,
                    commandsEnabled = true,
                    globalIndexPointerEnabled = true,
                    pointerDwellClickEnabled = true,
                    palmHeightVolumeEnabled = true,
                    autoSleepEnabled = false
                )
            }
        }
        _uiState.update {
            it.copy(
                lastBannerMessage = if (isAutoOn) "Auto Hands-Free → OFF" else "Auto Hands-Free → ON",
                lastBannerTimestampMs = SystemClock.uptimeMillis()
            )
        }
    }

    /**
     * Master command execution toggle: when OFF, gestures remain live in preview/telemetry
     * but zero actions, continuous modulations, or pointer clicks execute.
     * Turning it ON re-enables both commands and armed state immediately.
     */
    fun setCommandsEnabled(enabled: Boolean) {
        if (!enabled) {
            hoveredTargetIdx = null
            hoverStartMs = 0L
            lastTwoHandSpread = null
        }
        updateConfig { cfg ->
            if (enabled) {
                cfg.copy(commandsEnabled = true, isArmed = true)
            } else {
                cfg.copy(commandsEnabled = false)
            }
        }
        _uiState.update {
            it.copy(
                hoveredAirTargetIndex = if (!enabled) null else it.hoveredAirTargetIndex,
                airTargetDwellProgress = if (!enabled) 0f else it.airTargetDwellProgress,
                lastBannerMessage = if (enabled) "Commands → ON (Control Active)" else "Commands → OFF (View Only)",
                lastBannerTimestampMs = SystemClock.uptimeMillis()
            )
        }
    }

    fun selectSimPose(pose: GestureType) {
        _uiState.update {
            it.copy(
                simControls = it.simControls.copy(
                    selectedPose = pose,
                    pinchGapOverride = null,
                    autoSequence = false
                )
            )
        }
    }

    fun setSimPinchGap(gap: Float?) {
        _uiState.update {
            it.copy(simControls = it.simControls.copy(pinchGapOverride = gap))
        }
    }

    fun setSimJitterNoise(noise: Float) {
        _uiState.update {
            it.copy(simControls = it.simControls.copy(jitterNoise = noise.coerceIn(0f, 0.03f)))
        }
    }

    fun setSimHandScale(scale: Float) {
        _uiState.update {
            it.copy(simControls = it.simControls.copy(handScale = scale.coerceIn(0.60f, 1.35f)))
        }
    }

    fun setSimPalmOffset(offsetX: Float, offsetY: Float, isDragging: Boolean) {
        _uiState.update {
            it.copy(
                simControls = it.simControls.copy(
                    palmOffsetX = offsetX.coerceIn(-0.36f, 0.36f),
                    palmOffsetY = offsetY.coerceIn(-0.30f, 0.30f),
                    isDraggingPalm = isDragging
                )
            )
        }
    }

    fun toggleSimAutoSequence() {
        autoSeqLastSwitchMs = SystemClock.uptimeMillis()
        _uiState.update {
            it.copy(simControls = it.simControls.copy(autoSequence = !it.simControls.autoSequence))
        }
    }

    fun toggleSimRawOverlay() {
        _uiState.update {
            it.copy(simControls = it.simControls.copy(showRawOverlay = !it.simControls.showRawOverlay))
        }
    }

    fun resetSimTransform() {
        _uiState.update {
            it.copy(
                simControls = LabSimControls(selectedPose = GestureType.OPEN_PALM)
            )
        }
        simClassifier.reset()
        currentSimLandmarks = SyntheticHandPoses.poseFor(GestureType.OPEN_PALM)
    }

    fun triggerSimSwipe(swipeType: GestureType) {
        if (!swipeType.isDirectionalSwipe) return
        simSwipeAnimType = swipeType
        simSwipeAnimStartMs = SystemClock.uptimeMillis()
        val nowMs = SystemClock.uptimeMillis()
        simClassifier.triggerManualSwipe(swipeType, nowMs)
        val simOut = _uiState.value.latestSimFrame ?: GestureFrameOutput(
            timestampMs = nowMs,
            source = TrackingSource.SIMULATION,
            handedness = "Right",
            rawLandmarks = emptyList(),
            smoothedLandmarks = emptyList(),
            metrics = null,
            rawGesture = swipeType,
            stableGesture = swipeType,
            committedEvent = swipeType,
            confidence = 0.94f,
            isPinchLatched = false,
            debounceProgress = 1f,
            cooldownRemainingMs = 0L,
            swipe = SwipeTelemetry(lastDetectedSwipe = swipeType),
            inferenceLatencyMs = 6.2f,
            fps = 30f,
            rawTipSpeed = 0f,
            filteredTipSpeed = 0f
        )
        dispatchGestureEvent(
            swipeType,
            simOut.copy(
                rawGesture = swipeType,
                stableGesture = swipeType,
                committedEvent = swipeType,
                confidence = 0.94f
            )
        )
    }

    fun triggerQuickTestAction(gesture: GestureType) {
        val nowMs = SystemClock.uptimeMillis()
        val frame = _uiState.value.latestSimFrame ?: _uiState.value.latestCameraFrame
        val mockOut = frame?.copy(
            rawGesture = gesture,
            stableGesture = gesture,
            committedEvent = gesture,
            confidence = 0.96f,
            timestampMs = nowMs
        ) ?: GestureFrameOutput(
            timestampMs = nowMs,
            source = TrackingSource.SIMULATION,
            handedness = "Right",
            rawLandmarks = emptyList(),
            smoothedLandmarks = emptyList(),
            metrics = null,
            rawGesture = gesture,
            stableGesture = gesture,
            committedEvent = gesture,
            confidence = 0.96f,
            isPinchLatched = gesture == GestureType.PINCH,
            debounceProgress = 1f,
            cooldownRemainingMs = 0L,
            swipe = SwipeTelemetry(),
            inferenceLatencyMs = 6.0f,
            fps = 30f,
            rawTipSpeed = 0f,
            filteredTipSpeed = 0f
        )
        dispatchGestureEvent(gesture, mockOut)
    }

    fun manualSetVolume(percent: Int) {
        executor.setVolumePercent(percent)
        _uiState.update {
            it.copy(systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY))
        }
    }

    fun manualSetBrightness(percent: Int) {
        val b = executor.setBrightnessPercent(percent)
        _uiState.update {
            it.copy(
                windowBrightness = b,
                systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY)
            )
        }
    }

    fun manualExecute(action: SystemAction) {
        val cfg = _uiState.value.config
        val detail = executor.executeAction(
            action = action,
            hapticsEnabled = cfg.hapticsEnabled,
            quickDialNumber = cfg.quickDialNumber,
            onToggleTorchRequest = torchToggleHandler,
            onBrightnessChanged = { b -> _uiState.update { it.copy(windowBrightness = b) } }
        )
        _uiState.update {
            it.copy(
                lastBannerMessage = "Manual → $detail",
                lastBannerTimestampMs = SystemClock.uptimeMillis(),
                systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY)
            )
        }
    }

    fun updateConfig(transform: (GestureConfig) -> GestureConfig) {
        val prev = _uiState.value.config
        val updated = transform(prev)
        val safeEngage = updated.pinchEngageThreshold.coerceIn(0.16f, 0.48f)
        val safeRelease = max(updated.pinchReleaseThreshold, safeEngage + 0.08f).coerceAtMost(0.72f)
        val normalized = updated.copy(
            oneEuroMinCutoff = updated.oneEuroMinCutoff.coerceIn(0.3f, 4.0f),
            oneEuroBeta = updated.oneEuroBeta.coerceIn(0.002f, 0.20f),
            detectionConfidence = updated.detectionConfidence.coerceIn(0.20f, 0.92f),
            trackingConfidence = updated.trackingConfidence.coerceIn(0.20f, 0.92f),
            pinchEngageThreshold = safeEngage,
            pinchReleaseThreshold = safeRelease,
            debounceFrames = updated.debounceFrames.coerceIn(2, 10),
            cooldownMs = updated.cooldownMs.coerceIn(150L, 1500L),
            swipeVelocityThreshold = updated.swipeVelocityThreshold.coerceIn(1.0f, 4.5f),
            pointerSensitivity = updated.pointerSensitivity.coerceIn(1.0f, 2.2f),
            quickDialNumber = SystemActionExecutor.sanitizeDialNumber(updated.quickDialNumber)
        )
        val modeOrArmReset = normalized.controlMode != prev.controlMode ||
            !normalized.isArmed ||
            !normalized.commandsEnabled ||
            normalized.globalIndexPointerEnabled != prev.globalIndexPointerEnabled
        if (modeOrArmReset) {
            lastPinchControlY = null
            lastThumbIndexRatio = null
            lastTwoHandSpread = null
            lastAppliedVolumePct = -1f
            lastAppliedBrightnessPct = -1f
            screenDwellAnchorX = null
            screenDwellAnchorY = null
            screenDwellStartMs = 0L
        }
        if ((normalized.isArmed && !prev.isArmed) || (normalized.commandsEnabled && !prev.commandsEnabled)) {
            hasSeenHandInSession = false
            lastHandSeenMs = SystemClock.uptimeMillis()
        }
        if (normalized.useFrontCamera != prev.useFrontCamera || normalized.mirrorPreview != prev.mirrorPreview) {
            cameraClassifier.reset()
            lastPinchControlY = null
            lastThumbIndexRatio = null
        }
        cameraClassifier.updateConfig(normalized)
        simClassifier.updateConfig(normalized)
        secondarySmoother.updateParams(normalized.oneEuroMinCutoff, normalized.oneEuroBeta)
        _uiState.update {
            it.copy(
                config = normalized,
                isIndexPointerVisible = if (!normalized.isArmed || !normalized.commandsEnabled || !normalized.globalIndexPointerEnabled) false else it.isIndexPointerVisible,
                screenPointerDwellProgress = if (modeOrArmReset) 0f else it.screenPointerDwellProgress,
                isPalmHeightVolumeActive = if (modeOrArmReset) false else it.isPalmHeightVolumeActive,
                isSpanControlActive = if (modeOrArmReset) false else it.isSpanControlActive
            )
        }
        viewModelScope.launch {
            repo.saveConfig(normalized)
        }
    }

    fun updateMapping(gesture: GestureType, action: SystemAction) {
        updateConfig { cfg ->
            cfg.copy(mappings = cfg.mappings.toMutableMap().apply { put(gesture, action) })
        }
    }

    fun resetConfigToDefaults() {
        updateConfig { GestureConfig() }
        cameraClassifier.reset()
        simClassifier.reset()
        _uiState.update {
            it.copy(
                lastBannerMessage = "Defaults Restored",
                lastBannerTimestampMs = SystemClock.uptimeMillis()
            )
        }
    }

    fun exportProfileJson(): String = repo.exportJson(_uiState.value.config)

    fun importProfileJson(rawJson: String): Result<Unit> {
        return repo.importJson(rawJson).map { imported ->
            updateConfig { imported }
            _uiState.update {
                it.copy(
                    lastBannerMessage = "Profile Imported",
                    lastBannerTimestampMs = SystemClock.uptimeMillis()
                )
            }
        }
    }

    fun clearEventLog() {
        _uiState.update { it.copy(eventLog = emptyList()) }
    }

    // --- 3-Step Live Auto-Calibration Wizard ---

    fun startCalibration() {
        calibOpenPinchSamples.clear()
        calibClosedPinchSamples.clear()
        calibJitterSamples.clear()
        calibPhaseStartMs = SystemClock.uptimeMillis()
        _uiState.update {
            it.copy(calibration = CalibrationState(phase = CalibrationPhase.OPEN_PALM, progress = 0f))
        }
        if (_uiState.value.isLabActive || _uiState.value.useSimInTrack || _uiState.value.latestCameraFrame?.metrics == null) {
            selectSimPose(GestureType.OPEN_PALM)
        }
    }

    fun cancelCalibration() {
        _uiState.update { it.copy(calibration = CalibrationState(phase = CalibrationPhase.IDLE)) }
    }

    fun applyCalibrationResult() {
        val c = _uiState.value.calibration
        updateConfig {
            it.copy(
                pinchEngageThreshold = c.recommendedEngage,
                pinchReleaseThreshold = c.recommendedRelease,
                oneEuroMinCutoff = c.recommendedMinCutoff
            )
        }
        _uiState.update {
            it.copy(
                calibration = CalibrationState(phase = CalibrationPhase.IDLE),
                lastBannerMessage = "Calibrated: Pinch ${"%.2f".format(c.recommendedEngage)}/${"%.2f".format(c.recommendedRelease)}",
                lastBannerTimestampMs = SystemClock.uptimeMillis()
            )
        }
    }

    private fun advanceCalibration(output: GestureFrameOutput) {
        val nowMs = SystemClock.uptimeMillis()
        val elapsed = nowMs - calibPhaseStartMs
        val duration = 1800L
        val phase = _uiState.value.calibration.phase
        val progress = (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        val metrics = output.metrics ?: return

        when (phase) {
            CalibrationPhase.OPEN_PALM -> {
                calibOpenPinchSamples.add(metrics.pinchRatio)
                if (elapsed >= duration) {
                    calibPhaseStartMs = nowMs
                    if (_uiState.value.isLabActive || _uiState.value.useSimInTrack || _uiState.value.latestCameraFrame?.metrics == null) {
                        selectSimPose(GestureType.PINCH)
                    }
                    _uiState.update {
                        it.copy(
                            calibration = it.calibration.copy(
                                phase = CalibrationPhase.PINCH_CLOSE,
                                progress = 0f,
                                openPinchRatioAvg = calibOpenPinchSamples.average().toFloat()
                            )
                        )
                    }
                } else {
                    _uiState.update { it.copy(calibration = it.calibration.copy(progress = progress)) }
                }
            }

            CalibrationPhase.PINCH_CLOSE -> {
                calibClosedPinchSamples.add(metrics.pinchRatio)
                if (elapsed >= duration) {
                    calibPhaseStartMs = nowMs
                    if (_uiState.value.isLabActive || _uiState.value.useSimInTrack || _uiState.value.latestCameraFrame?.metrics == null) {
                        selectSimPose(GestureType.POINT)
                    }
                    _uiState.update {
                        it.copy(
                            calibration = it.calibration.copy(
                                phase = CalibrationPhase.REST_STABILITY,
                                progress = 0f,
                                closedPinchRatioAvg = calibClosedPinchSamples.average().toFloat()
                            )
                        )
                    }
                } else {
                    _uiState.update { it.copy(calibration = it.calibration.copy(progress = progress)) }
                }
            }

            CalibrationPhase.REST_STABILITY -> {
                calibJitterSamples.add(output.rawTipSpeed)
                if (elapsed >= duration) {
                    val openAvg = calibOpenPinchSamples.ifEmpty { listOf(0.85f) }.average().toFloat()
                    val closedAvg = calibClosedPinchSamples.ifEmpty { listOf(0.14f) }.average().toFloat()
                    val jitterAvg = calibJitterSamples.ifEmpty { listOf(0.08f) }.average().toFloat()

                    val span = (openAvg - closedAvg).coerceAtLeast(0.28f)
                    val recEngage = (closedAvg + span * 0.28f).coerceIn(0.20f, 0.44f)
                    val recRelease = (closedAvg + span * 0.48f).coerceIn(recEngage + 0.08f, 0.62f)
                    val recCutoff = when {
                        jitterAvg > 0.35f -> 0.85f
                        jitterAvg > 0.16f -> 1.15f
                        else -> 1.45f
                    }
                    _uiState.update {
                        it.copy(
                            calibration = CalibrationState(
                                phase = CalibrationPhase.COMPLETE,
                                progress = 1f,
                                openPinchRatioAvg = openAvg,
                                closedPinchRatioAvg = closedAvg,
                                restJitterAvg = jitterAvg,
                                recommendedEngage = recEngage,
                                recommendedRelease = recRelease,
                                recommendedMinCutoff = recCutoff
                            )
                        )
                    }
                } else {
                    _uiState.update { it.copy(calibration = it.calibration.copy(progress = progress)) }
                }
            }

            else -> {}
        }
    }
}
