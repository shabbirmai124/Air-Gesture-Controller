package com.airgesture.controller.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.EngineStatus
import com.airgesture.controller.core.TelemetryState
import com.airgesture.controller.ui.theme.HudPalette

/**
 * Top Control Bar containing brand mark, segmented mode switcher (wide layout),
 * animated 3-color status pill, live FPS/latency telemetry, 100% Local privacy badge,
 * and Calibrate / Sandbox / Mini Mode / Preflight Help buttons.
 */
@Composable
fun TopControlBar(
    selectedMode: AppMode,
    engineStatus: EngineStatus,
    telemetry: TelemetryState,
    isWideLayout: Boolean,
    onSelectMode: (AppMode) -> Unit,
    onOpenCalibration: () -> Unit,
    onOpenSandbox: () -> Unit,
    onEnterMiniMode: () -> Unit,
    onOpenOnboarding: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        if (isWideLayout) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BrandTitleBlock()
                ModeSegmentedControl(
                    selectedMode = selectedMode,
                    onSelectMode = onSelectMode
                )
                StatusPill(status = engineStatus)
                TelemetryChip(telemetry = telemetry)
                PrivacyBadge()
                Spacer(modifier = Modifier.weight(1f))
                UtilityActionsRow(
                    onOpenCalibration = onOpenCalibration,
                    onOpenSandbox = onOpenSandbox,
                    onEnterMiniMode = onEnterMiniMode,
                    onOpenOnboarding = onOpenOnboarding
                )
            }
        } else {
            // Compact portrait phone header — mode switching lives in bottom NavigationBar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(HudPalette.CyanSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BackHand,
                            contentDescription = "AirGesture Controller",
                            tint = HudPalette.Cyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "AirGesture",
                                style = MaterialTheme.typography.titleMedium,
                                color = HudPalette.TextPrimary,
                                maxLines = 1
                            )
                            StatusPill(status = engineStatus)
                        }
                        Text(
                            text = "${telemetry.fps} FPS • ${telemetry.inferenceLatencyMs} ms • 100% Local",
                            style = MaterialTheme.typography.labelSmall,
                            color = HudPalette.TextSecondary,
                            maxLines = 1
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenCalibration,
                        modifier = Modifier.testTag("btn_calibrate")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Calibrate pinch thresholds",
                            tint = HudPalette.Cyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onEnterMiniMode,
                        modifier = Modifier.testTag("btn_mini_mode")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PictureInPictureAlt,
                            contentDescription = "Enter Mini Mode",
                            tint = HudPalette.TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onOpenOnboarding,
                        modifier = Modifier.testTag("btn_onboarding_help")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = "Preflight checklist and help",
                            tint = HudPalette.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandTitleBlock() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(HudPalette.CyanSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.BackHand,
                contentDescription = "AirGesture Controller",
                tint = HudPalette.Cyan,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Text(
                text = "AirGesture Controller",
                style = MaterialTheme.typography.titleMedium,
                color = HudPalette.TextPrimary,
                maxLines = 1
            )
            Text(
                text = "On-Device Hand HUD",
                style = MaterialTheme.typography.labelSmall,
                color = HudPalette.TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ModeSegmentedControl(
    selectedMode: AppMode,
    onSelectMode: (AppMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = HudPalette.Canvas,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            AppMode.entries.forEach { mode ->
                val isSelected = mode == selectedMode
                val itemModifier = Modifier
                    .minimumInteractiveComponentSize()
                    .height(40.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) HudPalette.CyanSoft else Color.Transparent)
                    .clickable { onSelectMode(mode) }
                    .testTag("mode_tab_${mode.name.lowercase()}")
                    .padding(horizontal = 14.dp)

                Box(
                    modifier = itemModifier,
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) HudPalette.Cyan else HudPalette.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun StatusPill(status: EngineStatus) {
    val (bg, fg) = when (status) {
        EngineStatus.SLEEPING -> HudPalette.SlateSoft to HudPalette.Slate
        EngineStatus.ARMING -> HudPalette.AmberSoft to HudPalette.Amber
        EngineStatus.ACTIVE -> HudPalette.EmeraldSoft to HudPalette.Emerald
    }
    val shouldPulse = status == EngineStatus.ACTIVE || status == EngineStatus.ARMING
    val transition = rememberInfiniteTransition(label = "status_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = if (shouldPulse) 0.45f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (status == EngineStatus.ARMING) 520 else 950),
            repeatMode = RepeatMode.Reverse
        ),
        label = "status_dot_alpha"
    )

    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.65f)),
        modifier = Modifier.testTag("engine_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(if (shouldPulse) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(fg)
            )
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TelemetryChip(telemetry: TelemetryState) {
    Surface(
        color = HudPalette.CardElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${telemetry.fps} FPS",
                style = MaterialTheme.typography.labelMedium,
                color = HudPalette.Cyan,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(12.dp)
                    .background(HudPalette.Border)
            )
            Text(
                text = "${telemetry.inferenceLatencyMs} ms",
                style = MaterialTheme.typography.labelMedium,
                color = HudPalette.TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PrivacyBadge() {
    Surface(
        color = HudPalette.EmeraldSoft,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HudPalette.Emerald.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = "100% local processing",
                tint = HudPalette.Emerald,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "100% Local",
                style = MaterialTheme.typography.labelSmall,
                color = HudPalette.Emerald,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun UtilityActionsRow(
    onOpenCalibration: () -> Unit,
    onOpenSandbox: () -> Unit,
    onEnterMiniMode: () -> Unit,
    onOpenOnboarding: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        UtilityPillButton(
            icon = Icons.Outlined.Tune,
            label = "Calibrate",
            tag = "btn_calibrate",
            onClick = onOpenCalibration
        )
        UtilityPillButton(
            icon = Icons.Outlined.PlayArrow,
            label = "Sandbox",
            tag = "btn_sandbox",
            onClick = onOpenSandbox
        )
        UtilityPillButton(
            icon = Icons.Outlined.PictureInPictureAlt,
            label = "Mini Mode",
            tag = "btn_mini_mode",
            onClick = onEnterMiniMode
        )
        IconButton(
            onClick = onOpenOnboarding,
            modifier = Modifier.testTag("btn_onboarding_help")
        ) {
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = "Preflight checklist and help",
                tint = HudPalette.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun UtilityPillButton(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        color = HudPalette.CardElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HudPalette.Border),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = HudPalette.Cyan,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = HudPalette.TextPrimary,
                maxLines = 1
            )
        }
    }
}
