package com.haloapps.reco.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val Indigo = Color(0xFF5B4CF0)
private val IndigoDark = Color(0xFFB7AEFF)

private val Light = lightColorScheme(
    primary = Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E1FF),
    onPrimaryContainer = Color(0xFF17066B),
    secondary = Color(0xFF5D5C72),
    background = Color(0xFFFBFAFF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE6E1EC),
    error = Color(0xFFBA1A1A),
)

private val Dark = darkColorScheme(
    primary = IndigoDark,
    onPrimary = Color(0xFF270597),
    primaryContainer = Color(0xFF3E2FD0),
    onPrimaryContainer = Color(0xFFE5E1FF),
    secondary = Color(0xFFC7C4DD),
    background = Color(0xFF131318),
    surface = Color(0xFF1B1B21),
    surfaceVariant = Color(0xFF47464F),
    error = Color(0xFFFFB4AB),
)

@Composable
fun RecoTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) Dark else Light
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
        }
    }
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}
