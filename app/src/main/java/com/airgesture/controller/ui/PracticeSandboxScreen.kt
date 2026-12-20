package com.airgesture.controller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.airgesture.controller.core.AirGestureUiState
import com.airgesture.controller.core.GameUiState
import com.airgesture.controller.core.MediaUiState
import com.airgesture.controller.core.SlidesUiState
import com.airgesture.controller.ui.theme.HudPalette

/**
 * Safe Practice Sandbox containing:
 * 1. Mock Music Player (zero system audio disruption)
 * 2. Interactive 3-Slide Deck with live One-Euro-smoothed laser pointer overlay
 * 3. Playable 60 FPS Vector Drift Air Game canvas
 */
@Composable
fun PracticeSandboxScreen(
    uiState: AirGestureUiState,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onPrevTrack: () -> Unit,
    onToggleMute: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onNextSlide: () -> Unit,
    onPrevSlide: () -> Unit,
    onRestartGame: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("practice_sandbox_screen"),
        color = HudPalette.Canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Practice Sandbox",
                        style = MaterialTheme.typography.displaySmall,
                        color = HudPalette.TextPrimary
                    )
                    Text(
                        text = "Safe mock music, slides, and game target • Hardware audio untouched",
                        style = MaterialTheme.typography.bodySmall,
                        color = HudPalette.TextSecondary
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("sandbox_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close sandbox",
                        tint = HudPalette.TextPrimary
                    )
                }
            }

            SandboxMusicCard(
                mediaState = uiState.mediaState,
                onPlayPause = onPlayPause,
                onNextTrack = onNextTrack,
                onPrevTrack = onPrevTrack,
                onToggleMute = onToggleMute,
                onVolumeChange = onVolumeChange
            )

            SandboxSlideDeckCard(
                slidesState = uiState.slidesState,
                onPrevSlide = onPrevSlide,
                onNextSlide = onNextSlide
            )

            SandboxGameCard(
                gameState = uiState.gameState,
                onRestart = onRestartGame
            )
        }
    }
}

@Composable
private fun SandboxMusicCard(
    mediaState: MediaUiState,
    onPlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onPrevTrack: () -> Unit,
    onToggleMute: () -> Unit,
    onVolumeChange: (Int) -> Unit
) {
    val track = mediaState.tracks.getOrNull(mediaState.trackIndex)
    Surface(
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(HudPalette.CyanSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MusicNote,
                        contentDescription = "Current track",
                        tint = HudPalette.Cyan
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: "Track",
                        style = MaterialTheme.typography.titleMedium,
                        color = HudPalette.TextPrimary
                    )
                    Text(
                        text = "${track?.artist ?: "Artist"} • ${track?.durationLabel ?: "00:00"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = HudPalette.TextSecondary
                    )
                }
                Text(
                    text = if (mediaState.isPlaying) "PLAYING" else "PAUSED",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (mediaState.isPlaying) HudPalette.Emerald else HudPalette.Slate
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrevTrack) {
                    Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous track", tint = HudPalette.TextPrimary)
                }
                Button(
                    onClick = onPlayPause,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HudPalette.Cyan,
                        contentColor = HudPalette.Canvas
                    ),
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = if (mediaState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = "Play or pause"
                    )
                }
                IconButton(onClick = onNextTrack) {
                    Icon(Icons.Outlined.SkipNext, contentDescription = "Next track", tint = HudPalette.TextPrimary)
                }
                IconButton(onClick = onToggleMute) {
                    Icon(
                        imageVector = if (mediaState.isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = "Mute toggle",
                        tint = if (mediaState.isMuted) HudPalette.Amber else HudPalette.Cyan
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "VOL ${mediaState.volumePercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = HudPalette.Cyan,
                    modifier = Modifier.width(64.dp)
                )
                Slider(
                    value = mediaState.volumePercent.toFloat(),
                    onValueChange = { onVolumeChange(it.toInt()) },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = HudPalette.Cyan,
                        activeTrackColor = HudPalette.Cyan,
                        inactiveTrackColor = HudPalette.CardElevated
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun SandboxSlideDeckCard(
    slidesState: SlidesUiState,
    onPrevSlide: () -> Unit,
    onNextSlide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val slide = slidesState.slides.getOrNull(slidesState.currentSlide) ?: slidesState.slides.first()
    Surface(
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Slide Deck • ${slidesState.currentSlide + 1} / ${slidesState.totalSlides}",
                    style = MaterialTheme.typography.labelMedium,
                    color = HudPalette.Cyan
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPrevSlide,
                        enabled = slidesState.currentSlide > 0,
                        border = BorderStroke(1.dp, HudPalette.Border),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Previous slide", modifier = Modifier.size(16.dp))
                    }
                    OutlinedButton(
                        onClick = onNextSlide,
                        enabled = slidesState.currentSlide < slidesState.totalSlides - 1,
                        border = BorderStroke(1.dp, HudPalette.Border),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Next slide", modifier = Modifier.size(16.dp))
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(HudPalette.Canvas)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "0${slide.index}",
                        style = MaterialTheme.typography.labelMedium,
                        color = HudPalette.Emerald
                    )
                    Text(
                        text = slide.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = HudPalette.TextPrimary
                    )
                    Text(
                        text = slide.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = HudPalette.Cyan
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    slide.bullets.forEach { bullet ->
                        Text(
                            text = "• $bullet",
                            style = MaterialTheme.typography.bodySmall,
                            color = HudPalette.TextSecondary
                        )
                    }
                }

                if (slidesState.laserVisible) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val center = Offset(slidesState.laserX * size.width, slidesState.laserY * size.height)
                        drawCircle(
                            color = HudPalette.LaserRed.copy(alpha = 0.25f),
                            radius = 18.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = HudPalette.LaserRed,
                            radius = 6.dp.toPx(),
                            center = center
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 2.5.dp.toPx(),
                            center = center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SandboxGameCard(
    gameState: GameUiState,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = HudPalette.Card,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, HudPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Vector Drift • 60 FPS", style = MaterialTheme.typography.titleMedium, color = HudPalette.TextPrimary)
                    Text(
                        "Score ${gameState.score} • Best ${gameState.highScore} • Lives ${gameState.lives}",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudPalette.Emerald
                    )
                }
                OutlinedButton(
                    onClick = onRestart,
                    border = BorderStroke(1.dp, HudPalette.Cyan),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Restart game", tint = HudPalette.Cyan, modifier = Modifier.size(16.dp))
                    Text(" Reset", color = HudPalette.Cyan)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(HudPalette.Canvas)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Perspective HUD grid lines
                    val gridColor = HudPalette.Border.copy(alpha = 0.45f)
                    for (i in 1..4) {
                        val y = size.height * (i / 5f)
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    }
                    for (i in 1..4) {
                        val x = size.width * (i / 5f)
                        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                    }

                    // Projectiles
                    gameState.projectTiles.forEach { proj ->
                        val p = Offset(proj.x * size.width, proj.y * size.height)
                        drawLine(
                            color = HudPalette.Amber,
                            start = Offset(p.x, p.y - 10.dp.toPx()),
                            end = Offset(p.x, p.y + 8.dp.toPx()),
                            strokeWidth = 3.5.dp.toPx()
                        )
                    }

                    // Energy orbs & hazards
                    gameState.entities.forEach { entity ->
                        val center = Offset(entity.x * size.width, entity.y * size.height)
                        val r = entity.radius * size.width
                        if (entity.isEnergyOrb) {
                            drawCircle(HudPalette.Emerald.copy(alpha = 0.25f), r * 1.5f, center)
                            drawCircle(HudPalette.Emerald, r, center)
                        } else {
                            val diamond = Path().apply {
                                moveTo(center.x, center.y - r)
                                lineTo(center.x + r, center.y)
                                lineTo(center.x, center.y + r)
                                lineTo(center.x - r, center.y)
                                close()
                            }
                            drawPath(diamond, color = HudPalette.DangerSoft)
                            drawPath(diamond, color = HudPalette.Danger, style = Stroke(width = 2.dp.toPx()))
                        }
                    }

                    // Player vector craft
                    val px = gameState.playerX * size.width
                    val py = gameState.playerY * size.height
                    val shipColor = if (gameState.isBoosting) HudPalette.Emerald else HudPalette.Cyan
                    val shipPath = Path().apply {
                        moveTo(px, py - 18.dp.toPx())
                        lineTo(px + 16.dp.toPx(), py + 12.dp.toPx())
                        lineTo(px, py + 6.dp.toPx())
                        lineTo(px - 16.dp.toPx(), py + 12.dp.toPx())
                        close()
                    }
                    if (gameState.isBoosting) {
                        drawCircle(HudPalette.Emerald.copy(alpha = 0.2f), 32.dp.toPx(), Offset(px, py))
                    }
                    drawPath(shipPath, color = shipColor.copy(alpha = 0.35f))
                    drawPath(shipPath, color = shipColor, style = Stroke(width = 2.5.dp.toPx()))
                }

                if (gameState.isGameOver) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(HudPalette.Canvas.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("GAME OVER", style = MaterialTheme.typography.titleLarge, color = HudPalette.Danger)
                            Text("Pinch or tap Reset to play again", style = MaterialTheme.typography.bodySmall, color = HudPalette.TextPrimary)
                        }
                    }
                }
            }
        }
    }
}
