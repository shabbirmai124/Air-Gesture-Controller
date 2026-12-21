package com.example.control

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import androidx.compose.runtime.Immutable
import com.example.engine.SystemAction
import kotlin.math.roundToInt

@Immutable
data class SystemControlSnapshot(
    val volumePercent: Int = 50,
    val maxVolumeSteps: Int = 15,
    val isMuted: Boolean = false,
    val brightnessPercent: Int = 65,
    val isPlaying: Boolean = true,
    val trackIndex: Int = 0,
    val cursorX: Float = 0.5f,
    val cursorY: Float = 0.5f,
    val cursorClickCount: Int = 0,
    val scrollPosition: Int = 50
)

/**
 * Executes real Android hardware/media actions with zero prohibited permissions:
 * - AudioManager STREAM_MUSIC volume & mute control
 * - AudioManager media key dispatch (Play/Pause, Next, Previous)
 * - Safe Activity window brightness (0.05..1.0)
 * - Tactile haptic pulse via Vibrator / VibrationEffect
 */
class SystemActionExecutor(private val context: Context) {

    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var savedNonZeroVolume: Int = currentVolumeStep().coerceAtLeast(1)
    private var virtualBrightness: Float = 0.65f
    private var virtualPlaying: Boolean = true
    private var virtualTrackIndex: Int = 0
    private var virtualScrollPos: Int = 50
    private var cursorClicks: Int = 0

    fun currentSnapshot(cursorX: Float = 0.5f, cursorY: Float = 0.5f): SystemControlSnapshot {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val pct = ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        return SystemControlSnapshot(
            volumePercent = pct,
            maxVolumeSteps = maxVol,
            isMuted = curVol == 0,
            brightnessPercent = (virtualBrightness * 100f).roundToInt().coerceIn(5, 100),
            isPlaying = virtualPlaying,
            trackIndex = virtualTrackIndex,
            cursorX = cursorX,
            cursorY = cursorY,
            cursorClickCount = cursorClicks,
            scrollPosition = virtualScrollPos
        )
    }

    fun setVolumePercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetStep = ((clamped / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
            if (targetStep > 0) savedNonZeroVolume = targetStep
        } catch (_: SecurityException) {
            // Safe guard on restricted DND policies
        }
        return ((targetStep.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
    }

    fun setBrightnessPercent(percent: Int): Float {
        virtualBrightness = (percent.coerceIn(5, 100)) / 100f
        return virtualBrightness
    }

    fun executeAction(
        action: SystemAction,
        hapticsEnabled: Boolean,
        onBrightnessChanged: (Float) -> Unit
    ): String {
        if (action == SystemAction.NONE) return "Mapped to None"
        if (hapticsEnabled) pulseHaptic(isStrong = action == SystemAction.TOGGLE_MUTE || action == SystemAction.TOGGLE_ARM)

        return when (action) {
            SystemAction.VOLUME_UP -> {
                val snap = currentSnapshot()
                val next = setVolumePercent(snap.volumePercent + 10)
                "Volume -> $next%"
            }
            SystemAction.VOLUME_DOWN -> {
                val snap = currentSnapshot()
                val next = setVolumePercent(snap.volumePercent - 10)
                "Volume -> $next%"
            }
            SystemAction.TOGGLE_MUTE -> {
                val cur = currentVolumeStep()
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val target = if (cur > 0) {
                    savedNonZeroVolume = cur
                    0
                } else {
                    savedNonZeroVolume.coerceIn(1, maxVol)
                }
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                } catch (_: SecurityException) {}
                if (target == 0) "Audio Muted" else "Audio Unmuted (${(target * 100 / maxVol)}%)"
            }
            SystemAction.TOGGLE_PLAY_PAUSE -> {
                virtualPlaying = !virtualPlaying
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                if (virtualPlaying) "Media Resumed" else "Media Paused"
            }
            SystemAction.NEXT_TRACK -> {
                virtualTrackIndex = (virtualTrackIndex + 1) % DEMO_TRACK_COUNT
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                "Track -> Next (#${virtualTrackIndex + 1})"
            }
            SystemAction.PREV_TRACK -> {
                virtualTrackIndex = (virtualTrackIndex - 1 + DEMO_TRACK_COUNT) % DEMO_TRACK_COUNT
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                "Track -> Prev (#${virtualTrackIndex + 1})"
            }
            SystemAction.BRIGHTNESS_UP -> {
                virtualBrightness = (virtualBrightness + 0.12f).coerceIn(0.05f, 1.0f)
                onBrightnessChanged(virtualBrightness)
                "Brightness -> ${(virtualBrightness * 100).roundToInt()}%"
            }
            SystemAction.BRIGHTNESS_DOWN -> {
                virtualBrightness = (virtualBrightness - 0.12f).coerceIn(0.05f, 1.0f)
                onBrightnessChanged(virtualBrightness)
                "Brightness -> ${(virtualBrightness * 100).roundToInt()}%"
            }
            SystemAction.CURSOR_CLICK -> {
                cursorClicks += 1
                "Air Click #$cursorClicks"
            }
            SystemAction.SCROLL_UP -> {
                virtualScrollPos = (virtualScrollPos - 16).coerceIn(0, 100)
                "Scroll Up -> $virtualScrollPos%"
            }
            SystemAction.SCROLL_DOWN -> {
                virtualScrollPos = (virtualScrollPos + 16).coerceIn(0, 100)
                "Scroll Down -> $virtualScrollPos%"
            }
            SystemAction.TOGGLE_ARM -> "Control Lock Toggled"
            SystemAction.NONE -> "No Action"
        }
    }

    fun pulseHaptic(isStrong: Boolean = false) {
        try {
            val vib = vibrator ?: return
            if (!vib.hasVibrator()) return
            val duration = if (isStrong) 36L else 18L
            val amplitude = if (isStrong) 180 else 100
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(duration, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(duration)
            }
        } catch (_: Throwable) {
            // Safe fallback on emulator devices without vibrator service
        }
    }

    private fun currentVolumeStep(): Int =
        audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun dispatchMediaKey(keyCode: Int) {
        try {
            val eventTime = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
        } catch (_: Throwable) {
            // Gracefully ignore when no external media session exists
        }
    }

    companion object {
        const val DEMO_TRACK_COUNT = 5
    }
}
