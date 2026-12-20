package com.airgesture.controller.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airgesture.controller.core.AppMode
import com.airgesture.controller.core.GameUiState
import com.airgesture.controller.core.MediaUiState
import com.airgesture.controller.core.SlidesUiState
import com.airgesture.controller.core.StateMachinePhase
import com.airgesture.controller.ui.theme.HudPalette

/**
 * Displays the visual 4-node progression (IDLE -> ARMED -> ACTIVE -> COOLDOWN)
 * plus live mode-specific readout: Volume % slider (Music), Slide # / Laser (Slides),
 * or Steer Axis + Score (Game).
 */
@Composable
fun StateMachineCard(
    phase: StateMachinePhase,
    mode: AppMode,
    lastTriggeredLabel: String,
    mediaState: MediaUiState,
    slidesState: SlidesUiState,
    gameState: GameUiState,
    onVolumeChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("state_machine_card"),
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "State Machine",
                    style = MaterialTheme.typography.titleMedium,
                    color = HudPalette.TextPrimary
                )
                Text(
                    text = lastTriggeredLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = HudPalette.Cyan,
                    maxLines = 1
                )
            }

            // 4-node stepper: IDLE -> ARMED -> ACTIVE -> COOLDOWN
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StateMachinePhase.entries.forEachIndexed { index, node ->
                    val isCurrent = node == phase
                    val activeColor = when (node) {
                        StateMachinePhase.IDLE -> HudPalette.Slate
                        StateMachinePhase.ARMED -> HudPalette.Amber
                        StateMachinePhase.ACTIVE -> HudPalette.Emerald
                        StateMachinePhase.COOLDOWN -> HudPalette.Cyan
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isCurrent) activeColor.copy(alpha = 0.22f) else HudPalette.Canvas
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = node.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isCurrent) activeColor else HudPalette.TextSecondary,
                            maxLines = 1
                        )
                    }
                    if (index < StateMachinePhase.entries.lastIndex) {
                        Text(
                            text = "›",
                            style = MaterialTheme.typography.labelMedium,
                            color = HudPalette.Border
                        )
                    }
                }
            }

            // Mode-specific live readout
            when (mode) {
                AppMode.MUSIC -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (mediaState.isMuted) "Volume (Muted)" else "Media Volume",
                                style = MaterialTheme.typography.bodySmall,
                                color = HudPalette.TextSecondary
                            )
                            Text(
                                text = "${mediaState.volumePercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (mediaState.isMuted) HudPalette.Amber else HudPalette.Cyan
                            )
                        }
                        Slider(
                            value = mediaState.volumePercent.toFloat(),
                            onValueChange = { onVolumeChange(it.toInt()) },
                            valueRange = 0f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = HudPalette.Cyan,
                                activeTrackColor = if (mediaState.isMuted) HudPalette.Amber else HudPalette.Cyan,
                                inactiveTrackColor = HudPalette.CardElevated
                            ),
                            modifier = Modifier.testTag("volume_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val track = mediaState.tracks.getOrNull(mediaState.trackIndex)
                            Text(
                                text = track?.title ?: "Media Track",
                                style = MaterialTheme.typography.bodySmall,
                                color = HudPalette.TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = if (mediaState.isPlaying) "PLAYING" else "PAUSED",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (mediaState.isPlaying) HudPalette.Emerald else HudPalette.Slate
                            )
                        }
                    }
                }

                AppMode.SLIDES -> {
                    Surface(
                        color = HudPalette.Canvas,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HudPalette.Border)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "SLIDE ${slidesState.currentSlide + 1} / ${slidesState.totalSlides}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HudPalette.Cyan
                                )
                                Text(
                                    text = slidesState.slides.getOrNull(slidesState.currentSlide)?.title ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HudPalette.TextPrimary,
                                    maxLines = 1
                                )
                            }
                            Surface(
                                color = if (slidesState.laserVisible) HudPalette.DangerSoft else HudPalette.SlateSoft,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (slidesState.laserVisible) "LASER ON" else "LASER OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (slidesState.laserVisible) HudPalette.LaserRed else HudPalette.Slate,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                AppMode.GAME -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Score: ${gameState.score}",
                                style = MaterialTheme.typography.labelMedium,
                                color = HudPalette.Emerald
                            )
                            Text(
                                text = "Steer: ${(gameState.steerAxis * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = HudPalette.Cyan
                            )
                            Text(
                                text = "Lives: ${gameState.lives}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (gameState.lives > 1) HudPalette.TextPrimary else HudPalette.Amber
                            )
                        }
                        LinearProgressIndicator(
                            progress = { gameState.steerAxis.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = HudPalette.Cyan,
                            trackColor = HudPalette.CardElevated
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (gameState.isActionPressed) "ACTION: FIRE" else "ACTION: READY",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (gameState.isActionPressed) HudPalette.Amber else HudPalette.TextSecondary
                            )
                            Text(
                                text = if (gameState.isBoosting) "BOOST ACTIVE" else "BOOST ${(gameState.boostCharge * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (gameState.isBoosting) HudPalette.Emerald else Color(0xFF94A3B8)
                            )
                        }
                    }
                }
            }
        }
    }
}
