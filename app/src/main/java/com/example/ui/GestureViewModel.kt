package com.example.ui

import android.app.Application
import android.os.SystemClock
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
    val clickRippleCounter: Int = 0
)

class GestureViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = GesturePreferencesRepository(application)
    private val executor = SystemActionExecutor(application)
    private val cameraClassifier = GestureClassifier()
    private val simClassifier = GestureClassifier()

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

    // Continuous pinch control tracking
    private var lastPinchControlY: Float? = null
    private var lastPinchVolumeAccum: Float = 0f
    private var lastPinchBrightnessAccum: Float = 0f
    private var torchToggleHandler: ((Boolean) -> Boolean)? = null

    init {
        viewModelScope.launch {
            repo.configFlow.collect { loaded ->
                cameraClassifier.updateConfig(loaded)
                simClassifier.updateConfig(loaded)
                _uiState.update { it.copy(config = loaded) }
            }
        }
        startSimulationLoop()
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

                if (shouldTickSim) {
                    tickSimulation(SystemClock.uptimeMillis(), startTime)
                }
                delay(33L) // Smooth ~30 Hz simulation pipeline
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
            _uiState.update {
                it.copy(
                    frameDimensions = FrameDimensions(
                        width = detection.frameWidth,
                        height = detection.frameHeight,
                        isFrontCamera = detection.isFrontCamera,
                        mirrorHorizontal = detection.mirrorHorizontal
                    ),
                    cameraError = null
                )
            }
            val output = cameraClassifier.processFrame(
                rawLandmarks = detection.landmarks,
                handedness = detection.handedness,
                timestampMs = detection.timestampMs,
                inferenceLatencyMs = detection.latencyMs,
                source = TrackingSource.CAMERA
            )
            handleFrameOutput(output)
        }
    }

    /**
     * Thread-safe entrypoint for empty camera frames so FPS & latency stay live even without a hand in view.
     */
    fun onCameraNoHand(telemetry: EmptyFrameTelemetry) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            _uiState.update {
                it.copy(
                    frameDimensions = FrameDimensions(
                        width = telemetry.frameWidth,
                        height = telemetry.frameHeight,
                        isFrontCamera = telemetry.isFrontCamera,
                        mirrorHorizontal = telemetry.mirrorHorizontal
                    )
                )
            }
            val output = cameraClassifier.processNoHand(
                timestampMs = telemetry.timestampMs,
                inferenceLatencyMs = telemetry.latencyMs,
                source = TrackingSource.CAMERA
            )
            handleFrameOutput(output)
        }
    }

    private fun handleFrameOutput(output: GestureFrameOutput) {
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

        if (isPrimary) {
            // Update air cursor coordinates smoothly from index tip when hand present
            val tip = output.metrics?.indexTip
            if (tip != null) {
                _uiState.update {
                    it.copy(
                        systemSnapshot = it.systemSnapshot.copy(
                            cursorX = tip.x.coerceIn(0.02f, 0.98f),
                            cursorY = tip.y.coerceIn(0.02f, 0.98f)
                        )
                    )
                }
            }

            // Continuous Pinch-Drag Volume / Brightness modulation when armed
            if (cfg.isArmed && output.isPinchLatched && output.metrics != null &&
                (cfg.controlMode == ControlMode.VOLUME || cfg.controlMode == ControlMode.BRIGHTNESS)
            ) {
                val curY = output.metrics.indexTip.y
                val prevY = lastPinchControlY
                if (prevY != null) {
                    val deltaUp = (prevY - curY) * 165f // moving hand UP increases value
                    if (abs(deltaUp) > 0.4f) {
                        if (cfg.controlMode == ControlMode.VOLUME) {
                            lastPinchVolumeAccum = (lastPinchVolumeAccum + deltaUp).coerceIn(0f, 100f)
                            val applied = executor.setVolumePercent(lastPinchVolumeAccum.toInt())
                            _uiState.update {
                                it.copy(
                                    systemSnapshot = executor.currentSnapshot(
                                        it.systemSnapshot.cursorX,
                                        it.systemSnapshot.cursorY
                                    ).copy(volumePercent = applied)
                                )
                            }
                        } else {
                            lastPinchBrightnessAccum = (lastPinchBrightnessAccum + deltaUp).coerceIn(5f, 100f)
                            val b = executor.setBrightnessPercent(lastPinchBrightnessAccum.toInt())
                            _uiState.update {
                                it.copy(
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
                }
                lastPinchControlY = curY
            } else {
                lastPinchControlY = null
            }

            // Discrete committed gesture action execution
            val committed = output.committedEvent
            if (committed != null) {
                dispatchGestureEvent(committed, output)
            }
        }

        // Atomically append oscilloscope velocity history inside update{}
        _uiState.update { current ->
            val newHistory = if (isPrimary) {
                val next = current.velocityHistory + VelocitySample(output.rawTipSpeed, output.filteredTipSpeed)
                if (next.size > 48) next.drop(next.size - 48) else next
            } else {
                current.velocityHistory
            }
            if (output.source == TrackingSource.CAMERA) {
                current.copy(latestCameraFrame = output, velocityHistory = newHistory)
            } else {
                current.copy(latestSimFrame = output, velocityHistory = newHistory)
            }
        }
    }

    private fun dispatchGestureEvent(gesture: GestureType, output: GestureFrameOutput) {
        val cfg = _uiState.value.config
        val mappedAction = cfg.mappings[gesture] ?: SystemAction.NONE

        // Safety gate: ROCK_ON (or whatever is mapped to TOGGLE_ARM) can toggle armed state even while in Standby
        val canRun = cfg.isArmed || mappedAction == SystemAction.TOGGLE_ARM
        val detail: String
        var rippleBump = 0

        val isContinuousPinchDragMode = gesture == GestureType.PINCH &&
            mappedAction == SystemAction.CURSOR_CLICK &&
            (cfg.controlMode == ControlMode.VOLUME || cfg.controlMode == ControlMode.BRIGHTNESS)

        if (!canRun) {
            detail = "Standby (Disarmed)"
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
                systemSnapshot = executor.currentSnapshot(it.systemSnapshot.cursorX, it.systemSnapshot.cursorY)
            )
        }
    }

    // --- Public UI Controls ---

    fun registerTorchHandler(handler: ((Boolean) -> Boolean)?) {
        torchToggleHandler = handler
    }

    fun resetCameraTracker() {
        cameraClassifier.reset()
        lastPinchControlY = null
        _uiState.update { it.copy(latestCameraFrame = null) }
    }

    fun setLabActive(active: Boolean) {
        lastPinchControlY = null
        _uiState.update { it.copy(isLabActive = active) }
    }

    fun setUseSimInTrack(useSim: Boolean) {
        cameraClassifier.reset()
        simClassifier.reset()
        lastPinchControlY = null
        _uiState.update {
            it.copy(
                useSimInTrack = useSim,
                latestCameraFrame = if (useSim) null else it.latestCameraFrame
            )
        }
    }

    fun setActiveDelegate(delegate: String) {
        _uiState.update { it.copy(activeDelegate = delegate) }
    }

    fun setCameraError(message: String?) {
        _uiState.update { it.copy(cameraError = message) }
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
            detectionConfidence = updated.detectionConfidence.coerceIn(0.20f, 0.92f),
            trackingConfidence = updated.trackingConfidence.coerceIn(0.20f, 0.92f),
            pinchEngageThreshold = safeEngage,
            pinchReleaseThreshold = safeRelease,
            quickDialNumber = SystemActionExecutor.sanitizeDialNumber(updated.quickDialNumber)
        )
        if (normalized.controlMode != prev.controlMode || !normalized.isArmed) {
            lastPinchControlY = null
        }
        if (normalized.useFrontCamera != prev.useFrontCamera || normalized.mirrorPreview != prev.mirrorPreview) {
            cameraClassifier.reset()
            lastPinchControlY = null
        }
        cameraClassifier.updateConfig(normalized)
        simClassifier.updateConfig(normalized)
        _uiState.update { it.copy(config = normalized) }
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
