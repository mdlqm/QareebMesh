package com.qareeb.mesh.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ObsidianBg = Color(0xFF0B1116)
val SlateSurface = Color(0xFF131D25)
val SlateElevated = Color(0xFF1B2832)
val RadarEmerald = Color(0xFF10B981)
val RadarEmeraldDim = Color(0xFF065F46)
val RadioAmber = Color(0xFFF59E0B)
val AlertRed = Color(0xFFEF4444)
val SkyDirect = Color(0xFF38BDF8)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val QareebDarkColors = darkColorScheme(
    primary = RadarEmerald,
    onPrimary = Color(0xFF042218),
    primaryContainer = RadarEmeraldDim,
    onPrimaryContainer = Color(0xFFD1FAE5),
    secondary = SkyDirect,
    onSecondary = Color(0xFF05202E),
    tertiary = RadioAmber,
    onTertiary = Color(0xFF2B1900),
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateElevated,
    onSurfaceVariant = TextSecondary,
    error = AlertRed,
    onError = Color.White
)

@Composable
fun QareebTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = QareebDarkColors,
        content = content
    )
}
