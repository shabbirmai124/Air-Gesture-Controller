package com.airgesture.controller.core

/**
 * Strictly monotonic millisecond clock preventing MediaPipe LIVE_STREAM crashes
 * caused by duplicate or backward timestamps across camera restarts or clock jitter.
 */
class MonotonicClock(
    private val sourceTimeMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {
    private val lock = Any()
    private var lastTimestampMs: Long = Long.MIN_VALUE

    fun nowMs(): Long = synchronized(lock) {
        val candidate = sourceTimeMs()
        val next = if (lastTimestampMs == Long.MIN_VALUE) {
            candidate.coerceAtLeast(1L)
        } else if (candidate <= lastTimestampMs) {
            lastTimestampMs + 1L
        } else {
            candidate
        }
        lastTimestampMs = next
        next
    }

    fun reset() = synchronized(lock) {
        lastTimestampMs = Long.MIN_VALUE
    }
}

/**
 * Tracks rolling frame rate (FPS) and smoothed inference latency (ms).
 */
class FrameMetricsTracker(
    private val windowMs: Long = 1000L
) {
    private val frameTimestamps = ArrayDeque<Long>()
    private var emaLatencyMs: Float = 0f
    private var initialized: Boolean = false

    fun recordFrame(timestampMs: Long, inferenceLatencyMs: Long): Pair<Int, Long> {
        frameTimestamps.addLast(timestampMs)
        val cutoff = timestampMs - windowMs
        while (frameTimestamps.isNotEmpty() && frameTimestamps.first() < cutoff) {
            frameTimestamps.removeFirst()
        }

        val clampedLatency = inferenceLatencyMs.coerceAtLeast(0L).toFloat()
        emaLatencyMs = if (!initialized) {
            initialized = true
            clampedLatency
        } else {
            emaLatencyMs * 0.8f + clampedLatency * 0.2f
        }

        val fps = frameTimestamps.size.coerceAtMost(120)
        return fps to emaLatencyMs.toLong()
    }

    fun reset() {
        frameTimestamps.clear()
        emaLatencyMs = 0f
        initialized = false
    }
}
