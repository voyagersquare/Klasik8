package com.voyagersquare.klasik8.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object KlasikPalette {
    val BodyBlack = Color(0xFF0E0D0B)
    val MetalDark = Color(0xFF171512)
    val MetalPanel = Color(0xFF211E1A)
    val MetalBorder = Color(0xFF3A342B)
    val Cream = Color(0xFFEBE2CC)
    val CreamMuted = Color(0xFFAA9F89)
    val Brass = Color(0xFFCBB17D)
    val RecRed = Color(0xFFC9342B)
    val RecRedGlow = Color(0xFFFF4D40)
    val AmberLamp = Color(0xFFE5A43B)
}

private val DarkScheme = darkColorScheme(
    primary = KlasikPalette.Brass,
    onPrimary = KlasikPalette.BodyBlack,
    secondary = KlasikPalette.RecRed,
    onSecondary = Color.White,
    background = KlasikPalette.BodyBlack,
    onBackground = KlasikPalette.Cream,
    surface = KlasikPalette.MetalDark,
    onSurface = KlasikPalette.Cream,
    surfaceVariant = KlasikPalette.MetalPanel,
    onSurfaceVariant = KlasikPalette.CreamMuted,
    outline = KlasikPalette.MetalBorder
)

@Composable
fun Klasik8Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
