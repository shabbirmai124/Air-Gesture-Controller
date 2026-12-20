package com.airgesture.controller.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.airgesture.controller.core.GestureConfig
import com.airgesture.controller.ui.theme.HudPalette

/**
 * Safety & Hardware Controls Card featuring Active Zone Gate, Open-Palm Clutch,
 * optional Local PC Companion WebSocket Bridge, front/rear camera toggle, and red-outlined Kill Switch.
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
    onToggleRemoteBridge: (Boolean) -> Unit,
    onSaveRemoteSettings: (String, String) -> Unit,
    onFlipCamera: () -> Unit,
    onToggleKillSwitch: () -> Unit,
    modifier: Modifier = Modifier
) {
    var urlDraft by remember(config.remoteBridgeUrl) { mutableStateOf(config.remoteBridgeUrl) }
    var tokenDraft by remember(config.remoteBridgeToken) { mutableStateOf(config.remoteBridgeToken) }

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
                subtitle = "Hold open palm 1s to Sleep / Active",
                checked = config.openPalmClutchEnabled,
                tag = "switch_open_palm_clutch",
                onCheckedChange = onToggleOpenPalmClutch
            )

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
        modifier = Modifier.fillMaxWidth(),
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
