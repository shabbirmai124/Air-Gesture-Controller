package com.airgesture.controller.gestures

import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.EngineStatus
import com.airgesture.controller.core.FeatureVector
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.GestureEvent
import com.airgesture.controller.core.StateMachinePhase
import com.airgesture.controller.core.StaticPose
import kotlin.math.abs
import kotlin.math.roundToInt

data class EngineFrameOutput(
    val events: List<GestureEvent>,
    val status: EngineStatus,
    val phase: StateMachinePhase,
    val holdProgress: Float,
    val holdLabel: String,
    val pinchRatio: Float
)

/**
 * Unified 4-phase finite state machine (IDLE -> ARMED -> ACTIVE -> COOLDOWN) enforcing
 * pinch hysteresis, arming windows, mutual exclusion, retraction lockout, volume rate caps,
 * fist hold mute, and safe release on tracking loss.
 */
class GestureStateMachine(
    private val poseDetector: StaticPoseDetector = StaticPoseDetector(),
    private val waveDetector: DynamicWaveDetector = DynamicWaveDetector(),
    val clutchGuard: ClutchGuard = ClutchGuard(startActive = true)
) {
    private var phase: StateMachinePhase = StateMachinePhase.IDLE
    private var cooldownUntilMs: Long = Long.MIN_VALUE

    // Pinch lifecycle state
    private var pinchStartMs: Long = Long.MIN_VALUE
    private var pinchActive: Boolean = false
    private var volumeSlideEngaged: Boolean = false
    private var pinchAnchorY: Float = 0f
    private var anchorVolumePercent: Int = 55
    private var lastEmittedVolume: Int = -1
    private var lastVolumeEmitMs: Long = Long.MIN_VALUE

    // Game action held flag for safe release on tracking loss
    private var gameActionHeld: Boolean = false

    // Fist hold mute state
    private var fistStartMs: Long = Long.MIN_VALUE
    private var fistMuteLatched: Boolean = false

    // Laser pointer visibility state
    private var wasLaserVisible: Boolean = false

    fun processFrame(
        features: FeatureVector,
        mode: AppMode,
        currentVolumePercent: Int,
        isKillSwitchPaused: Boolean,
        config: GestureConfig
    ): EngineFrameOutput {
        val now = features.timestampMs
        val pose = poseDetector.classify(features, config)
        val events = mutableListOf<GestureEvent>()

        val clutch = clutchGuard.evaluate(
            timestampMs = now,
            pose = pose,
            inActiveZone = features.inActiveZone,
            isKillSwitchPaused = isKillSwitchPaused,
            config = config,
            palmX = features.palmCenterX,
            palmY = features.palmCenterY
        )

        if (clutch.toggledClutch) {
            events.add(GestureEvent.ToggleClutch)
        }

        if (!clutch.allowsActions) {
            if (gameActionHeld) {
                events.add(GestureEvent.GameAction(pressed = false))
                gameActionHeld = false
            }
            if (wasLaserVisible) {
                events.add(GestureEvent.LaserPointer(features.indexTipX, features.indexTipY, visible = false))
                wasLaserVisible = false
            }
            resetGestureTransients()
            phase = if (clutch.holdProgress > 0f && clutch.holdProgress < 1f) {
                StateMachinePhase.ARMED
            } else {
                StateMachinePhase.IDLE
            }
            return EngineFrameOutput(
                events = events,
                status = clutch.status,
                phase = phase,
                holdProgress = clutch.holdProgress,
                holdLabel = clutch.holdLabel,
                pinchRatio = features.pinchRatio
            )
        }

        val inCooldown = cooldownUntilMs != Long.MIN_VALUE && now < cooldownUntilMs
        var holdProgress = clutch.holdProgress
        var holdLabel = clutch.holdLabel

        when (mode) {
            AppMode.MUSIC -> {
                if (wasLaserVisible) {
                    events.add(GestureEvent.LaserPointer(0.5f, 0.5f, visible = false))
                    wasLaserVisible = false
                }
                if (gameActionHeld) {
                    events.add(GestureEvent.GameAction(pressed = false))
                    gameActionHeld = false
                }
                val musicHold = processMusicMode(features, pose, currentVolumePercent, config, inCooldown, events)
                if (musicHold.first > 0f) {
                    holdProgress = musicHold.first
                    holdLabel = musicHold.second
                }
            }

            AppMode.SLIDES -> {
                if (gameActionHeld) {
                    events.add(GestureEvent.GameAction(pressed = false))
                    gameActionHeld = false
                }
                resetPinchState()
                resetFistState()
                processSlidesMode(features, pose, config, inCooldown, events)
            }

            AppMode.GAME -> {
                if (wasLaserVisible) {
                    events.add(GestureEvent.LaserPointer(0.5f, 0.5f, visible = false))
                    wasLaserVisible = false
                }
                resetFistState()
                processGameMode(features, pose, config, events)
            }
        }

        if (events.any { it !is GestureEvent.GameSteer && it !is GestureEvent.LaserPointer }) {
            clutchGuard.recordActivity(now)
        }

        val finalPhase = when {
            phase == StateMachinePhase.ACTIVE -> StateMachinePhase.ACTIVE
            inCooldown -> StateMachinePhase.COOLDOWN
            holdProgress > 0f && holdProgress < 1f -> StateMachinePhase.ARMED
            else -> phase
        }

        return EngineFrameOutput(
            events = events,
            status = clutch.status,
            phase = finalPhase,
            holdProgress = holdProgress,
            holdLabel = holdLabel,
            pinchRatio = features.pinchRatio
        )
    }

    private fun processMusicMode(
        features: FeatureVector,
        pose: StaticPose,
        currentVolumePercent: Int,
        config: GestureConfig,
        inCooldown: Boolean,
        events: MutableList<GestureEvent>
    ): Pair<Float, String> {
        val now = features.timestampMs
        var holdProgress = 0f
        var holdLabel = ""

        // 1. Pinch tap (Play/Pause) & Pinch-and-hold vertical slide (Volume)
        if (pose == StaticPose.PINCH) {
            resetFistState()
            waveDetector.clearHistory()

            if (!pinchActive) {
                if (pinchStartMs == Long.MIN_VALUE) {
                    pinchStartMs = now
                }
                val heldMs = (now - pinchStartMs).coerceAtLeast(0L)
                if (!inCooldown && heldMs >= config.pinchArmingMs) {
                    pinchActive = true
                    pinchAnchorY = features.pinchMidpointY
                    anchorVolumePercent = currentVolumePercent
                    lastEmittedVolume = currentVolumePercent
                    volumeSlideEngaged = false
                    phase = StateMachinePhase.ACTIVE
                } else {
                    phase = StateMachinePhase.ARMED
                }
            } else {
                phase = StateMachinePhase.ACTIVE
                val deltaY = pinchAnchorY - features.pinchMidpointY // upward = positive volume
                if (!volumeSlideEngaged && abs(deltaY) >= 0.045f) {
                    volumeSlideEngaged = true
                }
                if (volumeSlideEngaged) {
                    val targetPercent = (anchorVolumePercent + deltaY * 140f)
                        .roundToInt()
                        .coerceIn(0, 100)
                    val minIntervalMs = (1000L / config.volumeMaxUpdateHz.coerceIn(1, 20))
                    val deltaPercent = abs(targetPercent - lastEmittedVolume).toFloat()
                    val rateAllowed = lastVolumeEmitMs == Long.MIN_VALUE || (now - lastVolumeEmitMs) >= minIntervalMs
                    if (deltaPercent >= config.volumeDeadbandPercent && rateAllowed) {
                        events.add(GestureEvent.SetVolumePercent(targetPercent))
                        lastEmittedVolume = targetPercent
                        lastVolumeEmitMs = now
                    }
                }
            }
            return 0f to ""
        } else if (pinchStartMs != Long.MIN_VALUE || pinchActive) {
            if (pinchActive && !volumeSlideEngaged && !inCooldown) {
                events.add(GestureEvent.PlayPause)
                cooldownUntilMs = now + config.pinchCooldownMs
                phase = StateMachinePhase.COOLDOWN
            } else {
                phase = if (inCooldown) StateMachinePhase.COOLDOWN else StateMachinePhase.IDLE
            }
            resetPinchState()
        }

        // 2. Closed fist sustained hold (800 ms -> Mute/Unmute)
        if (pose == StaticPose.CLOSED_FIST) {
            waveDetector.clearHistory()
            if (!fistMuteLatched) {
                if (fistStartMs == Long.MIN_VALUE) {
                    fistStartMs = now
                }
                val heldMs = (now - fistStartMs).coerceAtLeast(0L)
                holdProgress = (heldMs.toFloat() / config.fistHoldMs.coerceAtLeast(200L)).coerceIn(0f, 1f)
                holdLabel = "HOLD FOR MUTE"
                phase = StateMachinePhase.ARMED
                if (heldMs >= config.fistHoldMs) {
                    events.add(GestureEvent.ToggleMute)
                    fistMuteLatched = true
                    cooldownUntilMs = now + config.pinchCooldownMs
                    phase = StateMachinePhase.COOLDOWN
                    holdProgress = 1f
                }
            }
            return holdProgress to holdLabel
        } else {
            resetFistState()
        }

        // 3. Dynamic open-palm wave (locked out while pinched)
        val wave = waveDetector.detectWave(
            features = features,
            config = config,
            isLockedOut = pinchActive || pose == StaticPose.PINCH || pose == StaticPose.CLOSED_FIST
        )
        when (wave) {
            WaveDirection.RIGHT -> {
                events.add(GestureEvent.NextTrack)
                cooldownUntilMs = now + config.waveCooldownMs
                phase = StateMachinePhase.COOLDOWN
            }
            WaveDirection.LEFT -> {
                events.add(GestureEvent.PreviousTrack)
                cooldownUntilMs = now + config.waveCooldownMs
                phase = StateMachinePhase.COOLDOWN
            }
            WaveDirection.NONE -> {
                if (!inCooldown && phase != StateMachinePhase.ARMED) {
                    phase = StateMachinePhase.IDLE
                }
            }
        }
        return holdProgress to holdLabel
    }

    private fun processSlidesMode(
        features: FeatureVector,
        pose: StaticPose,
        config: GestureConfig,
        inCooldown: Boolean,
        events: MutableList<GestureEvent>
    ) {
        val now = features.timestampMs
        if (pose == StaticPose.INDEX_POINT) {
            waveDetector.clearHistory()
            wasLaserVisible = true
            events.add(GestureEvent.LaserPointer(features.indexTipX, features.indexTipY, visible = true))
            phase = StateMachinePhase.ACTIVE
            return
        }

        if (wasLaserVisible) {
            wasLaserVisible = false
            events.add(GestureEvent.LaserPointer(features.indexTipX, features.indexTipY, visible = false))
        }

        val wave = waveDetector.detectWave(
            features = features,
            config = config,
            isLockedOut = pose == StaticPose.CLOSED_FIST || pose == StaticPose.PINCH
        )
        when (wave) {
            WaveDirection.RIGHT -> {
                events.add(GestureEvent.NextSlide)
                cooldownUntilMs = now + config.waveCooldownMs
                phase = StateMachinePhase.COOLDOWN
            }
            WaveDirection.LEFT -> {
                events.add(GestureEvent.PreviousSlide)
                cooldownUntilMs = now + config.waveCooldownMs
                phase = StateMachinePhase.COOLDOWN
            }
            WaveDirection.NONE -> {
                phase = if (inCooldown) StateMachinePhase.COOLDOWN else StateMachinePhase.IDLE
            }
        }
    }

    private fun processGameMode(
        features: FeatureVector,
        pose: StaticPose,
        config: GestureConfig,
        events: MutableList<GestureEvent>
    ) {
        val now = features.timestampMs
        events.add(GestureEvent.GameSteer(features.steerAxis))

        // Low-latency pinch edge for Jump / Fire
        if (pose == StaticPose.PINCH) {
            if (pinchStartMs == Long.MIN_VALUE) {
                pinchStartMs = now
            }
            val elapsed = (now - pinchStartMs).coerceAtLeast(0L)
            if (!gameActionHeld && elapsed >= config.gamePinchDebounceMs) {
                gameActionHeld = true
                events.add(GestureEvent.GameAction(pressed = true))
                phase = StateMachinePhase.ACTIVE
            }
        } else {
            pinchStartMs = Long.MIN_VALUE
            if (gameActionHeld) {
                gameActionHeld = false
                events.add(GestureEvent.GameAction(pressed = false))
            }
        }

        // Two-finger upward flick for Boost / Secondary burst
        val flick = waveDetector.detectUpwardFlick(
            features = features,
            config = config,
            poseIsTwoFinger = pose == StaticPose.TWO_FINGER_UP
        )
        if (flick) {
            events.add(GestureEvent.GameBoost)
            cooldownUntilMs = now + config.boostCooldownMs
            phase = StateMachinePhase.COOLDOWN
        } else if (!gameActionHeld) {
            phase = StateMachinePhase.ACTIVE
        }
    }

    /**
     * Called when tracking is lost or Kill Switch triggers. Guarantees no stuck Game/input state.
     */
    fun onTrackingLost(timestampMs: Long, config: GestureConfig): EngineFrameOutput {
        val events = mutableListOf<GestureEvent>()
        if (gameActionHeld) {
            events.add(GestureEvent.GameAction(pressed = false))
            gameActionHeld = false
        }
        if (wasLaserVisible) {
            events.add(GestureEvent.LaserPointer(0.5f, 0.5f, visible = false))
            wasLaserVisible = false
        }
        resetGestureTransients()
        poseDetector.reset()
        waveDetector.clearHistory()
        phase = StateMachinePhase.IDLE
        val status = clutchGuard.onTrackingLost(timestampMs, config)
        return EngineFrameOutput(
            events = events,
            status = status,
            phase = phase,
            holdProgress = 0f,
            holdLabel = "",
            pinchRatio = 1f
        )
    }

    private fun resetPinchState() {
        pinchStartMs = Long.MIN_VALUE
        pinchActive = false
        volumeSlideEngaged = false
    }

    private fun resetFistState() {
        fistStartMs = Long.MIN_VALUE
        fistMuteLatched = false
    }

    private fun resetGestureTransients() {
        resetPinchState()
        resetFistState()
    }

    fun reset(startActive: Boolean = true) {
        resetGestureTransients()
        gameActionHeld = false
        wasLaserVisible = false
        cooldownUntilMs = Long.MIN_VALUE
        phase = StateMachinePhase.IDLE
        poseDetector.reset()
        waveDetector.reset()
        clutchGuard.reset(startActive = startActive)
    }
}
