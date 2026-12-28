package com.pasa.lift.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1F3A5F),
    onPrimary = Color.White,
    secondary = Color(0xFF3E5C80),
    background = Color(0xFFF4F6F8),
    onBackground = Color(0xFF1B1B1B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1B1B1B),
    surfaceVariant = Color(0xFFE2E7ED),
    onSurfaceVariant = Color(0xFF3A414A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB7C9DE),
    onPrimary = Color(0xFF102033),
    secondary = Color(0xFF9BB0C7),
    background = Color(0xFF121212),
    onBackground = Color(0xFFF2F4F6),
    surface = Color(0xFF1C1C1C),
    onSurface = Color(0xFFF2F4F6),
    surfaceVariant = Color(0xFF2A2A2A),
    onSurfaceVariant = Color(0xFFD5DCE3),
)

@Composable
fun PasaLiftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
