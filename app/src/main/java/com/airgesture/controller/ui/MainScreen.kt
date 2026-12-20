package com.airgesture.controller.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.airgesture.controller.core.AirGestureUiState
import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.EngineStatus
import com.airgesture.controller.core.LightingStatus
import com.airgesture.controller.core.MediaUiState
import com.airgesture.controller.ui.components.CameraHudOverlay
import com.airgesture.controller.ui.components.ClutchSafetyCard
import com.airgesture.controller.ui.components.GestureListCard
import com.airgesture.controller.ui.components.PinchMeterGauge
import com.airgesture.controller.ui.components.StateMachineCard
import com.airgesture.controller.ui.components.StatusPill
import com.airgesture.controller.ui.components.TopControlBar
import com.airgesture.controller.ui.theme.HudPalette

private enum class MobileTab(val label: String, val icon: ImageVector) {
    MUSIC("Music", Icons.Outlined.MusicNote),
    SLIDES("Slides", Icons.Outlined.Slideshow),
    GAME("Game", Icons.Outlined.SportsEsports),
    SETTINGS("Settings", Icons.Outlined.Tune)
}

/**
 * Responsive AirGesture Controller HUD:
 * - Tablets / Landscape (>= 720.dp): 65% live camera stage / 35% telemetry & controls rail.
 * - Portrait Phones (< 720.dp): Ergonomic top camera stage with floating quick-action bar,
 *   live ambient lighting diagnostic pill, and one-thumb bottom NavigationBar (Music / Slides / Game / Settings).
 * - Picture-in-Picture: Compact MiniModeHud overlay.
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
    onOpenOnboarding: () -> Unit,
    onCompleteOnboarding: () -> Unit,
    onDismissOnboarding: () -> Unit,
    onEnterMiniMode: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onToggleActiveZone: (Boolean) -> Unit,
    onToggleOpenPalmClutch: (Boolean) -> Unit,
    onToggleShowSkeleton: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onUpdatePinchThresholds: (Float, Float) -> Unit,
    onUpdateSmoothing: (Float, Float, Float) -> Unit,
    onUpdateActiveZoneTop: (Float) -> Unit,
    onToggleClutchManual: () -> Unit,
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
    onMediaPlayPause: () -> Unit,
    onMediaNextTrack: () -> Unit,
    onMediaPrevTrack: () -> Unit,
    onMediaToggleMute: () -> Unit,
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

    var mobileTab by rememberSaveable { mutableStateOf(MobileTab.MUSIC) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(HudPalette.Canvas)
    ) {
        val isWideLayout = maxWidth >= 720.dp

        if (isWideLayout) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TopControlBar(
                    selectedMode = uiState.mode,
                    engineStatus = uiState.engineStatus,
                    telemetry = uiState.telemetry,
                    isWideLayout = true,
                    onSelectMode = onSelectMode,
                    onOpenCalibration = onOpenCalibration,
                    onOpenSandbox = onOpenSandbox,
                    onEnterMiniMode = onEnterMiniMode,
                    onOpenOnboarding = onOpenOnboarding
                )

                ErrorBanner(uiState.telemetry.lastError)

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
                        onFlipCamera = onFlipCamera,
                        onToggleClutchManual = onToggleClutchManual,
                        onToggleKillSwitch = onToggleKillSwitch,
                        showFloatingControls = true,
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
                        if (uiState.mode == AppMode.MUSIC) {
                            QuickMediaTransportCard(
                                mediaState = uiState.mediaState,
                                onPrevTrack = onMediaPrevTrack,
                                onPlayPause = onMediaPlayPause,
                                onNextTrack = onMediaNextTrack,
                                onToggleMute = onMediaToggleMute
                            )
                        } else if (uiState.mode == AppMode.SLIDES) {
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
                            onToggleShowSkeleton = onToggleShowSkeleton,
                            onToggleHaptics = onToggleHaptics,
                            onUpdatePinchThresholds = onUpdatePinchThresholds,
                            onUpdateSmoothing = onUpdateSmoothing,
                            onUpdateActiveZoneTop = onUpdateActiveZoneTop,
                            onToggleRemoteBridge = onToggleRemoteBridge,
                            onSaveRemoteSettings = onSaveRemoteSettings,
                            onFlipCamera = onFlipCamera,
                            onToggleKillSwitch = onToggleKillSwitch
                        )
                    }
                }
            }
        } else {
            // Portrait phone layout with one-thumb M3 NavigationBar
            Scaffold(
                containerColor = HudPalette.Canvas,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        containerColor = HudPalette.Card,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .testTag("mobile_bottom_nav")
                    ) {
                        MobileTab.entries.forEach { tab ->
                            val selected = mobileTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    mobileTab = tab
                                    when (tab) {
                                        MobileTab.MUSIC -> onSelectMode(AppMode.MUSIC)
                                        MobileTab.SLIDES -> onSelectMode(AppMode.SLIDES)
                                        MobileTab.GAME -> onSelectMode(AppMode.GAME)
                                        MobileTab.SETTINGS -> Unit
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = HudPalette.Cyan,
                                    selectedTextColor = HudPalette.Cyan,
                                    unselectedIconColor = HudPalette.TextSecondary,
                                    unselectedTextColor = HudPalette.TextSecondary,
                                    indicatorColor = HudPalette.CyanSoft
                                ),
                                modifier = Modifier.testTag("bottom_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TopControlBar(
                        selectedMode = uiState.mode,
                        engineStatus = uiState.engineStatus,
                        telemetry = uiState.telemetry,
                        isWideLayout = false,
                        onSelectMode = onSelectMode,
                        onOpenCalibration = onOpenCalibration,
                        onOpenSandbox = onOpenSandbox,
                        onEnterMiniMode = onEnterMiniMode,
                        onOpenOnboarding = onOpenOnboarding
                    )

                    ErrorBanner(uiState.telemetry.lastError)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (mobileTab != MobileTab.SETTINGS) {
                            LiveCameraStage(
                                uiState = uiState,
                                hasCameraPermission = hasCameraPermission,
                                previewViewProvider = previewViewProvider,
                                onRequestPermission = onRequestPermission,
                                onFlipCamera = onFlipCamera,
                                onToggleClutchManual = onToggleClutchManual,
                                onToggleKillSwitch = onToggleKillSwitch,
                                showFloatingControls = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(330.dp)
                            )

                            if (!uiState.config.onboardingCompleted) {
                                PreflightBanner(onOpenOnboarding = onOpenOnboarding)
                            }
                        }

                        when (mobileTab) {
                            MobileTab.MUSIC -> {
                                StateMachineCard(
                                    phase = uiState.phase,
                                    mode = uiState.mode,
                                    lastTriggeredLabel = uiState.lastTriggeredLabel,
                                    mediaState = uiState.mediaState,
                                    slidesState = uiState.slidesState,
                                    gameState = uiState.gameState,
                                    onVolumeChange = onVolumeChange
                                )
                                QuickMediaTransportCard(
                                    mediaState = uiState.mediaState,
                                    onPrevTrack = onMediaPrevTrack,
                                    onPlayPause = onMediaPlayPause,
                                    onNextTrack = onMediaNextTrack,
                                    onToggleMute = onMediaToggleMute
                                )
                                GestureListCard(
                                    mode = AppMode.MUSIC,
                                    lastTriggeredEventId = uiState.lastTriggeredEventId
                                )
                            }

                            MobileTab.SLIDES -> {
                                StateMachineCard(
                                    phase = uiState.phase,
                                    mode = uiState.mode,
                                    lastTriggeredLabel = uiState.lastTriggeredLabel,
                                    mediaState = uiState.mediaState,
                                    slidesState = uiState.slidesState,
                                    gameState = uiState.gameState,
                                    onVolumeChange = onVolumeChange
                                )
                                SandboxSlideDeckCard(
                                    slidesState = uiState.slidesState,
                                    onPrevSlide = onSandboxPrevSlide,
                                    onNextSlide = onSandboxNextSlide
                                )
                                GestureListCard(
                                    mode = AppMode.SLIDES,
                                    lastTriggeredEventId = uiState.lastTriggeredEventId
                                )
                            }

                            MobileTab.GAME -> {
                                StateMachineCard(
                                    phase = uiState.phase,
                                    mode = uiState.mode,
                                    lastTriggeredLabel = uiState.lastTriggeredLabel,
                                    mediaState = uiState.mediaState,
                                    slidesState = uiState.slidesState,
                                    gameState = uiState.gameState,
                                    onVolumeChange = onVolumeChange
                                )
                                SandboxGameCard(
                                    gameState = uiState.gameState,
                                    onRestart = onRestartGame
                                )
                                GestureListCard(
                                    mode = AppMode.GAME,
                                    lastTriggeredEventId = uiState.lastTriggeredEventId
                                )
                            }

                            MobileTab.SETTINGS -> {
                                MobileQuickToolsCard(
                                    telemetry = uiState.telemetry,
                                    onOpenCalibration = onOpenCalibration,
                                    onOpenSandbox = onOpenSandbox,
                                    onOpenOnboarding = onOpenOnboarding
                                )
                                ClutchSafetyCard(
                                    config = uiState.config,
                                    useFrontCamera = uiState.useFrontCamera,
                                    isPausedKillSwitch = uiState.isPausedKillSwitch,
                                    remoteConnected = uiState.remoteConnected,
                                    remoteStatusText = uiState.remoteStatusText,
                                    onToggleActiveZone = onToggleActiveZone,
                                    onToggleOpenPalmClutch = onToggleOpenPalmClutch,
                                    onToggleShowSkeleton = onToggleShowSkeleton,
                                    onToggleHaptics = onToggleHaptics,
                                    onUpdatePinchThresholds = onUpdatePinchThresholds,
                                    onUpdateSmoothing = onUpdateSmoothing,
                                    onUpdateActiveZoneTop = onUpdateActiveZoneTop,
                                    onToggleRemoteBridge = onToggleRemoteBridge,
                                    onSaveRemoteSettings = onSaveRemoteSettings,
                                    onFlipCamera = onFlipCamera,
                                    onToggleKillSwitch = onToggleKillSwitch,
                                    initiallyExpandTuning = true
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                    }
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

    if (uiState.onboardingOpen) {
        OnboardingDialog(
            hasCameraPermission = hasCameraPermission,
            telemetry = uiState.telemetry,
            onRequestPermission = onRequestPermission,
            onStartCalibration = {
                onDismissOnboarding()
                onOpenCalibration()
            },
            onOpenSandbox = {
                onDismissOnboarding()
                onOpenSandbox()
            },
            onGoLive = onCompleteOnboarding,
            onDismiss = onDismissOnboarding
        )
    }
}

@Composable
private fun ErrorBanner(errorMsg: String?) {
    errorMsg ?: return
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

@Composable
private fun PreflightBanner(onOpenOnboarding: () -> Unit) {
    Surface(
        color = HudPalette.CyanSoft,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HudPalette.Cyan.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onOpenOnboarding)
            .testTag("preflight_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = "Setup checklist",
                tint = HudPalette.Cyan,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "New to AirGesture? Run Phone Setup",
                    style = MaterialTheme.typography.labelLarge,
                    color = HudPalette.TextPrimary
                )
                Text(
                    text = "Check lighting, camera access & calibrate pinch",
                    style = MaterialTheme.typography.bodySmall,
                    color = HudPalette.TextSecondary
                )
            }
            Text(
                text = "Open",
                style = MaterialTheme.typography.labelLarge,
                color = HudPalette.Cyan
            )
        }
    }
}

@Composable
private fun QuickMediaTransportCard(
    mediaState: MediaUiState,
    onPrevTrack: () -> Unit,
    onPlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onToggleMute: () -> Unit
) {
    val track = mediaState.tracks.getOrNull(mediaState.trackIndex)
    Surface(
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_media_transport_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track?.title ?: "Audio Output",
                    style = MaterialTheme.typography.titleMedium,
                    color = HudPalette.TextPrimary,
                    maxLines = 1
                )
                Text(
                    text = if (mediaState.isMuted) "Muted • ${mediaState.volumePercent}%" else "Live Media • ${mediaState.volumePercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (mediaState.isMuted) HudPalette.Amber else HudPalette.Cyan,
                    maxLines = 1
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onPrevTrack,
                    modifier = Modifier.testTag("btn_media_prev")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = HudPalette.TextPrimary
                    )
                }
                IconButton(
                    onClick = onPlayPause,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(HudPalette.CyanSoft)
                        .testTag("btn_media_play_pause")
                ) {
                    Icon(
                        imageVector = if (mediaState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (mediaState.isPlaying) "Pause" else "Play",
                        tint = HudPalette.Cyan
                    )
                }
                IconButton(
                    onClick = onNextTrack,
                    modifier = Modifier.testTag("btn_media_next")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = "Next track",
                        tint = HudPalette.TextPrimary
                    )
                }
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.testTag("btn_media_mute")
                ) {
                    Icon(
                        imageVector = if (mediaState.isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = "Mute or unmute",
                        tint = if (mediaState.isMuted) HudPalette.Amber else HudPalette.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileQuickToolsCard(
    telemetry: com.airgesture.controller.core.TelemetryState,
    onOpenCalibration: () -> Unit,
    onOpenSandbox: () -> Unit,
    onOpenOnboarding: () -> Unit
) {
    Surface(
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Device & Quick Tools",
                    style = MaterialTheme.typography.titleMedium,
                    color = HudPalette.TextPrimary
                )
                Surface(
                    color = HudPalette.EmeraldSoft,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, HudPalette.Emerald.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "100% Local • ${telemetry.delegateName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudPalette.Emerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenCalibration,
                    border = BorderStroke(1.dp, HudPalette.Cyan),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("settings_calibrate_btn")
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = "Calibrate", tint = HudPalette.Cyan, modifier = Modifier.size(16.dp))
                    Text(" Calibrate", color = HudPalette.Cyan, style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onOpenSandbox,
                    border = BorderStroke(1.dp, HudPalette.Border),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("settings_sandbox_btn")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Sandbox", tint = HudPalette.TextPrimary, modifier = Modifier.size(16.dp))
                    Text(" Sandbox", color = HudPalette.TextPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }

            OutlinedButton(
                onClick = onOpenOnboarding,
                border = BorderStroke(1.dp, HudPalette.Border),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("settings_preflight_btn")
            ) {
                Icon(Icons.Outlined.WbSunny, contentDescription = "Preflight checklist", tint = HudPalette.Amber, modifier = Modifier.size(16.dp))
                Text(" Run Preflight Checklist (Luma ${telemetry.averageLuma}/255)", color = HudPalette.TextPrimary, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun LiveCameraStage(
    uiState: AirGestureUiState,
    hasCameraPermission: Boolean,
    previewViewProvider: () -> PreviewView,
    onRequestPermission: () -> Unit,
    onFlipCamera: () -> Unit,
    onToggleClutchManual: () -> Unit,
    onToggleKillSwitch: () -> Unit,
    showFloatingControls: Boolean,
    modifier: Modifier = Modifier
) {
    val inZone = uiState.features?.inActiveZone == true
    val handedness = uiState.features?.handedness ?: "No Hand"
    val lightingStatus = uiState.telemetry.lightingStatus
    val isAwake = uiState.engineStatus != EngineStatus.SLEEPING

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
                        laserY = uiState.slidesState.laserY,
                        showSkeleton = uiState.config.showSkeleton
                    )

                    // Live ambient lighting diagnostic pill (top-left of stage)
                    if (lightingStatus != LightingStatus.GOOD) {
                        Surface(
                            color = HudPalette.AmberSoft,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, HudPalette.Amber.copy(alpha = 0.75f)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .testTag("lighting_warning_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = lightingStatus.label,
                                    tint = HudPalette.Amber,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${lightingStatus.label} (${uiState.telemetry.averageLuma})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = HudPalette.Amber,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    PinchMeterGauge(
                        pinchRatio = uiState.pinchRatio,
                        engageThreshold = uiState.config.pinchEngageThreshold,
                        releaseThreshold = uiState.config.pinchReleaseThreshold,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp, top = 12.dp, bottom = 58.dp)
                            .fillMaxHeight(0.76f)
                    )

                    // Ergonomic floating quick-action bar inside live camera stage
                    if (showFloatingControls) {
                        Surface(
                            color = HudPalette.Canvas.copy(alpha = 0.84f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, HudPalette.Border),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 8.dp)
                                .testTag("floating_camera_controls")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = onFlipCamera,
                                    modifier = Modifier.testTag("stage_flip_camera_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Cameraswitch,
                                        contentDescription = "Flip camera",
                                        tint = HudPalette.Cyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onToggleClutchManual,
                                    enabled = !uiState.isPausedKillSwitch,
                                    modifier = Modifier.testTag("stage_clutch_toggle_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BackHand,
                                        contentDescription = if (isAwake) "Sleep gesture clutch" else "Wake gesture clutch",
                                        tint = if (isAwake) HudPalette.Emerald else HudPalette.Slate,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onToggleKillSwitch,
                                    modifier = Modifier.testTag("stage_kill_switch_btn")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isPausedKillSwitch) Icons.Outlined.PlayCircle else Icons.Outlined.PauseCircle,
                                        contentDescription = if (uiState.isPausedKillSwitch) "Resume engine" else "Pause kill switch",
                                        tint = if (uiState.isPausedKillSwitch) HudPalette.Emerald else HudPalette.Danger,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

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
                                border = BorderStroke(1.dp, HudPalette.Danger),
                                modifier = Modifier.clickable(onClick = onToggleKillSwitch)
                            ) {
                                Text(
                                    text = "PAUSED — TAP TO RESUME",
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
                        text = "${uiState.telemetry.delegateName} • Luma ${uiState.telemetry.averageLuma}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (lightingStatus == LightingStatus.GOOD) HudPalette.TextSecondary else HudPalette.Amber,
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
                            text = if (inZone) "In Zone" else "Outside",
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
                laserY = 0.5f,
                showSkeleton = uiState.config.showSkeleton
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
