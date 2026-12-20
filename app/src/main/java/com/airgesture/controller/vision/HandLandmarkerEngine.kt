package com.airgesture.controller.vision

import android.content.Context
import android.graphics.Bitmap
import com.airgesture.controller.core.FrameMeta
import com.airgesture.controller.core.HandObservation
import com.airgesture.controller.core.LandmarkPoint
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Modern MediaPipe Tasks Vision HandLandmarker wrapper running exclusively in LIVE_STREAM mode
 * with automatic GPU -> CPU delegate fallback and zero legacy Solutions API usage.
 */
class HandLandmarkerEngine(
    private val context: Context,
    private val modelAssetPath: String = "hand_landmarker.task",
    private val onResult: (List<HandObservation>, Long, Long) -> Unit,
    private val onDelegateChanged: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val lock = Any()
    private val closed = AtomicBoolean(false)
    private var handLandmarker: HandLandmarker? = null
    private var activeDelegate: Delegate = Delegate.GPU
    private val pendingMeta = ConcurrentHashMap<Long, Pair<FrameMeta, Long>>()

    fun initialize(preferGpu: Boolean = true) {
        synchronized(lock) {
            if (closed.get()) return
            closeInternal()
            val primary = if (preferGpu) Delegate.GPU else Delegate.CPU
            try {
                handLandmarker = createLandmarker(primary)
                activeDelegate = primary
                onDelegateChanged(primary.name)
            } catch (gpuFailure: Exception) {
                if (primary == Delegate.GPU) {
                    try {
                        handLandmarker = createLandmarker(Delegate.CPU)
                        activeDelegate = Delegate.CPU
                        onDelegateChanged("CPU")
                    } catch (cpuFailure: Exception) {
                        onError("MediaPipe initialization failed: ${cpuFailure.message ?: "model error"}")
                    }
                } else {
                    onError("MediaPipe CPU initialization failed: ${gpuFailure.message ?: "model error"}")
                }
            }
        }
    }

    private fun createLandmarker(delegate: Delegate): HandLandmarker {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(modelAssetPath)
            .setDelegate(delegate)
            .build()

        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setNumHands(2)
            .setMinHandDetectionConfidence(0.65f)
            .setMinHandPresenceConfidence(0.60f)
            .setMinTrackingConfidence(0.55f)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setResultListener(this::handleResult)
            .setErrorListener(this::handleRuntimeError)
            .build()

        return HandLandmarker.createFromOptions(context, options)
    }

    fun detectAsync(bitmap: Bitmap, meta: FrameMeta) {
        if (closed.get()) return
        val landmarker = synchronized(lock) { handLandmarker } ?: return
        val enqueueWallMs = System.nanoTime() / 1_000_000L
        pendingMeta[meta.timestampMs] = meta to enqueueWallMs
        pruneStalePending(meta.timestampMs)

        try {
            val mpImage: MPImage = BitmapImageBuilder(bitmap).build()
            landmarker.detectAsync(mpImage, meta.timestampMs)
        } catch (e: RuntimeException) {
            pendingMeta.remove(meta.timestampMs)
            onError("Hand inference error: ${e.message ?: "detectAsync failed"}")
        }
    }

    private fun handleResult(result: HandLandmarkerResult, input: MPImage) {
        if (closed.get()) return
        val timestampMs = result.timestampMs()
        val entry = pendingMeta.remove(timestampMs)
        val wallNowMs = System.nanoTime() / 1_000_000L
        val meta = entry?.first ?: FrameMeta(
            width = input.width.coerceAtLeast(1),
            height = input.height.coerceAtLeast(1),
            timestampMs = timestampMs,
            isFrontCamera = true
        )
        val latencyMs = if (entry != null) {
            (wallNowMs - entry.second).coerceAtLeast(0L)
        } else {
            0L
        }

        val allLandmarks = result.landmarks()
        val handednessList = result.handedness()
        val observations = allLandmarks.mapIndexedNotNull { index, handPoints ->
            val categoryList = handednessList.getOrNull(index)
            val topCategory = categoryList?.firstOrNull()
            val label = topCategory?.categoryName() ?: "Right"
            val score = topCategory?.score() ?: 0f
            if (score < 0.55f) return@mapIndexedNotNull null
            val points = handPoints.map { lm ->
                LandmarkPoint(x = lm.x(), y = lm.y(), z = lm.z())
            }
            HandObservation(
                landmarks = points,
                handedness = if (label.equals("Left", ignoreCase = true)) "Left Hand" else "Right Hand",
                confidence = score,
                frameMeta = meta,
                handIndex = index
            )
        }

        onResult(observations, timestampMs, latencyMs)
    }

    private fun handleRuntimeError(error: RuntimeException) {
        if (closed.get()) return
        if (activeDelegate == Delegate.GPU) {
            initialize(preferGpu = false)
        } else {
            onError("Vision runtime error: ${error.message ?: "inference failure"}")
        }
    }

    private fun pruneStalePending(currentTimestampMs: Long) {
        if (pendingMeta.size <= 16) return
        val cutoff = currentTimestampMs - 2000L
        val iterator = pendingMeta.entries.iterator()
        while (iterator.hasNext()) {
            val next = iterator.next()
            if (next.key < cutoff) {
                iterator.remove()
            }
        }
    }

    private fun closeInternal() {
        try {
            handLandmarker?.close()
        } catch (e: RuntimeException) {
            onError("HandLandmarker close warning: ${e.message ?: "unknown"}")
        } finally {
            handLandmarker = null
            pendingMeta.clear()
        }
    }

    fun close() {
        if (closed.compareAndSet(false, true)) {
            synchronized(lock) {
                closeInternal()
            }
        }
    }
}
