package com.airgesture.controller.vision

import com.airgesture.controller.core.ActiveZoneBox
import com.airgesture.controller.core.HandObservation
import kotlin.math.hypot

/**
 * Resolves multi-hand detections to a single stable owner to prevent cursor/gesture oscillation.
 * Priority: hand inside Active Zone > previous owner proximity > largest palm span.
 */
class HandOwnerSelector(
    private val stickinessRadius: Float = 0.22f
) {
    private var lastOwnerCenterX: Float? = null
    private var lastOwnerCenterY: Float? = null
    private var missedFrames: Int = 0

    fun selectOwner(
        candidates: List<HandObservation>,
        activeZone: ActiveZoneBox
    ): HandObservation? {
        if (candidates.isEmpty()) {
            missedFrames += 1
            if (missedFrames > 5) {
                reset()
            }
            return null
        }

        missedFrames = 0

        if (candidates.size == 1) {
            val single = candidates.first()
            rememberCenter(single)
            return single
        }

        val scored = candidates.map { obs ->
            val palm = obs.landmarks.getOrNull(9) ?: obs.landmarks.first()
            val wrist = obs.landmarks.first()
            val palmSpan = hypot(palm.x - wrist.x, palm.y - wrist.y)
            val insideZone = activeZone.contains(palm.x, palm.y)
            val proximityBonus = if (lastOwnerCenterX != null && lastOwnerCenterY != null) {
                val dist = hypot(palm.x - lastOwnerCenterX!!, palm.y - lastOwnerCenterY!!)
                if (dist <= stickinessRadius) 0.35f * (1f - dist / stickinessRadius) else 0f
            } else {
                0f
            }
            val score = (if (insideZone) 1.0f else 0f) + proximityBonus + palmSpan * 2.0f
            obs to score
        }

        val selected = scored.maxByOrNull { it.second }?.first ?: candidates.first()
        rememberCenter(selected)
        return selected
    }

    private fun rememberCenter(observation: HandObservation) {
        val center = observation.landmarks.getOrNull(9) ?: observation.landmarks.first()
        lastOwnerCenterX = center.x
        lastOwnerCenterY = center.y
    }

    fun reset() {
        lastOwnerCenterX = null
        lastOwnerCenterY = null
        missedFrames = 0
    }
}
