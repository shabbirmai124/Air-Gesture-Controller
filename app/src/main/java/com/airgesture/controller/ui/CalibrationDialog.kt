package com.airgesture.controller.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.airgesture.controller.ui.theme.HudPalette
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Guided 5-second resting / open-palm / pinch calibration wizard that dynamically
 * tunes hysteresis thresholds and persists them to Jetpack DataStore.
 */
@Composable
fun CalibrationDialog(
    livePinchRatio: Float,
    engageThreshold: Float,
    releaseThreshold: Float,
    onSamplingPhaseChanged: (MainViewModel.CalibrationSamplePhase) -> Unit,
    onApply: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var stepIndex by remember { mutableIntStateOf(0) } // 0=Intro, 1=Open(2.5s), 2=Pinch(2.5s), 3=Done
    var elapsedTicks by remember { mutableIntStateOf(0) }

    LaunchedEffect(stepIndex) {
        when (stepIndex) {
            1 -> {
                elapsedTicks = 0
                onSamplingPhaseChanged(MainViewModel.CalibrationSamplePhase.OPEN)
                repeat(25) {
                    delay(100L)
                    elapsedTicks += 1
                }
                stepIndex = 2
            }
            2 -> {
                elapsedTicks = 0
                onSamplingPhaseChanged(MainViewModel.CalibrationSamplePhase.PINCH)
                repeat(25) {
                    delay(100L)
                    elapsedTicks += 1
                }
                onSamplingPhaseChanged(MainViewModel.CalibrationSamplePhase.NONE)
                stepIndex = 3
            }
            else -> onSamplingPhaseChanged(MainViewModel.CalibrationSamplePhase.NONE)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = HudPalette.Card,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, HudPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("calibration_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "5-Second Calibration Wizard",
                    style = MaterialTheme.typography.titleLarge,
                    color = HudPalette.TextPrimary
                )

                val headline = when (stepIndex) {
                    0 -> "Hold your hand comfortably inside the dashed ACTIVE ZONE to personalize pinch thresholds."
                    1 -> "Step 1 of 2: Hold an OPEN hand steady..."
                    2 -> "Step 2 of 2: Hold a natural THUMB-INDEX PINCH..."
                    else -> "Sampling complete. Save your personalized thresholds to local DataStore."
                }
                Text(
                    text = headline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = HudPalette.TextSecondary
                )

                Surface(
                    color = HudPalette.Canvas,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HudPalette.Border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("LIVE PINCH RATIO", style = MaterialTheme.typography.labelSmall, color = HudPalette.TextSecondary)
                            Text(
                                String.format(Locale.US, "%.2f", livePinchRatio.coerceIn(0f, 1.5f)),
                                style = MaterialTheme.typography.titleLarge,
                                color = HudPalette.Cyan
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Current E / R", style = MaterialTheme.typography.labelSmall, color = HudPalette.TextSecondary)
                            Text(
                                "${String.format(Locale.US, "%.2f", engageThreshold)} / ${String.format(Locale.US, "%.2f", releaseThreshold)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = HudPalette.Emerald
                            )
                        }
                    }
                }

                if (stepIndex == 1 || stepIndex == 2) {
                    LinearProgressIndicator(
                        progress = { (elapsedTicks / 25f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (stepIndex == 1) HudPalette.Cyan else HudPalette.Emerald,
                        trackColor = HudPalette.CardElevated
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onReset()
                            onDismiss()
                        },
                        border = BorderStroke(1.dp, HudPalette.Border),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Reset", color = HudPalette.TextSecondary)
                    }

                    when (stepIndex) {
                        0 -> Button(
                            onClick = { stepIndex = 1 },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HudPalette.Cyan,
                                contentColor = HudPalette.Canvas
                            ),
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("calibration_start_button")
                        ) {
                            Text("Start 5s Scan")
                        }
                        3 -> Button(
                            onClick = onApply,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HudPalette.Emerald,
                                contentColor = HudPalette.Canvas
                            ),
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                                .testTag("calibration_save_button")
                        ) {
                            Text("Save Calibration")
                        }
                        else -> OutlinedButton(
                            onClick = onDismiss,
                            border = BorderStroke(1.dp, HudPalette.Amber),
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Cancel", color = HudPalette.Amber)
                        }
                    }
                }
            }
        }
    }
}
