package com.airgesture.controller.actions

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import com.airgesture.controller.core.MediaUiState
import kotlin.math.roundToInt

/**
 * Dispatches real Android media key events and STREAM_MUSIC volume/mute adjustments
 * via AudioManager, while mirroring state for the built-in HUD and Practice Sandbox.
 */
class AndroidMediaController(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    var state: MediaUiState = readInitialState()
        private set

    private fun readInitialState(): MediaUiState {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val percent = ((current.toFloat() / max) * 100f).roundToInt().coerceIn(0, 100)
        val muted = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
        return MediaUiState(
            isPlaying = audioManager.isMusicActive,
            isMuted = muted,
            volumePercent = percent
        )
    }

    fun togglePlayPause(sandboxOnly: Boolean) {
        if (!sandboxOnly) {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        }
        state = state.copy(isPlaying = !state.isPlaying)
    }

    fun nextTrack(sandboxOnly: Boolean) {
        if (!sandboxOnly) {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
        }
        val nextIndex = (state.trackIndex + 1) % state.tracks.size
        state = state.copy(trackIndex = nextIndex, isPlaying = true)
    }

    fun previousTrack(sandboxOnly: Boolean) {
        if (!sandboxOnly) {
            dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
        val prevIndex = if (state.trackIndex == 0) state.tracks.lastIndex else state.trackIndex - 1
        state = state.copy(trackIndex = prevIndex, isPlaying = true)
    }

    fun setVolumePercent(percent: Int, sandboxOnly: Boolean) {
        val clamped = percent.coerceIn(0, 100)
        if (!sandboxOnly) {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val targetStep = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
        }
        state = state.copy(volumePercent = clamped, isMuted = clamped == 0)
    }

    fun toggleMute(sandboxOnly: Boolean) {
        val nextMuted = !state.isMuted
        if (!sandboxOnly) {
            val direction = if (nextMuted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        }
        state = state.copy(isMuted = nextMuted)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val eventTime = SystemClock.uptimeMillis()
        val downEvent = KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0)
        val upEvent = KeyEvent(eventTime, eventTime + 20L, KeyEvent.ACTION_UP, keyCode, 0)
        audioManager.dispatchMediaKeyEvent(downEvent)
        audioManager.dispatchMediaKeyEvent(upEvent)
    }
}
