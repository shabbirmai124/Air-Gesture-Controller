package com.example.cv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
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

data class DetectedHandData(
    val landmarks: List<Vec3>,
    val handedness: String
)

data class RawHandDetection(
    val landmarks: List<Vec3>,
    val handedness: String,
    val frameWidth: Int,
    val frameHeight: Int,
    val latencyMs: Float,
    val timestampMs: Long,
    val isFrontCamera: Boolean,
    val mirrorHorizontal: Boolean = isFrontCamera,
    val allHands: List<DetectedHandData> = listOf(DetectedHandData(landmarks, handedness))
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
    private val fallbackScheduled = AtomicBoolean(false)
    private val lastTimestampMs = AtomicLong(0L)
    private val lastDispatchWallMs = AtomicLong(0L)
    private val inFlightFrames = AtomicInteger(0)
    private val pendingFrames = ConcurrentHashMap<Long, FrameMeta>()

    @Volatile
    private var activeDelegate: String = "CPU"

    @Volatile
    private var gpuDisabled: Boolean = false

    @Volatile
    private var lastDetConf: Float = 0.50f

    @Volatile
    private var lastTrackConf: Float = 0.45f

    @Volatile
    private var isInitializedFlag: Boolean = false

    // Reused scratch objects on analyzer thread to eliminate GC churn per frame
    private var reusableSrcBitmap: Bitmap? = null
    private val reusableDstBitmaps = arrayOfNulls<Bitmap>(2)
    private var dstPoolIndex = 0
    private val reusableCanvas = Canvas()
    private val transformMatrix = Matrix()
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)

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

        val initialized = synchronized(landmarkerLock) {
            isClosing.set(false)
            initializeLocked(normDet, normPresence, normTrack)
        }

        if (!initialized) {
            onError("Hand tracking model could not start on this device. Retry or switch to SIM.")
        }
        return initialized
    }

    private fun initializeLocked(
        normDet: Float,
        normPresence: Float,
        normTrack: Float
    ): Boolean {
        closeLocked()
        pendingFrames.clear()
        inFlightFrames.set(0)
        lastDetConf = normDet
        lastTrackConf = normTrack

        if (!gpuDisabled) {
            val gpuOk = tryCreateLocked(Delegate.GPU, normDet, normPresence, normTrack)
            if (gpuOk) {
                activeDelegate = "GPU"
                isInitializedFlag = true
                return true
            }
            gpuDisabled = true
        }
        val cpuOk = tryCreateLocked(Delegate.CPU, normDet, normPresence, normTrack)
        if (cpuOk) {
            activeDelegate = "CPU"
            isInitializedFlag = true
            return true
        }
        isInitializedFlag = false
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
                .setNumHands(2)
                .setMinHandDetectionConfidence(detConf)
                .setMinHandPresenceConfidence(presenceConf)
                .setMinTrackingConfidence(trackConf)
                .setResultListener(this::handleLiveResult)
                .setErrorListener { error ->
                    Log.e(TAG, "MediaPipe runtime error: ${error.message}", error)
                    inFlightFrames.updateAndGet { (it - 1).coerceAtLeast(0) }
                    val fallbackAction = synchronized(landmarkerLock) {
                        if (isClosing.get()) return@setErrorListener
                        when {
                            activeDelegate == "GPU" && !gpuDisabled && fallbackScheduled.compareAndSet(false, true) -> {
                                gpuDisabled = true
                                1
                            }
                            fallbackScheduled.get() -> 2
                            else -> 0
                        }
                    }
                    when (fallbackAction) {
                        1 -> {
                            Log.w(TAG, "GPU delegate failed at runtime; switching to CPU fallback.")
                            Thread({
                                var failed = false
                                try {
                                    synchronized(landmarkerLock) {
                                        if (!isClosing.get()) {
                                            val det = lastDetConf.coerceIn(MIN_CONFIDENCE, MAX_CONFIDENCE)
                                            val track = lastTrackConf.coerceIn(MIN_CONFIDENCE, MAX_CONFIDENCE)
                                            val presence = (det * 0.85f).coerceIn(MIN_CONFIDENCE, 0.90f)
                                            failed = !initializeLocked(det, presence, track)
                                        }
                                    }
                                    if (failed) {
                                        onError("Hand tracking model could not start on this device. Retry or switch to SIM.")
                                    }
                                } finally {
                                    fallbackScheduled.set(false)
                                }
                            }, "HandTrackerCpuFallback").apply {
                                isDaemon = true
                                start()
                            }
                        }
                        0 -> onError(error.message ?: "Hand tracking runtime error.")
                    }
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

        var tempSrcBitmap: Bitmap? = null
        var finalBitmap: Bitmap? = null
        var dispatched = false
        var inFlightIncremented = false
        var frameTimeMs = 0L

        try {
            val srcBitmap = copyToReusableBitmap(imageProxy)
            val srcW = srcBitmap.width
            val srcH = srcBitmap.height
            val rotation = imageProxy.imageInfo.rotationDegrees
            val shouldMirror = isFrontCamera && mirrorHorizontal

            // Track if we allocated a one-off fallback bitmap so we recycle it immediately
            if (srcBitmap !== reusableSrcBitmap) {
                tempSrcBitmap = srcBitmap
            }

            // Compute single-pass rotated + mirrored + downscaled output dimensions (max 320px long edge)
            val rotatedW = if (rotation == 90 || rotation == 270) srcH else srcW
            val rotatedH = if (rotation == 90 || rotation == 270) srcW else srcH
            val maxEdge = maxOf(rotatedW, rotatedH).coerceAtLeast(1)
            val scale = if (maxEdge > MAX_ANALYSIS_EDGE_PX) {
                MAX_ANALYSIS_EDGE_PX.toFloat() / maxEdge.toFloat()
            } else {
                1f
            }
            val dstW = (rotatedW * scale).toInt().coerceAtLeast(1)
            val dstH = (rotatedH * scale).toInt().coerceAtLeast(1)

            // Build single combined transform: center -> rotate -> mirror -> scale -> dst center
            transformMatrix.reset()
            transformMatrix.postTranslate(-srcW * 0.5f, -srcH * 0.5f)
            if (rotation != 0) {
                transformMatrix.postRotate(rotation.toFloat())
            }
            if (shouldMirror) {
                transformMatrix.postScale(-scale, scale)
            } else if (scale != 1f) {
                transformMatrix.postScale(scale, scale)
            }
            transformMatrix.postTranslate(dstW * 0.5f, dstH * 0.5f)

            val pooled = acquireDstBitmap(dstW, dstH)
            val isPooled = pooled.first
            finalBitmap = pooled.second
            reusableCanvas.setBitmap(finalBitmap)
            reusableCanvas.drawBitmap(srcBitmap, transformMatrix, drawPaint)

            tempSrcBitmap?.recycle()
            tempSrcBitmap = null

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
                inFlightIncremented = true
                landmarker.detectAsync(mpImage, frameTimeMs)
                dispatched = true
            }
            if (!dispatched && isPooled) {
                finalBitmap = null
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Frame analysis failed: ${t.message}", t)
            if (frameTimeMs > 0L) {
                pendingFrames.remove(frameTimeMs)
            }
            if (inFlightIncremented) {
                inFlightFrames.updateAndGet { (it - 1).coerceAtLeast(0) }
            }
        } finally {
            if (!dispatched && finalBitmap != null && finalBitmap !== reusableDstBitmaps[0] && finalBitmap !== reusableDstBitmaps[1]) {
                runCatching { finalBitmap.recycle() }
            }
            runCatching { tempSrcBitmap?.recycle() }
            imageProxy.close()
        }
    }

    private fun acquireDstBitmap(width: Int, height: Int): Pair<Boolean, Bitmap> {
        if (inFlightFrames.get() == 0) {
            val slot = dstPoolIndex
            dstPoolIndex = (dstPoolIndex + 1) and 1
            val existing = reusableDstBitmaps[slot]
            if (existing != null && existing.width == width && existing.height == height && !existing.isRecycled) {
                return true to existing
            }
            runCatching { existing?.recycle() }
            val created = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            reusableDstBitmaps[slot] = created
            return true to created
        }
        return false to Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }

    private fun copyToReusableBitmap(imageProxy: ImageProxy): Bitmap {
        val plane = imageProxy.planes.firstOrNull()
        val w = imageProxy.width
        val h = imageProxy.height
        if (plane != null && plane.pixelStride == 4 && plane.rowStride == w * 4) {
            val buf = plane.buffer
            buf.rewind()
            if (buf.remaining() >= w * h * 4) {
                val reusable = reusableSrcBitmap
                val target = if (reusable != null && reusable.width == w && reusable.height == h && !reusable.isRecycled) {
                    reusable
                } else {
                    runCatching { reusable?.recycle() }
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { reusableSrcBitmap = it }
                }
                target.copyPixelsFromBuffer(buf)
                return target
            }
        }
        return imageProxy.toBitmap()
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

        val handsList = result.landmarks().mapIndexedNotNull { idx, lmList ->
            if (lmList.size != 21) return@mapIndexedNotNull null
            val handLabel = result.handedness()
                .getOrNull(idx)
                ?.firstOrNull()
                ?.categoryName()
                ?: if (idx == 0) "Right" else "Left"
            DetectedHandData(
                landmarks = lmList.map { lm -> Vec3(lm.x(), lm.y(), lm.z()) },
                handedness = handLabel
            )
        }

        if (handsList.isEmpty()) {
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

        val primary = handsList.first()

        onResult(
            RawHandDetection(
                landmarks = primary.landmarks,
                handedness = primary.handedness,
                frameWidth = frameWidth,
                frameHeight = frameHeight,
                latencyMs = latencyMs,
                timestampMs = nowMs,
                isFrontCamera = isFront,
                mirrorHorizontal = mirrored,
                allHands = handsList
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
            runCatching { reusableSrcBitmap?.recycle() }
            reusableSrcBitmap = null
            for (i in reusableDstBitmaps.indices) {
                runCatching { reusableDstBitmaps[i]?.recycle() }
                reusableDstBitmaps[i] = null
            }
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
        private const val MAX_ANALYSIS_EDGE_PX = 288
        private const val STALE_IN_FLIGHT_TIMEOUT_MS = 140L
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
