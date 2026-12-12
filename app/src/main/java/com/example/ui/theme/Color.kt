package com.example.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

val MidnightBg = Color(0xFF07111F)
val SurfaceDark = Color(0xFF0A192A)
val SurfaceCard = Color(0xFF0C1D2F)
val SurfaceElevated = Color(0xFF0E2033)
val SurfaceInput = Color(0xFF071321)
val SurfaceCode = Color(0xFF050D18)

val CyanAccent = Color(0xFF4BDCFF)
val CyanBright = Color(0xFF8BEAFF)
val CyanSoft = Color(0xFFD9F8FF)
val ElectricBlue = Color(0xFF347EF0)
val MintStatus = Color(0xFF4BE0BD)
val ErrorCoral = Color(0xFFFF5D6F)
val ErrorText = Color(0xFFFFADB7)
val WarningAmber = Color(0xFF8A4F0C)
val WarningText = Color(0xFFFFF2D6)

val TextPrimary = Color(0xFFE8F1FF)
val TextBody = Color(0xFFD6E2EF)
val TextSecondary = Color(0xFF91A4BA)
val TextMuted = Color(0xFF6F879F)
val BorderLine = Color(0x228BB4DC)
val CyanBorder = Color(0x4D4BDCFF)

val JarvisColorScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = Color(0xFF041321),
    primaryContainer = Color(0xFF10314E),
    onPrimaryContainer = CyanSoft,
    secondary = ElectricBlue,
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF163252),
    onSecondaryContainer = TextPrimary,
    tertiary = MintStatus,
    onTertiary = Color(0xFF041321),
    background = MidnightBg,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = SurfaceCode,
    surfaceContainerLow = SurfaceDark,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceElevated,
    outline = BorderLine,
    outlineVariant = CyanBorder,
    error = ErrorCoral,
    onError = Color(0xFF28060B),
    errorContainer = Color(0x33FF5D6F),
    onErrorContainer = ErrorText,
)
