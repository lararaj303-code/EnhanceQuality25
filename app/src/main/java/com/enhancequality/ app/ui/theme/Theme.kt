package com.enhancequality.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF4FC3F7),
    onPrimary = Color(0xFF002233),
    secondary = Color(0xFF81C784),
    onSecondary = Color(0xFF06280B),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE6ECF5),
    surface = Color(0xFF161B22),
    onSurface = Color(0xFFE6ECF5),
    surfaceVariant = Color(0xFF212833),
    onSurfaceVariant = Color(0xFFBAC4D4)
)

@Composable
fun EnhanceQuality25Theme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
