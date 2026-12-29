package com.igonso.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

enum class IgonsoPalette(val id: String, val displayName: String, val accent: Color, val secondary: Color) {
    LINEAR("linear", "Linear", Color(0xFF5E6AD2), Color(0xFF8B93F8)),
    VERCEL("vercel", "Vercel", Color(0xFFEDEDED), Color(0xFF888888)),
    RAYCAST("raycast", "Raycast", Color(0xFFFF6363), Color(0xFFFFA07A)),
    DRACULA("dracula", "Dracula", Color(0xFFBD93F9), Color(0xFFFF79C6)),
    CATPPUCCIN("catppuccin", "Catppuccin", Color(0xFF89B4FA), Color(0xFFF5C2E7));

    companion object {
        fun fromId(id: String): IgonsoPalette = entries.firstOrNull { it.id == id } ?: LINEAR
    }
}

object OledColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF0A0A0D)
    val SurfaceElevated = Color(0xFF131318)
    val SurfaceHighest = Color(0xFF1B1B22)
    val Hairline = Color(0xFF22222A)
    val BorderSubtle = Color.White.copy(alpha = 0.08f)
    val BorderStrong = Color.White.copy(alpha = 0.16f)
    val TextPrimary = Color(0xFFF4F4F8)
    val TextSecondary = Color(0xFF8E8E98)
    val TextMuted = Color(0xFF5A5A66)
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFF87171)
}

@Composable
fun IgonsoTheme(
    palette: IgonsoPalette = IgonsoPalette.LINEAR,
    content: @Composable () -> Unit,
) {
    // Memoized luminance-aware pure-OLED Material 3 ColorScheme (zero per-recomposition allocation)
    val scheme = remember(palette) {
        val onAccent = if (palette.accent.luminance() > 0.35f) Color.Black else Color.White
        val onSecondary = if (palette.secondary.luminance() > 0.35f) Color.Black else Color.White
        darkColorScheme(
            primary = palette.accent,
            onPrimary = onAccent,
            primaryContainer = palette.accent.copy(alpha = 0.22f),
            onPrimaryContainer = palette.accent,
            secondary = palette.secondary,
            onSecondary = onSecondary,
            background = OledColors.Background,
            onBackground = OledColors.TextPrimary,
            surface = OledColors.Surface,
            onSurface = OledColors.TextPrimary,
            surfaceVariant = OledColors.SurfaceElevated,
            onSurfaceVariant = OledColors.TextSecondary,
            surfaceContainerLowest = OledColors.Background,
            surfaceContainerLow = Color(0xFF060608),
            surfaceContainer = OledColors.Surface,
            surfaceContainerHigh = OledColors.SurfaceElevated,
            surfaceContainerHighest = Color(0xFF1B1B22),
            outline = OledColors.Hairline,
            error = OledColors.Danger,
            onError = Color.Black,
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        content = content,
    )
}
