package com.airgesture.controller.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

/**
 * Reusable double-buffered frame converter turning CameraX RGBA_8888 ImageProxy frames
 * into upright, optionally horizontally mirrored Bitmaps with minimal GC pressure.
 */
class FrameConverter {
    private var sourceBitmap: Bitmap? = null
    private var rowBuffer: ByteArray? = null
    private val outputSlots = arrayOfNulls<Bitmap>(2)
    private var slotIndex = 0
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    /**
     * Converts an RGBA_8888 [ImageProxy] into an upright Bitmap.
     * Front camera frames are horizontally mirrored so hand coordinates match PreviewView.
     */
    fun convert(imageProxy: ImageProxy, mirrorHorizontal: Boolean): Bitmap {
        val srcWidth = imageProxy.width
        val srcHeight = imageProxy.height
        val plane = imageProxy.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val packedRowBytes = srcWidth * 4

        val reusableSource = ensureSourceBitmap(srcWidth, srcHeight)
        copyRgbaPlaneIntoBitmap(buffer, srcWidth, srcHeight, rowStride, pixelStride, packedRowBytes, reusableSource)

        val rotationDegrees = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360
        val outWidth = if (rotationDegrees == 90 || rotationDegrees == 270) srcHeight else srcWidth
        val outHeight = if (rotationDegrees == 90 || rotationDegrees == 270) srcWidth else srcHeight

        val target = ensureOutputSlot(slotIndex, outWidth, outHeight)
        slotIndex = (slotIndex + 1) % outputSlots.size

        matrix.reset()
        matrix.postTranslate(-srcWidth / 2f, -srcHeight / 2f)
        if (rotationDegrees != 0) {
            matrix.postRotate(rotationDegrees.toFloat())
        }
        if (mirrorHorizontal) {
            matrix.postScale(-1f, 1f)
        }
        matrix.postTranslate(outWidth / 2f, outHeight / 2f)

        val canvas = Canvas(target)
        canvas.drawBitmap(reusableSource, matrix, paint)
        return target
    }

    /**
     * Estimates average scene luminance (0..255) via coarse 8x8 grid sampling for low-light/backlight warnings.
     */
    fun estimateAverageLuma(bitmap: Bitmap): Int {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return 128
        var total = 0L
        var count = 0
        val stepX = (w / 8).coerceAtLeast(1)
        val stepY = (h / 8).coerceAtLeast(1)
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                total += (0.299f * r + 0.587f * g + 0.114f * b).toLong()
                count += 1
                x += stepX
            }
            y += stepY
        }
        return if (count > 0) (total / count).toInt().coerceIn(0, 255) else 128
    }

    private fun copyRgbaPlaneIntoBitmap(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        packedRowBytes: Int,
        bitmap: Bitmap
    ) {
        buffer.rewind()
        if (rowStride == packedRowBytes && pixelStride == 4) {
            bitmap.copyPixelsFromBuffer(buffer)
            return
        }

        val totalBytes = packedRowBytes * height
        val staging = if (rowBuffer == null || rowBuffer!!.size < totalBytes) {
            ByteArray(totalBytes).also { rowBuffer = it }
        } else {
            rowBuffer!!
        }

        for (row in 0 until height) {
            val srcOffset = row * rowStride
            val dstOffset = row * packedRowBytes
            if (srcOffset + packedRowBytes <= buffer.capacity()) {
                buffer.position(srcOffset)
                buffer.get(staging, dstOffset, packedRowBytes)
            }
        }
        val wrapped = ByteBuffer.wrap(staging, 0, totalBytes)
        bitmap.copyPixelsFromBuffer(wrapped)
    }

    private fun ensureSourceBitmap(width: Int, height: Int): Bitmap {
        val current = sourceBitmap
        if (current != null && !current.isRecycled && current.width == width && current.height == height) {
            return current
        }
        current?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            sourceBitmap = it
        }
    }

    private fun ensureOutputSlot(index: Int, width: Int, height: Int): Bitmap {
        val current = outputSlots[index]
        if (current != null && !current.isRecycled && current.width == width && current.height == height) {
            return current
        }
        current?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            outputSlots[index] = it
        }
    }

    fun release() {
        sourceBitmap?.recycle()
        sourceBitmap = null
        rowBuffer = null
        for (i in outputSlots.indices) {
            outputSlots[i]?.recycle()
            outputSlots[i] = null
        }
    }
}
