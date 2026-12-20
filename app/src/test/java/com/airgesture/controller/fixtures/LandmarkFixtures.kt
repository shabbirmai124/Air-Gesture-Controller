package com.airgesture.controller.fixtures

import com.airgesture.controller.core.FeatureVector
import com.airgesture.controller.core.FrameMeta
import com.airgesture.controller.core.HandObservation
import com.airgesture.controller.core.LandmarkPoint

/**
 * Deterministic synthetic 21-point hand landmark fixtures matching MediaPipe topology
 * for pure JVM offline replay testing of QA-01 through QA-12.
 */
object LandmarkFixtures {

    fun openPalmObservation(
        timestampMs: Long,
        wristX: Float = 0.50f,
        wristY: Float = 0.80f,
        scale: Float = 1.0f,
        frameWidth: Int = 640,
        frameHeight: Int = 480
    ): HandObservation {
        val pts = mutableListOf(
            LandmarkPoint(wristX, wristY), // 0 Wrist
            LandmarkPoint(wristX - 0.05f * scale, wristY - 0.05f * scale), // 1
            LandmarkPoint(wristX - 0.08f * scale, wristY - 0.10f * scale), // 2
            LandmarkPoint(wristX - 0.11f * scale, wristY - 0.15f * scale), // 3
            LandmarkPoint(wristX - 0.14f * scale, wristY - 0.19f * scale), // 4 Thumb TIP
            LandmarkPoint(wristX - 0.05f * scale, wristY - 0.15f * scale), // 5 Index MCP
            LandmarkPoint(wristX - 0.055f * scale, wristY - 0.22f * scale), // 6 Index PIP
            LandmarkPoint(wristX - 0.06f * scale, wristY - 0.28f * scale), // 7 Index DIP
            LandmarkPoint(wristX - 0.065f * scale, wristY - 0.34f * scale), // 8 Index TIP
            LandmarkPoint(wristX, wristY - 0.16f * scale), // 9 Middle MCP
            LandmarkPoint(wristX, wristY - 0.24f * scale), // 10
            LandmarkPoint(wristX, wristY - 0.31f * scale), // 11
            LandmarkPoint(wristX, wristY - 0.37f * scale), // 12 Middle TIP
            LandmarkPoint(wristX + 0.05f * scale, wristY - 0.15f * scale), // 13 Ring MCP
            LandmarkPoint(wristX + 0.055f * scale, wristY - 0.22f * scale), // 14
            LandmarkPoint(wristX + 0.06f * scale, wristY - 0.28f * scale), // 15
            LandmarkPoint(wristX + 0.065f * scale, wristY - 0.33f * scale), // 16 Ring TIP
            LandmarkPoint(wristX + 0.09f * scale, wristY - 0.13f * scale), // 17 Pinky MCP
            LandmarkPoint(wristX + 0.095f * scale, wristY - 0.19f * scale), // 18
            LandmarkPoint(wristX + 0.10f * scale, wristY - 0.24f * scale), // 19
            LandmarkPoint(wristX + 0.105f * scale, wristY - 0.29f * scale) // 20 Pinky TIP
        )
        return HandObservation(
            landmarks = pts,
            handedness = "Right Hand",
            confidence = 0.96f,
            frameMeta = FrameMeta(
                width = frameWidth,
                height = frameHeight,
                timestampMs = timestampMs,
                isFrontCamera = true
            )
        )
    }

    fun feature(
        timestampMs: Long,
        pinchRatio: Float = 0.65f,
        pinchMidpointY: Float = 0.60f,
        palmX: Float = 0.50f,
        palmY: Float = 0.65f,
        wristX: Float = 0.50f,
        wristY: Float = 0.80f,
        palmSpan: Float = 0.16f,
        twoFingerVy: Float = 0f,
        thumbExt: Boolean = true,
        indexExt: Boolean = true,
        middleExt: Boolean = true,
        ringExt: Boolean = true,
        pinkyExt: Boolean = true,
        inZone: Boolean = true,
        steerAxis: Float = 0.5f
    ): FeatureVector {
        return FeatureVector(
            timestampMs = timestampMs,
            pinchRatio = pinchRatio,
            pinchMidpointY = pinchMidpointY,
            pinchMidpointX = palmX,
            palmCenterX = palmX,
            palmCenterY = palmY,
            wristX = wristX,
            wristY = wristY,
            palmSpan = palmSpan,
            palmVelocityX = 0f,
            palmVelocityY = 0f,
            twoFingerVelocityY = twoFingerVy,
            indexTipX = palmX,
            indexTipY = palmY - 0.12f,
            thumbExtended = thumbExt,
            indexExtended = indexExt,
            middleExtended = middleExt,
            ringExtended = ringExt,
            pinkyExtended = pinkyExt,
            inActiveZone = inZone,
            steerAxis = steerAxis,
            handedness = "Right Hand"
        )
    }
}
