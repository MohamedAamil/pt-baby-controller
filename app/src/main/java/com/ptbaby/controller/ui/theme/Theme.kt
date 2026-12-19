package com.ptbaby.controller.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val MidnightBg = Color(0xFF0F172A)
val MidnightCard = Color(0xFF1A2438)
val MidnightCardHigh = Color(0xFF243048)
val MoonGold = Color(0xFFF4C97A)
val SkySoft = Color(0xFF7DD3FC)
val SageOk = Color(0xFF6EE7B7)
val SoftRose = Color(0xFFFDA4AF)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val NurseryColorScheme = darkColorScheme(
    primary = MoonGold,
    onPrimary = Color(0xFF1E1B12),
    primaryContainer = Color(0xFF3A301A),
    onPrimaryContainer = MoonGold,
    secondary = SkySoft,
    onSecondary = Color(0xFF0B2538),
    secondaryContainer = Color(0xFF19354D),
    onSecondaryContainer = SkySoft,
    tertiary = SageOk,
    background = MidnightBg,
    onBackground = TextPrimary,
    surface = MidnightBg,
    onSurface = TextPrimary,
    surfaceVariant = MidnightCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainer = MidnightCard,
    surfaceContainerHigh = MidnightCardHigh,
    error = SoftRose,
    onError = Color(0xFF3F1219)
)

@Composable
fun PtBabyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NurseryColorScheme,
        content = content
    )
}
