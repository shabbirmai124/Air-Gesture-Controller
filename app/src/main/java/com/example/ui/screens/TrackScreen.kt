package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Display
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.core.app.ActivityCompat
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.cv.EmptyFrameTelemetry
import com.example.cv.HandTrackerEngine
import com.example.cv.RawHandDetection
import com.example.engine.ControlMode
import com.example.engine.EngineState
import com.example.engine.GestureFrameOutput
import com.example.engine.GestureType
import com.example.engine.SyntheticHandPoses
import com.example.engine.SystemAction
import com.example.ui.AirGestureUiState
import com.example.ui.GestureViewModel
import com.example.ui.components.HandSkeletonCanvas
import com.example.ui.components.PinchMeterGauge
import com.example.ui.components.StateMachineStepper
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
    onNavigateToMap: () -> Unit = {},
    onEnterPip: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var isPermissionPermanentlyDenied by remember { mutableStateOf(false) }

    // Re-check camera permission when returning from Android Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                val wasGranted = hasCameraPermission
                hasCameraPermission = granted
                if (granted) {
                    isPermissionPermanentlyDenied = false
                    viewModel.setCameraError(null)
                    if (!wasGranted) {
                        viewModel.setUseSimInTrack(false)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            val activity = context.findActivity()
            val canAskAgain = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
            } ?: true
            isPermissionPermanentlyDenied = !canAskAgain
            viewModel.setCameraError(
                if (isPermissionPermanentlyDenied) {
                    "Camera permission is disabled in system settings. Tap Enable Camera to open App Settings, or use the simulation bench."
                } else {
                    "Camera access declined. Tap Enable Camera to try again or allow permission in Settings."
                }
            )
        } else {
            isPermissionPermanentlyDenied = false
            viewModel.setCameraError(null)
            viewModel.setUseSimInTrack(false)
        }
    }

    var retryCameraKey by remember { mutableIntStateOf(0) }
    var isCameraReady by remember { mutableStateOf(false) }
    var hasTorchUnit by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var sensorFpsCap by remember { mutableIntStateOf(30) }

    val activeFrame: GestureFrameOutput? = if (uiState.useSimInTrack) {
        uiState.latestSimFrame
    } else {
        uiState.latestCameraFrame
    }

    var showBanner by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.lastBannerTimestampMs) {
        if (uiState.lastBannerTimestampMs > 0L) {
            showBanner = true
            delay(1600L)
            showBanner = false
        }
    }

    // Expanding ripple animation triggered whenever an Air Pointer click fires
    val clickRipple = remember { Animatable(0f) }
    LaunchedEffect(uiState.clickRippleCounter) {
        if (uiState.clickRippleCounter > 0) {
            clickRipple.snapTo(0.01f)
            clickRipple.animateTo(1f, animationSpec = tween(durationMillis = 360))
            clickRipple.snapTo(0f)
        }
    }

    // Turn off torch cleanly when switching to front camera or SIM
    LaunchedEffect(uiState.config.useFrontCamera, uiState.useSimInTrack) {
        if (uiState.config.useFrontCamera || uiState.useSimInTrack) {
            torchEnabled = false
            viewModel.syncTorchState(false)
            runCatching { boundCamera?.cameraControl?.enableTorch(false) }
        }
    }

    // Allow TOGGLE_FLASHLIGHT gesture action to control CameraX torch when rear camera is bound
    DisposableEffect(boundCamera, hasTorchUnit, uiState.useSimInTrack) {
        val cam = boundCamera
        if (!uiState.useSimInTrack && hasTorchUnit && cam != null) {
            viewModel.registerTorchHandler { enable ->
                val ok = runCatching { cam.cameraControl.enableTorch(enable) }.isSuccess
                if (ok) {
                    torchEnabled = enable
                }
                ok
            }
        } else {
            viewModel.registerTorchHandler(null)
        }
        onDispose { viewModel.registerTorchHandler(null) }
    }

    val latestOffsetX by rememberUpdatedState(uiState.simControls.palmOffsetX)
    val latestOffsetY by rememberUpdatedState(uiState.simControls.palmOffsetY)

    val viewportContent: @Composable (Modifier) -> Unit = { vpModifier ->
        Column(modifier = vpModifier.background(ObsidianBg)) {
            // Minimal pro-monitor top status bar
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
                    val statusLabel = when {
                        uiState.useSimInTrack -> "SIM"
                        !hasCameraPermission -> "NO PERM"
                        uiState.cameraError != null -> "ERROR"
                        !isCameraReady -> "INIT"
                        else -> "CV · ${uiState.activeDelegate} · ${sensorFpsCap}Hz"
                    }
                    val statusColor = when {
                        uiState.useSimInTrack -> StatusWarn
                        !hasCameraPermission || !isCameraReady -> StatusWarn
                        uiState.cameraError != null -> StatusAlert
                        else -> StatusOk
                    }
                    StatusPill(text = statusLabel, color = statusColor)

                    // Armed tally-light button (calls emergencyPause when armed to clear latches & torch)
                    Surface(
                        onClick = {
                            if (uiState.config.isArmed) {
                                torchEnabled = false
                                viewModel.emergencyPause()
                            } else {
                                viewModel.updateConfig { it.copy(isArmed = true) }
                            }
                        },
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
                                contentDescription = stringResource(R.string.cd_switch_source),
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
                    IconButton(
                        onClick = { viewModel.updateConfig { it.copy(activeZoneEnabled = !it.activeZoneEnabled) } },
                        modifier = Modifier.testTag("active_zone_toggle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CropFree,
                            contentDescription = "Toggle Spatial Active Zone gate",
                            tint = if (uiState.config.activeZoneEnabled) StatusOk else TextMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier.testTag("pip_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = stringResource(R.string.cd_enter_pip),
                            tint = TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    if (!uiState.useSimInTrack && hasCameraPermission && !uiState.config.useFrontCamera && hasTorchUnit) {
                        IconButton(
                            onClick = {
                                val next = !torchEnabled
                                val cam = boundCamera ?: return@IconButton
                                val ok = runCatching { cam.cameraControl.enableTorch(next) }.isSuccess
                                if (ok) {
                                    torchEnabled = next
                                    viewModel.syncTorchState(next)
                                }
                            },
                            modifier = Modifier.testTag("torch_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = stringResource(R.string.cd_toggle_torch),
                                tint = if (torchEnabled) StatusWarn else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (!uiState.useSimInTrack && hasCameraPermission) {
                        IconButton(
                            onClick = {
                                viewModel.resetCameraTracker()
                                viewModel.updateConfig { it.copy(useFrontCamera = !it.useFrontCamera) }
                            },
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
                            val liveControlActive = uiState.config.isArmed &&
                                uiState.config.commandsEnabled &&
                                activeFrame?.isInActiveZone == true &&
                                (uiState.config.controlMode == ControlMode.VOLUME || uiState.config.controlMode == ControlMode.BRIGHTNESS) &&
                                (activeFrame.isPinchLatched || uiState.isPalmHeightVolumeActive || uiState.isSpanControlActive)
                            val liveControlLabel = when {
                                !liveControlActive -> null
                                uiState.isSpanControlActive && uiState.config.controlMode == ControlMode.VOLUME -> "SPAN V"
                                uiState.isSpanControlActive && uiState.config.controlMode == ControlMode.BRIGHTNESS -> "SPAN B"
                                uiState.config.controlMode == ControlMode.VOLUME -> "VOL"
                                else -> "BRT"
                            }
                            val liveControlPct = when {
                                !liveControlActive -> null
                                uiState.config.controlMode == ControlMode.VOLUME -> uiState.systemSnapshot.volumePercent
                                else -> uiState.systemSnapshot.brightnessPercent
                            }
                            HandSkeletonCanvas(
                                frame = uiState.latestSimFrame,
                                frameDimensions = uiState.frameDimensions,
                                useFillCenterCrop = false,
                                showSkeleton = uiState.config.showSkeleton,
                                showBoundingBox = uiState.config.showBoundingBox,
                                showLandmarkIndices = uiState.config.showLandmarkIndices,
                                showRawGhost = uiState.simControls.showRawOverlay,
                                showGridBackdrop = true,
                                activeZoneEnabled = uiState.config.activeZoneEnabled,
                                activeZoneLeft = uiState.config.activeZoneLeft,
                                activeZoneTop = uiState.config.activeZoneTop,
                                activeZoneRight = uiState.config.activeZoneRight,
                                activeZoneBottom = uiState.config.activeZoneBottom,
                                showAirPointer = uiState.config.controlMode == ControlMode.CURSOR && !uiState.config.globalIndexPointerEnabled && activeFrame?.metrics != null,
                                cursorX = uiState.systemSnapshot.cursorX,
                                cursorY = uiState.systemSnapshot.cursorY,
                                isPointerClicking = activeFrame?.isPinchLatched == true,
                                clickRippleProgress = clickRipple.value,
                                activeControlLabel = liveControlLabel,
                                activeControlPercent = liveControlPct,
                                airTargets = if (uiState.config.controlMode == ControlMode.CURSOR && !uiState.config.globalIndexPointerEnabled && uiState.config.isArmed && uiState.config.commandsEnabled) GestureViewModel.AIR_POINTER_TARGETS else emptyList(),
                                hoveredAirTargetIndex = uiState.hoveredAirTargetIndex,
                                airTargetDwellProgress = uiState.airTargetDwellProgress,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    hasCameraPermission -> {
                        CameraHandPreview(
                            useFrontCamera = uiState.config.useFrontCamera,
                            mirrorPreview = uiState.config.mirrorPreview,
                            detectionConfidence = uiState.config.detectionConfidence,
                            trackingConfidence = uiState.config.trackingConfidence,
                            retryKey = retryCameraKey,
                            onDetection = viewModel::onCameraDetection,
                            onNoHand = viewModel::onCameraNoHand,
                            onDelegateReady = viewModel::setActiveDelegate,
                            onCameraReadyChanged = { ready, cam, hasFlash ->
                                isCameraReady = ready
                                boundCamera = cam
                                hasTorchUnit = hasFlash
                            },
                            onError = viewModel::setCameraError,
                            onResetTracker = viewModel::resetCameraTracker,
                            onFpsCapNegotiated = { cap -> sensorFpsCap = cap },
                            modifier = Modifier.fillMaxSize()
                        )
                        val liveControlActive = uiState.config.isArmed &&
                            uiState.config.commandsEnabled &&
                            activeFrame?.isInActiveZone == true &&
                            (uiState.config.controlMode == ControlMode.VOLUME || uiState.config.controlMode == ControlMode.BRIGHTNESS) &&
                            (activeFrame.isPinchLatched || uiState.isPalmHeightVolumeActive || uiState.isSpanControlActive)
                        val liveControlLabel = when {
                            !liveControlActive -> null
                            uiState.isSpanControlActive && uiState.config.controlMode == ControlMode.VOLUME -> "SPAN V"
                            uiState.isSpanControlActive && uiState.config.controlMode == ControlMode.BRIGHTNESS -> "SPAN B"
                            uiState.config.controlMode == ControlMode.VOLUME -> "VOL"
                            else -> "BRT"
                        }
                        val liveControlPct = when {
                            !liveControlActive -> null
                            uiState.config.controlMode == ControlMode.VOLUME -> uiState.systemSnapshot.volumePercent
                            else -> uiState.systemSnapshot.brightnessPercent
                        }
                        HandSkeletonCanvas(
                            frame = uiState.latestCameraFrame,
                            frameDimensions = uiState.frameDimensions,
                            useFillCenterCrop = true,
                            showSkeleton = uiState.config.showSkeleton,
                            showBoundingBox = uiState.config.showBoundingBox,
                            showLandmarkIndices = uiState.config.showLandmarkIndices,
                            showRawGhost = false,
                            activeZoneEnabled = uiState.config.activeZoneEnabled,
                            activeZoneLeft = uiState.config.activeZoneLeft,
                            activeZoneTop = uiState.config.activeZoneTop,
                            activeZoneRight = uiState.config.activeZoneRight,
                            activeZoneBottom = uiState.config.activeZoneBottom,
                            showAirPointer = uiState.config.controlMode == ControlMode.CURSOR && !uiState.config.globalIndexPointerEnabled && activeFrame?.metrics != null,
                            cursorX = uiState.systemSnapshot.cursorX,
                            cursorY = uiState.systemSnapshot.cursorY,
                            isPointerClicking = activeFrame?.isPinchLatched == true,
                            clickRippleProgress = clickRipple.value,
                            activeControlLabel = liveControlLabel,
                            activeControlPercent = liveControlPct,
                            airTargets = if (uiState.config.controlMode == ControlMode.CURSOR && !uiState.config.globalIndexPointerEnabled && uiState.config.isArmed && uiState.config.commandsEnabled) GestureViewModel.AIR_POINTER_TARGETS else emptyList(),
                            hoveredAirTargetIndex = uiState.hoveredAirTargetIndex,
                            airTargetDwellProgress = uiState.airTargetDwellProgress,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Startup indicator while camera & CV model initialize off main thread
                        if (!isCameraReady && uiState.cameraError == null) {
                            Surface(
                                color = Color(0xD90D0D0F),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = SignalAccent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Starting camera & CV model...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }

                        // Visible runtime camera / MediaPipe error card with working Retry + SIM fallback
                        if (uiState.cameraError != null) {
                            CameraRuntimeErrorOverlay(
                                errorMessage = uiState.cameraError,
                                onRetry = {
                                    viewModel.setCameraError(null)
                                    viewModel.resetCameraTracker()
                                    retryCameraKey += 1
                                },
                                onSwitchToSim = { viewModel.setUseSimInTrack(true) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Non-intrusive framing guide hint when camera is live with no hand detected
                        if (isCameraReady && uiState.cameraError == null && uiState.latestCameraFrame?.metrics == null) {
                            Surface(
                                color = Color(0xCC0D0D0F),
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.camera_framing_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    else -> {
                        CameraPermissionEmptyState(
                            errorMessage = uiState.cameraError,
                            onEnableCamera = {
                                if (isPermissionPermanentlyDenied) {
                                    openAppSettings(context)
                                } else {
                                    runCatching {
                                        permissionLauncher.launch(Manifest.permission.CAMERA)
                                    }.onFailure {
                                        isPermissionPermanentlyDenied = true
                                        viewModel.setCameraError(
                                            "Could not open the camera permission prompt. Tap Enable Camera to open App Settings."
                                        )
                                        openAppSettings(context)
                                    }
                                }
                            },
                            onUseSimulation = { viewModel.setUseSimInTrack(true) },
                            onOpenLab = onNavigateToLab,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Docked vertical Pinch Meter gauge on right edge of viewport
                if (uiState.useSimInTrack || hasCameraPermission) {
                    PinchMeterGauge(
                        pinchRatio = activeFrame?.metrics?.pinchRatio,
                        engageThreshold = uiState.config.pinchEngageThreshold,
                        releaseThreshold = uiState.config.pinchReleaseThreshold,
                        isLatched = activeFrame?.isPinchLatched == true,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp)
                            .height(168.dp)
                    )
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

            // Hairline-divided hardware telemetry bar
            if (uiState.config.showTelemetryHud) {
                HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlateSurface)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TelemetryReadout("FPS", activeFrame?.let { if (it.fps > 0f) "${it.fps.toInt()}" else "--" } ?: "--", modifier = Modifier.weight(1f))
                    TelemetryReadout("LATENCY", activeFrame?.let { if (it.inferenceLatencyMs > 0f) "${"%.1f".format(it.inferenceLatencyMs)}ms" else "--" } ?: "--", modifier = Modifier.weight(1.2f))
                    TelemetryReadout(
                        "HAND",
                        when {
                            (activeFrame?.handCount ?: 0) >= 2 -> "L+R"
                            activeFrame != null -> activeFrame.handedness.uppercase().take(1)
                            else -> "-"
                        },
                        valueColor = if ((activeFrame?.handCount ?: 0) >= 2) StatusOk else TextPrimary,
                        modifier = Modifier.weight(0.9f)
                    )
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
            val statusBannerText = if (showBanner && uiState.lastBannerMessage.isNotBlank()) {
                uiState.lastBannerMessage
            } else {
                null
            }
            TrackControlDeck(
                uiState = uiState,
                activeFrame = activeFrame,
                statusBannerText = statusBannerText,
                viewModel = viewModel,
                onNavigateToMap = onNavigateToMap,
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
            val statusBannerText = if (showBanner && uiState.lastBannerMessage.isNotBlank()) {
                uiState.lastBannerMessage
            } else {
                null
            }
            TrackControlDeck(
                uiState = uiState,
                activeFrame = activeFrame,
                statusBannerText = statusBannerText,
                viewModel = viewModel,
                onNavigateToMap = onNavigateToMap,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun TrackControlDeck(
    uiState: AirGestureUiState,
    activeFrame: GestureFrameOutput?,
    statusBannerText: String?,
    viewModel: GestureViewModel,
    onNavigateToMap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeGesture = activeFrame?.stableGesture ?: GestureType.NONE
    val activeMappedAction = uiState.config.mappings[activeGesture] ?: SystemAction.NONE
    val isLiveAction = activeGesture != GestureType.NONE && activeMappedAction != SystemAction.NONE

    Column(
        modifier = modifier
            .background(SlateSurface)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Studio two-column readout: Detected Gesture → Live Mapped Command
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = activeFrame?.stableGesture?.displayName ?: "No Hand Detected",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitleText = statusBannerText ?: activeFrame?.metrics?.let {
                    "Mask ${it.extendedMask} · Pinch ${"%.2f".format(it.pinchRatio)} · Roll ${"%.0f".format(it.wristRollDeg)}°"
                } ?: "Present hand in frame or switch to SIM"
                val subtitleColor = when {
                    statusBannerText == null -> TextMuted
                    statusBannerText.contains("Disarmed", ignoreCase = true) ||
                        statusBannerText.contains("View Only", ignoreCase = true) ||
                        statusBannerText.contains("STANDBY", ignoreCase = true) ||
                        statusBannerText.contains("→ OFF", ignoreCase = true) -> StatusWarn
                    else -> SignalAccent
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (statusBannerText != null) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if ((activeFrame?.cooldownRemainingMs ?: 0L) > 0L) {
                Surface(
                    color = StatusWarn.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, StatusWarn.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = "LOCK ${activeFrame?.cooldownRemainingMs}ms",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = StatusWarn,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            } else {
                val commandsOn = uiState.config.commandsEnabled
                Surface(
                    color = when {
                        !commandsOn -> StatusWarn.copy(alpha = 0.14f)
                        isLiveAction -> SignalAccent.copy(alpha = 0.16f)
                        else -> ObsidianBg
                    },
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(
                        1.dp,
                        when {
                            !commandsOn -> StatusWarn
                            isLiveAction -> SignalAccent
                            else -> HairlineBorder
                        }
                    ),
                    modifier = Modifier.testTag("live_mapped_action_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !commandsOn -> StatusWarn
                                        isLiveAction -> SignalAccent
                                        else -> TextMuted
                                    }
                                )
                        )
                        Text(
                            text = when {
                                !commandsOn -> "PREVIEW"
                                activeGesture == GestureType.NONE -> "READY"
                                else -> "→ ${activeMappedAction.shortCode}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = when {
                                !commandsOn -> StatusWarn
                                isLiveAction -> TextPrimary
                                else -> TextMuted
                            }
                        )
                    }
                }
            }
        }

        StateMachineStepper(
            activeState = activeFrame?.engineState ?: EngineState.IDLE,
            retractionLockMs = activeFrame?.retractionLockRemainingMs ?: 0L
        )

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
                            text = when (mode) {
                                ControlMode.MEDIA -> "SOUND"
                                ControlMode.VOLUME -> "VOLUME"
                                ControlMode.BRIGHTNESS -> "BRIGHT"
                                ControlMode.CURSOR -> "POINTER"
                            },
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                                text = if (snap.isMuted) "Muted" else if (snap.isPlaying) "Playing" else "Paused",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (snap.isMuted) StatusAlert else if (snap.isPlaying) StatusOk else TextMuted
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.manualExecute(SystemAction.OPEN_MUSIC_APP) },
                                modifier = Modifier.testTag("open_music_app_button")
                            ) {
                                Icon(Icons.Rounded.LibraryMusic, "Open Music App", tint = TextSecondary, modifier = Modifier.size(20.dp))
                            }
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
                            IconButton(
                                onClick = { viewModel.manualExecute(SystemAction.MEDIA_STOP) },
                                modifier = Modifier.testTag("media_stop_button")
                            ) {
                                Icon(Icons.Rounded.Stop, "Stop and close media", tint = TextSecondary, modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = { viewModel.manualExecute(SystemAction.TOGGLE_MUTE) },
                                modifier = Modifier.testTag("media_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (snap.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = stringResource(R.string.cd_mute_toggle),
                                    tint = if (snap.isMuted) StatusAlert else TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Palm play/pause · Swipe ←/→ track · Fist mute",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = {
                                viewModel.updateMapping(GestureType.HAND_EXPAND, SystemAction.OPEN_MUSIC_APP)
                                viewModel.updateMapping(GestureType.HAND_CONTRACT, SystemAction.MEDIA_STOP)
                            },
                            color = ObsidianBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.height(48.dp).testTag("bind_expand_media_button")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = "EXPD/CNTR→MEDIA",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = SignalAccent
                                )
                            }
                        }
                    }
                }
            }

            ControlMode.VOLUME -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Thumb–Index span · Hand ↑/↓ · Fist mute",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = {
                                viewModel.updateConfig { it.copy(palmHeightVolumeEnabled = !it.palmHeightVolumeEnabled) }
                            },
                            color = if (uiState.config.palmHeightVolumeEnabled) SignalAccent.copy(alpha = 0.16f) else ObsidianBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.config.palmHeightVolumeEnabled) SignalAccent else HairlineBorder
                            ),
                            modifier = Modifier.height(48.dp).testTag("toggle_palm_height_volume_button")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = if (uiState.config.palmHeightVolumeEnabled) "UP/DN ON" else "UP/DN OFF",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (uiState.config.palmHeightVolumeEnabled) TextPrimary else TextMuted
                                )
                            }
                        }
                    }
                }
            }

            ControlMode.BRIGHTNESS -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.manualExecute(SystemAction.BRIGHTNESS_DOWN) },
                            modifier = Modifier.testTag("brightness_down_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BrightnessLow,
                                contentDescription = "Decrease brightness 15%",
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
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
                        IconButton(
                            onClick = { viewModel.manualExecute(SystemAction.BRIGHTNESS_UP) },
                            modifier = Modifier.testTag("brightness_up_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BrightnessHigh,
                                contentDescription = "Increase brightness 15%",
                                tint = SignalAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "${snap.brightnessPercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            modifier = Modifier.width(44.dp).padding(end = 6.dp),
                            textAlign = TextAlign.End
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Thumb–Index span · Pinch ↑/↓ · 3-finger +15%",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = {
                                viewModel.updateMapping(GestureType.HAND_EXPAND, SystemAction.BRIGHTNESS_UP)
                                viewModel.updateMapping(GestureType.HAND_CONTRACT, SystemAction.BRIGHTNESS_DOWN)
                            },
                            color = ObsidianBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.height(48.dp).testTag("bind_expand_brightness_button")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = "EXPD/CNTR→BRT",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = SignalAccent
                                )
                            }
                        }
                    }
                }
            }

            ControlMode.CURSOR -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                Icons.Rounded.CenterFocusStrong,
                                contentDescription = stringResource(R.string.cd_air_cursor),
                                tint = if (activeFrame?.isPinchLatched == true) SignalAccent else StatusOk,
                                modifier = Modifier.size(18.dp)
                            )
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.manualExecute(SystemAction.SCROLL_UP) },
                                shape = RoundedCornerShape(4.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("cursor_scroll_up_button")
                            ) {
                                Text("↑", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = TextSecondary)
                            }
                            OutlinedButton(
                                onClick = { viewModel.manualExecute(SystemAction.SCROLL_DOWN) },
                                shape = RoundedCornerShape(4.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                border = BorderStroke(1.dp, HairlineBorder),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("cursor_scroll_down_button")
                            ) {
                                Text("↓", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = TextSecondary)
                            }
                            OutlinedButton(
                                onClick = { viewModel.manualExecute(SystemAction.CURSOR_CLICK) },
                                shape = RoundedCornerShape(4.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                border = BorderStroke(1.dp, SignalAccent.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("cursor_click_test_button")
                            ) {
                                Text("CLICK", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                viewModel.updateConfig {
                                    it.copy(globalIndexPointerEnabled = !it.globalIndexPointerEnabled)
                                }
                            },
                            color = if (uiState.config.globalIndexPointerEnabled) StatusOk.copy(alpha = 0.16f) else ObsidianBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.config.globalIndexPointerEnabled) StatusOk else HairlineBorder
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("toggle_global_index_pointer_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (uiState.config.globalIndexPointerEnabled) "IDX PTR: ON" else "IDX PTR: OFF",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (uiState.config.globalIndexPointerEnabled) StatusOk else TextSecondary
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                viewModel.updateConfig {
                                    it.copy(pointerDwellClickEnabled = !it.pointerDwellClickEnabled)
                                }
                            },
                            color = if (uiState.config.pointerDwellClickEnabled) SignalAccent.copy(alpha = 0.16f) else ObsidianBg,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.config.pointerDwellClickEnabled) SignalAccent else HairlineBorder
                            ),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("toggle_pointer_dwell_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (uiState.config.pointerDwellClickEnabled) "DWELL: 750ms" else "DWELL: OFF",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (uiState.config.pointerDwellClickEnabled) TextPrimary else TextMuted
                                )
                            }
                        }
                    }
                    Text(
                        text = if (uiState.config.globalIndexPointerEnabled) {
                            "Point index finger at ANY button · Hold steady or pinch to click"
                        } else {
                            "Aim at PREV/PLAY/NEXT/MUTE/VOL+/BRT+ or enable IDX PTR above"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
        }
        // Live Action Map Command Console — dynamically synced to user's Action Map
        val mappedEntries = remember(uiState.config.mappings) {
            GestureType.mappableGestures.mapNotNull { g ->
                val act = uiState.config.mappings[g] ?: SystemAction.NONE
                if (act == SystemAction.NONE) null else g to act
            }
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "auto_hands_free") {
                val isAutoOn = uiState.config.isArmed &&
                    uiState.config.commandsEnabled &&
                    uiState.config.globalIndexPointerEnabled &&
                    uiState.config.pointerDwellClickEnabled &&
                    !uiState.config.autoSleepEnabled
                Surface(
                    onClick = { viewModel.toggleFullHandsFreeAutomation() },
                    color = if (isAutoOn) StatusOk.copy(alpha = 0.18f) else ObsidianBg,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isAutoOn) StatusOk else SignalAccent.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("auto_hands_free_button")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = if (isAutoOn) "AUTO ON" else "AUTO OFF",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isAutoOn) StatusOk else SignalAccent
                        )
                        Text(
                            text = "FULL CTRL",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = TextPrimary
                        )
                    }
                }
            }
            item(key = "commands_toggle") {
                val isCmdOn = uiState.config.commandsEnabled
                Surface(
                    onClick = { viewModel.setCommandsEnabled(!isCmdOn) },
                    color = if (isCmdOn) StatusOk.copy(alpha = 0.18f) else StatusWarn.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isCmdOn) StatusOk else StatusWarn
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("commands_toggle_button")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = if (isCmdOn) "CMD ON" else "CMD OFF",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isCmdOn) StatusOk else StatusWarn
                        )
                        Text(
                            text = if (isCmdOn) "EXECUTE" else "VIEW ONLY",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (isCmdOn) TextPrimary else TextSecondary
                        )
                    }
                }
            }
            items(mappedEntries, key = { it.first.name }) { (gesture, action) ->
                val isCurrent = gesture == activeGesture
                Surface(
                    onClick = { viewModel.triggerQuickTestAction(gesture) },
                    color = if (isCurrent) SignalAccent.copy(alpha = 0.16f) else ObsidianBg,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isCurrent) SignalAccent else HairlineBorder
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("live_cmd_${gesture.name.lowercase()}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = gesture.shortLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isCurrent) SignalAccent else TextMuted
                        )
                        Text(
                            text = action.shortCode,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (isCurrent) TextPrimary else TextSecondary
                        )
                    }
                }
            }
            item {
                Surface(
                    onClick = onNavigateToMap,
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("track_edit_map_button")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = "MAP",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary
                        )
                        Text(
                            text = "EDIT",
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraRuntimeErrorOverlay(
    errorMessage: String,
    onRetry: () -> Unit,
    onSwitchToSim: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color(0xE60D0D0F))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SlateSurface)
                .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(StatusAlert)
                )
                Text(
                    text = "CAMERA TRACKER ERROR",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = StatusAlert
                )
            }
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SignalAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("retry_camera_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.camera_retry), fontWeight = FontWeight.Medium)
            }
            OutlinedButton(
                onClick = onSwitchToSim,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("error_switch_sim_button")
            ) {
                Text(stringResource(R.string.camera_use_sim), color = TextPrimary)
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
                text = errorMessage ?: stringResource(R.string.permission_body),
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
                Text(stringResource(R.string.camera_use_sim), color = TextPrimary)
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
    mirrorPreview: Boolean,
    detectionConfidence: Float,
    trackingConfidence: Float,
    retryKey: Int,
    onDetection: (RawHandDetection) -> Unit,
    onNoHand: (EmptyFrameTelemetry) -> Unit,
    onDelegateReady: (String) -> Unit,
    onCameraReadyChanged: (ready: Boolean, camera: Camera?, hasFlash: Boolean) -> Unit,
    onError: (String?) -> Unit,
    onResetTracker: () -> Unit,
    onFpsCapNegotiated: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    val latestOnDetection by rememberUpdatedState(onDetection)
    val latestOnNoHand by rememberUpdatedState(onNoHand)
    val latestOnDelegateReady by rememberUpdatedState(onDelegateReady)
    val latestOnCameraReadyChanged by rememberUpdatedState(onCameraReadyChanged)
    val latestOnError by rememberUpdatedState(onError)
    val latestMirrorPreview by rememberUpdatedState(mirrorPreview)
    val latestDetConf by rememberUpdatedState(detectionConfidence)
    val latestTrackConf by rememberUpdatedState(trackingConfidence)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
    }

    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    var trackerErrorHandler by remember { mutableStateOf<(String) -> Unit>({}) }
    val latestTrackerErrorHandler by rememberUpdatedState(trackerErrorHandler)

    val trackerEngine = remember {
        HandTrackerEngine(
            context = context,
            onResult = { latestOnDetection(it) },
            onNoHand = { latestOnNoHand(it) },
            onError = { msg -> mainExecutor.execute { latestTrackerErrorHandler(msg) } }
        )
    }

    // Update MediaPipe confidence thresholds off the UI thread whenever sliders change
    LaunchedEffect(detectionConfidence, trackingConfidence) {
        if (!analyzerExecutor.isShutdown) {
            runCatching {
                analyzerExecutor.execute {
                    trackerEngine.updateConfidenceIfNeeded(detectionConfidence, trackingConfidence)
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, useFrontCamera, mirrorPreview, retryKey) {
        var disposed = false
        var activeAnalysis: ImageAnalysis? = null
        var cameraBindError: String? = null
        var trackerInitError: String? = null

        fun publishCombinedError() {
            if (!disposed) {
                latestOnError(cameraBindError ?: trackerInitError)
            }
        }

        trackerErrorHandler = { msg ->
            if (!disposed) {
                trackerInitError = msg
                publishCombinedError()
            }
        }

        onResetTracker()
        latestOnCameraReadyChanged(false, null, false)
        publishCombinedError()

        // Initialize MediaPipe off the main thread so camera UI stays responsive
        if (!analyzerExecutor.isShutdown) {
            runCatching {
                analyzerExecutor.execute {
                    if (disposed || analyzerExecutor.isShutdown) return@execute
                    val initOk = trackerEngine.initialize(latestDetConf, latestTrackConf)
                    if (!disposed) {
                        mainExecutor.execute {
                            if (!disposed && initOk) {
                                trackerInitError = null
                                latestOnDelegateReady(trackerEngine.delegateLabel())
                                publishCombinedError()
                            }
                        }
                    }
                }
            }
        }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            if (disposed) return@Runnable
            if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return@Runnable
            try {
                val cameraProvider = cameraProviderFuture.get()
                val selector = if (useFrontCamera) {
                    when {
                        cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                        cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                        else -> null
                    }
                } else {
                    when {
                        cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                        cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> null
                    }
                }

                if (selector == null) {
                    cameraBindError = "No camera hardware detected on this device. Switch to SIM to explore gestures."
                    latestOnCameraReadyChanged(false, null, false)
                    publishCombinedError()
                    return@Runnable
                }

                val activeIsFront = selector == CameraSelector.DEFAULT_FRONT_CAMERA
                val targetRotation = context.getSystemService(DisplayManager::class.java)
                    ?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation
                    ?: previewView.display?.rotation
                    ?: Surface.ROTATION_0

                // Shared 4:3 aspect strategy on BOTH Preview and ImageAnalysis ensures pixel-exact FILL_CENTER alignment
                val sharedAspectSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()

                val analysisResSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(320, 240),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val previewMirrorMode = if (mirrorPreview) {
                    MirrorMode.MIRROR_MODE_ON_FRONT_ONLY
                } else {
                    MirrorMode.MIRROR_MODE_OFF
                }

                // Device-adaptive high-FPS Camera2 target range negotiation (up to 120 FPS where supported)
                val targetFpsRange = selectBestHardwareFpsRange(context, activeIsFront)

                fun bindWithFpsRange(fpsRange: Range<Int>?): Pair<Camera, ImageAnalysis> {
                    val previewBuilder = Preview.Builder()
                        .setResolutionSelector(sharedAspectSelector)
                        .setTargetRotation(targetRotation)
                        .setMirrorMode(previewMirrorMode)
                    if (fpsRange != null) {
                        runCatching {
                            Camera2Interop.Extender(previewBuilder)
                                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                        }
                    }
                    val preview = previewBuilder
                        .build()
                        .also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }

                    val analysisBuilder = ImageAnalysis.Builder()
                        .setResolutionSelector(analysisResSelector)
                        .setTargetRotation(targetRotation)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    if (fpsRange != null) {
                        runCatching {
                            Camera2Interop.Extender(analysisBuilder)
                                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange)
                        }
                    }
                    val analysis = analysisBuilder
                        .build()
                        .also { imageAnalysis ->
                            imageAnalysis.setAnalyzer(analyzerExecutor) { proxy ->
                                if (disposed) {
                                    proxy.close()
                                } else {
                                    trackerEngine.detectLiveFrame(
                                        imageProxy = proxy,
                                        isFrontCamera = activeIsFront,
                                        mirrorHorizontal = latestMirrorPreview
                                    )
                                }
                            }
                        }

                    cameraProvider.unbindAll()
                    return cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis) to analysis
                }

                val (camera, boundAnalysis) = if (targetFpsRange != null) {
                    try {
                        val result = bindWithFpsRange(targetFpsRange)
                        mainExecutor.execute { if (!disposed) onFpsCapNegotiated(targetFpsRange.upper) }
                        result
                    } catch (rangeError: Throwable) {
                        Log.w(
                            "CameraHandPreview",
                            "Target FPS range $targetFpsRange rejected; falling back to default range.",
                            rangeError
                        )
                        val fallback = bindWithFpsRange(null)
                        mainExecutor.execute { if (!disposed) onFpsCapNegotiated(30) }
                        fallback
                    }
                } else {
                    val result = bindWithFpsRange(null)
                    mainExecutor.execute { if (!disposed) onFpsCapNegotiated(30) }
                    result
                }

                activeAnalysis = boundAnalysis
                val hasFlash = !activeIsFront && camera.cameraInfo.hasFlashUnit()
                cameraBindError = null
                latestOnCameraReadyChanged(true, camera, hasFlash)
                publishCombinedError()
            } catch (t: Throwable) {
                Log.e("CameraHandPreview", "CameraX bind error: ${t.message}", t)
                cameraBindError = "Camera unavailable (${t.javaClass.simpleName}). Retry or switch to SIM."
                latestOnCameraReadyChanged(false, null, false)
                publishCombinedError()
            }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            disposed = true
            activeAnalysis?.clearAnalyzer()
            activeAnalysis = null
            if (cameraProviderFuture.isDone) {
                runCatching { cameraProviderFuture.get().unbindAll() }
            }
            latestOnCameraReadyChanged(false, null, false)
        }
    }

    // Declared AFTER the bind effect so CameraX unbinds & clears analyzer before shutting down executor/tracker
    DisposableEffect(Unit) {
        onDispose {
            trackerEngine.close()
            analyzerExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun openAppSettings(context: Context) {
    val openedDetails = runCatching {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess
    if (!openedDetails) {
        runCatching {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}

/**
 * Selects the highest real Camera2 target FPS range up to 120 FPS supported by this device.
 * Prefers highest ceiling <= 120 FPS, breaking ties with the highest lower bound for low latency.
 */
private fun selectBestHardwareFpsRange(context: Context, isFrontCamera: Boolean): Range<Int>? {
    return runCatching {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        val targetFacing = if (isFrontCamera) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val camId = manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetFacing
        } ?: manager.cameraIdList.firstOrNull() ?: return null

        val ranges = manager.getCameraCharacteristics(camId)
            .get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.filter { it.upper <= 120 && it.upper >= 15 }
            ?.takeIf { it.isNotEmpty() }
            ?: return null

        ranges.maxWithOrNull(compareBy<Range<Int>>({ it.upper }, { it.lower }))
    }.getOrNull()
}
