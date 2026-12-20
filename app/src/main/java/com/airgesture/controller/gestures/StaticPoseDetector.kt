package com.airgesture.controller.gestures

import com.airgesture.controller.core.FeatureVector
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.core.StaticPose

/**
 * Classifies per-frame static hand poses from extracted features using hysteresis-aware
 * pinch detection and extension signatures.
 */
class StaticPoseDetector {
    var isPinchedLatched: Boolean = false
        private set

    fun classify(features: FeatureVector, config: GestureConfig): StaticPose {
        val ratio = features.pinchRatio
        isPinchedLatched = when {
            !isPinchedLatched && ratio <= config.pinchEngageThreshold -> true
            isPinchedLatched && ratio >= config.pinchReleaseThreshold -> false
            else -> isPinchedLatched
        }

        if (isPinchedLatched) {
            return StaticPose.PINCH
        }

        val curledCount = listOf(
            !features.indexExtended,
            !features.middleExtended,
            !features.ringExtended,
            !features.pinkyExtended
        ).count { it }

        if (curledCount == 4) {
            return StaticPose.CLOSED_FIST
        }

        if (
            features.indexExtended &&
            !features.middleExtended &&
            !features.ringExtended &&
            !features.pinkyExtended
        ) {
            return StaticPose.INDEX_POINT
        }

        if (
            features.indexExtended &&
            features.middleExtended &&
            !features.ringExtended &&
            !features.pinkyExtended
        ) {
            return StaticPose.TWO_FINGER_UP
        }

        if (
            features.thumbExtended &&
            features.indexExtended &&
            features.middleExtended &&
            features.ringExtended &&
            features.pinkyExtended
        ) {
            return StaticPose.OPEN_PALM
        }

        return StaticPose.NONE
    }

    fun reset() {
        isPinchedLatched = false
    }
}
