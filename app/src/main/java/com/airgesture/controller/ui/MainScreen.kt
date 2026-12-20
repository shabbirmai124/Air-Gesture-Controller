package com.airgesture.controller.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.airgesture.controller.core.AirGestureUiState
import com.airgesture.controller.core.AppMode
import com.airgesture.controller.ui.components.CameraHudOverlay
import com.airgesture.controller.ui.components.ClutchSafetyCard
import com.airgesture.controller.ui.components.GestureListCard
import com.airgesture.controller.ui.components.PinchMeterGauge
import com.airgesture.controller.ui.components.StateMachineCard
import com.airgesture.controller.ui.components.StatusPill
import com.airgesture.controller.ui.components.TopControlBar
import com.airgesture.controller.ui.theme.HudPalette

/**
 * Exact AirGesture Controller dark HUD implementing responsive Tablet/Landscape (65% camera / 35% panel)
 * and Portrait Phone (top camera stage / scrollable cards) layouts, plus compact Mini Mode (PiP).
 */
@Composable
fun MainScreen(
    uiState: AirGestureUiState,
    hasCameraPermission: Boolean,
    previewViewProvider: () -> PreviewView,
    onRequestPermission: () -> Unit,
    onSelectMode: (AppMode) -> Unit,
    onOpenCalibration: () -> Unit,
    onOpenSandbox: () -> Unit,
    onEnterMiniMode: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onToggleActiveZone: (Boolean) -> Unit,
    onToggleOpenPalmClutch: (Boolean) -> Unit,
    onToggleRemoteBridge: (Boolean) -> Unit,
    onSaveRemoteSettings: (String, String) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleKillSwitch: () -> Unit,
    onCalibrationPhaseChanged: (MainViewModel.CalibrationSamplePhase) -> Unit,
    onApplyCalibration: () -> Unit,
    onResetCalibration: () -> Unit,
    onCloseCalibration: () -> Unit,
    onCloseSandbox: () -> Unit,
    onSandboxPlayPause: () -> Unit,
    onSandboxNextTrack: () -> Unit,
    onSandboxPrevTrack: () -> Unit,
    onSandboxToggleMute: () -> Unit,
    onSandboxNextSlide: () -> Unit,
    onSandboxPrevSlide: () -> Unit,
    onRestartGame: () -> Unit
) {
    if (uiState.inMiniMode) {
        MiniModeHud(
            uiState = uiState,
            hasCameraPermission = hasCameraPermission,
            previewViewProvider = previewViewProvider
        )
        return
    }

    if (uiState.sandboxOpen) {
        PracticeSandboxScreen(
            uiState = uiState,
            onClose = onCloseSandbox,
            onPlayPause = onSandboxPlayPause,
            onNextTrack = onSandboxNextTrack,
            onPrevTrack = onSandboxPrevTrack,
            onToggleMute = onSandboxToggleMute,
            onVolumeChange = onVolumeChange,
            onNextSlide = onSandboxNextSlide,
            onPrevSlide = onSandboxPrevSlide,
            onRestartGame = onRestartGame,
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
        )
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(HudPalette.Canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val isWideLayout = maxWidth >= 720.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TopControlBar(
                selectedMode = uiState.mode,
                engineStatus = uiState.engineStatus,
                telemetry = uiState.telemetry,
                isWideLayout = isWideLayout,
                onSelectMode = onSelectMode,
                onOpenCalibration = onOpenCalibration,
                onOpenSandbox = onOpenSandbox,
                onEnterMiniMode = onEnterMiniMode
            )

            uiState.telemetry.lastError?.let { errorMsg ->
                Surface(
                    color = HudPalette.DangerSoft,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HudPalette.Danger.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.labelSmall,
                        color = HudPalette.Danger,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (isWideLayout) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiveCameraStage(
                        uiState = uiState,
                        hasCameraPermission = hasCameraPermission,
                        previewViewProvider = previewViewProvider,
                        onRequestPermission = onRequestPermission,
                        modifier = Modifier
                            .weight(0.65f)
                            .fillMaxHeight()
                    )
                    Column(
                        modifier = Modifier
                            .weight(0.35f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StateMachineCard(
                            phase = uiState.phase,
                            mode = uiState.mode,
                            lastTriggeredLabel = uiState.lastTriggeredLabel,
                            mediaState = uiState.mediaState,
                            slidesState = uiState.slidesState,
                            gameState = uiState.gameState,
                            onVolumeChange = onVolumeChange
                        )
                        GestureListCard(
                            mode = uiState.mode,
                            lastTriggeredEventId = uiState.lastTriggeredEventId
                        )
                        ClutchSafetyCard(
                            config = uiState.config,
                            useFrontCamera = uiState.useFrontCamera,
                            isPausedKillSwitch = uiState.isPausedKillSwitch,
                            remoteConnected = uiState.remoteConnected,
                            remoteStatusText = uiState.remoteStatusText,
                            onToggleActiveZone = onToggleActiveZone,
                            onToggleOpenPalmClutch = onToggleOpenPalmClutch,
                            onToggleRemoteBridge = onToggleRemoteBridge,
                            onSaveRemoteSettings = onSaveRemoteSettings,
                            onFlipCamera = onFlipCamera,
                            onToggleKillSwitch = onToggleKillSwitch
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LiveCameraStage(
                        uiState = uiState,
                        hasCameraPermission = hasCameraPermission,
                        previewViewProvider = previewViewProvider,
                        onRequestPermission = onRequestPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp)
                    )
                    StateMachineCard(
                        phase = uiState.phase,
                        mode = uiState.mode,
                        lastTriggeredLabel = uiState.lastTriggeredLabel,
                        mediaState = uiState.mediaState,
                        slidesState = uiState.slidesState,
                        gameState = uiState.gameState,
                        onVolumeChange = onVolumeChange
                    )
                    if (uiState.mode == AppMode.SLIDES) {
                        SandboxSlideDeckCard(
                            slidesState = uiState.slidesState,
                            onPrevSlide = onSandboxPrevSlide,
                            onNextSlide = onSandboxNextSlide
                        )
                    } else if (uiState.mode == AppMode.GAME) {
                        SandboxGameCard(
                            gameState = uiState.gameState,
                            onRestart = onRestartGame
                        )
                    }
                    GestureListCard(
                        mode = uiState.mode,
                        lastTriggeredEventId = uiState.lastTriggeredEventId
                    )
                    ClutchSafetyCard(
                        config = uiState.config,
                        useFrontCamera = uiState.useFrontCamera,
                        isPausedKillSwitch = uiState.isPausedKillSwitch,
                        remoteConnected = uiState.remoteConnected,
                        remoteStatusText = uiState.remoteStatusText,
                        onToggleActiveZone = onToggleActiveZone,
                        onToggleOpenPalmClutch = onToggleOpenPalmClutch,
                        onToggleRemoteBridge = onToggleRemoteBridge,
                        onSaveRemoteSettings = onSaveRemoteSettings,
                        onFlipCamera = onFlipCamera,
                        onToggleKillSwitch = onToggleKillSwitch
                    )
                }
            }
        }
    }

    if (uiState.calibrationOpen) {
        CalibrationDialog(
            livePinchRatio = uiState.pinchRatio,
            engageThreshold = uiState.config.pinchEngageThreshold,
            releaseThreshold = uiState.config.pinchReleaseThreshold,
            onSamplingPhaseChanged = onCalibrationPhaseChanged,
            onApply = onApplyCalibration,
            onReset = onResetCalibration,
            onDismiss = onCloseCalibration
        )
    }
}

@Composable
private fun LiveCameraStage(
    uiState: AirGestureUiState,
    hasCameraPermission: Boolean,
    previewViewProvider: () -> PreviewView,
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inZone = uiState.features?.inActiveZone == true
    val handedness = uiState.features?.handedness ?: "No Hand"

    Surface(
        modifier = modifier.testTag("live_camera_stage"),
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(HudPalette.Canvas)
            ) {
                if (hasCameraPermission) {
                    AndroidView(
                        factory = { previewViewProvider() },
                        modifier = Modifier.fillMaxSize()
                    )

                    CameraHudOverlay(
                        observation = uiState.observation,
                        activeZone = uiState.config.activeZone,
                        inActiveZone = inZone,
                        holdProgress = uiState.holdProgress,
                        holdLabel = uiState.holdLabel,
                        laserVisible = uiState.mode == AppMode.SLIDES && uiState.slidesState.laserVisible,
                        laserX = uiState.slidesState.laserX,
                        laserY = uiState.slidesState.laserY
                    )

                    PinchMeterGauge(
                        pinchRatio = uiState.pinchRatio,
                        engageThreshold = uiState.config.pinchEngageThreshold,
                        releaseThreshold = uiState.config.pinchReleaseThreshold,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp, top = 12.dp, bottom = 12.dp)
                            .fillMaxHeight(0.84f)
                    )

                    if (uiState.isPausedKillSwitch) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(HudPalette.Canvas.copy(alpha = 0.72f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = HudPalette.DangerSoft,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, HudPalette.Danger)
                            ) {
                                Text(
                                    text = "ENGINE PAUSED — KILL SWITCH ACTIVE",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HudPalette.Danger,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                } else {
                    CameraPermissionPrompt(onRequestPermission = onRequestPermission)
                }
            }

            // Bottom camera status strip
            Surface(
                color = HudPalette.Card,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${uiState.telemetry.cameraLabel} • ${uiState.telemetry.delegateName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudPalette.TextSecondary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = handedness,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.observation != null) HudPalette.Cyan else HudPalette.Slate,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (inZone) HudPalette.Emerald else HudPalette.Slate)
                        )
                        Text(
                            text = if (inZone) "In Active Zone" else "Outside Zone",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (inZone) HudPalette.Emerald else HudPalette.Slate,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionPrompt(onRequestPermission: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(HudPalette.CyanSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Videocam,
                contentDescription = "Camera permission",
                tint = HudPalette.Cyan,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Camera Access Required",
            style = MaterialTheme.typography.titleLarge,
            color = HudPalette.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "All camera frames are processed 100% locally on your device. No video is ever uploaded or saved.",
            style = MaterialTheme.typography.bodyMedium,
            color = HudPalette.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = HudPalette.Cyan,
                    contentColor = HudPalette.Canvas
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("grant_camera_permission_button")
            ) {
                Text("Enable Camera")
            }
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                },
                border = BorderStroke(1.dp, HudPalette.Border),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = "Settings", tint = HudPalette.TextSecondary, modifier = Modifier.size(16.dp))
                Text(" Settings", color = HudPalette.TextPrimary)
            }
        }
    }
}

@Composable
private fun MiniModeHud(
    uiState: AirGestureUiState,
    hasCameraPermission: Boolean,
    previewViewProvider: () -> PreviewView
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudPalette.Canvas)
    ) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { previewViewProvider() },
                modifier = Modifier.fillMaxSize()
            )
            CameraHudOverlay(
                observation = uiState.observation,
                activeZone = uiState.config.activeZone,
                inActiveZone = uiState.features?.inActiveZone == true,
                holdProgress = uiState.holdProgress,
                holdLabel = "",
                laserVisible = false,
                laserX = 0.5f,
                laserY = 0.5f
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(status = uiState.engineStatus)
            Surface(
                color = HudPalette.Canvas.copy(alpha = 0.85f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = "${uiState.mode.label} • ${uiState.telemetry.fps} FPS",
                    style = MaterialTheme.typography.labelSmall,
                    color = HudPalette.Cyan,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
