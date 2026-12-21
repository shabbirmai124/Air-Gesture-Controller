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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class RawHandDetection(
    val landmarks: List<Vec3>,
    val handedness: String,
    val frameWidth: Int,
    val frameHeight: Int,
    val latencyMs: Float,
    val timestampMs: Long,
    val isFrontCamera: Boolean
)

/**
 * Production on-device MediaPipe HandLandmarker wrapper backed by bundled hand_landmarker.task.
 * Supports LIVE_STREAM mode, GPU-to-CPU automatic fallback, rotation alignment, and safe disposal.
 */
class HandTrackerEngine(
    private val context: Context,
    private val onResult: (RawHandDetection?) -> Unit,
    private val onError: (String) -> Unit
) {
    private var handLandmarker: HandLandmarker? = null
    private val isClosing = AtomicBoolean(false)
    private val frameSentTimesMs = AtomicLong(0L)
    private var lastFrameWidth = 480
    private var lastFrameHeight = 640
    private var lastIsFrontCamera = true
    private var activeDelegate: String = "CPU"

    private var lastDetConf: Float = 0.60f
    private var lastTrackConf: Float = 0.55f

    fun delegateLabel(): String = activeDelegate

    @Synchronized
    fun initialize(
        detectionConfidence: Float = 0.60f,
        trackingConfidence: Float = 0.55f
    ): Boolean {
        lastDetConf = detectionConfidence
        lastTrackConf = trackingConfidence
        closeInternal()
        isClosing.set(false)

        // Try CPU first for reliable cross-device stability on emulators & mid-range SoCs;
        // GPU delegate often fails silently on virtualized GL stacks.
        val cpuOk = tryCreate(Delegate.CPU, detectionConfidence, trackingConfidence)
        if (cpuOk) {
            activeDelegate = "CPU"
            return true
        }
        val gpuOk = tryCreate(Delegate.GPU, detectionConfidence, trackingConfidence)
        if (gpuOk) {
            activeDelegate = "GPU"
            return true
        }
        onError("Hand landmark engine could not initialize on this device.")
        return false
    }

    private fun tryCreate(
        delegate: Delegate,
        detConf: Float,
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
                .setMinHandDetectionConfidence(detConf.coerceIn(0.2f, 0.95f))
                .setMinHandPresenceConfidence(detConf.coerceIn(0.2f, 0.95f))
                .setMinTrackingConfidence(trackConf.coerceIn(0.2f, 0.95f))
                .setResultListener(this::handleLiveResult)
                .setErrorListener { error ->
                    Log.e(TAG, "MediaPipe error: ${error.message}", error)
                    onError(error.message ?: "Hand tracking runtime error")
                }
                .build()

            handLandmarker = HandLandmarker.createFromOptions(context, options)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to init HandLandmarker with $delegate: ${t.message}")
            false
        }
    }

    fun updateConfidenceIfNeeded(detConf: Float, trackConf: Float) {
        if (kotlin.math.abs(detConf - lastDetConf) >= 0.05f ||
            kotlin.math.abs(trackConf - lastTrackConf) >= 0.05f
        ) {
            initialize(detConf, trackConf)
        }
    }

    fun detectLiveFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        val landmarker = handLandmarker
        if (landmarker == null || isClosing.get()) {
            imageProxy.close()
            return
        }

        val frameTimeMs = SystemClock.uptimeMillis()
        try {
            val bitmap = imageProxy.toBitmap()
            val rotation = imageProxy.imageInfo.rotationDegrees
            val oriented = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated != bitmap) bitmap.recycle()
                rotated
            } else {
                bitmap
            }

            // Mirror horizontally at bitmap level ONLY when front camera so handedness & skeleton stay exact
            val finalBitmap = if (isFrontCamera) {
                val mirrorMatrix = Matrix().apply {
                    preScale(-1f, 1f, oriented.width / 2f, oriented.height / 2f)
                }
                val mirrored = Bitmap.createBitmap(oriented, 0, 0, oriented.width, oriented.height, mirrorMatrix, true)
                if (mirrored != oriented) oriented.recycle()
                mirrored
            } else {
                oriented
            }

            lastFrameWidth = finalBitmap.width
            lastFrameHeight = finalBitmap.height
            lastIsFrontCamera = isFrontCamera
            frameSentTimesMs.set(frameTimeMs)

            val mpImage: MPImage = BitmapImageBuilder(finalBitmap).build()
            landmarker.detectAsync(mpImage, frameTimeMs)
        } catch (t: Throwable) {
            Log.e(TAG, "Frame analysis failed: ${t.message}", t)
        } finally {
            imageProxy.close()
        }
    }

    private fun handleLiveResult(result: HandLandmarkerResult, @Suppress("UNUSED_PARAMETER") input: MPImage) {
        if (isClosing.get()) return
        val nowMs = SystemClock.uptimeMillis()
        val sentMs = frameSentTimesMs.get()
        val latencyMs = if (sentMs > 0L) (nowMs - sentMs).coerceIn(1L, 500L).toFloat() else 0f

        val firstHand = result.landmarks().firstOrNull()
        if (firstHand == null || firstHand.size != 21) {
            onResult(null)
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
                frameWidth = lastFrameWidth,
                frameHeight = lastFrameHeight,
                latencyMs = latencyMs,
                timestampMs = nowMs,
                isFrontCamera = lastIsFrontCamera
            )
        )
    }

    @Synchronized
    fun close() {
        isClosing.set(true)
        closeInternal()
    }

    private fun closeInternal() {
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
    }
}
