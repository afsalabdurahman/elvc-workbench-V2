package com.malayalamvoicefixer.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = EmeraldBright,
    onPrimary = Color(0xFF042616),
    primaryContainer = EmeraldDark,
    onPrimaryContainer = Color(0xFFD7F9EC),
    secondary = Color(0xFF53BDEB),
    onSecondary = Color(0xFF04202C),
    background = TealSurfaceDark,
    onBackground = OnDarkPrimary,
    surface = TealCardDark,
    onSurface = OnDarkPrimary,
    surfaceVariant = Color(0xFF222E35),
    onSurfaceVariant = OnDarkSecondary,
    outline = TealOutlineDark,
    error = Color(0xFFFF6B6B),
)

private val LightColors = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9F5EC),
    onPrimaryContainer = EmeraldDark,
    secondary = Color(0xFF0B6E99),
    onSecondary = Color.White,
    background = LightBackground,
    onBackground = Color(0xFF111B21),
    surface = LightSurface,
    onSurface = Color(0xFF111B21),
    surfaceVariant = Color(0xFFEAF2EF),
    onSurfaceVariant = Color(0xFF52636D),
    outline = LightOutline,
    error = ErrorRed,
)

@Composable
fun MalayalamVoiceFixerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content,
    )
}
