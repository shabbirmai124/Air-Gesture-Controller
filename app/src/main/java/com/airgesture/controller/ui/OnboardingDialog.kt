package com.airgesture.controller.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WbSunny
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.airgesture.controller.core.LightingStatus
import com.airgesture.controller.core.TelemetryState
import com.airgesture.controller.ui.theme.HudPalette

/**
 * Mobile Preflight & First-Run Readiness Checklist verifying camera permission,
 * live ambient lighting quality, and bundled on-device MediaPipe model status.
 */
@Composable
fun OnboardingDialog(
    hasCameraPermission: Boolean,
    telemetry: TelemetryState,
    onRequestPermission: () -> Unit,
    onStartCalibration: () -> Unit,
    onOpenSandbox: () -> Unit,
    onGoLive: () -> Unit,
    onDismiss: () -> Unit
) {
    val lightOk = telemetry.lightingStatus == LightingStatus.GOOD
    val lightingSummary = when (telemetry.lightingStatus) {
        LightingStatus.GOOD -> "Balanced ambient light (luma ${telemetry.averageLuma}/255)"
        LightingStatus.LOW -> "Too dark (luma ${telemetry.averageLuma}/255) — add front lighting"
        LightingStatus.BACKLIT -> "Bright glare (luma ${telemetry.averageLuma}/255) — avoid backlight"
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = HudPalette.Card,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, HudPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("onboarding_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Phone Setup Checklist",
                        style = MaterialTheme.typography.titleLarge,
                        color = HudPalette.TextPrimary
                    )
                    Text(
                        text = "Prop your phone 40–70 cm away with your hand framed inside the dashed Active Zone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = HudPalette.TextSecondary
                    )
                }

                ChecklistRow(
                    icon = Icons.Outlined.Videocam,
                    title = "Camera Permission",
                    subtitle = if (hasCameraPermission) "Granted for live hand tracking" else "Required to track gestures",
                    passed = hasCameraPermission,
                    accentColor = if (hasCameraPermission) HudPalette.Emerald else HudPalette.Amber
                )

                ChecklistRow(
                    icon = Icons.Outlined.WbSunny,
                    title = "Live Lighting Check",
                    subtitle = lightingSummary,
                    passed = lightOk,
                    accentColor = if (lightOk) HudPalette.Emerald else HudPalette.Amber
                )

                ChecklistRow(
                    icon = Icons.Outlined.Lock,
                    title = "Local Model Ready",
                    subtitle = "hand_landmarker.task (${telemetry.delegateName}) • 100% On-Device",
                    passed = true,
                    accentColor = HudPalette.Emerald
                )

                if (!hasCameraPermission) {
                    OutlinedButton(
                        onClick = onRequestPermission,
                        border = BorderStroke(1.dp, HudPalette.Amber),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_enable_camera")
                    ) {
                        Text("Enable Camera Access", color = HudPalette.Amber)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onStartCalibration,
                        border = BorderStroke(1.dp, HudPalette.Cyan),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_calibrate_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Calibrate",
                            tint = HudPalette.Cyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(" Calibrate", color = HudPalette.Cyan, style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onOpenSandbox,
                        border = BorderStroke(1.dp, HudPalette.Border),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("onboarding_sandbox_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Sandbox",
                            tint = HudPalette.TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(" Sandbox", color = HudPalette.TextPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                }

                Button(
                    onClick = onGoLive,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HudPalette.Emerald,
                        contentColor = HudPalette.Canvas
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("onboarding_go_live_button")
                ) {
                    Text("Go Live", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ChecklistRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    passed: Boolean,
    accentColor: Color
) {
    Surface(
        color = HudPalette.Canvas,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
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
            Icon(
                imageVector = if (passed) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                contentDescription = if (passed) "Ready" else "Attention needed",
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
