package com.goldalert.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GoldPrimary = Color(0xFFF0B90B)
val GoldOnPrimary = Color(0xFF141106)
val GoldContainer = Color(0xFF332807)
val GoldOnContainer = Color(0xFFFFE082)

val CanvasDark = Color(0xFF0D1016)
val SurfaceDark = Color(0xFF151922)
val SurfaceElevated = Color(0xFF1D2330)
val BorderSubtle = Color(0xFF283040)

val TextPrimary = Color(0xFFF3F5F8)
val TextMuted = Color(0xFF94A3B8)

val StatusLive = Color(0xFF22C55E)
val StatusWarn = Color(0xFFF59E0B)
val StatusDanger = Color(0xFFEF4444)

private val GoldAlertColorScheme = darkColorScheme(
    primary = GoldPrimary,
    onPrimary = GoldOnPrimary,
    primaryContainer = GoldContainer,
    onPrimaryContainer = GoldOnContainer,
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    background = CanvasDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextMuted,
    outline = BorderSubtle,
    error = StatusDanger,
    onError = Color.White
)

@Composable
fun GoldAlertTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GoldAlertColorScheme,
        content = content
    )
}
