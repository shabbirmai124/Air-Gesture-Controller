package com.airgesture.controller.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.ui.theme.HudPalette
import java.util.Locale

/**
 * Safety, HUD & Tuning Controls Card featuring Active Zone Gate, Open-Palm Clutch,
 * Hand Skeleton Overlay, Haptic Feedback, expandable live gesture tuning sliders,
 * optional Local PC Companion WebSocket Bridge, front/rear camera toggle, and Kill Switch.
 */
@Composable
fun ClutchSafetyCard(
    config: GestureConfig,
    useFrontCamera: Boolean,
    isPausedKillSwitch: Boolean,
    remoteConnected: Boolean,
    remoteStatusText: String,
    onToggleActiveZone: (Boolean) -> Unit,
    onToggleOpenPalmClutch: (Boolean) -> Unit,
    onToggleShowSkeleton: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onUpdatePinchThresholds: (Float, Float) -> Unit,
    onUpdateSmoothing: (Float, Float, Float) -> Unit,
    onUpdateActiveZoneTop: (Float) -> Unit,
    onToggleRemoteBridge: (Boolean) -> Unit,
    onSaveRemoteSettings: (String, String) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleKillSwitch: () -> Unit,
    initiallyExpandTuning: Boolean = false,
    modifier: Modifier = Modifier
) {
    var urlDraft by remember(config.remoteBridgeUrl) { mutableStateOf(config.remoteBridgeUrl) }
    var tokenDraft by remember(config.remoteBridgeToken) { mutableStateOf(config.remoteBridgeToken) }
    var tuningExpanded by remember { mutableStateOf(initiallyExpandTuning) }

    // Local drag drafts keep slider dragging smooth at 60 FPS before persisting to DataStore
    var engageDraft by remember(config.pinchEngageThreshold) { mutableFloatStateOf(config.pinchEngageThreshold) }
    var releaseDraft by remember(config.pinchReleaseThreshold) { mutableFloatStateOf(config.pinchReleaseThreshold) }
    var defaultCutoffDraft by remember(config.defaultMinCutoff) { mutableFloatStateOf(config.defaultMinCutoff) }
    var pointerCutoffDraft by remember(config.pointerMinCutoff) { mutableFloatStateOf(config.pointerMinCutoff) }
    var zoneTopDraft by remember(config.activeZone.top) { mutableFloatStateOf(config.activeZone.top) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("clutch_safety_card"),
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Clutch & Safety",
                style = MaterialTheme.typography.titleMedium,
                color = HudPalette.TextPrimary
            )

            ToggleRow(
                title = "Active Zone Gate",
                subtitle = "Require hand inside dashed desk zone",
                checked = config.activeZoneGateEnabled,
                tag = "switch_active_zone",
                onCheckedChange = onToggleActiveZone
            )

            ToggleRow(
                title = "Open-Palm Clutch",
                subtitle = "Hold steady open palm 1s to Sleep / Active",
                checked = config.openPalmClutchEnabled,
                tag = "switch_open_palm_clutch",
                onCheckedChange = onToggleOpenPalmClutch
            )

            ToggleRow(
                title = "Hand Skeleton Overlay",
                subtitle = "Draw 21-point cyan landmarks on live feed",
                checked = config.showSkeleton,
                tag = "switch_show_skeleton",
                onCheckedChange = onToggleShowSkeleton
            )

            ToggleRow(
                title = "Haptic Feedback",
                subtitle = "Subtle vibration when gestures trigger",
                checked = config.hapticsEnabled,
                tag = "switch_haptics",
                onCheckedChange = onToggleHaptics
            )

            HorizontalDivider(color = HudPalette.Border)

            // Expandable Tuning & Sensitivity section
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { tuningExpanded = !tuningExpanded }
                    .testTag("toggle_tuning_section"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = "Sensitivity tuning",
                        tint = HudPalette.Cyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Gesture Tuning",
                            style = MaterialTheme.typography.bodyMedium,
                            color = HudPalette.TextPrimary
                        )
                        Text(
                            text = "Pinch, smoothing & active zone height",
                            style = MaterialTheme.typography.bodySmall,
                            color = HudPalette.TextSecondary
                        )
                    }
                }
                Icon(
                    imageVector = if (tuningExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (tuningExpanded) "Collapse tuning" else "Expand tuning",
                    tint = HudPalette.TextSecondary
                )
            }

            AnimatedVisibility(visible = tuningExpanded) {
                Surface(
                    color = HudPalette.Canvas,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HudPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TuningSliderRow(
                            label = "Pinch Engage",
                            valueText = String.format(Locale.US, "%.2f", engageDraft),
                            value = engageDraft,
                            valueRange = 0.14f..0.44f,
                            tag = "slider_pinch_engage",
                            onValueChange = { next ->
                                engageDraft = next
                                if (releaseDraft < next + 0.06f) {
                                    releaseDraft = (next + 0.06f).coerceAtMost(0.68f)
                                }
                            },
                            onValueChangeFinished = {
                                onUpdatePinchThresholds(engageDraft, releaseDraft)
                            }
                        )

                        TuningSliderRow(
                            label = "Pinch Release",
                            valueText = String.format(Locale.US, "%.2f", releaseDraft),
                            value = releaseDraft,
                            valueRange = 0.22f..0.68f,
                            tag = "slider_pinch_release",
                            onValueChange = { next ->
                                releaseDraft = next.coerceAtLeast(engageDraft + 0.06f)
                            },
                            onValueChangeFinished = {
                                onUpdatePinchThresholds(engageDraft, releaseDraft)
                            }
                        )

                        TuningSliderRow(
                            label = "Hand Smoothing",
                            valueText = String.format(Locale.US, "%.1f Hz", defaultCutoffDraft),
                            value = defaultCutoffDraft,
                            valueRange = 0.5f..3.5f,
                            tag = "slider_default_smoothing",
                            onValueChange = { defaultCutoffDraft = it },
                            onValueChangeFinished = {
                                onUpdateSmoothing(defaultCutoffDraft, pointerCutoffDraft, config.oneEuroBeta)
                            }
                        )

                        TuningSliderRow(
                            label = "Laser Smoothing",
                            valueText = String.format(Locale.US, "%.1f Hz", pointerCutoffDraft),
                            value = pointerCutoffDraft,
                            valueRange = 0.2f..2.0f,
                            tag = "slider_pointer_smoothing",
                            onValueChange = { pointerCutoffDraft = it },
                            onValueChangeFinished = {
                                onUpdateSmoothing(defaultCutoffDraft, pointerCutoffDraft, config.oneEuroBeta)
                            }
                        )

                        TuningSliderRow(
                            label = "Active Zone Top",
                            valueText = "${(zoneTopDraft * 100).toInt()}%",
                            value = zoneTopDraft,
                            valueRange = 0.18f..0.58f,
                            tag = "slider_zone_top",
                            onValueChange = { zoneTopDraft = it },
                            onValueChangeFinished = {
                                onUpdateActiveZoneTop(zoneTopDraft)
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = HudPalette.Border)

            ToggleRow(
                title = "PC Companion Bridge",
                subtitle = if (config.remoteBridgeEnabled) remoteStatusText else "Optional local WebSocket",
                checked = config.remoteBridgeEnabled,
                tag = "switch_remote_bridge",
                onCheckedChange = onToggleRemoteBridge
            )

            if (config.remoteBridgeEnabled) {
                Surface(
                    color = HudPalette.Canvas,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (remoteConnected) HudPalette.Emerald else HudPalette.Border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Wifi,
                                contentDescription = "Bridge status",
                                tint = if (remoteConnected) HudPalette.Emerald else HudPalette.Amber,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = remoteStatusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (remoteConnected) HudPalette.Emerald else HudPalette.Amber
                            )
                        }
                        OutlinedTextField(
                            value = urlDraft,
                            onValueChange = { urlDraft = it },
                            label = { Text("WebSocket URL", style = MaterialTheme.typography.labelSmall) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HudPalette.Cyan,
                                unfocusedBorderColor = HudPalette.Border,
                                focusedTextColor = HudPalette.TextPrimary,
                                unfocusedTextColor = HudPalette.TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tokenDraft,
                            onValueChange = { tokenDraft = it },
                            label = { Text("Shared Token", style = MaterialTheme.typography.labelSmall) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.labelMedium,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = HudPalette.Cyan,
                                unfocusedBorderColor = HudPalette.Border,
                                focusedTextColor = HudPalette.TextPrimary,
                                unfocusedTextColor = HudPalette.TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = { onSaveRemoteSettings(urlDraft, tokenDraft) },
                            border = BorderStroke(1.dp, HudPalette.Cyan),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Reconnect Bridge", color = HudPalette.Cyan)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onFlipCamera,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HudPalette.Border),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HudPalette.TextPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_flip_camera")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Cameraswitch,
                        contentDescription = "Flip camera",
                        tint = HudPalette.Cyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (useFrontCamera) " Front" else " Rear",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onToggleKillSwitch,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isPausedKillSwitch) HudPalette.Emerald else HudPalette.Danger
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isPausedKillSwitch) HudPalette.EmeraldSoft else HudPalette.DangerSoft,
                        contentColor = if (isPausedKillSwitch) HudPalette.Emerald else HudPalette.Danger
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_kill_switch")
                ) {
                    Icon(
                        imageVector = if (isPausedKillSwitch) Icons.Outlined.PlayCircle else Icons.Outlined.PauseCircle,
                        contentDescription = if (isPausedKillSwitch) "Resume engine" else "Pause kill switch",
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isPausedKillSwitch) " Resume" else " Kill Switch",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = HudPalette.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = HudPalette.TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = HudPalette.Canvas,
                checkedTrackColor = HudPalette.Emerald,
                uncheckedThumbColor = HudPalette.TextSecondary,
                uncheckedTrackColor = HudPalette.CardElevated
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun TuningSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    tag: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = HudPalette.TextSecondary
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = HudPalette.Cyan
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = HudPalette.Cyan,
                activeTrackColor = HudPalette.Cyan,
                inactiveTrackColor = HudPalette.CardElevated
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}
