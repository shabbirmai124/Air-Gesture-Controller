package com.example.cv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.example.engine.Vec3
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

data class RawHandDetection(
    val landmarks: List<Vec3>,
    val handedness: String,
    val frameWidth: Int,
    val frameHeight: Int,
    val latencyMs: Float,
    val timestampMs: Long,
    val isFrontCamera: Boolean,
    val mirrorHorizontal: Boolean = isFrontCamera
)

data class EmptyFrameTelemetry(
    val frameWidth: Int,
    val frameHeight: Int,
    val latencyMs: Float,
    val timestampMs: Long,
    val isFrontCamera: Boolean,
    val mirrorHorizontal: Boolean
)

/**
 * Production on-device MediaPipe HandLandmarker wrapper backed by bundled hand_landmarker.task.
 * Guarantees:
 * - Strictly monotonic timestamps for LIVE_STREAM mode
 * - Thread-safe locking across initialize(), detectLiveFrame(), and close()
 * - Exact per-frame metadata & latency tracking via ConcurrentHashMap keyed by timestampMs
 * - Backpressure gating so frames never pile up on slow CPUs
 * - Pixel-exact rotation & front-camera mirroring matching CameraX Preview MirrorMode
 */
class HandTrackerEngine(
    private val context: Context,
    private val onResult: (RawHandDetection) -> Unit,
    private val onNoHand: (EmptyFrameTelemetry) -> Unit = {},
    private val onError: (String) -> Unit
) {
    private data class FrameMeta(
        val width: Int,
        val height: Int,
        val isFrontCamera: Boolean,
        val mirrorHorizontal: Boolean,
        val sentAtMs: Long
    )

    private val landmarkerLock = Any()
    private var handLandmarker: HandLandmarker? = null
    private val isClosing = AtomicBoolean(false)
    private val lastTimestampMs = AtomicLong(0L)
    private val lastDispatchWallMs = AtomicLong(0L)
    private val inFlightFrames = AtomicInteger(0)
    private val pendingFrames = ConcurrentHashMap<Long, FrameMeta>()

    @Volatile
    private var activeDelegate: String = "CPU"

    @Volatile
    private var lastDetConf: Float = 0.50f

    @Volatile
    private var lastTrackConf: Float = 0.45f

    @Volatile
    private var isInitializedFlag: Boolean = false

    fun delegateLabel(): String = activeDelegate

    fun isInitialized(): Boolean = isInitializedFlag

    fun initialize(
        detectionConfidence: Float = 0.50f,
        trackingConfidence: Float = 0.45f
    ): Boolean {
        val normDet = detectionConfidence.coerceIn(MIN_CONFIDENCE, MAX_CONFIDENCE)
        val normTrack = trackingConfidence.coerceIn(MIN_CONFIDENCE, MAX_CONFIDENCE)
        // Presence threshold slightly relaxed relative to detection for reliable real-world capture
        val normPresence = (normDet * 0.85f).coerceIn(MIN_CONFIDENCE, 0.90f)

        synchronized(landmarkerLock) {
            isClosing.set(false)
            closeLocked()
            pendingFrames.clear()
            inFlightFrames.set(0)
            lastDetConf = normDet
            lastTrackConf = normTrack

            val cpuOk = tryCreateLocked(Delegate.CPU, normDet, normPresence, normTrack)
            if (cpuOk) {
                activeDelegate = "CPU"
                isInitializedFlag = true
                return true
            }
            val gpuOk = tryCreateLocked(Delegate.GPU, normDet, normPresence, normTrack)
            if (gpuOk) {
                activeDelegate = "GPU"
                isInitializedFlag = true
                return true
            }
            isInitializedFlag = false
        }

        onError("Hand tracking model could not start on this device. Retry or switch to SIM.")
        return false
    }

    private fun tryCreateLocked(
        delegate: Delegate,
        detConf: Float,
        presenceConf: Float,
        trackConf: Float
    ): Boolean {
        return try {
            val baseOptions = BaseOptions.builder()
                .setDelegate(delegate)
                .setModelAssetPath(MODEL_ASSET_PATH)
                .build()

            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(detConf)
                .setMinHandPresenceConfidence(presenceConf)
                .setMinTrackingConfidence(trackConf)
                .setResultListener(this::handleLiveResult)
                .setErrorListener { error ->
                    Log.e(TAG, "MediaPipe runtime error: ${error.message}", error)
                    inFlightFrames.updateAndGet { (it - 1).coerceAtLeast(0) }
                    onError(error.message ?: "Hand tracking runtime error.")
                }
                .build()

            handLandmarker = HandLandmarker.createFromOptions(context, options)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to init HandLandmarker with $delegate: ${t.message}")
            handLandmarker = null
            false
        }
    }

    fun updateConfidenceIfNeeded(detConf: Float, trackConf: Float): Boolean {
        val normDet = detConf.coerceIn(MIN_CONFIDENCE, MAX_CONFIDENCE)
        val normTrack = trackConf.coerceIn(MIN_CONFIDENCE, MAX_CONFIDENCE)
        if (!isInitializedFlag) return false
        if (abs(normDet - lastDetConf) >= 0.04f || abs(normTrack - lastTrackConf) >= 0.04f) {
            return initialize(normDet, normTrack)
        }
        return true
    }

    fun detectLiveFrame(
        imageProxy: ImageProxy,
        isFrontCamera: Boolean,
        mirrorHorizontal: Boolean = true
    ) {
        if (isClosing.get() || !isInitializedFlag) {
            imageProxy.close()
            return
        }

        val nowWall = SystemClock.uptimeMillis()
        // Prevent bitmap buildup while MediaPipe processes the active frame asynchronously
        if (inFlightFrames.get() >= MAX_IN_FLIGHT_FRAMES &&
            (nowWall - lastDispatchWallMs.get()) < STALE_IN_FLIGHT_TIMEOUT_MS
        ) {
            imageProxy.close()
            return
        }
        if ((nowWall - lastDispatchWallMs.get()) >= STALE_IN_FLIGHT_TIMEOUT_MS && inFlightFrames.get() > 0) {
            inFlightFrames.set(0)
            pendingFrames.clear()
        }

        var rawBitmap: Bitmap? = null
        var rotatedBitmap: Bitmap? = null
        var finalBitmap: Bitmap? = null
        var dispatched = false
        var frameTimeMs = 0L

        try {
            rawBitmap = imageProxy.toBitmap()
            val rotation = imageProxy.imageInfo.rotationDegrees

            rotatedBitmap = if (rotation != 0) {
                val rotMatrix = Matrix().apply { postRotate(rotation.toFloat()) }
                val rotated = Bitmap.createBitmap(
                    rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, rotMatrix, true
                )
                if (rotated != rawBitmap) {
                    rawBitmap.recycle()
                    rawBitmap = null
                }
                rotated
            } else {
                val same = rawBitmap
                rawBitmap = null
                same
            }

            // Mirror bitmap horizontally ONLY when front camera + mirrorPreview matches PreviewView MirrorMode
            val shouldMirror = isFrontCamera && mirrorHorizontal
            finalBitmap = if (shouldMirror) {
                val mirrorMatrix = Matrix().apply {
                    preScale(-1f, 1f, rotatedBitmap.width / 2f, rotatedBitmap.height / 2f)
                }
                val mirrored = Bitmap.createBitmap(
                    rotatedBitmap, 0, 0, rotatedBitmap.width, rotatedBitmap.height, mirrorMatrix, true
                )
                if (mirrored != rotatedBitmap) {
                    rotatedBitmap.recycle()
                    rotatedBitmap = null
                }
                mirrored
            } else {
                val same = rotatedBitmap
                rotatedBitmap = null
                same
            }

            val mpImage: MPImage = BitmapImageBuilder(finalBitmap).build()

            synchronized(landmarkerLock) {
                val landmarker = handLandmarker
                if (landmarker == null || isClosing.get()) {
                    return
                }
                val now = SystemClock.uptimeMillis()
                frameTimeMs = nextMonotonicTimestamp(lastTimestampMs, now)
                prunePendingFramesIfNeeded()
                pendingFrames[frameTimeMs] = FrameMeta(
                    width = finalBitmap.width,
                    height = finalBitmap.height,
                    isFrontCamera = isFrontCamera,
                    mirrorHorizontal = shouldMirror,
                    sentAtMs = now
                )
                lastDispatchWallMs.set(now)
                inFlightFrames.incrementAndGet()
                landmarker.detectAsync(mpImage, frameTimeMs)
                dispatched = true
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Frame analysis failed: ${t.message}", t)
            if (frameTimeMs > 0L) {
                pendingFrames.remove(frameTimeMs)
            }
            if (dispatched) {
                inFlightFrames.updateAndGet { (it - 1).coerceAtLeast(0) }
            }
        } finally {
            if (!dispatched) {
                runCatching { rawBitmap?.recycle() }
                runCatching { rotatedBitmap?.recycle() }
                runCatching { finalBitmap?.recycle() }
            }
            imageProxy.close()
        }
    }

    private fun handleLiveResult(result: HandLandmarkerResult, @Suppress("UNUSED_PARAMETER") input: MPImage) {
        inFlightFrames.updateAndGet { (it - 1).coerceAtLeast(0) }
        if (isClosing.get()) return

        val nowMs = SystemClock.uptimeMillis()
        val meta = pendingFrames.remove(result.timestampMs())
        val frameWidth = meta?.width ?: 480
        val frameHeight = meta?.height ?: 640
        val isFront = meta?.isFrontCamera ?: true
        val mirrored = meta?.mirrorHorizontal ?: isFront
        val sentMs = meta?.sentAtMs ?: result.timestampMs()
        val latencyMs = (nowMs - sentMs).coerceIn(1L, 1000L).toFloat()

        val firstHand = result.landmarks().firstOrNull()
        if (firstHand == null || firstHand.size != 21) {
            onNoHand(
                EmptyFrameTelemetry(
                    frameWidth = frameWidth,
                    frameHeight = frameHeight,
                    latencyMs = latencyMs,
                    timestampMs = nowMs,
                    isFrontCamera = isFront,
                    mirrorHorizontal = mirrored
                )
            )
            return
        }

        val handedness = result.handedness()
            .firstOrNull()
            ?.firstOrNull()
            ?.categoryName()
            ?: "Right"

        val vecList = firstHand.map { lm ->
            Vec3(lm.x(), lm.y(), lm.z())
        }

        onResult(
            RawHandDetection(
                landmarks = vecList,
                handedness = handedness,
                frameWidth = frameWidth,
                frameHeight = frameHeight,
                latencyMs = latencyMs,
                timestampMs = nowMs,
                isFrontCamera = isFront,
                mirrorHorizontal = mirrored
            )
        )
    }

    private fun prunePendingFramesIfNeeded() {
        if (pendingFrames.size <= 10) return
        val oldestKeys = pendingFrames.keys.sorted().take(pendingFrames.size - 6)
        for (key in oldestKeys) {
            pendingFrames.remove(key)
        }
    }

    fun close() {
        isClosing.set(true)
        synchronized(landmarkerLock) {
            closeLocked()
            isInitializedFlag = false
            pendingFrames.clear()
            inFlightFrames.set(0)
        }
    }

    private fun closeLocked() {
        try {
            handLandmarker?.close()
        } catch (t: Throwable) {
            Log.w(TAG, "Error closing HandLandmarker: ${t.message}")
        } finally {
            handLandmarker = null
        }
    }

    companion object {
        private const val TAG = "HandTrackerEngine"
        private const val MODEL_ASSET_PATH = "hand_landmarker.task"
        private const val MAX_IN_FLIGHT_FRAMES = 1
        private const val STALE_IN_FLIGHT_TIMEOUT_MS = 420L
        const val MIN_CONFIDENCE = 0.20f
        const val MAX_CONFIDENCE = 0.95f

        /**
         * Ensures strictly monotonically increasing timestamps for MediaPipe LIVE_STREAM mode.
         */
        fun nextMonotonicTimestamp(lastRef: AtomicLong, nowMs: Long): Long {
            return lastRef.updateAndGet { prev ->
                if (nowMs > prev) nowMs else prev + 1L
            }
        }
    }
}
