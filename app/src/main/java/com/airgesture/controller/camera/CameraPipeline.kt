package com.airgesture.controller.camera

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.airgesture.controller.core.FrameMeta
import com.airgesture.controller.core.MonotonicClock
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages live CameraX Preview + ImageAnalysis stream feeding upright, mirrored RGBA bitmaps
 * strictly locally to the MediaPipe HandLandmarker engine.
 */
class CameraPipeline(
    private val context: Context,
    private val monotonicClock: MonotonicClock,
    private val onFrame: (Bitmap, FrameMeta) -> Unit,
    private val onCameraLabel: (String) -> Unit,
    private val onLumaSampled: (Int) -> Unit,
    private val onError: (String) -> Unit
) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val converter = FrameConverter()
    private val isDisposed = AtomicBoolean(false)
    private var cameraProvider: ProcessCameraProvider? = null
    private var analysisUseCase: ImageAnalysis? = null

    fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean
    ) {
        if (isDisposed.get()) return
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            if (isDisposed.get()) return@addListener
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                provider.unbindAll()

                val selector = if (useFrontCamera && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }

                val isFrontActual = selector == CameraSelector.DEFAULT_FRONT_CAMERA

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val preview = Preview.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }

                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()

                analysisUseCase = imageAnalysis

                val labelPrefix = if (isFrontActual) "Front Camera" else "Rear Camera"
                var lastReportedResolution = ""
                var frameCounter = 0

                imageAnalysis.setAnalyzer(executor) { imageProxy ->
                    try {
                        if (isDisposed.get()) return@setAnalyzer
                        val bitmap = converter.convert(imageProxy, mirrorHorizontal = isFrontActual)
                        frameCounter += 1
                        if (frameCounter % 15 == 0) {
                            onLumaSampled(converter.estimateAverageLuma(bitmap))
                        }
                        val timestampMs = monotonicClock.nowMs()
                        val resolutionText = "${bitmap.width}x${bitmap.height}"
                        if (resolutionText != lastReportedResolution) {
                            lastReportedResolution = resolutionText
                            onCameraLabel("$labelPrefix $resolutionText @ 30 FPS")
                        }
                        val meta = FrameMeta(
                            width = bitmap.width,
                            height = bitmap.height,
                            timestampMs = timestampMs,
                            isFrontCamera = isFrontActual,
                            rotationDegrees = imageProxy.imageInfo.rotationDegrees
                        )
                        onFrame(bitmap, meta)
                    } catch (e: RuntimeException) {
                        onError("Camera frame conversion failed: ${e.message ?: "unknown error"}")
                    } finally {
                        imageProxy.close()
                    }
                }

                provider.bindToLifecycle(lifecycleOwner, selector, preview, imageAnalysis)
                onCameraLabel("$labelPrefix 640x480 @ 30 FPS")
            } catch (e: Exception) {
                onError("Unable to bind camera: ${e.message ?: "device camera unavailable"}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun unbind() {
        try {
            analysisUseCase?.clearAnalyzer()
            cameraProvider?.unbindAll()
        } catch (e: IllegalStateException) {
            onError("Camera unbind warning: ${e.message ?: "state error"}")
        }
    }

    fun release() {
        if (isDisposed.compareAndSet(false, true)) {
            unbind()
            executor.execute { converter.release() }
            executor.shutdown()
        }
    }
}
