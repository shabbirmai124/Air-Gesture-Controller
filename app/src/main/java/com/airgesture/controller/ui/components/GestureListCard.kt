package com.airgesture.controller.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BackHand
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.PanToolAlt
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.GestureCatalogItem
import com.airgesture.controller.ui.theme.HudPalette

private fun gesturesForMode(mode: AppMode): List<Pair<ImageVector, GestureCatalogItem>> {
    return when (mode) {
        AppMode.MUSIC -> listOf(
            Icons.Outlined.TouchApp to GestureCatalogItem("music_play_pause", "Pinch Tap", "4 ↔ 8", "Play / Pause"),
            Icons.AutoMirrored.Outlined.VolumeUp to GestureCatalogItem("music_volume", "Pinch + Slide Y", "4 & 8 mid", "Volume %"),
            Icons.AutoMirrored.Outlined.CompareArrows to GestureCatalogItem("music_next", "Palm Wave → / ←", "0 & 9 vx", "Next / Prev"),
            Icons.AutoMirrored.Outlined.VolumeOff to GestureCatalogItem("music_mute", "Closed Fist Hold", "800 ms", "Mute Toggle")
        )
        AppMode.SLIDES -> listOf(
            Icons.AutoMirrored.Outlined.CompareArrows to GestureCatalogItem("slides_next", "Fast Swipe → / ←", "H ≥ 2×V", "Next / Prev"),
            Icons.Outlined.FiberManualRecord to GestureCatalogItem("slides_laser", "Index Point", "8 ext.", "Laser Dot"),
            Icons.Outlined.BackHand to GestureCatalogItem("clutch_toggle", "Open Palm Hold", "1000 ms", "Clutch Toggle")
        )
        AppMode.GAME -> listOf(
            Icons.Outlined.OpenWith to GestureCatalogItem("game_steer", "Palm X Position", "Zone 9", "Steer / Move"),
            Icons.Outlined.PanToolAlt to GestureCatalogItem("game_action", "Quick Pinch", "20 ms", "Jump / Fire"),
            Icons.Outlined.Bolt to GestureCatalogItem("game_boost", "Two-Finger Flick", "8 & 12 ↑", "Boost Burst")
        )
    }
}

/**
 * Displays the active mode's gesture catalog with brief emerald highlight flashes
 * whenever a gesture triggers.
 */
@Composable
fun GestureListCard(
    mode: AppMode,
    lastTriggeredEventId: String?,
    modifier: Modifier = Modifier
) {
    val rows = gesturesForMode(mode)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("gesture_list_card"),
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Active Mode Gestures",
                    style = MaterialTheme.typography.titleMedium,
                    color = HudPalette.TextPrimary
                )
                Text(
                    text = mode.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = HudPalette.Cyan
                )
            }

            rows.forEach { (icon, item) ->
                val isHighlighted = item.eventId == lastTriggeredEventId ||
                    (item.eventId == "music_next" && lastTriggeredEventId == "music_prev") ||
                    (item.eventId == "slides_next" && lastTriggeredEventId == "slides_prev")
                val rowBg by animateColorAsState(
                    targetValue = if (isHighlighted) HudPalette.EmeraldSoft else HudPalette.Canvas,
                    animationSpec = tween(durationMillis = 220),
                    label = "gesture_row_bg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isHighlighted) HudPalette.Emerald else HudPalette.Border,
                    animationSpec = tween(durationMillis = 220),
                    label = "gesture_row_border"
                )

                Surface(
                    color = rowBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isHighlighted) HudPalette.Emerald.copy(alpha = 0.25f) else HudPalette.CardElevated
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = item.title,
                                tint = if (isHighlighted) HudPalette.Emerald else HudPalette.Cyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = HudPalette.TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = item.cue,
                                style = MaterialTheme.typography.labelSmall,
                                color = HudPalette.TextSecondary,
                                maxLines = 1
                            )
                        }
                        Text(
                            text = item.actionLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isHighlighted) HudPalette.Emerald else Color(0xFF22D3EE),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
