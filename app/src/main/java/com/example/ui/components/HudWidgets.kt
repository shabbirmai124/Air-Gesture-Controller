package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.EngineState
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

/**
 * Compact vertical Pinch Meter gauge docked on the right edge of the camera/lab viewport.
 * Displays normalized pinch ratio [0.0..1.0] with Release and Engage hysteresis threshold markers.
 */
@Composable
fun PinchMeterGauge(
    pinchRatio: Float?,
    engageThreshold: Float,
    releaseThreshold: Float,
    isLatched: Boolean,
    modifier: Modifier = Modifier
) {
    val clamped = pinchRatio?.coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .width(34.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xD90D0D0F))
            .border(1.dp, if (isLatched) SignalAccent else HairlineBorder, RoundedCornerShape(4.dp))
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .semantics {
                contentDescription = "Pinch meter gauge"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "PN",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            color = TextMuted
        )
        Box(
            modifier = Modifier
                .width(12.dp)
                .weight(1f)
                .clip(RoundedCornerShape(2.dp))
                .background(SlateSurface)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val h = size.height
                val w = size.width
                val engY = h * (1f - engageThreshold.coerceIn(0f, 1f))
                val relY = h * (1f - releaseThreshold.coerceIn(0f, 1f))

                // Deadband zone tint
                drawRect(
                    color = StatusWarn.copy(alpha = 0.22f),
                    topLeft = Offset(0f, relY),
                    size = androidx.compose.ui.geometry.Size(w, (engY - relY).coerceAtLeast(1f))
                )

                // Live pinch fill (closer to 0 = tighter pinch)
                if (clamped != null) {
                    val liveY = h * (1f - clamped)
                    drawRect(
                        color = if (isLatched) SignalAccent else TextPrimary.copy(alpha = 0.78f),
                        topLeft = Offset(0f, liveY),
                        size = androidx.compose.ui.geometry.Size(w, (h - liveY).coerceAtLeast(2f))
                    )
                }

                // Threshold tick lines
                drawLine(StatusWarn, Offset(0f, relY), Offset(w, relY), strokeWidth = 2f)
                drawLine(SignalAccent, Offset(0f, engY), Offset(w, engY), strokeWidth = 2f)
            }
        }
        Text(
            text = clamped?.let { "%.2f".format(it) } ?: "--",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
            color = if (isLatched) SignalAccent else TextPrimary
        )
    }
}

/**
 * 4-stage temporal state machine progression stepper: IDLE -> ARMED -> ACTIVE -> COOLDOWN.
 */
@Composable
fun StateMachineStepper(
    activeState: EngineState,
    retractionLockMs: Long,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(ObsidianBg)
            .border(1.dp, HairlineBorder, RoundedCornerShape(4.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EngineState.entries.forEach { state ->
            val selected = state == activeState
            val bg = when {
                !selected -> Color.Transparent
                state == EngineState.ACTIVE -> StatusOk.copy(alpha = 0.22f)
                state == EngineState.ARMED -> StatusWarn.copy(alpha = 0.22f)
                state == EngineState.COOLDOWN -> SignalAccent.copy(alpha = 0.22f)
                else -> SurfaceElevated
            }
            val fg = when {
                !selected -> TextMuted
                state == EngineState.ACTIVE -> StatusOk
                state == EngineState.ARMED -> StatusWarn
                state == EngineState.COOLDOWN -> SignalAccent
                else -> TextPrimary
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                val label = if (state == EngineState.COOLDOWN && retractionLockMs > 0L) {
                    "LOCK"
                } else state.label
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = fg
                )
            }
        }
    }
}
