package com.airgesture.controller.processing

import kotlin.math.PI
import kotlin.math.abs

/**
 * Pure Kotlin One Euro Filter (Casiez et al., CHI 2012) providing adaptive low-latency
 * smoothing with low jitter when steady and responsive tracking when moving fast.
 */
class OneEuroFilter(
    var minCutoff: Float = 1.2f,
    var beta: Float = 0.04f,
    var dCutoff: Float = 1.0f
) {
    private var previousValue: Float = 0f
    private var previousDerivative: Float = 0f
    private var previousTimestampMs: Long = Long.MIN_VALUE
    private var initialized: Boolean = false

    fun filter(value: Float, timestampMs: Long): Float {
        if (!initialized || previousTimestampMs == Long.MIN_VALUE) {
            initialized = true
            previousValue = value
            previousDerivative = 0f
            previousTimestampMs = timestampMs
            return value
        }

        val dtSeconds = ((timestampMs - previousTimestampMs).coerceAtLeast(1L)) / 1000f
        previousTimestampMs = timestampMs

        val rawDerivative = (value - previousValue) / dtSeconds
        val alphaD = computeAlpha(dCutoff, dtSeconds)
        val filteredDerivative = exponentialSmooth(rawDerivative, previousDerivative, alphaD)
        previousDerivative = filteredDerivative

        val cutoff = minCutoff + beta * abs(filteredDerivative)
        val alpha = computeAlpha(cutoff, dtSeconds)
        val filtered = exponentialSmooth(value, previousValue, alpha)
        previousValue = filtered
        return filtered
    }

    fun reset() {
        previousValue = 0f
        previousDerivative = 0f
        previousTimestampMs = Long.MIN_VALUE
        initialized = false
    }

    private fun computeAlpha(cutoffHz: Float, dtSeconds: Float): Float {
        val safeCutoff = cutoffHz.coerceAtLeast(0.05f)
        val tau = 1f / (2f * PI.toFloat() * safeCutoff)
        return 1f / (1f + tau / dtSeconds)
    }

    private fun exponentialSmooth(current: Float, previous: Float, alpha: Float): Float {
        return alpha * current + (1f - alpha) * previous
    }
}

/**
 * Coordinates a bank of One Euro Filters with mandatory state reset after >4 missed frames
 * so tracking dropouts never produce ghost velocity jumps.
 */
class OneEuroFilterBank(
    private val maxMissedFramesBeforeReset: Int = 4,
    defaultMinCutoff: Float = 1.2f,
    pointerMinCutoff: Float = 0.5f,
    beta: Float = 0.04f
) {
    val pinchRatioFilter = OneEuroFilter(minCutoff = defaultMinCutoff, beta = beta)
    val pinchMidYFilter = OneEuroFilter(minCutoff = defaultMinCutoff, beta = beta)
    val palmXFilter = OneEuroFilter(minCutoff = defaultMinCutoff, beta = beta)
    val palmYFilter = OneEuroFilter(minCutoff = defaultMinCutoff, beta = beta)
    val pointerXFilter = OneEuroFilter(minCutoff = pointerMinCutoff, beta = beta * 0.6f)
    val pointerYFilter = OneEuroFilter(minCutoff = pointerMinCutoff, beta = beta * 0.6f)

    private var missedFrames: Int = 0
    var resetCount: Int = 0
        private set

    fun updateParameters(defaultMinCutoff: Float, pointerMinCutoff: Float, beta: Float) {
        pinchRatioFilter.minCutoff = defaultMinCutoff
        pinchRatioFilter.beta = beta
        pinchMidYFilter.minCutoff = defaultMinCutoff
        pinchMidYFilter.beta = beta
        palmXFilter.minCutoff = defaultMinCutoff
        palmXFilter.beta = beta
        palmYFilter.minCutoff = defaultMinCutoff
        palmYFilter.beta = beta
        pointerXFilter.minCutoff = pointerMinCutoff
        pointerXFilter.beta = beta * 0.6f
        pointerYFilter.minCutoff = pointerMinCutoff
        pointerYFilter.beta = beta * 0.6f
    }

    fun onFrameObserved() {
        missedFrames = 0
    }

    fun onFrameMissed() {
        missedFrames += 1
        if (missedFrames > maxMissedFramesBeforeReset) {
            resetAll()
        }
    }

    fun resetAll() {
        pinchRatioFilter.reset()
        pinchMidYFilter.reset()
        palmXFilter.reset()
        palmYFilter.reset()
        pointerXFilter.reset()
        pointerYFilter.reset()
        missedFrames = 0
        resetCount += 1
    }
}
