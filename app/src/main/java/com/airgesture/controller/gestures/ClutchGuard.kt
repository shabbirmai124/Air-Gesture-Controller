package com.airgesture.controller.gestures

import com.airgesture.controller.core.EngineStatus
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.StaticPose

data class ClutchDecision(
    val status: EngineStatus,
    val holdProgress: Float,
    val holdLabel: String,
    val toggledClutch: Boolean,
    val allowsActions: Boolean
)

/**
 * Safety clutch gating gesture execution behind:
 * 1. Optional Active Zone containment
 * 2. Open-Palm sustained hold (1,000 ms) toggle (Sleep <-> Active)
 * 3. Automatic sleep after 15 s of inactivity
 */
class ClutchGuard(
    startActive: Boolean = false
) {
    private var isAwake: Boolean = startActive
    private var lastActivityTimestampMs: Long = Long.MIN_VALUE
    private var openPalmHoldStartMs: Long = Long.MIN_VALUE
    private var openPalmAnchorX: Float = 0f
    private var openPalmAnchorY: Float = 0f
    private var openPalmLatched: Boolean = false

    fun evaluate(
        timestampMs: Long,
        pose: StaticPose,
        inActiveZone: Boolean,
        isKillSwitchPaused: Boolean,
        config: GestureConfig,
        palmX: Float = 0.5f,
        palmY: Float = 0.5f
    ): ClutchDecision {
        if (isKillSwitchPaused) {
            resetHold()
            return ClutchDecision(
                status = EngineStatus.SLEEPING,
                holdProgress = 0f,
                holdLabel = "",
                toggledClutch = false,
                allowsActions = false
            )
        }

        val zoneOkay = !config.activeZoneGateEnabled || inActiveZone

        if (isAwake && lastActivityTimestampMs != Long.MIN_VALUE &&
            timestampMs - lastActivityTimestampMs >= config.autoSleepIdleMs
        ) {
            isAwake = false
            resetHold()
        }

        var toggled = false
        var progress = 0f
        var holdLabel = ""

        if (config.openPalmClutchEnabled && pose == StaticPose.OPEN_PALM && zoneOkay) {
            if (!openPalmLatched) {
                val movedTooMuch = openPalmHoldStartMs != Long.MIN_VALUE &&
                    kotlin.math.hypot(palmX - openPalmAnchorX, palmY - openPalmAnchorY) > 0.055f
                if (openPalmHoldStartMs == Long.MIN_VALUE || movedTooMuch) {
                    openPalmHoldStartMs = timestampMs
                    openPalmAnchorX = palmX
                    openPalmAnchorY = palmY
                }
                val elapsed = (timestampMs - openPalmHoldStartMs).coerceAtLeast(0L)
                progress = (elapsed.toFloat() / config.clutchHoldMs.coerceAtLeast(200L)).coerceIn(0f, 1f)
                holdLabel = if (isAwake) "HOLD TO SLEEP" else "HOLD TO WAKE"
                if (elapsed >= config.clutchHoldMs) {
                    isAwake = !isAwake
                    toggled = true
                    openPalmLatched = true
                    progress = 1f
                    lastActivityTimestampMs = timestampMs
                }
            }
        } else {
            resetHold()
        }

        // If open-palm clutch is disabled, Active Zone alone governs awake status
        if (!config.openPalmClutchEnabled) {
            isAwake = zoneOkay
        }

        if (zoneOkay && pose != StaticPose.NONE && isAwake) {
            lastActivityTimestampMs = timestampMs
        }

        val status = when {
            progress > 0f && progress < 1f -> EngineStatus.ARMING
            isAwake && zoneOkay -> EngineStatus.ACTIVE
            else -> EngineStatus.SLEEPING
        }

        return ClutchDecision(
            status = status,
            holdProgress = progress,
            holdLabel = holdLabel,
            toggledClutch = toggled,
            allowsActions = isAwake && zoneOkay && !toggled
        )
    }

    fun recordActivity(timestampMs: Long) {
        lastActivityTimestampMs = timestampMs
    }

    fun setAwake(awake: Boolean, timestampMs: Long) {
        isAwake = awake
        lastActivityTimestampMs = timestampMs
        resetHold()
    }

    fun isAwake(): Boolean = isAwake

    fun onTrackingLost(timestampMs: Long, config: GestureConfig): EngineStatus {
        resetHold()
        if (isAwake && lastActivityTimestampMs != Long.MIN_VALUE &&
            timestampMs - lastActivityTimestampMs >= config.autoSleepIdleMs
        ) {
            isAwake = false
        }
        return if (isAwake) EngineStatus.ACTIVE else EngineStatus.SLEEPING
    }

    private fun resetHold() {
        openPalmHoldStartMs = Long.MIN_VALUE
        openPalmLatched = false
    }

    fun reset(startActive: Boolean = false) {
        isAwake = startActive
        lastActivityTimestampMs = Long.MIN_VALUE
        resetHold()
    }
}
