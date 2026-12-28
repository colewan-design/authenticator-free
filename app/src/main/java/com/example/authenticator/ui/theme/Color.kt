package com.example.authenticator.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Palette from the UI reference: action blue, soft surface, white and dark text.
val ActionBlue = Color(0xFF1268FF)
val ActionBlueLight = Color(0xFF3D8BFF)
val ActionBlueDark = Color(0xFF0A4FD1)
val SoftSurface = Color(0xFFE7F3FF)
val SoftSurfaceStrong = Color(0xFFD6E9FF)
val PageBackground = Color(0xFFF6F9FF)
val DarkText = Color(0xFF0B1630)
val MutedText = Color(0xFF7C8AA5)
val WarningRed = Color(0xFFE5373D)
val BackupOrange = Color(0xFFFF8A3D)
val BackupOrangeLight = Color(0xFFFFA65C)

/** Gradient used by the "Welcome to Authenticator" header and primary buttons. */
val HeaderGradient = Brush.verticalGradient(listOf(ActionBlue, ActionBlueLight))
val ButtonGradient = Brush.horizontalGradient(listOf(ActionBlueDark, ActionBlue, ActionBlueLight))
val OrangeGradient = Brush.horizontalGradient(listOf(BackupOrange, BackupOrangeLight))

val LightColors = lightColorScheme(
    primary = ActionBlue,
    onPrimary = Color.White,
    primaryContainer = SoftSurface,
    onPrimaryContainer = Color(0xFF00296B),
    secondary = Color(0xFF4A5F84),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE6F9),
    onSecondaryContainer = Color(0xFF0E1C36),
    tertiary = BackupOrange,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE3D0),
    onTertiaryContainer = Color(0xFF3A1600),
    error = WarningRed,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD9),
    onErrorContainer = Color(0xFF410005),
    background = PageBackground,
    onBackground = DarkText,
    surface = Color.White,
    onSurface = DarkText,
    surfaceVariant = SoftSurface,
    onSurfaceVariant = MutedText,
    outline = Color(0xFFB8C6E0),
    outlineVariant = Color(0xFFDCE6F6),
    inverseSurface = Color(0xFF1C2638),
    inverseOnSurface = Color(0xFFEEF2FA),
    inversePrimary = Color(0xFFA9C8FF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F6FF),
    surfaceContainer = SoftSurface,
    surfaceContainerHigh = Color(0xFFDDEBFF),
    surfaceContainerHighest = Color(0xFFD2E4FF),
    surfaceDim = Color(0xFFD8E0EE),
    surfaceBright = Color.White,
)

val DarkColors = darkColorScheme(
    primary = Color(0xFF7DAFFF),
    onPrimary = Color(0xFF002A6E),
    primaryContainer = Color(0xFF173A73),
    onPrimaryContainer = Color(0xFFD8E6FF),
    secondary = Color(0xFFB8C7E6),
    onSecondary = Color(0xFF22314D),
    secondaryContainer = Color(0xFF2E3D5A),
    onSecondaryContainer = Color(0xFFD8E3FA),
    tertiary = Color(0xFFFFB68A),
    onTertiary = Color(0xFF552100),
    tertiaryContainer = Color(0xFF6F3200),
    onTertiaryContainer = Color(0xFFFFDBC8),
    error = Color(0xFFFFB3B0),
    onError = Color(0xFF68000B),
    errorContainer = Color(0xFF930015),
    onErrorContainer = Color(0xFFFFDAD8),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFE2E8F4),
    surface = Color(0xFF111A2B),
    onSurface = Color(0xFFE2E8F4),
    surfaceVariant = Color(0xFF1B2741),
    onSurfaceVariant = Color(0xFF9EABC4),
    outline = Color(0xFF55627C),
    outlineVariant = Color(0xFF2A3650),
    inverseSurface = Color(0xFFE2E8F4),
    inverseOnSurface = Color(0xFF1C2638),
    inversePrimary = ActionBlue,
    surfaceContainerLowest = Color(0xFF070D18),
    surfaceContainerLow = Color(0xFF111A2B),
    surfaceContainer = Color(0xFF172238),
    surfaceContainerHigh = Color(0xFF1D2A44),
    surfaceContainerHighest = Color(0xFF243250),
    surfaceDim = Color(0xFF0B1220),
    surfaceBright = Color(0xFF2B3958),
)
