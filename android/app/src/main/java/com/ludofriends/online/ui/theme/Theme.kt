package com.ludofriends.online.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val NavyDeep = Color(0xFF0A1128)
val NavySurface = Color(0xFF131D3D)
val NavyCard = Color(0xFF1B2852)
val NavyOutline = Color(0xFF33447A)

val LudoRed = Color(0xFFEF4444)
val LudoGreen = Color(0xFF22C55E)
val LudoYellow = Color(0xFFFACC15)
val LudoBlue = Color(0xFF3B82F6)
val GoldAccent = Color(0xFFF5B700)
val GoldSoft = Color(0xFFFFE066)

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFFCBD5E1)
val TextMuted = Color(0xFF94A3B8)

private val LudoColorScheme = darkColorScheme(
    primary = GoldAccent,
    onPrimary = Color(0xFF1C1400),
    secondary = LudoGreen,
    onSecondary = Color(0xFF042611),
    tertiary = LudoBlue,
    background = NavyDeep,
    onBackground = TextPrimary,
    surface = NavySurface,
    onSurface = TextPrimary,
    surfaceVariant = NavyCard,
    onSurfaceVariant = TextSecondary,
    outline = NavyOutline,
    error = LudoRed
)

@Composable
fun LudoFriendsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LudoColorScheme,
        content = content
    )
}
