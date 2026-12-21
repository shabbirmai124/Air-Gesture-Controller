package com.example.engine

import kotlin.math.PI
import kotlin.math.abs

/**
 * Industry-standard Casiez et al. (CHI 2012) One-Euro velocity-adaptive low-pass filter.
 * Provides heavy jitter suppression at low speeds while keeping minimal phase lag on fast swipes.
 */
class OneEuroFilter1D(
    private var minCutoff: Float = 1.2f,
    private var beta: Float = 0.04f,
    private val dCutoff: Float = 1.0f
) {
    private var initialized = false
    private var lastRawValue = 0f
    private var lastFilteredValue = 0f
    private var lastFilteredDerivative = 0f
    private var lastTimestampMs = 0L

    fun updateParams(minCutoff: Float, beta: Float) {
        this.minCutoff = minCutoff.coerceIn(0.1f, 10f)
        this.beta = beta.coerceIn(0f, 1f)
    }

    fun filter(value: Float, timestampMs: Long): Float {
        if (!initialized) {
            initialized = true
            lastRawValue = value
            lastFilteredValue = value
            lastFilteredDerivative = 0f
            lastTimestampMs = timestampMs
            return value
        }

        val dtSec = ((timestampMs - lastTimestampMs).coerceIn(4L, 250L)) / 1000f
        lastTimestampMs = timestampMs

        val rawDerivative = (value - lastRawValue) / dtSec
        val alphaD = smoothingAlpha(dtSec, dCutoff)
        val filteredDerivative = exponentialSmooth(rawDerivative, lastFilteredDerivative, alphaD)

        val adaptiveCutoff = minCutoff + beta * abs(filteredDerivative)
        val alpha = smoothingAlpha(dtSec, adaptiveCutoff)
        val filteredValue = exponentialSmooth(value, lastFilteredValue, alpha)

        lastRawValue = value
        lastFilteredValue = filteredValue
        lastFilteredDerivative = filteredDerivative
        return filteredValue
    }

    fun reset() {
        initialized = false
        lastRawValue = 0f
        lastFilteredValue = 0f
        lastFilteredDerivative = 0f
        lastTimestampMs = 0L
    }

    private fun smoothingAlpha(dtSec: Float, cutoffHz: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoffHz.coerceAtLeast(0.01f))
        return 1f / (1f + tau / dtSec)
    }

    private fun exponentialSmooth(current: Float, previous: Float, alpha: Float): Float {
        return alpha * current + (1f - alpha) * previous
    }
}

/**
 * Applies independent One-Euro adaptive filters to all 21 3D hand landmarks (63 channels).
 */
class HandLandmarkSmoother(
    minCutoff: Float = 1.2f,
    beta: Float = 0.04f
) {
    private val filtersX = Array(21) { OneEuroFilter1D(minCutoff, beta) }
    private val filtersY = Array(21) { OneEuroFilter1D(minCutoff, beta) }
    private val filtersZ = Array(21) { OneEuroFilter1D(minCutoff, beta) }

    fun updateParams(minCutoff: Float, beta: Float) {
        for (i in 0 until 21) {
            filtersX[i].updateParams(minCutoff, beta)
            filtersY[i].updateParams(minCutoff, beta)
            filtersZ[i].updateParams(minCutoff, beta)
        }
    }

    fun smooth(raw: List<Vec3>, timestampMs: Long): List<Vec3> {
        if (raw.size != 21) return raw
        return List(21) { i ->
            val p = raw[i]
            Vec3(
                x = filtersX[i].filter(p.x, timestampMs),
                y = filtersY[i].filter(p.y, timestampMs),
                z = filtersZ[i].filter(p.z, timestampMs)
            )
        }
    }

    fun reset() {
        for (i in 0 until 21) {
            filtersX[i].reset()
            filtersY[i].reset()
            filtersZ[i].reset()
        }
    }
}
