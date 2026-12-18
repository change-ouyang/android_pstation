package com.pstation.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PStationDark = darkColorScheme(
    primary = Color(0xFF7CC0FF),
    onPrimary = Color(0xFF00203A),
    primaryContainer = Color(0xFF11395C),
    onPrimaryContainer = Color(0xFFD5E9FF),
    secondary = Color(0xFF9BD1FF),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF141A21),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1F2833),
    onSurfaceVariant = Color(0xFFAEBBC9),
    outline = Color(0xFF3A4552),
)

@Composable
fun PStationTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = PStationDark, content = content)
}