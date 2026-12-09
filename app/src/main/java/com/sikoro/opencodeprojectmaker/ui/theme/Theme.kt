package com.sikoro.opencodeprojectmaker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Primary = Color(0xFF5B5BD6)
private val PrimaryDark = Color(0xFFBEC2FF)
private val SurfaceDark = Color(0xFF101014)
private val SurfaceLight = Color(0xFFFCF9FF)
private val Success = Color(0xFF3DD68C)
private val ErrorColor = Color(0xFFFF6E6E)
private val Warning = Color(0xFFFFB86B)

val StatusOk = Success
val StatusError = ErrorColor
val StatusWarn = Warning

private val DarkScheme = darkColorScheme(
    primary = PrimaryDark,
    secondary = Color(0xFF9E9EFF),
    background = SurfaceDark,
    surface = SurfaceDark,
    surfaceVariant = Color(0xFF1C1C22),
    error = ErrorColor
)

private val LightScheme = lightColorScheme(
    primary = Primary,
    secondary = Color(0xFF5A5AD6),
    background = SurfaceLight,
    surface = SurfaceLight,
    surfaceVariant = Color(0xFFE4E1EC)
)

@Composable
fun OpenCodeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkScheme else LightScheme,
        content = content
    )
}
