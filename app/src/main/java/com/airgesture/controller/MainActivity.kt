package com.airgesture.controller

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.view.PreviewView
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.airgesture.controller.camera.CameraPipeline
import com.airgesture.controller.core.MonotonicClock
import com.airgesture.controller.ui.MainScreen
import com.airgesture.controller.ui.MainViewModel
import com.airgesture.controller.ui.theme.AirGestureTheme

/**
 * Single-activity Compose host wiring edge-to-edge rendering, runtime CAMERA permission,
 * CameraX live stream lifecycle, Picture-in-Picture Mini Mode, and safe teardown.
 */
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val monotonicClock = MonotonicClock()
    private lateinit var previewView: PreviewView
    private var cameraPipeline: CameraPipeline? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }

        cameraPipeline = CameraPipeline(
            context = this,
            monotonicClock = monotonicClock,
            onFrame = { bitmap, meta -> viewModel.onCameraFrame(bitmap, meta) },
            onCameraLabel = { label -> viewModel.updateCameraLabel(label) },
            onLumaSampled = viewModel::updateAmbientLuma,
            onError = { message -> viewModel.reportError(message) }
        )

        setContent {
            AirGestureTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                var hasPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                    )
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasPermission = granted
                }

                LaunchedEffect(Unit) {
                    if (!hasPermission) {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                }

                LaunchedEffect(hasPermission, uiState.useFrontCamera) {
                    if (hasPermission) {
                        cameraPipeline?.bind(
                            lifecycleOwner = this@MainActivity,
                            previewView = previewView,
                            useFrontCamera = uiState.useFrontCamera
                        )
                    } else {
                        cameraPipeline?.unbind()
                    }
                }

                MainScreen(
                    uiState = uiState,
                    hasCameraPermission = hasPermission,
                    previewViewProvider = { previewView },
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onSelectMode = viewModel::selectMode,
                    onOpenCalibration = { viewModel.openCalibration(true) },
                    onOpenSandbox = { viewModel.openSandbox(true) },
                    onOpenOnboarding = { viewModel.openOnboarding(true) },
                    onCompleteOnboarding = viewModel::completeOnboarding,
                    onDismissOnboarding = { viewModel.openOnboarding(false) },
                    onEnterMiniMode = ::enterMiniModePiP,
                    onVolumeChange = viewModel::setManualVolume,
                    onToggleActiveZone = viewModel::setActiveZoneGate,
                    onToggleOpenPalmClutch = viewModel::setOpenPalmClutch,
                    onToggleShowSkeleton = viewModel::setShowSkeleton,
                    onToggleHaptics = viewModel::setHapticsEnabled,
                    onUpdatePinchThresholds = viewModel::updatePinchThresholds,
                    onUpdateSmoothing = viewModel::updateSmoothing,
                    onUpdateActiveZoneTop = viewModel::updateActiveZoneTop,
                    onToggleClutchManual = viewModel::toggleClutchManual,
                    onToggleRemoteBridge = viewModel::setRemoteBridgeEnabled,
                    onSaveRemoteSettings = viewModel::updateRemoteBridgeSettings,
                    onFlipCamera = viewModel::flipCamera,
                    onToggleKillSwitch = viewModel::toggleKillSwitch,
                    onCalibrationPhaseChanged = viewModel::setCalibrationSamplingPhase,
                    onApplyCalibration = viewModel::applyCalibration,
                    onResetCalibration = viewModel::resetCalibration,
                    onCloseCalibration = { viewModel.openCalibration(false) },
                    onCloseSandbox = { viewModel.openSandbox(false) },
                    onSandboxPlayPause = viewModel::sandboxPlayPause,
                    onSandboxNextTrack = viewModel::sandboxNextTrack,
                    onSandboxPrevTrack = viewModel::sandboxPrevTrack,
                    onSandboxToggleMute = viewModel::sandboxToggleMute,
                    onMediaPlayPause = viewModel::mediaPlayPause,
                    onMediaNextTrack = viewModel::mediaNextTrack,
                    onMediaPrevTrack = viewModel::mediaPrevTrack,
                    onMediaToggleMute = viewModel::mediaToggleMute,
                    onSandboxNextSlide = viewModel::sandboxNextSlide,
                    onSandboxPrevSlide = viewModel::sandboxPrevSlide,
                    onRestartGame = viewModel::restartGame
                )
            }
        }
    }

    private fun enterMiniModePiP() {
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(4, 3))
            .build()
        try {
            enterPictureInPictureMode(params)
        } catch (e: IllegalStateException) {
            viewModel.reportError("Picture-in-Picture unavailable on this device.")
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        viewModel.setMiniMode(isInPictureInPictureMode)
    }

    override fun onPause() {
        super.onPause()
        if (!isInPictureInPictureMode) {
            viewModel.onLifecyclePaused()
        }
    }

    override fun onDestroy() {
        cameraPipeline?.release()
        cameraPipeline = null
        super.onDestroy()
    }
}
