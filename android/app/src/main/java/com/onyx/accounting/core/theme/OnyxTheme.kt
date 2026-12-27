package com.onyx.accounting.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

object OnyxColors {
    val Background = Color(0xFF080808)
    val Surface = Color(0xFF151515)
    val SurfaceElevated = Color(0xFF1E1D19)
    val Gold = Color(0xFFD4AF52)
    val LightGold = Color(0xFFF5D98A)
    val DarkGold = Color(0xFF967126)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB8B8B8)
    val Success = Color(0xFF38B87C)
    val Danger = Color(0xFFE05252)
    val BorderGold = Color(0x44D4AF52)
}

private val OnyxDarkScheme = darkColorScheme(
    primary = OnyxColors.Gold,
    onPrimary = OnyxColors.Background,
    secondary = OnyxColors.LightGold,
    onSecondary = OnyxColors.Background,
    tertiary = OnyxColors.DarkGold,
    background = OnyxColors.Background,
    onBackground = OnyxColors.TextPrimary,
    surface = OnyxColors.Surface,
    onSurface = OnyxColors.TextPrimary,
    surfaceVariant = OnyxColors.SurfaceElevated,
    onSurfaceVariant = OnyxColors.TextSecondary,
    error = OnyxColors.Danger,
)

@Composable
fun OnyxTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = OnyxDarkScheme,
            content = content,
        )
    }
}
