package com.airgesture.controller.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.airgesture.controller.actions.ActionDispatcher
import com.airgesture.controller.actions.AirGameController
import com.airgesture.controller.actions.AndroidMediaController
import com.airgesture.controller.actions.RemoteBridgeClient
import com.airgesture.controller.actions.SlideDeckController
import com.airgesture.controller.core.AirGestureUiState
import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.ConfigRepository
import com.airgesture.controller.core.EngineStatus
import com.airgesture.controller.core.FrameMeta
import com.airgesture.controller.core.FrameMetricsTracker
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.GestureEvent
import com.airgesture.controller.core.HandObservation
import com.airgesture.controller.core.LightingStatus
import com.airgesture.controller.core.StateMachinePhase
import com.airgesture.controller.gestures.GestureStateMachine
import com.airgesture.controller.processing.FeatureExtractor
import com.airgesture.controller.vision.HandLandmarkerEngine
import com.airgesture.controller.vision.HandOwnerSelector
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Orchestrates live vision inference, feature extraction, gesture state machine,
 * mode action adapters, DataStore persistence, calibration sampling, and the 60 FPS Air Game loop.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val configRepository = ConfigRepository(application)
    private val ownerSelector = HandOwnerSelector()
    private val featureExtractor = FeatureExtractor()
    private val stateMachine = GestureStateMachine()
    private val metricsTracker = FrameMetricsTracker()

    private val remoteBridgeClient = RemoteBridgeClient { connected, statusText ->
        _uiState.update { it.copy(remoteConnected = connected, remoteStatusText = statusText) }
    }

    private val mediaController = AndroidMediaController(application)
    private val slideDeckController = SlideDeckController()
    private val airGameController = AirGameController()
    private val actionDispatcher = ActionDispatcher(
        mediaController = mediaController,
        slideDeckController = slideDeckController,
        airGameController = airGameController,
        remoteBridgeClient = remoteBridgeClient
    )

    private val vibrator: Vibrator? = resolveVibrator(application)

    private val _uiState = MutableStateFlow(
        AirGestureUiState(
            mediaState = mediaController.state,
            slidesState = slideDeckController.state,
            gameState = airGameController.state
        )
    )
    val uiState: StateFlow<AirGestureUiState> = _uiState.asStateFlow()

    private var handLandmarkerEngine: HandLandmarkerEngine? = null
    private var gameLoopJob: Job? = null
    private val calibrationPinchSamples = mutableListOf<Float>()
    private val calibrationOpenSamples = mutableListOf<Float>()
    private var collectingCalibrationPhase: CalibrationSamplePhase = CalibrationSamplePhase.NONE

    enum class CalibrationSamplePhase {
        NONE, OPEN, PINCH
    }

    init {
        viewModelScope.launch {
            configRepository.configFlow.collect { loadedConfig ->
                _uiState.update { it.copy(config = loadedConfig.sanitized()) }
            }
        }
        initializeVisionEngine()
        startGameLoopIfNeeded()
    }

    private fun initializeVisionEngine() {
        handLandmarkerEngine?.close()
        handLandmarkerEngine = HandLandmarkerEngine(
            context = getApplication(),
            onResult = { observations, timestampMs, latencyMs ->
                handleVisionResult(observations, timestampMs, latencyMs)
            },
            onDelegateChanged = { delegateName ->
                _uiState.update { state ->
                    state.copy(telemetry = state.telemetry.copy(delegateName = delegateName, lastError = null))
                }
            },
            onError = { message ->
                _uiState.update { state ->
                    state.copy(telemetry = state.telemetry.copy(lastError = message))
                }
            }
        ).also { it.initialize(preferGpu = true) }
    }

    fun onCameraFrame(bitmap: Bitmap, meta: FrameMeta) {
        if (_uiState.value.isPausedKillSwitch) return
        handLandmarkerEngine?.detectAsync(bitmap, meta)
    }

    fun updateCameraLabel(label: String) {
        _uiState.update { state ->
            state.copy(telemetry = state.telemetry.copy(cameraLabel = label))
        }
    }

    fun reportError(message: String) {
        _uiState.update { state ->
            state.copy(telemetry = state.telemetry.copy(lastError = message))
        }
    }

    fun updateAmbientLuma(luma: Int) {
        val clamped = luma.coerceIn(0, 255)
        val status = LightingStatus.classify(clamped)
        _uiState.update { state ->
            if (state.telemetry.averageLuma == clamped && state.telemetry.lightingStatus == status) {
                state
            } else {
                state.copy(
                    telemetry = state.telemetry.copy(
                        averageLuma = clamped,
                        lightingStatus = status
                    )
                )
            }
        }
    }

    private fun handleVisionResult(
        observations: List<HandObservation>,
        timestampMs: Long,
        latencyMs: Long
    ) {
        val (fps, smoothedLatency) = metricsTracker.recordFrame(timestampMs, latencyMs)
        val current = _uiState.value
        val validObservations = observations.filter { it.confidence >= 0.55f }
        val selected = ownerSelector.selectOwner(validObservations, current.config.activeZone)

        if (selected == null) {
            featureExtractor.onTrackingMissed()
            val lostOutput = stateMachine.onTrackingLost(timestampMs, current.config)
            lostOutput.events.forEach { event ->
                actionDispatcher.dispatch(
                    event = event,
                    sandboxOnly = current.sandboxOpen,
                    remoteEnabled = current.config.remoteBridgeEnabled
                )
            }
            _uiState.update { state ->
                state.copy(
                    telemetry = state.telemetry.copy(fps = fps, inferenceLatencyMs = smoothedLatency),
                    observation = null,
                    features = null,
                    engineStatus = if (state.isPausedKillSwitch) EngineStatus.SLEEPING else lostOutput.status,
                    phase = lostOutput.phase,
                    holdProgress = 0f,
                    holdLabel = "",
                    slidesState = slideDeckController.state,
                    gameState = airGameController.state
                )
            }
            return
        }

        val features = featureExtractor.extract(selected, current.config) ?: return
        recordCalibrationSample(features.pinchRatio)

        val output = stateMachine.processFrame(
            features = features,
            mode = current.mode,
            currentVolumePercent = mediaController.state.volumePercent,
            isKillSwitchPaused = current.isPausedKillSwitch,
            config = current.config
        )

        var lastEventId = current.lastTriggeredEventId
        var lastEventLabel = current.lastTriggeredLabel
        var lastEventTs = current.lastTriggeredTimestampMs

        output.events.forEach { event ->
            actionDispatcher.dispatch(
                event = event,
                sandboxOnly = current.sandboxOpen,
                remoteEnabled = current.config.remoteBridgeEnabled
            )
            val isDiscrete = event !is GestureEvent.GameSteer &&
                event !is GestureEvent.LaserPointer &&
                event !is GestureEvent.SetVolumePercent
            if (isDiscrete) {
                lastEventId = event.id
                lastEventLabel = event.displayLabel
                lastEventTs = timestampMs
                performSubtleHaptic()
            } else if (event is GestureEvent.SetVolumePercent) {
                lastEventId = event.id
                lastEventLabel = "Volume ${event.percent}%"
                lastEventTs = timestampMs
            }
        }

        _uiState.update { state ->
            state.copy(
                telemetry = state.telemetry.copy(fps = fps, inferenceLatencyMs = smoothedLatency),
                observation = selected,
                features = features,
                pinchRatio = output.pinchRatio,
                engineStatus = output.status,
                phase = output.phase,
                holdProgress = output.holdProgress,
                holdLabel = output.holdLabel,
                lastTriggeredEventId = lastEventId,
                lastTriggeredLabel = lastEventLabel,
                lastTriggeredTimestampMs = lastEventTs,
                mediaState = mediaController.state,
                slidesState = slideDeckController.state,
                gameState = airGameController.state
            )
        }
    }

    fun selectMode(mode: AppMode) {
        actionDispatcher.releaseAllHeldInputs()
        _uiState.update {
            it.copy(
                mode = mode,
                phase = StateMachinePhase.IDLE,
                slidesState = slideDeckController.state,
                gameState = airGameController.state
            )
        }
        startGameLoopIfNeeded()
    }

    fun toggleKillSwitch() {
        val nextPaused = !_uiState.value.isPausedKillSwitch
        if (nextPaused) {
            actionDispatcher.releaseAllHeldInputs()
            stateMachine.reset(startActive = false)
            featureExtractor.reset()
        } else {
            stateMachine.reset(startActive = true)
        }
        _uiState.update {
            it.copy(
                isPausedKillSwitch = nextPaused,
                engineStatus = if (nextPaused) EngineStatus.SLEEPING else EngineStatus.ACTIVE,
                phase = StateMachinePhase.IDLE,
                holdProgress = 0f,
                holdLabel = "",
                slidesState = slideDeckController.state,
                gameState = airGameController.state
            )
        }
    }

    fun onLifecyclePaused() {
        actionDispatcher.releaseAllHeldInputs()
        _uiState.update {
            it.copy(
                slidesState = slideDeckController.state,
                gameState = airGameController.state
            )
        }
    }

    fun flipCamera() {
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera) }
    }

    fun setActiveZoneGate(enabled: Boolean) {
        updateConfig { it.copy(activeZoneGateEnabled = enabled) }
    }

    fun setOpenPalmClutch(enabled: Boolean) {
        updateConfig { it.copy(openPalmClutchEnabled = enabled) }
    }

    fun setShowSkeleton(enabled: Boolean) {
        updateConfig { it.copy(showSkeleton = enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        updateConfig { it.copy(hapticsEnabled = enabled) }
    }

    fun updatePinchThresholds(engage: Float, release: Float) {
        updateConfig { current ->
            val safeEngage = engage.coerceIn(0.14f, 0.46f)
            val safeRelease = release.coerceIn(safeEngage + 0.06f, 0.68f)
            current.copy(
                pinchEngageThreshold = safeEngage,
                pinchReleaseThreshold = safeRelease
            ).sanitized()
        }
    }

    fun updateSmoothing(defaultCutoff: Float, pointerCutoff: Float, beta: Float) {
        updateConfig { current ->
            current.copy(
                defaultMinCutoff = defaultCutoff,
                pointerMinCutoff = pointerCutoff,
                oneEuroBeta = beta
            ).sanitized()
        }
    }

    fun updateActiveZoneTop(top: Float) {
        updateConfig { current ->
            current.copy(
                activeZone = current.activeZone.copy(top = top.coerceIn(0.18f, 0.60f))
            ).sanitized()
        }
    }

    fun toggleClutchManual() {
        val current = _uiState.value
        if (current.isPausedKillSwitch) return
        val nowMs = System.nanoTime() / 1_000_000L
        val nextAwake = !stateMachine.clutchGuard.isAwake()
        stateMachine.clutchGuard.setAwake(nextAwake, nowMs)
        if (!nextAwake) {
            actionDispatcher.releaseAllHeldInputs()
        }
        performSubtleHaptic()
        _uiState.update { state ->
            state.copy(
                engineStatus = if (nextAwake) EngineStatus.ACTIVE else EngineStatus.SLEEPING,
                phase = StateMachinePhase.IDLE,
                holdProgress = 0f,
                holdLabel = "",
                lastTriggeredLabel = if (nextAwake) "Clutch Awake" else "Clutch Sleeping",
                lastTriggeredTimestampMs = nowMs
            )
        }
    }

    fun setRemoteBridgeEnabled(enabled: Boolean) {
        val current = _uiState.value.config
        updateConfig { it.copy(remoteBridgeEnabled = enabled) }
        if (enabled) {
            remoteBridgeClient.connect(current.remoteBridgeUrl, current.remoteBridgeToken)
        } else {
            remoteBridgeClient.disconnect()
        }
    }

    fun updateRemoteBridgeSettings(url: String, token: String) {
        updateConfig { it.copy(remoteBridgeUrl = url.trim(), remoteBridgeToken = token.trim()) }
        if (_uiState.value.config.remoteBridgeEnabled) {
            remoteBridgeClient.connect(url.trim(), token.trim())
        }
    }

    fun setManualVolume(percent: Int) {
        val sandboxOnly = _uiState.value.sandboxOpen
        mediaController.setVolumePercent(percent, sandboxOnly)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun openSandbox(open: Boolean) {
        _uiState.update { it.copy(sandboxOpen = open) }
        startGameLoopIfNeeded()
    }

    fun openCalibration(open: Boolean) {
        if (!open) {
            collectingCalibrationPhase = CalibrationSamplePhase.NONE
            calibrationOpenSamples.clear()
            calibrationPinchSamples.clear()
        }
        _uiState.update { it.copy(calibrationOpen = open) }
    }

    fun openOnboarding(open: Boolean) {
        _uiState.update { it.copy(onboardingOpen = open) }
    }

    fun completeOnboarding() {
        updateConfig { it.copy(onboardingCompleted = true) }
        _uiState.update { it.copy(onboardingOpen = false) }
    }

    fun setMiniMode(active: Boolean) {
        _uiState.update { it.copy(inMiniMode = active) }
    }

    fun setCalibrationSamplingPhase(phase: CalibrationSamplePhase) {
        collectingCalibrationPhase = phase
        if (phase == CalibrationSamplePhase.OPEN) {
            calibrationOpenSamples.clear()
        } else if (phase == CalibrationSamplePhase.PINCH) {
            calibrationPinchSamples.clear()
        }
    }

    private fun recordCalibrationSample(pinchRatio: Float) {
        when (collectingCalibrationPhase) {
            CalibrationSamplePhase.OPEN -> {
                if (calibrationOpenSamples.size < 180) calibrationOpenSamples.add(pinchRatio)
            }
            CalibrationSamplePhase.PINCH -> {
                if (calibrationPinchSamples.size < 180) calibrationPinchSamples.add(pinchRatio)
            }
            CalibrationSamplePhase.NONE -> Unit
        }
    }

    fun applyCalibration() {
        val pinchAvg = if (calibrationPinchSamples.isNotEmpty()) {
            calibrationPinchSamples.average().toFloat()
        } else {
            0.22f
        }
        val openAvg = if (calibrationOpenSamples.isNotEmpty()) {
            calibrationOpenSamples.average().toFloat()
        } else {
            0.62f
        }
        val engage = (pinchAvg + (openAvg - pinchAvg) * 0.25f).coerceIn(0.18f, 0.36f)
        val release = (pinchAvg + (openAvg - pinchAvg) * 0.50f).coerceIn(engage + 0.08f, 0.50f)

        updateConfig {
            it.copy(
                pinchEngageThreshold = engage,
                pinchReleaseThreshold = release,
                calibrationCompleted = true
            )
        }
        collectingCalibrationPhase = CalibrationSamplePhase.NONE
        _uiState.update { it.copy(calibrationOpen = false) }
    }

    fun resetCalibration() {
        viewModelScope.launch {
            configRepository.resetCalibration()
        }
    }

    // Safe direct controls for Practice Sandbox buttons
    fun sandboxPlayPause() {
        mediaController.togglePlayPause(sandboxOnly = true)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun sandboxNextTrack() {
        mediaController.nextTrack(sandboxOnly = true)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun sandboxPrevTrack() {
        mediaController.previousTrack(sandboxOnly = true)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun sandboxToggleMute() {
        mediaController.toggleMute(sandboxOnly = true)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    // Live transport controls for the handheld Music tab (respect sandbox mode if active)
    fun mediaPlayPause() {
        mediaController.togglePlayPause(sandboxOnly = _uiState.value.sandboxOpen)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun mediaNextTrack() {
        mediaController.nextTrack(sandboxOnly = _uiState.value.sandboxOpen)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun mediaPrevTrack() {
        mediaController.previousTrack(sandboxOnly = _uiState.value.sandboxOpen)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun mediaToggleMute() {
        mediaController.toggleMute(sandboxOnly = _uiState.value.sandboxOpen)
        _uiState.update { it.copy(mediaState = mediaController.state) }
    }

    fun sandboxNextSlide() {
        slideDeckController.nextSlide()
        _uiState.update { it.copy(slidesState = slideDeckController.state) }
    }

    fun sandboxPrevSlide() {
        slideDeckController.previousSlide()
        _uiState.update { it.copy(slidesState = slideDeckController.state) }
    }

    fun restartGame() {
        airGameController.restart()
        _uiState.update { it.copy(gameState = airGameController.state) }
    }

    private fun startGameLoopIfNeeded() {
        if (gameLoopJob?.isActive == true) return
        gameLoopJob = viewModelScope.launch {
            var lastTickNs = System.nanoTime()
            while (isActive) {
                val nowNs = System.nanoTime()
                val dtSec = ((nowNs - lastTickNs) / 1_000_000_000f).coerceIn(0.008f, 0.05f)
                lastTickNs = nowNs
                val state = _uiState.value
                if ((state.mode == AppMode.GAME || state.sandboxOpen) && !state.isPausedKillSwitch) {
                    airGameController.step(dtSec)
                    _uiState.update { it.copy(gameState = airGameController.state) }
                }
                delay(16L)
            }
        }
    }

    private fun updateConfig(transform: (GestureConfig) -> GestureConfig) {
        val next = transform(_uiState.value.config)
        _uiState.update { it.copy(config = next) }
        viewModelScope.launch {
            configRepository.saveConfig(next)
        }
    }

    private fun performSubtleHaptic() {
        if (!_uiState.value.config.hapticsEnabled) return
        try {
            vibrator?.vibrate(VibrationEffect.createOneShot(22L, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: SecurityException) {
            // Haptic feedback is strictly optional on devices restricting vibration.
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    override fun onCleared() {
        super.onCleared()
        gameLoopJob?.cancel()
        actionDispatcher.releaseAllHeldInputs()
        handLandmarkerEngine?.close()
        remoteBridgeClient.release()
    }
}
