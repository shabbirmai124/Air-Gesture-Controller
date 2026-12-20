package com.airgesture.controller.processing

import com.airgesture.controller.core.HandObservation
import com.airgesture.controller.core.LandmarkPoint
import com.airgesture.controller.core.NormalizedHand
import kotlin.math.hypot

/**
 * Corrects landmark X coordinates for camera aspect ratio and computes scale-invariant
 * palm span from Wrist (0) to Middle_MCP (9).
 */
object LandmarkNormalizer {
    private const val WRIST_INDEX = 0
    private const val MIDDLE_MCP_INDEX = 9
    private const val MIN_PALM_SPAN = 0.02f

    fun normalize(observation: HandObservation): NormalizedHand? {
        val raw = observation.landmarks
        if (raw.size < 21) return null

        val width = observation.frameMeta.width.coerceAtLeast(1).toFloat()
        val height = observation.frameMeta.height.coerceAtLeast(1).toFloat()
        val aspectRatio = width / height

        val corrected = raw.map { point ->
            LandmarkPoint(
                x = point.x * aspectRatio,
                y = point.y,
                z = point.z * aspectRatio
            )
        }

        val wrist = corrected[WRIST_INDEX]
        val middleMcp = corrected[MIDDLE_MCP_INDEX]
        val palmSpan = hypot(middleMcp.x - wrist.x, middleMcp.y - wrist.y)
            .coerceAtLeast(MIN_PALM_SPAN)

        return NormalizedHand(
            correctedLandmarks = corrected,
            rawLandmarks = raw,
            palmSpan = palmSpan,
            aspectRatio = aspectRatio,
            palmCenterRaw = raw[MIDDLE_MCP_INDEX]
        )
    }

    fun distance(a: LandmarkPoint, b: LandmarkPoint): Float {
        return hypot(a.x - b.x, a.y - b.y)
    }
}
