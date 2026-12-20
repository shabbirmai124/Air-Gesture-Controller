package com.airgesture.controller.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airgesture.controller.core.ActiveZoneBox
import com.airgesture.controller.core.HandObservation
import com.airgesture.controller.ui.theme.HudPalette
import com.airgesture.controller.ui.theme.JetBrainsMonoFontFamily

private val handBoneConnections = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4,
    0 to 5, 5 to 6, 6 to 7, 7 to 8,
    5 to 9, 9 to 10, 10 to 11, 11 to 12,
    9 to 13, 13 to 14, 14 to 15, 15 to 16,
    13 to 17, 17 to 18, 18 to 19, 19 to 20,
    0 to 17
)

/**
 * Renders the glowing cyan 21-point MediaPipe hand skeleton, lower-center dashed ACTIVE ZONE
 * rounded rectangle, and radial hold progress ring centered on Middle_MCP (9).
 */
@Composable
fun CameraHudOverlay(
    observation: HandObservation?,
    activeZone: ActiveZoneBox,
    inActiveZone: Boolean,
    holdProgress: Float,
    holdLabel: String,
    laserVisible: Boolean,
    laserX: Float,
    laserY: Float,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val zoneLeft = activeZone.left * size.width
        val zoneTop = activeZone.top * size.height
        val zoneWidth = (activeZone.right - activeZone.left) * size.width
        val zoneHeight = (activeZone.bottom - activeZone.top) * size.height
        val zoneColor = if (inActiveZone) HudPalette.Emerald else HudPalette.Slate

        // Subtle interior glow when hand is inside the Active Zone
        if (inActiveZone) {
            drawRoundRect(
                color = HudPalette.EmeraldSoft.copy(alpha = 0.25f),
                topLeft = Offset(zoneLeft, zoneTop),
                size = Size(zoneWidth, zoneHeight),
                cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
            )
        }

        // Dashed rounded rectangle for Active Zone framing
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)
        drawRoundRect(
            color = zoneColor,
            topLeft = Offset(zoneLeft, zoneTop),
            size = Size(zoneWidth, zoneHeight),
            cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx()),
            style = Stroke(
                width = if (inActiveZone) 2.5.dp.toPx() else 1.5.dp.toPx(),
                pathEffect = dashEffect
            )
        )

        val zoneLabelResult = textMeasurer.measure(
            text = "ACTIVE ZONE",
            style = TextStyle(
                color = zoneColor,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
        )
        drawText(
            textLayoutResult = zoneLabelResult,
            topLeft = Offset(zoneLeft + 12.dp.toPx(), zoneTop + 8.dp.toPx())
        )

        // Glowing cyan 21-point hand skeleton (0..20)
        if (observation != null && observation.landmarks.size >= 21) {
            val pts = observation.landmarks.map { lm ->
                Offset(lm.x * size.width, lm.y * size.height)
            }

            // Outer glow pass
            handBoneConnections.forEach { (start, end) ->
                drawLine(
                    color = HudPalette.Cyan.copy(alpha = 0.28f),
                    start = pts[start],
                    end = pts[end],
                    strokeWidth = 7.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Crisp core skeleton pass
            handBoneConnections.forEach { (start, end) ->
                drawLine(
                    color = HudPalette.Cyan,
                    start = pts[start],
                    end = pts[end],
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            pts.forEachIndexed { idx, point ->
                val isKeyLandmark = idx == 0 || idx == 4 || idx == 8 || idx == 9 || idx == 12 || idx == 16 || idx == 20
                drawCircle(
                    color = HudPalette.Cyan.copy(alpha = 0.35f),
                    radius = if (isKeyLandmark) 8.dp.toPx() else 5.dp.toPx(),
                    center = point
                )
                drawCircle(
                    color = if (idx == 9) HudPalette.Emerald else Color.White,
                    radius = if (isKeyLandmark) 3.8.dp.toPx() else 2.4.dp.toPx(),
                    center = point
                )
            }

            // Radial hold-progress ring around palm center (Middle_MCP 9)
            if (holdProgress > 0.02f) {
                val palmCenter = pts[9]
                val ringRadius = 38.dp.toPx()
                val arcTopLeft = Offset(palmCenter.x - ringRadius, palmCenter.y - ringRadius)
                val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
                val ringColor = if (holdProgress >= 0.99f) HudPalette.Emerald else HudPalette.Amber

                drawArc(
                    color = ringColor.copy(alpha = 0.22f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * holdProgress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                )

                if (holdLabel.isNotBlank()) {
                    val holdText = textMeasurer.measure(
                        text = holdLabel,
                        style = TextStyle(
                            color = ringColor,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    drawText(
                        textLayoutResult = holdText,
                        topLeft = Offset(
                            x = palmCenter.x - holdText.size.width / 2f,
                            y = palmCenter.y + ringRadius + 8.dp.toPx()
                        )
                    )
                }
            }
        }

        // Laser pointer preview dot on live feed during Slides index pointing
        if (laserVisible) {
            val dot = Offset(laserX * size.width, laserY * size.height)
            drawCircle(
                color = HudPalette.LaserRed.copy(alpha = 0.28f),
                radius = 16.dp.toPx(),
                center = dot
            )
            drawCircle(
                color = HudPalette.LaserRed,
                radius = 6.dp.toPx(),
                center = dot
            )
            drawCircle(
                color = Color.White,
                radius = 2.5.dp.toPx(),
                center = dot
            )
        }
    }
}
