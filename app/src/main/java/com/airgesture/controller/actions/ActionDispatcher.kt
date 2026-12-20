package com.airgesture.controller.actions

import com.airgesture.controller.core.GestureEvent

/**
 * Central event router dispatching GestureEvents to AndroidMediaController,
 * SlideDeckController, AirGameController, and optional RemoteBridgeClient.
 */
class ActionDispatcher(
    val mediaController: AndroidMediaController,
    val slideDeckController: SlideDeckController,
    val airGameController: AirGameController,
    val remoteBridgeClient: RemoteBridgeClient
) {
    fun dispatch(
        event: GestureEvent,
        sandboxOnly: Boolean,
        remoteEnabled: Boolean
    ) {
        when (event) {
            is GestureEvent.PlayPause -> mediaController.togglePlayPause(sandboxOnly)
            is GestureEvent.SetVolumePercent -> mediaController.setVolumePercent(event.percent, sandboxOnly)
            is GestureEvent.NextTrack -> mediaController.nextTrack(sandboxOnly)
            is GestureEvent.PreviousTrack -> mediaController.previousTrack(sandboxOnly)
            is GestureEvent.ToggleMute -> mediaController.toggleMute(sandboxOnly)
            is GestureEvent.NextSlide -> slideDeckController.nextSlide()
            is GestureEvent.PreviousSlide -> slideDeckController.previousSlide()
            is GestureEvent.LaserPointer -> slideDeckController.updateLaser(event.x, event.y, event.visible)
            is GestureEvent.ToggleClutch -> {
                // Clutch state is already applied by GestureStateMachine; forward to optional PC bridge.
            }
            is GestureEvent.GameSteer -> airGameController.setSteerAxis(event.axis)
            is GestureEvent.GameAction -> airGameController.setActionPressed(event.pressed)
            is GestureEvent.GameBoost -> airGameController.triggerBoost()
        }

        if (remoteEnabled && !sandboxOnly) {
            remoteBridgeClient.sendEvent(event)
        }
    }

    fun releaseAllHeldInputs() {
        airGameController.releaseHeldInputs()
        slideDeckController.hideLaser()
    }
}
