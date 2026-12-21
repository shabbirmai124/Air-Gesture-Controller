package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.GestureType
import com.example.engine.SyntheticHandPoses
import com.example.ui.AirGestureUiState
import com.example.ui.GestureViewModel
import com.example.ui.components.FilterOscilloscope
import com.example.ui.components.FingerTelemetryGrid
import com.example.ui.components.HandSkeletonCanvas
import com.example.ui.components.PinchHysteresisBar
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryReadout
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Interactive optical calibration plate & DSP bench.
 * Runs the exact production OneEuroFilter -> HandGeometry -> GestureClassifier pipeline.
 */
@Composable
fun LabScreen(
    uiState: AirGestureUiState,
    viewModel: GestureViewModel,
    isExpandedLayout: Boolean,
    modifier: Modifier = Modifier
) {
    DisposableEffect(Unit) {
        viewModel.setLabActive(true)
        onDispose { viewModel.setLabActive(false) }
    }

    val simFrame = uiState.latestSimFrame
    val metrics = simFrame?.metrics
    val controls = uiState.simControls
    val latestOffsetX by rememberUpdatedState(controls.palmOffsetX)
    val latestOffsetY by rememberUpdatedState(controls.palmOffsetY)

    val stageCard: @Composable (Modifier) -> Unit = { stageMod ->
        Column(modifier = stageMod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            var dragX by remember { mutableFloatStateOf(0f) }
            var dragY by remember { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isExpandedLayout) Modifier.weight(1f)
                        else Modifier.aspectRatio(1.08f)
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0A0A0C))
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                dragX = latestOffsetX
                                dragY = latestOffsetY
                            },
                            onDragEnd = { viewModel.setSimPalmOffset(dragX, dragY, false) },
                            onDragCancel = { viewModel.setSimPalmOffset(dragX, dragY, false) },
                            onDrag = { change, amount ->
                                change.consume()
                                dragX = (dragX + amount.x / size.width.toFloat()).coerceIn(-0.36f, 0.36f)
                                dragY = (dragY + amount.y / size.height.toFloat()).coerceIn(-0.30f, 0.30f)
                                viewModel.setSimPalmOffset(dragX, dragY, true)
                            }
                        )
                    }
                    .testTag("lab_interactive_canvas")
            ) {
                HandSkeletonCanvas(
                    frame = simFrame,
                    frameDimensions = uiState.frameDimensions,
                    useFillCenterCrop = false,
                    showSkeleton = true,
                    showBoundingBox = uiState.config.showBoundingBox,
                    showLandmarkIndices = uiState.config.showLandmarkIndices,
                    showRawGhost = controls.showRawOverlay,
                    showGridBackdrop = true,
                    modifier = Modifier.fillMaxSize()
                )

                // Top instrument corner controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = simFrame?.stableGesture?.displayName?.uppercase() ?: "IDLE",
                        color = if (simFrame?.isPinchLatched == true) SignalAccent else StatusOk
                    )
                    Row {
                        IconButton(
                            onClick = viewModel::toggleSimRawOverlay,
                            modifier = Modifier.testTag("lab_toggle_raw_overlay")
                        ) {
                            Icon(
                                imageVector = if (controls.showRawOverlay) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "Toggle raw noisy skeleton ghost",
                                tint = if (controls.showRawOverlay) StatusWarn else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = viewModel::toggleSimAutoSequence,
                            modifier = Modifier.testTag("lab_auto_demo_button")
                        ) {
                            Icon(
                                imageVector = if (controls.autoSequence) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Toggle auto sequence",
                                tint = if (controls.autoSequence) SignalAccent else TextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = viewModel::resetSimTransform,
                            modifier = Modifier.testTag("lab_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "Reset hand pose",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Engraved lower corner caption
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "DRAG PALM TO MOVE OR SWIPE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Text(
                        text = metrics?.let { "ROLL ${"%.0f".format(it.wristRollDeg)}°" } ?: "--",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            // 10 posture keycaps
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SyntheticHandPoses.availablePoses) { pose ->
                    val active = controls.selectedPose == pose
                    Surface(
                        onClick = { viewModel.selectSimPose(pose) },
                        color = if (active) TextPrimary else SurfaceElevated,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, if (active) TextPrimary else HairlineBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("sim_pose_${pose.name.lowercase()}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            Text(
                                text = pose.shortLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (active) ObsidianBg else TextPrimary
                            )
                        }
                    }
                }
            }

            // 4 directional swipe buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SwipeKey(Icons.AutoMirrored.Rounded.ArrowBack, "LEFT", { viewModel.triggerSimSwipe(GestureType.SWIPE_LEFT) }, Modifier.weight(1f).testTag("sim_swipe_left"))
                SwipeKey(Icons.AutoMirrored.Rounded.ArrowForward, "RIGHT", { viewModel.triggerSimSwipe(GestureType.SWIPE_RIGHT) }, Modifier.weight(1f).testTag("sim_swipe_right"))
                SwipeKey(Icons.Rounded.ArrowUpward, "UP", { viewModel.triggerSimSwipe(GestureType.SWIPE_UP) }, Modifier.weight(1f).testTag("sim_swipe_up"))
                SwipeKey(Icons.Rounded.ArrowDownward, "DOWN", { viewModel.triggerSimSwipe(GestureType.SWIPE_DOWN) }, Modifier.weight(1f).testTag("sim_swipe_down"))
            }
        }
    }

    val readoutsContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Flat hairline telemetry strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(SlateSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryReadout("CONF", "${((simFrame?.confidence ?: 0f) * 100).toInt()}%", StatusOk, Modifier.weight(1f))
                TelemetryReadout("SPEED", "${"%.1f".format(simFrame?.swipe?.speedPalmPerSec ?: 0f)}w/s", modifier = Modifier.weight(1f))
                TelemetryReadout("VOL", "${uiState.systemSnapshot.volumePercent}%", modifier = Modifier.weight(0.85f))
                TelemetryReadout("BRT", "${uiState.systemSnapshot.brightnessPercent}%", modifier = Modifier.weight(0.85f))
            }

            // Combined hysteresis & filter scope panel
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(SlateSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                PinchHysteresisBar(
                    pinchRatio = metrics?.pinchRatio ?: 0.8f,
                    engageThreshold = uiState.config.pinchEngageThreshold,
                    releaseThreshold = uiState.config.pinchReleaseThreshold,
                    isLatched = simFrame?.isPinchLatched == true
                )
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                FilterOscilloscope(samples = uiState.velocityHistory)
            }

            if (metrics != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "FINGER JOINT ANGLES (MCP–PIP)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    FingerTelemetryGrid(fingers = metrics.fingers)
                }
            }

            // Physics injection sliders
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(SlateSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "SIGNAL INJECTION",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                LabSliderRow(
                    label = "Pinch Gap",
                    valueText = controls.pinchGapOverride?.let { "%.2f".format(it) } ?: "Auto",
                    value = controls.pinchGapOverride ?: 0.12f,
                    range = 0.01f..0.22f,
                    onValueChange = { viewModel.setSimPinchGap(it) }
                )
                LabSliderRow(
                    label = "Sensor Jitter",
                    valueText = "%.3f".format(controls.jitterNoise),
                    value = controls.jitterNoise,
                    range = 0f..0.025f,
                    onValueChange = viewModel::setSimJitterNoise
                )
                LabSliderRow(
                    label = "Hand Scale",
                    valueText = "${(controls.handScale * 100).toInt()}%",
                    value = controls.handScale,
                    range = 0.65f..1.30f,
                    onValueChange = viewModel::setSimHandScale
                )
            }

            if (uiState.lastBannerMessage.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("LAST EVENT", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(
                        text = uiState.lastBannerMessage,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = SignalAccent
                    )
                }
            }
        }
    }

    if (isExpandedLayout) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            stageCard(Modifier.weight(1.05f))
            LazyColumn(
                modifier = Modifier.weight(0.95f),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item { readoutsContent() }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Simulation Bench",
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "21-point physics & One-Euro filter diagnostics",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    StatusPill("BENCH", StatusWarn)
                }
            }
            item { stageCard(Modifier.fillMaxWidth()) }
            item { readoutsContent() }
        }
    }
}

@Composable
private fun SwipeKey(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = SurfaceElevated,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = "Simulate swipe $label", tint = TextPrimary, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
        }
    }
}

@Composable
private fun LabSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = TextPrimary,
                activeTrackColor = SignalAccent,
                inactiveTrackColor = ObsidianBg
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
