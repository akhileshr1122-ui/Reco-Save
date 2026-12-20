package com.haloapps.reco.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Clean white, Apple-style palette. */
object Reco {
    val Blue = Color(0xFF007AFF)
    val Red = Color(0xFFFF3B30)
    val Green = Color(0xFF34C759)
    val Label = Color(0xFF000000)
    val Secondary = Color(0xFF8E8E93)
    val Separator = Color(0xFFE5E5EA)
    val Grouped = Color(0xFFF2F2F7)
    val Fill = Color(0xFFEFEFF4)
    val Bubble = Color(0xFFE9E9EB)
    val DeletedBubble = Color(0xFFFFE9E7)
    val White = Color(0xFFFFFFFF)
    val AvatarTop = Color(0xFFA6ABB8)
    val AvatarBottom = Color(0xFF858A96)
}

private val Light = lightColorScheme(
    primary = Reco.Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F0FF),
    onPrimaryContainer = Color(0xFF00306B),
    secondary = Reco.Secondary,
    background = Reco.White,
    onBackground = Reco.Label,
    surface = Reco.White,
    onSurface = Reco.Label,
    surfaceVariant = Reco.Grouped,
    outline = Reco.Separator,
    error = Reco.Red,
)

@Composable
fun RecoTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
    }
    MaterialTheme(colorScheme = Light, typography = Typography(), content = content)
}
