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
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.unit.sp
import com.example.engine.FingerState
import com.example.engine.GestureType
import com.example.engine.SyntheticHandPoses
import com.example.engine.SystemAction
import com.example.ui.AirGestureUiState
import com.example.ui.GestureViewModel
import com.example.ui.components.AnatomicalHandGuideCanvas
import com.example.ui.components.FilterOscilloscope
import com.example.ui.components.FingerTelemetryGrid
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

    var showAnatomyShell by remember { mutableStateOf(true) }
    var showAnatomyLabels by remember { mutableStateOf(true) }
    var showDualHandPreview by remember { mutableStateOf(false) }
    var exploredPoses by remember { mutableStateOf(setOf(GestureType.OPEN_PALM)) }

    LaunchedEffect(controls.selectedPose) {
        exploredPoses = exploredPoses + controls.selectedPose
    }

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
                AnatomicalHandGuideCanvas(
                    frame = simFrame,
                    showAnatomyShell = showAnatomyShell,
                    showAnatomyLabels = showAnatomyLabels,
                    showBoundingBox = uiState.config.showBoundingBox,
                    showLandmarkIndices = uiState.config.showLandmarkIndices,
                    showRawGhost = controls.showRawOverlay,
                    showDualHandPreview = showDualHandPreview,
                    activePose = controls.selectedPose,
                    modifier = Modifier.fillMaxSize()
                )

                // Top instrument corner controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = if (showDualHandPreview) "2-HAND GUIDE" else simFrame?.stableGesture?.displayName?.uppercase() ?: "IDLE",
                        color = when {
                            showDualHandPreview -> StatusOk
                            simFrame?.isPinchLatched == true -> SignalAccent
                            else -> StatusOk
                        }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                        text = if (showDualHandPreview) "2-HAND PINCH SPREAD PREVIEW" else "DRAG PALM TO MOVE OR SWIPE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Text(
                        text = metrics?.let { "ROLL ${"%.0f".format(it.wristRollDeg)}° · ${it.estimatedDistanceCm.toInt()}cm" } ?: "--",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            // Anatomical view layer toggles (uncluttered labeled chips)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    LabLayerChip(
                        icon = Icons.Rounded.BackHand,
                        label = "SKIN SHELL",
                        active = showAnatomyShell,
                        activeColor = StatusOk,
                        onClick = { showAnatomyShell = !showAnatomyShell },
                        modifier = Modifier.testTag("lab_toggle_anatomy_shell")
                    )
                }
                item {
                    LabLayerChip(
                        icon = Icons.AutoMirrored.Rounded.Label,
                        label = "BONE LABELS",
                        active = showAnatomyLabels,
                        activeColor = TextPrimary,
                        onClick = { showAnatomyLabels = !showAnatomyLabels },
                        modifier = Modifier.testTag("lab_toggle_anatomy_labels")
                    )
                }
                item {
                    LabLayerChip(
                        icon = Icons.Rounded.BackHand,
                        label = "2-HAND SPAN",
                        active = showDualHandPreview,
                        activeColor = StatusOk,
                        onClick = { showDualHandPreview = !showDualHandPreview },
                        modifier = Modifier.testTag("lab_toggle_dual_hand")
                    )
                }
                item {
                    LabLayerChip(
                        icon = if (controls.showRawOverlay) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        label = "RAW GHOST",
                        active = controls.showRawOverlay,
                        activeColor = StatusWarn,
                        onClick = viewModel::toggleSimRawOverlay,
                        modifier = Modifier.testTag("lab_toggle_raw_overlay")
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

            // Helpful Anatomical Gesture Guidance Card
            val mappedAction = uiState.config.mappings[controls.selectedPose] ?: SystemAction.NONE
            GestureGuidanceCard(
                pose = controls.selectedPose,
                mappedAction = mappedAction,
                metrics = metrics,
                exploredCount = exploredPoses.size,
                totalCount = SyntheticHandPoses.availablePoses.size,
                onTestAction = { viewModel.manualExecute(mappedAction) }
            )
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SIGNAL INJECTION",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    if (controls.pinchGapOverride != null) {
                        TextButton(
                            onClick = { viewModel.setSimPinchGap(null) },
                            modifier = Modifier.testTag("lab_reset_pinch_auto")
                        ) {
                            Text("RESET PINCH AUTO", style = MaterialTheme.typography.labelSmall, color = SignalAccent)
                        }
                    }
                }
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

@Composable
private fun GestureGuidanceCard(
    pose: GestureType,
    mappedAction: SystemAction,
    metrics: com.example.engine.HandGeometryMetrics?,
    exploredCount: Int,
    totalCount: Int,
    onTestAction: () -> Unit
) {
    val tipText = when (pose) {
        GestureType.OPEN_PALM -> "Spread all 5 fingers relaxed toward the lens (30–70 cm). Great for Play / Pause."
        GestureType.PINCH -> "Touch thumb tip (4) and index tip (8). Hold & drag up/down to modulate Volume or Brightness."
        GestureType.OK_SIGN -> "Pinch thumb + index into a ring while keeping middle, ring, and pinky straight."
        GestureType.FIST -> "Curl all 4 fingers tight into the palm with thumb resting outside. Instantly mutes audio."
        GestureType.POINT -> "Extend only your index finger to steer the live air cursor across the screen."
        GestureType.PEACE -> "Raise index & middle fingers in a V while curling ring and pinky to skip tracks."
        GestureType.THREE_FINGERS -> "Raise index, middle & ring straight; curl pinky to boost screen brightness +15%."
        GestureType.FOUR_FINGERS -> "Raise index, middle, ring & pinky straight while tucking your thumb across the palm."
        GestureType.THUMB_UP -> "Tuck 4 fingers into palm and point thumb straight up to raise Volume."
        GestureType.THUMB_DOWN -> "Tuck 4 fingers into palm and point thumb straight down to lower Volume."
        GestureType.PINKY_UP -> "Extend only your pinky finger straight up while curling index, middle & ring."
        GestureType.CALL_ME -> "Extend thumb & pinky outward (Shaka sign) with middle 3 fingers curled to launch Phone Dialer."
        GestureType.FINGER_GUN -> "Form a crisp L-shape with thumb & index extended straight out for quick Max Brightness."
        GestureType.SPIDERMAN -> "Extend thumb, index & pinky (ILY sign) while curling middle & ring to launch Music."
        GestureType.VULCAN -> "Keep all 4 fingers straight and split a wide V-gap between your middle & ring fingertips."
        GestureType.ROCK_ON -> "Extend index & pinky, curl middle & ring to toggle Armed / Standby safety lock."
        else -> "Sweep your open palm swiftly and straight across the frame."
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ANATOMICAL GUIDE · ${pose.displayName.uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = StatusOk
                )
                Text(
                    text = "Explored $exploredCount / $totalCount poses · Action: ${mappedAction.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            if (mappedAction != SystemAction.NONE) {
                Surface(
                    onClick = onTestAction,
                    color = SignalAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, SignalAccent),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("lab_test_mapped_action")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = "Test mapped action", tint = SignalAccent, modifier = Modifier.size(15.dp))
                        Text("TEST", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                    }
                }
            }
        }

        LinearProgressIndicator(
            progress = { (exploredCount.toFloat() / totalCount.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = StatusOk,
            trackColor = ObsidianBg
        )

        Text(
            text = tipText,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        // Live 5-finger posture checklist pills
        if (metrics != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                metrics.fingers.forEach { f ->
                    val pillColor = when (f.state) {
                        FingerState.EXTENDED -> StatusOk
                        FingerState.HALF -> StatusWarn
                        FingerState.CURLED -> TextMuted
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(ObsidianBg)
                            .border(1.dp, pillColor.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(f.name.shortLabel, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = TextMuted)
                        Text(
                            text = f.state.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = pillColor
                        )
                    }
                }
            }
        }

        Text(
            text = "TIP: Pinch both hands together and spread apart in Track to scale Volume or Brightness smoothly.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = TextMuted
        )
    }
}

@Composable
private fun LabLayerChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (active) activeColor.copy(alpha = 0.16f) else SurfaceElevated,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(1.dp, if (active) activeColor else HairlineBorder),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) activeColor else TextMuted,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (active) TextPrimary else TextSecondary
            )
        }
    }
}
