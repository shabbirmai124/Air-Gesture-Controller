package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.GestureEventEntry
import com.example.engine.TrackingSource
import com.example.ui.AirGestureUiState
import com.example.ui.CalibrationPhase
import com.example.ui.GestureViewModel
import com.example.ui.components.StatusPill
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

@Composable
fun TuneScreen(
    uiState: AirGestureUiState,
    viewModel: GestureViewModel,
    modifier: Modifier = Modifier
) {
    val cfg = uiState.config
    val context = LocalContext.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Calibration",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Filter parameters, thresholds & telemetry log",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // 3-Step Auto-Calibration action bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SlateSurface)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Calibration",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Samples open span, pinch ratio & resting noise floor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = viewModel::startCalibration,
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SignalAccent, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("start_calibration_button")
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Calibrate", fontWeight = FontWeight.Medium)
                    }
                }
            }

            item {
                SectionCard(title = "ONE-EURO FILTER") {
                    TuneSlider(
                        label = "Min Cutoff Frequency",
                        valueText = "${"%.2f".format(cfg.oneEuroMinCutoff)} Hz",
                        value = cfg.oneEuroMinCutoff,
                        range = 0.3f..3.5f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(oneEuroMinCutoff = v) } }
                    )
                    TuneSlider(
                        label = "Speed Slope (Beta)",
                        valueText = "%.3f".format(cfg.oneEuroBeta),
                        value = cfg.oneEuroBeta,
                        range = 0.004f..0.150f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(oneEuroBeta = v) } }
                    )
                }
            }

            item {
                SectionCard(title = "HYSTERESIS & TIMING") {
                    TuneSlider(
                        label = "Pinch Engage",
                        valueText = "%.2f".format(cfg.pinchEngageThreshold),
                        value = cfg.pinchEngageThreshold,
                        range = 0.16f..0.46f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(pinchEngageThreshold = v) } }
                    )
                    TuneSlider(
                        label = "Pinch Release",
                        valueText = "%.2f".format(cfg.pinchReleaseThreshold),
                        value = cfg.pinchReleaseThreshold,
                        range = 0.28f..0.68f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(pinchReleaseThreshold = v) } }
                    )
                    TuneSlider(
                        label = "Debounce Window",
                        valueText = "${cfg.debounceFrames} frames",
                        value = cfg.debounceFrames.toFloat(),
                        range = 2f..10f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(debounceFrames = v.toInt()) } }
                    )
                    TuneSlider(
                        label = "Action Cooldown",
                        valueText = "${cfg.cooldownMs} ms",
                        value = cfg.cooldownMs.toFloat(),
                        range = 150f..1200f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(cooldownMs = v.toLong()) } }
                    )
                    TuneSlider(
                        label = "Swipe Velocity",
                        valueText = "${"%.1f".format(cfg.swipeVelocityThreshold)} w/s",
                        value = cfg.swipeVelocityThreshold,
                        range = 1.0f..4.2f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(swipeVelocityThreshold = v) } }
                    )
                }
            }

            item {
                SectionCard(title = "MEDIAPIPE CONFIDENCE") {
                    Text(
                        text = "Lower thresholds detect hands faster in dim lighting. Changes apply live.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    TuneSlider(
                        label = "Detection",
                        valueText = "${(cfg.detectionConfidence * 100).toInt()}%",
                        value = cfg.detectionConfidence,
                        range = 0.20f..0.90f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(detectionConfidence = v) } }
                    )
                    TuneSlider(
                        label = "Tracking",
                        valueText = "${(cfg.trackingConfidence * 100).toInt()}%",
                        value = cfg.trackingConfidence,
                        range = 0.20f..0.90f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(trackingConfidence = v) } }
                    )
                }
            }

            item {
                SectionCard(title = "OVERLAY & CAMERA") {
                    ToggleRow("Skeleton Overlay", cfg.showSkeleton) { v -> viewModel.updateConfig { it.copy(showSkeleton = v) } }
                    ToggleRow("Landmark Indices (0–20)", cfg.showLandmarkIndices) { v -> viewModel.updateConfig { it.copy(showLandmarkIndices = v) } }
                    ToggleRow("ROI Corner Brackets", cfg.showBoundingBox) { v -> viewModel.updateConfig { it.copy(showBoundingBox = v) } }
                    ToggleRow("Active Zone Gate (Lower-Center)", cfg.activeZoneEnabled) { v -> viewModel.updateConfig { it.copy(activeZoneEnabled = v) } }
                    ToggleRow("Index Finger Pointer (Click Any Button)", cfg.globalIndexPointerEnabled) { v -> viewModel.updateConfig { it.copy(globalIndexPointerEnabled = v) } }
                    ToggleRow("Pointer Dwell-to-Click (750ms Hold)", cfg.pointerDwellClickEnabled) { v -> viewModel.updateConfig { it.copy(pointerDwellClickEnabled = v) } }
                    TuneSlider(
                        label = "Pointer Sensitivity",
                        valueText = "${"%.2f".format(cfg.pointerSensitivity)}×",
                        value = cfg.pointerSensitivity,
                        range = 1.0f..2.2f,
                        onValueChange = { v -> viewModel.updateConfig { it.copy(pointerSensitivity = v) } }
                    )
                    ToggleRow("Hand Up/Down Volume Control", cfg.palmHeightVolumeEnabled) { v -> viewModel.updateConfig { it.copy(palmHeightVolumeEnabled = v) } }
                    ToggleRow("15s Idle Auto-Sleep", cfg.autoSleepEnabled) { v -> viewModel.updateConfig { it.copy(autoSleepEnabled = v) } }
                    ToggleRow("Telemetry Bar", cfg.showTelemetryHud) { v -> viewModel.updateConfig { it.copy(showTelemetryHud = v) } }
                    ToggleRow("Haptic Feedback", cfg.hapticsEnabled) { v -> viewModel.updateConfig { it.copy(hapticsEnabled = v) } }
                    ToggleRow("Front Camera Default", cfg.useFrontCamera) { v -> viewModel.updateConfig { it.copy(useFrontCamera = v) } }
                    ToggleRow("Mirror Front Preview & Skeleton", cfg.mirrorPreview) { v -> viewModel.updateConfig { it.copy(mirrorPreview = v) } }
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = viewModel::resetConfigToDefaults,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("restore_defaults_button")
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore Default Settings", color = TextPrimary)
                    }
                }
            }

            item {
                SectionCard(title = "SECURITY & PRIVACY") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = "On-device security verified",
                            tint = StatusOk,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "100% offline · Zero INTERNET permission · Cloud backup off",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusOk
                        )
                    }
                    Text(
                        text = "Camera frames are processed strictly in memory on this device and never recorded or transmitted. Dialer actions use ACTION_DIAL and never place calls without your tap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                    ToggleRow("Block Screenshots (FLAG_SECURE)", cfg.screenPrivacySecure) { v ->
                        viewModel.updateConfig { it.copy(screenPrivacySecure = v) }
                    }
                    OutlinedTextField(
                        value = cfg.quickDialNumber,
                        onValueChange = { raw ->
                            viewModel.updateConfig {
                                it.copy(quickDialNumber = com.example.control.SystemActionExecutor.sanitizeDialNumber(raw))
                            }
                        },
                        label = { Text("Quick-Dial Number (for Phone Dialer gesture)") },
                        placeholder = { Text("Optional digits e.g. +15550199") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_dial_input")
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EVENT LOG (${uiState.eventLog.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Row {
                        IconButton(
                            onClick = {
                                val text = uiState.eventLog.joinToString("\n") {
                                    "${it.timestampFormatted} [${it.source.name}] ${it.gesture.name} -> ${it.action.name} (${it.confidencePct}%, ${"%.1f".format(it.latencyMs)}ms) ${it.detail}"
                                }
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("AirGesture Log", text))
                            },
                            modifier = Modifier.testTag("copy_log_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, stringResource(R.string.cd_copy_log), tint = TextSecondary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = viewModel::clearEventLog,
                            modifier = Modifier.testTag("clear_log_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, stringResource(R.string.cd_clear_log), tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            if (uiState.eventLog.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(SlateSurface)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "No events logged yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            } else {
                items(uiState.eventLog.take(25), key = { it.id }) { entry ->
                    EventLogRow(entry = entry)
                }
            }
        }
    }

    val calib = uiState.calibration
    if (calib.phase != CalibrationPhase.IDLE) {
        AlertDialog(
            onDismissRequest = viewModel::cancelCalibration,
            containerColor = SlateSurface,
            shape = RoundedCornerShape(10.dp),
            title = {
                Text(
                    when (calib.phase) {
                        CalibrationPhase.OPEN_PALM -> "1 / 3 · Open Palm"
                        CalibrationPhase.PINCH_CLOSE -> "2 / 3 · Pinch Closed"
                        CalibrationPhase.REST_STABILITY -> "3 / 3 · Rest Stability"
                        CalibrationPhase.COMPLETE -> "Calibration Ready"
                        CalibrationPhase.IDLE -> ""
                    },
                    color = TextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (calib.phase == CalibrationPhase.COMPLETE) {
                        Text(
                            text = "Open ${"%.2f".format(calib.openPinchRatioAvg)} · Pinch ${"%.2f".format(calib.closedPinchRatioAvg)} · Jitter ${"%.3f".format(calib.restJitterAvg)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(ObsidianBg)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("COMPUTED VALUES", style = MaterialTheme.typography.labelSmall, color = StatusOk)
                            Text(
                                text = "Engage ${"%.2f".format(calib.recommendedEngage)}  ·  Release ${"%.2f".format(calib.recommendedRelease)}  ·  1€ ${"%.2f".format(calib.recommendedMinCutoff)} Hz",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary
                            )
                        }
                    } else {
                        Text(
                            text = when (calib.phase) {
                                CalibrationPhase.OPEN_PALM -> "Hold your hand wide open and steady."
                                CalibrationPhase.PINCH_CLOSE -> "Touch thumb and index fingertips together."
                                CalibrationPhase.REST_STABILITY -> "Hold pointer still to measure resting jitter."
                                else -> ""
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        LinearProgressIndicator(
                            progress = { calib.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = SignalAccent,
                            trackColor = ObsidianBg
                        )
                    }
                }
            },
            confirmButton = {
                if (calib.phase == CalibrationPhase.COMPLETE) {
                    Button(
                        onClick = viewModel::applyCalibrationResult,
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SignalAccent, contentColor = Color.White)
                    ) {
                        Text("Apply")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelCalibration) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        HorizontalDivider(thickness = 1.dp, color = HairlineBorder)
        content()
    }
}

@Composable
private fun TuneSlider(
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
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SignalAccent,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = SurfaceElevated,
                uncheckedBorderColor = HairlineBorder
            )
        )
    }
}

@Composable
private fun EventLogRow(entry: GestureEventEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(SlateSurface)
            .border(1.dp, HairlineBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(entry.timestampFormatted, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                StatusPill(
                    text = if (entry.source == TrackingSource.CAMERA) "CV" else "SIM",
                    color = if (entry.source == TrackingSource.CAMERA) StatusOk else StatusWarn
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "${entry.gesture.shortLabel} → ${entry.detail}",
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${entry.confidencePct}%", style = MaterialTheme.typography.labelMedium, color = StatusOk)
            Text("${"%.1f".format(entry.latencyMs)}ms", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
    }
}
