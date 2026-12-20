package com.airgesture.controller.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.airgesture.controller.ui.theme.HudPalette
import java.util.Locale

/**
 * Vertical Pinch Meter Gauge (0.0 to 1.0) docked on the right edge of the live camera feed,
 * displaying the normalized pinch ratio bar and labeled Release / Engage tick markers.
 */
@Composable
fun PinchMeterGauge(
    pinchRatio: Float,
    engageThreshold: Float,
    releaseThreshold: Float,
    modifier: Modifier = Modifier
) {
    val clamped = pinchRatio.coerceIn(0f, 1f)
    val engaged = clamped <= engageThreshold
    val gaugeColor = when {
        engaged -> HudPalette.Emerald
        clamped <= releaseThreshold -> HudPalette.Amber
        else -> HudPalette.Cyan
    }

    Surface(
        modifier = modifier
            .width(56.dp)
            .semantics { contentDescription = "Vertical pinch ratio meter gauge" }
            .testTag("pinch_meter_gauge"),
        color = HudPalette.Canvas.copy(alpha = 0.84f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, HudPalette.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "PINCH",
                style = MaterialTheme.typography.labelSmall,
                color = HudPalette.TextSecondary
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .width(34.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val trackWidth = 10.dp.toPx()
                    val trackX = (size.width - trackWidth) / 2f

                    // Track background
                    drawRoundRect(
                        color = HudPalette.CardElevated,
                        topLeft = Offset(trackX, 0f),
                        size = Size(trackWidth, size.height),
                        cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
                    )

                    // Filled pinch ratio bar (bottom = 0.0, top = 1.0)
                    val filledHeight = size.height * clamped
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(gaugeColor, gaugeColor.copy(alpha = 0.55f))
                        ),
                        topLeft = Offset(trackX, size.height - filledHeight),
                        size = Size(trackWidth, filledHeight),
                        cornerRadius = CornerRadius(trackWidth / 2f, trackWidth / 2f)
                    )

                    // Release threshold tick (amber)
                    val releaseY = size.height * (1f - releaseThreshold.coerceIn(0f, 1f))
                    drawLine(
                        color = HudPalette.Amber,
                        start = Offset(0f, releaseY),
                        end = Offset(size.width, releaseY),
                        strokeWidth = 2.dp.toPx()
                    )

                    // Engage threshold tick (emerald)
                    val engageY = size.height * (1f - engageThreshold.coerceIn(0f, 1f))
                    drawLine(
                        color = HudPalette.Emerald,
                        start = Offset(0f, engageY),
                        end = Offset(size.width, engageY),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }

            Text(
                text = String.format(Locale.US, "%.2f", clamped),
                style = MaterialTheme.typography.labelMedium,
                color = gaugeColor
            )
            Text(
                text = "R ${String.format(Locale.US, "%.2f", releaseThreshold)}",
                style = MaterialTheme.typography.labelSmall,
                color = HudPalette.Amber
            )
            Text(
                text = "E ${String.format(Locale.US, "%.2f", engageThreshold)}",
                style = MaterialTheme.typography.labelSmall,
                color = HudPalette.Emerald
            )
        }
    }
}
