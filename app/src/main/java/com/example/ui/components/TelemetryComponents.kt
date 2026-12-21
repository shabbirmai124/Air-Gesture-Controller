package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.FingerState
import com.example.engine.FingerTelemetry
import com.example.ui.VelocitySample
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalAccent
import com.example.ui.theme.StatusOk
import com.example.ui.theme.StatusWarn
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Clean flat hardware readout cell (used inside hairline-divided telemetry strips).
 */
@Composable
fun TelemetryReadout(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1
        )
    }
}

/**
 * Compact status chip matching camera tally-light restraint (single dot + crisp mono label).
 */
@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xD9141417))
            .border(1.dp, HairlineBorder, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = TextPrimary
        )
    }
}

/**
 * Instrument-grade dual-threshold Pinch Hysteresis gauge with deadband zone.
 */
@Composable
fun PinchHysteresisBar(
    pinchRatio: Float,
    engageThreshold: Float,
    releaseThreshold: Float,
    isLatched: Boolean,
    modifier: Modifier = Modifier
) {
    val maxDisplay = 1.0f
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PINCH RATIO",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Text(
                text = "${"%.2f".format(pinchRatio)}  ·  ${if (isLatched) "ENGAGED" else "OPEN"}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (isLatched) SignalAccent else TextPrimary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(ObsidianBg)
                .border(1.dp, HairlineBorder, RoundedCornerShape(4.dp))
        ) {
            val w = size.width
            val h = size.height
            val engX = (engageThreshold / maxDisplay).coerceIn(0f, 1f) * w
            val relX = (releaseThreshold / maxDisplay).coerceIn(0f, 1f) * w
            val valX = (pinchRatio / maxDisplay).coerceIn(0f, 1f) * w

            // Deadband region
            drawRect(
                color = StatusWarn.copy(alpha = 0.14f),
                topLeft = Offset(engX, 0f),
                size = Size((relX - engX).coerceAtLeast(2f), h)
            )
            // Current value fill
            drawRect(
                color = if (isLatched) SignalAccent.copy(alpha = 0.78f) else TextPrimary.copy(alpha = 0.30f),
                topLeft = Offset(0f, 2f),
                size = Size(valX, h - 4f)
            )
            // Threshold ticks
            drawLine(StatusOk, Offset(engX, 0f), Offset(engX, h), strokeWidth = 2.5f)
            drawLine(StatusWarn, Offset(relX, 0f), Offset(relX, h), strokeWidth = 2.5f)
            // Live cursor needle
            drawLine(Color.White, Offset(valX, 0f), Offset(valX, h), strokeWidth = 2.5f)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("ENG ${"%.2f".format(engageThreshold)}", style = MaterialTheme.typography.labelSmall, color = StatusOk)
            Text("DEADBAND", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text("REL ${"%.2f".format(releaseThreshold)}", style = MaterialTheme.typography.labelSmall, color = StatusWarn)
        }
    }
}

/**
 * Clean 5-finger joint-angle readout table (MCP–PIP° + EXT/HLF/CRL bar).
 */
@Composable
fun FingerTelemetryGrid(
    fingers: List<FingerTelemetry>,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceElevated)
            .border(1.dp, HairlineBorder, RoundedCornerShape(8.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        fingers.forEach { finger ->
            val accent = when (finger.state) {
                FingerState.EXTENDED -> TextPrimary
                FingerState.HALF -> StatusWarn
                FingerState.CURLED -> TextMuted
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = finger.name.shortLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextSecondary
                )
                LinearProgressIndicator(
                    progress = { (1f - finger.curlNormalized).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = if (finger.isExtended) StatusOk else accent,
                    trackColor = ObsidianBg
                )
                Text(
                    text = "${finger.mcpPipAngleDeg.toInt()}°",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (finger.isExtended) TextPrimary else TextMuted
                )
                Text(
                    text = finger.state.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (finger.isExtended) StatusOk else TextMuted
                )
            }
        }
    }
}

/**
 * Restrained precision velocity oscilloscope: Raw (ochre hairline) vs One-Euro Filtered (crisp ivory).
 */
@Composable
fun FilterOscilloscope(
    samples: List<VelocitySample>,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "VELOCITY SCOPE (1€ FILTER)",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp, 2.dp).background(StatusWarn))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("RAW", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp, 2.dp).background(TextPrimary))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("SMOOTH", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(ObsidianBg)
                .border(1.dp, HairlineBorder, RoundedCornerShape(4.dp))
        ) {
            val w = size.width
            val h = size.height
            drawLine(HairlineBorder.copy(alpha = 0.6f), Offset(0f, h * 0.5f), Offset(w, h * 0.5f), 1f)
            if (samples.size < 2) return@Canvas
            val maxVal = (samples.maxOf { maxOf(it.raw, it.filtered) }).coerceAtLeast(0.45f)
            val dx = w / (samples.size - 1).coerceAtLeast(1)

            val rawPath = Path()
            val smoothPath = Path()
            samples.forEachIndexed { idx, s ->
                val x = idx * dx
                val ry = h - (s.raw / maxVal).coerceIn(0f, 1f) * (h - 10f) - 5f
                val fy = h - (s.filtered / maxVal).coerceIn(0f, 1f) * (h - 10f) - 5f
                if (idx == 0) {
                    rawPath.moveTo(x, ry)
                    smoothPath.moveTo(x, fy)
                } else {
                    rawPath.lineTo(x, ry)
                    smoothPath.lineTo(x, fy)
                }
            }
            drawPath(rawPath, StatusWarn.copy(alpha = 0.65f), style = Stroke(width = 1.6f, cap = StrokeCap.Round))
            drawPath(smoothPath, TextPrimary, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
        }
    }
}
