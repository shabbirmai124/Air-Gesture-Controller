package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.cv.HandTrackerEngine
import com.example.cv.RawHandDetection
import com.example.engine.ControlMode
import com.example.engine.GestureFrameOutput
import com.example.engine.SyntheticHandPoses
import com.example.engine.SystemAction
import com.example.ui.AirGestureUiState
import com.example.ui.GestureViewModel
import com.example.ui.components.HandSkeletonCanvas
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryReadout
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.StatusAlert
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceHigh
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

private val DEMO_TRACK_TITLES = listOf(
    "01 · Optical Horizon",
    "02 · Vector Drift",
    "03 · Subzero Pulse",
    "04 · Kinetic Echo",
    "05 · Midnight Telemetry"
)

@Composable
fun TrackScreen(
    uiState: AirGestureUiState,
    viewModel: GestureViewModel,
    isExpandedLayout: Boolean,
    onNavigateToLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            viewModel.setCameraError("Camera access declined. Use the simulation bench to test all controls.")
        } else {
            viewModel.setCameraError(null)
            viewModel.setUseSimInTrack(false)
        }
    }

    val activeFrame: GestureFrameOutput? = if (uiState.useSimInTrack) {
        uiState.latestSimFrame
    } else {
        uiState.latestCameraFrame
    }

    val showBanner = remember(uiState.lastBannerTimestampMs) { mutableStateOf(false) }
    LaunchedEffect(uiState.lastBannerTimestampMs) {
        if (uiState.lastBannerTimestampMs > 0L) {
            showBanner.value = true
            delay(1600L)
            showBanner.value = false
        }
    }

    val latestOffsetX by rememberUpdatedState(uiState.simControls.palmOffsetX)
    val latestOffsetY by rememberUpdatedState(uiState.simControls.palmOffsetY)

    val viewportContent: @Composable (Modifier) -> Unit = { vpModifier ->
        Column(modifier = vpModifier.background(ObsidianBg)) {
            // Minimal pro-monitor top status bar (never floats chaotically over faces/hands)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SlateSurface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = if (uiState.useSimInTrack) "SIM" else "CV · ${uiState.activeDelegate}",
                        color = if (uiState.useSimInTrack) StatusWarn else StatusOk
                    )
                    // Armed tally-light button
                    Surface(
                        onClick = { viewModel.updateConfig { it.copy(isArmed = !it.isArmed) } },
                        color = if (uiState.config.isArmed) SignalAccent.copy(alpha = 0.16f) else SurfaceElevated,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(
                            1.dp,
                            if (uiState.config.isArmed) SignalAccent else HairlineBorder
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("arm_toggle_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (uiState.config.isArmed) SignalAccent else TextMuted)
                            )
                            Text(
                                text = if (uiState.config.isArmed) "ARMED" else "STANDBY",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (uiState.config.isArmed) TextPrimary else TextSecondary
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = { viewModel.setUseSimInTrack(!uiState.useSimInTrack) },
                        color = SurfaceElevated,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("toggle_track_source")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (uiState.useSimInTrack) Icons.Rounded.Videocam else Icons.Rounded.Science,
                                contentDescription = "Switch tracking source",
                                tint = TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (uiState.useSimInTrack) "LIVE" else "SIM",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                        }
                    }
                    if (!uiState.useSimInTrack && hasCameraPermission) {
                        IconButton(
                            onClick = { viewModel.updateConfig { it.copy(useFrontCamera = !it.useFrontCamera) } },
                            modifier = Modifier.testTag("switch_camera_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = stringResource(R.string.cd_switch_camera),
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)

            // Main optical monitor viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(ObsidianBg)
            ) {
                when {
                    uiState.useSimInTrack -> {
                        var dragAccumX by remember { mutableFloatStateOf(0f) }
                        var dragAccumY by remember { mutableFloatStateOf(0f) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = {
                                            dragAccumX = latestOffsetX
                                            dragAccumY = latestOffsetY
                                        },
                                        onDragEnd = { viewModel.setSimPalmOffset(dragAccumX, dragAccumY, false) },
                                        onDragCancel = { viewModel.setSimPalmOffset(dragAccumX, dragAccumY, false) },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragAccumX = (dragAccumX + dragAmount.x / size.width.toFloat()).coerceIn(-0.36f, 0.36f)
                                            dragAccumY = (dragAccumY + dragAmount.y / size.height.toFloat()).coerceIn(-0.30f, 0.30f)
                                            viewModel.setSimPalmOffset(dragAccumX, dragAccumY, true)
                                        }
                                    )
                                }
                        ) {
                            HandSkeletonCanvas(
                                frame = uiState.latestSimFrame,
                                frameDimensions = uiState.frameDimensions,
                                useFillCenterCrop = false,
                                showSkeleton = uiState.config.showSkeleton,
                                showBoundingBox = uiState.config.showBoundingBox,
                                showLandmarkIndices = uiState.config.showLandmarkIndices,
                                showRawGhost = uiState.simControls.showRawOverlay,
                                showGridBackdrop = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    hasCameraPermission -> {
                        CameraHandPreview(
                            useFrontCamera = uiState.config.useFrontCamera,
                            detectionConfidence = uiState.config.detectionConfidence,
                            trackingConfidence = uiState.config.trackingConfidence,
                            onDetection = viewModel::onCameraDetection,
                            onDelegateReady = viewModel::setActiveDelegate,
                            onError = viewModel::setCameraError,
                            modifier = Modifier.fillMaxSize()
                        )
                        HandSkeletonCanvas(
                            frame = uiState.latestCameraFrame,
                            frameDimensions = uiState.frameDimensions,
                            useFillCenterCrop = true,
                            showSkeleton = uiState.config.showSkeleton,
                            showBoundingBox = uiState.config.showBoundingBox,
                            showLandmarkIndices = uiState.config.showLandmarkIndices,
                            showRawGhost = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    else -> {
                        CameraPermissionEmptyState(
                            errorMessage = uiState.cameraError,
                            onEnableCamera = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            onUseSimulation = { viewModel.setUseSimInTrack(true) },
                            onOpenLab = onNavigateToLab,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Minimal committed action toast centered at top of viewport
                androidx.compose.animation.AnimatedVisibility(
                    visible = showBanner.value && uiState.lastBannerMessage.isNotBlank(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Surface(
                        color = Color(0xEB141417),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, SignalAccent)
                    ) {
                        Text(
                            text = uiState.lastBannerMessage,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                // Quick pose strip when running simulation in Track
                if (uiState.useSimInTrack) {
                    LazyRow(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color(0xCC0D0D0F))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(SyntheticHandPoses.availablePoses) { pose ->
                            val selected = uiState.simControls.selectedPose == pose
                            Surface(
                                onClick = { viewModel.selectSimPose(pose) },
                                color = if (selected) TextPrimary else SurfaceElevated,
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, if (selected) TextPrimary else HairlineBorder),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = pose.shortLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) ObsidianBg else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Hairline-divided hardware telemetry bar (zero floating translucent bubble clutter!)
            if (uiState.config.showTelemetryHud) {
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlateSurface)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TelemetryReadout("FPS", activeFrame?.let { "${it.fps.toInt()}" } ?: "--", modifier = Modifier.weight(1f))
                    TelemetryReadout("LATENCY", activeFrame?.let { "${"%.1f".format(it.inferenceLatencyMs)}ms" } ?: "--", modifier = Modifier.weight(1.2f))
                    TelemetryReadout("HAND", activeFrame?.handedness?.uppercase()?.take(1) ?: "-", modifier = Modifier.weight(0.8f))
                    TelemetryReadout(
                        "CONF",
                        activeFrame?.let { "${(it.confidence * 100).toInt()}%" } ?: "--",
                        valueColor = if ((activeFrame?.confidence ?: 0f) >= 0.72f) StatusOk else TextPrimary,
                        modifier = Modifier.weight(0.9f)
                    )
                    TelemetryReadout(
                        "DIST",
                        activeFrame?.metrics?.let { "${it.estimatedDistanceCm.toInt()}cm" } ?: "--",
                        modifier = Modifier.weight(0.9f)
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
        ) {
            viewportContent(Modifier.weight(1.35f).fillMaxHeight())
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(HairlineBorder)
            )
            TrackControlDeck(
                uiState = uiState,
                activeFrame = activeFrame,
                viewModel = viewModel,
                modifier = Modifier.weight(0.85f).fillMaxHeight()
            )
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg)
        ) {
            viewportContent(Modifier.weight(1f).fillMaxWidth())
            HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
            TrackControlDeck(
                uiState = uiState,
                activeFrame = activeFrame,
                viewModel = viewModel,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TrackControlDeck(
    uiState: AirGestureUiState,
    activeFrame: GestureFrameOutput?,
    viewModel: GestureViewModel,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(SlateSurface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active Gesture Readout + Debounce Indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeFrame?.stableGesture?.displayName ?: "No Hand Detected",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = activeFrame?.metrics?.let {
                        "Mask ${it.extendedMask} · Pinch ${"%.2f".format(it.pinchRatio)} · Roll ${"%.0f".format(it.wristRollDeg)}°"
                    } ?: "Present hand in frame or switch to SIM",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            if ((activeFrame?.cooldownRemainingMs ?: 0L) > 0L) {
                Text(
                    text = "CD ${activeFrame?.cooldownRemainingMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarn
                )
            }
        }

        LinearProgressIndicator(
            progress = { activeFrame?.debounceProgress ?: 0f },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = if ((activeFrame?.debounceProgress ?: 0f) >= 0.75f) StatusOk else TextSecondary,
            trackColor = SurfaceHigh
        )

        // Crisp machined segmented mode bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(ObsidianBg)
                .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            ControlMode.entries.forEach { mode ->
                val selected = uiState.config.controlMode == mode
                Surface(
                    onClick = { viewModel.updateConfig { it.copy(controlMode = mode) } },
                    color = if (selected) SurfaceHigh else Color.Transparent,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("mode_pill_${mode.name.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = mode.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (selected) TextPrimary else TextMuted
                        )
                    }
                }
            }
        }

        // Mode-specific hardware output strip
        val snap = uiState.systemSnapshot
        when (uiState.config.controlMode) {
            ControlMode.MEDIA -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = DEMO_TRACK_TITLES.getOrElse(snap.trackIndex) { DEMO_TRACK_TITLES.first() },
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = if (snap.isPlaying) "Playing" else "Paused",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (snap.isPlaying) StatusOk else TextMuted
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { viewModel.manualExecute(SystemAction.PREV_TRACK) },
                            modifier = Modifier.testTag("media_prev_button")
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.cd_prev_track), tint = TextSecondary)
                        }
                        IconButton(
                            onClick = { viewModel.manualExecute(SystemAction.TOGGLE_PLAY_PAUSE) },
                            modifier = Modifier.testTag("media_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (snap.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = SignalAccent
                            )
                        }
                        IconButton(
                            onClick = { viewModel.manualExecute(SystemAction.NEXT_TRACK) },
                            modifier = Modifier.testTag("media_next_button")
                        ) {
                            Icon(Icons.Rounded.SkipNext, stringResource(R.string.cd_next_track), tint = TextSecondary)
                        }
                    }
                }
            }

            ControlMode.VOLUME -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { viewModel.manualExecute(SystemAction.TOGGLE_MUTE) },
                        modifier = Modifier.testTag("volume_mute_button")
                    ) {
                        Icon(
                            imageVector = if (snap.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.cd_mute_toggle),
                            tint = if (snap.isMuted) StatusAlert else TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Slider(
                        value = snap.volumePercent.toFloat(),
                        onValueChange = { viewModel.manualSetVolume(it.toInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = TextPrimary,
                            activeTrackColor = SignalAccent,
                            inactiveTrackColor = ObsidianBg
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("volume_slider")
                    )
                    Text(
                        text = "${snap.volumePercent}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        modifier = Modifier.width(46.dp).padding(end = 6.dp),
                        textAlign = TextAlign.End
                    )
                }
            }

            ControlMode.BRIGHTNESS -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrightnessHigh,
                        contentDescription = "Window brightness",
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Slider(
                        value = snap.brightnessPercent.toFloat(),
                        onValueChange = { viewModel.manualSetBrightness(it.toInt()) },
                        valueRange = 5f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = TextPrimary,
                            activeTrackColor = TextPrimary,
                            inactiveTrackColor = ObsidianBg
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("brightness_slider")
                    )
                    Text(
                        text = "${snap.brightnessPercent}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary,
                        modifier = Modifier.width(46.dp),
                        textAlign = TextAlign.End
                    )
                }
            }

            ControlMode.CURSOR -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Air cursor", tint = TextSecondary, modifier = Modifier.size(18.dp))
                        Column {
                            Text(
                                text = "X ${"%.2f".format(snap.cursorX)}  Y ${"%.2f".format(snap.cursorY)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "Clicks ${snap.cursorClickCount} · Scroll ${snap.scrollPosition}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { viewModel.manualExecute(SystemAction.CURSOR_CLICK) },
                        shape = RoundedCornerShape(4.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("cursor_click_test_button")
                    ) {
                        Text("CLICK", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionEmptyState(
    errorMessage: String?,
    onEnableCamera: () -> Unit,
    onUseSimulation: () -> Unit,
    onOpenLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(ObsidianBg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(StatusWarn)
                )
                Text(
                    text = "CAMERA INPUT OFFLINE",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextSecondary
                )
            }
            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = errorMessage ?: "Allow camera access for on-device 21-point tracking. Video frames stay local.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onEnableCamera,
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("enable_camera_button")
            ) {
                Text(stringResource(R.string.permission_grant), fontWeight = FontWeight.Medium)
            }
            OutlinedButton(
                onClick = onUseSimulation,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("use_sim_in_track_button")
            ) {
                Text("Use Simulation Bench", color = TextPrimary)
            }
            OutlinedButton(
                onClick = onOpenLab,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_lab_from_track_button")
            ) {
                Text(stringResource(R.string.permission_open_lab), color = TextSecondary)
            }
        }
    }
}

@Composable
private fun CameraHandPreview(
    useFrontCamera: Boolean,
    detectionConfidence: Float,
    trackingConfidence: Float,
    onDetection: (RawHandDetection?) -> Unit,
    onDelegateReady: (String) -> Unit,
    onError: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }

    val trackerEngine = remember {
        HandTrackerEngine(
            context = context,
            onResult = onDetection,
            onError = onError
        )
    }

    LaunchedEffect(detectionConfidence, trackingConfidence) {
        trackerEngine.updateConfidenceIfNeeded(detectionConfidence, trackingConfidence)
    }

    DisposableEffect(lifecycleOwner, useFrontCamera) {
        val initOk = trackerEngine.initialize(detectionConfidence, trackingConfidence)
        if (initOk) {
            onDelegateReady(trackerEngine.delegateLabel())
            onError(null)
        }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                val selector = if (useFrontCamera) {
                    if (cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else CameraSelector.DEFAULT_FRONT_CAMERA
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val resSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                    .also { imageAnalysis ->
                        imageAnalysis.setAnalyzer(executor) { proxy ->
                            trackerEngine.detectLiveFrame(proxy, isFrontCamera = useFrontCamera)
                        }
                    }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
            } catch (t: Throwable) {
                Log.e("CameraHandPreview", "CameraX bind error: ${t.message}", t)
                onError("Camera unavailable on this device. Switch to SIM or open Lab.")
            }
        }
        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { cameraProviderFuture.get().unbindAll() }
            trackerEngine.close()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}
