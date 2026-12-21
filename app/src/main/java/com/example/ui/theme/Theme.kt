package com.example.ui.theme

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
import com.example.R

// Machined Graphite & Signal Vermilion — Pro Studio Instrument Palette
val ObsidianBg = Color(0xFF0D0D0F)       // Matte carbon canvas
val SlateSurface = Color(0xFF141417)     // Panel surface
val SurfaceElevated = Color(0xFF1B1B1F)  // Keycap / control surface
val SurfaceHigh = Color(0xFF232328)      // Pressed / hovered surface
val HairlineBorder = Color(0xFF2B2B32)   // 1dp structural divider

// Signature hardware accent (cinema tally light / shutter button)
val SignalAccent = Color(0xFFF04E23)
val SignalAccentDim = Color(0xFFB33918)
val SignalContainer = Color(0xFF2A1612)

// Restrained studio status semantics (matte, non-glowing)
val StatusOk = Color(0xFF2FA86E)
val StatusOkContainer = Color(0xFF12261C)

val StatusWarn = Color(0xFFD49A1A)
val StatusWarnContainer = Color(0xFF29200E)

val StatusAlert = Color(0xFFDC4C4C)
val StatusAlertContainer = Color(0xFF2A1414)

// High-contrast neutral ink hierarchy
val TextPrimary = Color(0xFFF3F3F1)
val TextSecondary = Color(0xFF9E9EA8)
val TextMuted = Color(0xFF666670)

// Optical skeleton neutrals (precision motion-capture look, zero rainbow neon)
val SkeletonBone = Color(0xDDF3F3F1)
val SkeletonPalm = Color(0x889E9EA8)
val SkeletonIndex = Color(0xFFF3F3F1)
val SkeletonGhost = Color(0x70D49A1A)

private val AirGestureColorScheme = darkColorScheme(
    primary = SignalAccent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = SignalContainer,
    onPrimaryContainer = Color(0xFFFFC1B0),
    secondary = TextPrimary,
    onSecondary = Color(0xFF141417),
    secondaryContainer = SurfaceHigh,
    onSecondaryContainer = TextPrimary,
    tertiary = StatusWarn,
    onTertiary = Color(0xFF1A1200),
    tertiaryContainer = StatusWarnContainer,
    onTertiaryContainer = Color(0xFFF5D88C),
    error = StatusAlert,
    onError = Color(0xFFFFFFFF),
    errorContainer = StatusAlertContainer,
    onErrorContainer = Color(0xFFFFB4B4),
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SurfaceElevated,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = Color(0xFF2C2C33),
    outline = HairlineBorder,
    outlineVariant = Color(0xFF202026)
)

// Backwards-friendly semantic aliases kept minimal so screens stay cohesive
val CyanPrimary = TextPrimary          // Primary data readout / active tracking white
val EmeraldActive = StatusOk           // Confirmed / armed / latched sage
val AmberWarn = StatusWarn             // Simulation / deadband / calibration ochre
val CrimsonAlert = StatusAlert         // Standby / mute / alert matte red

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

val AirGestureTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.15).sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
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
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum"
    )
)

val AirGestureShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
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
