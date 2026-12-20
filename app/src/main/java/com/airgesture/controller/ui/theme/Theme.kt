package com.airgesture.controller.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airgesture.controller.R

object HudPalette {
    val Canvas = Color(0xFF0B1018)
    val Card = Color(0xFF121926)
    val CardElevated = Color(0xFF182233)
    val Border = Color(0xFF223047)
    val Cyan = Color(0xFF22D3EE)
    val CyanSoft = Color(0x3322D3EE)
    val Emerald = Color(0xFF10B981)
    val EmeraldSoft = Color(0x2B10B981)
    val Amber = Color(0xFFF59E0B)
    val AmberSoft = Color(0x2BF59E0B)
    val Slate = Color(0xFF64748B)
    val SlateSoft = Color(0x2A64748B)
    val Danger = Color(0xFFEF4444)
    val DangerSoft = Color(0x22EF4444)
    val TextPrimary = Color(0xFFE8EEF7)
    val TextSecondary = Color(0xFF94A3B8)
    val LaserRed = Color(0xFFFF3B5C)
}

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

private val AirGestureColorScheme = darkColorScheme(
    primary = HudPalette.Cyan,
    onPrimary = HudPalette.Canvas,
    primaryContainer = HudPalette.CyanSoft,
    onPrimaryContainer = HudPalette.Cyan,
    secondary = HudPalette.Emerald,
    onSecondary = HudPalette.Canvas,
    secondaryContainer = HudPalette.EmeraldSoft,
    onSecondaryContainer = HudPalette.Emerald,
    tertiary = HudPalette.Amber,
    onTertiary = HudPalette.Canvas,
    tertiaryContainer = HudPalette.AmberSoft,
    onTertiaryContainer = HudPalette.Amber,
    background = HudPalette.Canvas,
    onBackground = HudPalette.TextPrimary,
    surface = HudPalette.Card,
    onSurface = HudPalette.TextPrimary,
    surfaceVariant = HudPalette.CardElevated,
    onSurfaceVariant = HudPalette.TextSecondary,
    outline = HudPalette.Border,
    outlineVariant = HudPalette.Border,
    error = HudPalette.Danger,
    errorContainer = HudPalette.DangerSoft,
    onErrorContainer = HudPalette.Danger
)

val AirGestureTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.4.sp
    )
)

val AirGestureShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp)
)

@Composable
fun AirGestureTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AirGestureColorScheme,
        typography = AirGestureTypography,
        shapes = AirGestureShapes,
        content = content
    )
}
