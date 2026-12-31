package com.victronapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Kleuren uit de mockup (donkere VRM-stijl). */
object VC {
    val Bg = Color(0xFF0B0D10)
    val Card = Color(0xFF16191E)
    val Border = Color(0xFF2A2F37)
    val Nav = Color(0xFF12151A)
    val Muted = Color(0xFF9AA4B2)
    val Text = Color(0xFFF1F3F5)
    val Grid = Color(0xFFF26B3A)
    val Sun = Color(0xFFF5A623)
    /** Geel: laadpaal-timer (oranje is voor Zon). */
    val Yellow = Color(0xFFFFD60A)
    /** Paars: accu laden in de statistieken. */
    val Purple = Color(0xFFB07CF5)
    /** Turquoise: accu ontladen in de statistieken. */
    val Teal = Color(0xFF4FD1C5)
    val Blue = Color(0xFF5B9BF5)
    val Green = Color(0xFF34C759)
    val Red = Color(0xFFE5534B)
    val GreenDim = Color(0xFF173322)
    val OrangeDim = Color(0xFF3A2C12)
    val RedDim = Color(0xFF3A1D1C)
    val BattFrame = Color(0xFF3A4150)
    val Chip = Color(0xFF2A3242)
}

@Composable
fun VictronTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Color(0xFF8AB4F8),
        secondary = Color(0xFFFFB74D),
        background = VC.Bg,
        onBackground = VC.Text,
        surface = VC.Bg,
        onSurface = VC.Text,
        surfaceVariant = VC.Card,
        onSurfaceVariant = VC.Muted,
        surfaceContainer = VC.Nav,
        surfaceContainerHighest = VC.Card,
        surfaceContainerHigh = VC.Card,
        surfaceContainerLow = VC.Card,
        secondaryContainer = VC.Chip,
        outline = Color(0xFF4A5160),
        outlineVariant = VC.Border,
    )
    MaterialTheme(colorScheme = colors, content = content)
}
