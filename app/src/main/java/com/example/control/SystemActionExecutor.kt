package com.example.control

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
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
    val scrollPosition: Int = 50,
    val isTorchOn: Boolean = false
)

/**
 * Executes real, Play-policy-compliant Android hardware & app commands with zero dangerous extra permissions:
 * - AudioManager STREAM_MUSIC volume & mute control
 * - AudioManager media key dispatch (Play/Pause, Next, Previous)
 * - Safe Activity window brightness (0.05..1.0)
 * - Tactile haptic pulse via Vibrator / VibrationEffect
 * - Safe implicit Intents: Phone Dialer (ACTION_DIAL, never auto-calls), Music app, Camera app,
 *   Voice Assistant, Home Screen, and rear Flashlight toggle (CameraX-aware fallback to CameraManager)
 */
class SystemActionExecutor(private val context: Context) {

    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val cameraManager: CameraManager? =
        context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vm?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val cachedMaxVolumeSteps: Int by lazy {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }
    @Volatile private var cachedVolumeStep: Int = -1
    @Volatile private var cachedVolumeReadAtMs: Long = 0L
    @Volatile private var savedNonZeroVolume: Int = 1
    @Volatile private var virtualBrightness: Float = 0.65f
    @Volatile private var virtualPlaying: Boolean = true
    @Volatile private var virtualTrackIndex: Int = 0
    @Volatile private var virtualScrollPos: Int = 50
    @Volatile private var cursorClicks: Int = 0
    @Volatile private var torchOn: Boolean = false

    fun currentSnapshot(cursorX: Float = 0.5f, cursorY: Float = 0.5f): SystemControlSnapshot {
        val maxVol = cachedMaxVolumeSteps
        val curVol = currentVolumeStep(forceRefresh = false)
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
            scrollPosition = virtualScrollPos,
            isTorchOn = torchOn
        )
    }

    fun setVolumePercent(percent: Int): Int {
        val clamped = percent.coerceIn(0, 100)
        val maxVol = cachedMaxVolumeSteps
        val targetStep = ((clamped / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
        return try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
            cachedVolumeStep = targetStep
            cachedVolumeReadAtMs = SystemClock.uptimeMillis()
            if (targetStep > 0) savedNonZeroVolume = targetStep
            ((targetStep.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
        } catch (_: SecurityException) {
            // Safe guard on restricted DND policies: return the real system volume
            val actualStep = currentVolumeStep(forceRefresh = true)
            ((actualStep.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
        }
    }

    fun syncTorchState(enabled: Boolean) {
        torchOn = enabled
    }

    fun setBrightnessPercent(percent: Int): Float {
        virtualBrightness = (percent.coerceIn(5, 100)) / 100f
        return virtualBrightness
    }

    fun executeAction(
        action: SystemAction,
        hapticsEnabled: Boolean,
        quickDialNumber: String = "",
        onToggleTorchRequest: ((enable: Boolean) -> Boolean)? = null,
        onBrightnessChanged: (Float) -> Unit
    ): String {
        if (action == SystemAction.NONE) return "Mapped to None"
        if (hapticsEnabled) {
            pulseHaptic(
                isStrong = action == SystemAction.TOGGLE_MUTE ||
                    action == SystemAction.TOGGLE_ARM ||
                    action == SystemAction.OPEN_DIALER
            )
        }

        return when (action) {
            SystemAction.VOLUME_UP -> {
                val maxVol = cachedMaxVolumeSteps
                val curStep = currentVolumeStep(forceRefresh = true)
                val curPct = ((curStep.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                var next = setVolumePercent(curPct + 10)
                if (cachedVolumeStep == curStep && curStep < maxVol) {
                    val target = curStep + 1
                    runCatching {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    }.onSuccess {
                        cachedVolumeStep = target
                        cachedVolumeReadAtMs = SystemClock.uptimeMillis()
                        savedNonZeroVolume = target.coerceAtLeast(1)
                        next = ((target.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                    }
                }
                "Volume -> $next%"
            }
            SystemAction.VOLUME_DOWN -> {
                val maxVol = cachedMaxVolumeSteps
                val curStep = currentVolumeStep(forceRefresh = true)
                val curPct = ((curStep.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                var next = setVolumePercent(curPct - 10)
                if (cachedVolumeStep == curStep && curStep > 0) {
                    val target = curStep - 1
                    runCatching {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    }.onSuccess {
                        cachedVolumeStep = target
                        cachedVolumeReadAtMs = SystemClock.uptimeMillis()
                        if (target > 0) savedNonZeroVolume = target
                        next = ((target.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                    }
                }
                "Volume -> $next%"
            }
            SystemAction.TOGGLE_MUTE -> {
                val cur = currentVolumeStep(forceRefresh = true)
                val maxVol = cachedMaxVolumeSteps
                val target = if (cur > 0) {
                    savedNonZeroVolume = cur
                    0
                } else {
                    savedNonZeroVolume.coerceIn(1, maxVol)
                }
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    cachedVolumeStep = target
                    cachedVolumeReadAtMs = SystemClock.uptimeMillis()
                    if (target == 0) "Audio Muted" else "Audio Unmuted (${(target * 100 / maxVol)}%)"
                } catch (_: SecurityException) {
                    "Volume locked (DND policy)"
                }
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
            SystemAction.MEDIA_FAST_FORWARD -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
                "Seek Forward +10s"
            }
            SystemAction.MEDIA_REWIND -> {
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_REWIND)
                "Seek Rewind -10s"
            }
            SystemAction.MEDIA_STOP -> {
                virtualPlaying = false
                dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_STOP)
                "Media Stopped"
            }
            SystemAction.VOLUME_MAX_SAFE -> {
                val applied = setVolumePercent(75)
                "Volume Boost -> $applied%"
            }
            SystemAction.BRIGHTNESS_UP -> {
                virtualBrightness = (virtualBrightness + 0.15f).coerceIn(0.05f, 1.0f)
                onBrightnessChanged(virtualBrightness)
                "Brightness -> ${(virtualBrightness * 100).roundToInt()}%"
            }
            SystemAction.BRIGHTNESS_DOWN -> {
                virtualBrightness = (virtualBrightness - 0.15f).coerceIn(0.05f, 1.0f)
                onBrightnessChanged(virtualBrightness)
                "Brightness -> ${(virtualBrightness * 100).roundToInt()}%"
            }
            SystemAction.BRIGHTNESS_MAX -> {
                virtualBrightness = 1.0f
                onBrightnessChanged(virtualBrightness)
                "Max Brightness -> 100%"
            }
            SystemAction.BRIGHTNESS_DIM -> {
                virtualBrightness = 0.15f
                onBrightnessChanged(virtualBrightness)
                "Night Dim -> 15%"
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
            SystemAction.OPEN_MUSIC_APP -> {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_MUSIC)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val result = launchSafely(intent, "Opened Music App", "NO_MUSIC_APP")
                if (result == "NO_MUSIC_APP") {
                    virtualPlaying = true
                    dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                    "Playing Music (Media Key)"
                } else {
                    result
                }
            }
            SystemAction.OPEN_DIALER -> {
                val clean = sanitizeDialNumber(quickDialNumber)
                val intent = Intent(Intent.ACTION_DIAL).apply {
                    if (clean.isNotEmpty()) {
                        data = Uri.parse("tel:$clean")
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val okLabel = if (clean.isNotEmpty()) "Dialer ready ($clean)" else "Opened Phone Dialer"
                launchSafely(intent, okLabel, "Dialer unavailable")
            }
            SystemAction.OPEN_CAMERA_APP -> {
                val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Camera App", "Camera app unavailable")
            }
            SystemAction.OPEN_VIDEO_CAMERA -> {
                val intent = Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Video Recorder", "Video camera unavailable")
            }
            SystemAction.OPEN_ASSISTANT -> {
                val intent = Intent(Intent.ACTION_VOICE_COMMAND).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Voice Assistant Opened", "No voice assistant found")
            }
            SystemAction.OPEN_CALCULATOR -> {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_CALCULATOR)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Calculator", "No calculator app found")
            }
            SystemAction.OPEN_CALENDAR -> {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_CALENDAR)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Calendar", "No calendar app found")
            }
            SystemAction.OPEN_CLOCK_ALARMS -> {
                val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Alarms & Timers", "Clock app unavailable")
            }
            SystemAction.OPEN_CONTACTS -> {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_CONTACTS)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Contacts", "No contacts app found")
            }
            SystemAction.OPEN_MESSAGES -> {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_APP_MESSAGING)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Messages", "No messages app found")
            }
            SystemAction.OPEN_SETTINGS -> {
                val intent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Device Settings", "Settings unavailable")
            }
            SystemAction.OPEN_SOUND_SETTINGS -> {
                val intent = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Sound Settings", "Sound settings unavailable")
            }
            SystemAction.OPEN_DISPLAY_SETTINGS -> {
                val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Opened Display Settings", "Display settings unavailable")
            }
            SystemAction.TOGGLE_FLASHLIGHT -> toggleFlashlight(onToggleTorchRequest)
            SystemAction.GO_HOME -> {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                launchSafely(intent, "Home Screen", "Unable to open Home")
            }
            SystemAction.TOGGLE_ARM -> "Control Lock Toggled"
            SystemAction.NONE -> "No Action"
        }
    }

    private fun toggleFlashlight(onToggleTorchRequest: ((enable: Boolean) -> Boolean)?): String {
        val next = !torchOn
        // Prefer CameraX torch controller when the live camera session holds the rear camera
        val handledByCameraX = onToggleTorchRequest?.invoke(next) == true
        if (handledByCameraX) {
            torchOn = next
            return if (next) "Flashlight ON" else "Flashlight OFF"
        }
        return try {
            val cm = cameraManager ?: return "Flashlight unavailable"
            val flashCamId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return "No flash hardware"
            cm.setTorchMode(flashCamId, next)
            torchOn = next
            if (next) "Flashlight ON" else "Flashlight OFF"
        } catch (_: Throwable) {
            "Flashlight busy (switch to rear cam)"
        }
    }

    private fun launchSafely(intent: Intent, successMessage: String, fallbackMessage: String): String {
        return try {
            context.startActivity(intent)
            successMessage
        } catch (_: ActivityNotFoundException) {
            fallbackMessage
        } catch (_: SecurityException) {
            fallbackMessage
        } catch (_: Throwable) {
            fallbackMessage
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

    private fun currentVolumeStep(forceRefresh: Boolean = false): Int {
        val now = SystemClock.uptimeMillis()
        val cached = cachedVolumeStep
        if (!forceRefresh && cached >= 0 && (now - cachedVolumeReadAtMs) < VOLUME_CACHE_TTL_MS) {
            return cached
        }
        val step = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        cachedVolumeStep = step
        cachedVolumeReadAtMs = now
        if (step > 0) savedNonZeroVolume = step
        return step
    }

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
        private const val MAX_DIAL_LENGTH = 20
        private const val VOLUME_CACHE_TTL_MS = 250L

        /**
         * Strictly sanitizes quick-dial phone input so only safe dialer characters remain
         * (prevents URI/scheme injection from imported JSON profiles).
         */
        fun sanitizeDialNumber(raw: String): String {
            return raw
                .filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
                .take(MAX_DIAL_LENGTH)
        }
    }
}
