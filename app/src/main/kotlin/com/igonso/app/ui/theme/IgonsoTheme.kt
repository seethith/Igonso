package com.igonso.app.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.igonso.app.ui.interaction.PressFeedbackIndication
import com.igonso.app.ui.interaction.ProvideScrollEdgeFeedback

/**
 * 1:1 Hitonsee 5-preset OLED dark palette system (Linear, Vercel, Raycast, Dracula, Catppuccin).
 * Preserves persisted enum IDs (`linear`, `vercel`, `raycast`, `dracula`, `catppuccin`).
 */
enum class IgonsoPalette(
    val id: String,
    val displayName: String,
    val accent: Color,
    val secondary: Color,
    val tertiary: Color,
    val error: Color,
) {
    LINEAR(
        id = "linear",
        displayName = "Linear",
        accent = Color(0xFFA5ADFF),
        secondary = Color(0xFFB4BCD0),
        tertiary = Color(0xFFC6A7FF),
        error = Color(0xFFFF8A99),
    ),
    VERCEL(
        id = "vercel",
        displayName = "Vercel",
        accent = Color(0xFF50A8FF),
        secondary = Color(0xFFA1A1A1),
        tertiary = Color(0xFFC472FB),
        error = Color(0xFFFF5E63),
    ),
    RAYCAST(
        id = "raycast",
        displayName = "Raycast",
        accent = Color(0xFFFF6363),
        secondary = Color(0xFFB9BBC6),
        tertiary = Color(0xFFC6A0F6),
        error = Color(0xFFFF9B8E),
    ),
    DRACULA(
        id = "dracula",
        displayName = "Dracula",
        accent = Color(0xFFBD93F9),
        secondary = Color(0xFF8BE9FD),
        tertiary = Color(0xFFFF79C6),
        error = Color(0xFFFF5555),
    ),
    CATPPUCCIN(
        id = "catppuccin",
        displayName = "Catppuccin",
        accent = Color(0xFFCBA6F7),
        secondary = Color(0xFF89B4FA),
        tertiary = Color(0xFF94E2D5),
        error = Color(0xFFF38BA8),
    );

    companion object {
        fun fromId(id: String): IgonsoPalette = entries.firstOrNull { it.id == id } ?: LINEAR
    }
}

val LocalIgonsoPalette = staticCompositionLocalOf { IgonsoPalette.LINEAR }

/**
 * 1:1 Hitonsee "方向 3 · 纯黑无界 OLED" neutral color steps:
 * True #000000 canvas + zero-purple pure obsidian containers so colorful manga covers pop cleanly.
 */
object OledColors {
    val Background = Color(0xFF000000)
    val SurfaceLowest = Color(0xFF000000)
    val SurfaceLow = Color(0xFF0A0A0D)
    val Surface = Color(0xFF101014)
    val SurfaceElevated = Color(0xFF17171C)
    val SurfaceHighest = Color(0xFF212128)
    val SurfaceVariant = Color(0xFF24252B)

    val Hairline = Color(0xFF282930)
    val BorderSubtle = Color.White.copy(alpha = 0.08f)
    val BorderStrong = Color.White.copy(alpha = 0.16f)

    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF8E929C)
    val TextMuted = Color(0xFF5A5D66)

    val Success = Color(0xFF4CAF50)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFFF6B6B)
}

private fun TextStyle.withTabularNumbers(): TextStyle = copy(fontFeatureSettings = "tnum")

private val BaseTypography = Typography()

/** Hitonsee AppTypography: Material 3 scale with tabular numerals (`tnum`) everywhere. */
private val IgonsoTypography = Typography(
    displayLarge = BaseTypography.displayLarge.withTabularNumbers(),
    displayMedium = BaseTypography.displayMedium.withTabularNumbers(),
    displaySmall = BaseTypography.displaySmall.withTabularNumbers(),
    headlineLarge = BaseTypography.headlineLarge.withTabularNumbers(),
    headlineMedium = BaseTypography.headlineMedium.withTabularNumbers(),
    headlineSmall = BaseTypography.headlineSmall.withTabularNumbers(),
    titleLarge = BaseTypography.titleLarge.withTabularNumbers(),
    titleMedium = BaseTypography.titleMedium.withTabularNumbers(),
    titleSmall = BaseTypography.titleSmall.withTabularNumbers(),
    bodyLarge = BaseTypography.bodyLarge.withTabularNumbers(),
    bodyMedium = BaseTypography.bodyMedium.withTabularNumbers(),
    bodySmall = BaseTypography.bodySmall.withTabularNumbers(),
    labelLarge = BaseTypography.labelLarge.withTabularNumbers(),
    labelMedium = BaseTypography.labelMedium.withTabularNumbers(),
    labelSmall = BaseTypography.labelSmall.withTabularNumbers(),
)

/** Hitonsee AppShapes: crisp 6dp / 10dp / 16dp / 24dp / 32dp geometry. */
private val IgonsoShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun IgonsoTheme(
    palette: IgonsoPalette = IgonsoPalette.LINEAR,
    content: @Composable () -> Unit,
) {
    val scheme = remember(palette) {
        val onPrimary = if (palette.accent.luminance() > 0.35f) Color(0xFF0A0B0E) else Color.White
        val onSecondary = if (palette.secondary.luminance() > 0.35f) Color(0xFF14161C) else Color.White
        val onTertiary = if (palette.tertiary.luminance() > 0.35f) Color(0xFF1C0D12) else Color.White
        val onError = if (palette.error.luminance() > 0.35f) Color(0xFF1A080A) else Color.White

        darkColorScheme(
            primary = palette.accent,
            onPrimary = onPrimary,
            primaryContainer = palette.accent.copy(alpha = 0.18f),
            onPrimaryContainer = palette.accent,
            secondary = palette.secondary,
            onSecondary = onSecondary,
            secondaryContainer = palette.secondary.copy(alpha = 0.16f),
            onSecondaryContainer = palette.secondary,
            tertiary = palette.tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = palette.tertiary.copy(alpha = 0.18f),
            onTertiaryContainer = palette.tertiary,
            error = palette.error,
            onError = onError,
            errorContainer = Color(0xFF3A1216),
            onErrorContainer = Color(0xFFFFDAD6),
            background = OledColors.Background,
            onBackground = OledColors.TextPrimary,
            surface = OledColors.Background,
            onSurface = OledColors.TextPrimary,
            surfaceVariant = OledColors.SurfaceVariant,
            onSurfaceVariant = OledColors.TextSecondary,
            outline = OledColors.TextMuted,
            outlineVariant = OledColors.Hairline,
            scrim = Color.Black,
            inverseSurface = OledColors.TextPrimary,
            inverseOnSurface = Color(0xFF111215),
            surfaceDim = OledColors.Background,
            surfaceBright = Color(0xFF23242A),
            surfaceContainerLowest = OledColors.SurfaceLowest,
            surfaceContainerLow = OledColors.SurfaceLow,
            surfaceContainer = OledColors.Surface,
            surfaceContainerHigh = OledColors.SurfaceElevated,
            surfaceContainerHighest = OledColors.SurfaceHighest,
        )
    }
    val pressIndication = remember { PressFeedbackIndication(ripple()) }
    CompositionLocalProvider(
        LocalIgonsoPalette provides palette,
        LocalIndication provides pressIndication,
    ) {
        ProvideScrollEdgeFeedback {
            MaterialTheme(
                colorScheme = scheme,
                typography = IgonsoTypography,
                shapes = IgonsoShapes,
                content = content,
            )
        }
    }
}
