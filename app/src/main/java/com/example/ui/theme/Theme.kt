package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class HearthExtendedColors(
    val safeAccent: Color,
    val safeContainer: Color,
    val warmthAccent: Color,
    val amberSoft: Color,
    val bubbleOutgoing: Color,
    val bubbleIncoming: Color,
    val subtleDivider: Color,
    val mutedText: Color,
    val isDark: Boolean
)

val LocalHearthColors = staticCompositionLocalOf {
    HearthExtendedColors(
        safeAccent = CeladonSafe,
        safeContainer = CeladonSafeSoft,
        warmthAccent = WarmthCoral,
        amberSoft = HearthAmberSoft,
        bubbleOutgoing = DuskBubbleOutgoing,
        bubbleIncoming = DuskBubbleIncoming,
        subtleDivider = DuskOutlineSubtle,
        mutedText = DuskTextMuted,
        isDark = true
    )
}

private val DuskColorScheme = darkColorScheme(
    primary = HearthAmber,
    onPrimary = HearthAmberOnPrimary,
    primaryContainer = HearthAmberSoft,
    onPrimaryContainer = DuskTextPrimary,
    secondary = CeladonSafe,
    onSecondary = Color(0xFF0E1B18),
    secondaryContainer = CeladonSafeSoft,
    onSecondaryContainer = DuskTextPrimary,
    tertiary = WarmthCoral,
    onTertiary = Color(0xFF21110D),
    background = DuskBackground,
    onBackground = DuskTextPrimary,
    surface = DuskSurface,
    onSurface = DuskTextPrimary,
    surfaceVariant = DuskSurfaceElevated,
    onSurfaceVariant = DuskTextSecondary,
    surfaceContainerLowest = DuskBackground,
    surfaceContainerLow = DuskSurface,
    surfaceContainer = DuskSurfaceElevated,
    surfaceContainerHigh = DuskSurfaceHigh,
    surfaceContainerHighest = Color(0xFF2F3B37),
    outline = DuskOutline,
    outlineVariant = DuskOutlineSubtle,
    error = Color(0xFFE58C80),
    onError = Color(0xFF2B100D)
)

private val DawnColorScheme = lightColorScheme(
    primary = DawnTerracotta,
    onPrimary = DawnTerracottaOnPrimary,
    primaryContainer = DawnTerracottaSoft,
    onPrimaryContainer = DawnTextPrimary,
    secondary = DawnCeladon,
    onSecondary = Color(0xFFF6FBF9),
    secondaryContainer = DawnCeladonSoft,
    onSecondaryContainer = DawnTextPrimary,
    tertiary = Color(0xFFC46B55),
    onTertiary = Color(0xFFFFF8F5),
    background = DawnBackground,
    onBackground = DawnTextPrimary,
    surface = DawnSurface,
    onSurface = DawnTextPrimary,
    surfaceVariant = DawnSurfaceElevated,
    onSurfaceVariant = DawnTextSecondary,
    surfaceContainerLowest = Color(0xFFFAF7F1),
    surfaceContainerLow = DawnSurface,
    surfaceContainer = DawnSurfaceElevated,
    surfaceContainerHigh = DawnSurfaceHigh,
    surfaceContainerHighest = Color(0xFFCEC6B7),
    outline = DawnOutline,
    outlineVariant = DawnOutlineSubtle,
    error = Color(0xFFB33E33),
    onError = Color(0xFFFFF8F6)
)

val HearthShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun HearthTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DuskColorScheme else DawnColorScheme
    val extendedColors = if (darkTheme) {
        HearthExtendedColors(
            safeAccent = CeladonSafe,
            safeContainer = CeladonSafeSoft,
            warmthAccent = WarmthCoral,
            amberSoft = HearthAmberSoft,
            bubbleOutgoing = DuskBubbleOutgoing,
            bubbleIncoming = DuskBubbleIncoming,
            subtleDivider = DuskOutlineSubtle,
            mutedText = DuskTextMuted,
            isDark = true
        )
    } else {
        HearthExtendedColors(
            safeAccent = DawnCeladon,
            safeContainer = DawnCeladonSoft,
            warmthAccent = Color(0xFFC46B55),
            amberSoft = DawnTerracottaSoft,
            bubbleOutgoing = DawnBubbleOutgoing,
            bubbleIncoming = DawnBubbleIncoming,
            subtleDivider = DawnOutlineSubtle,
            mutedText = DawnTextMuted,
            isDark = false
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalHearthColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HearthTypography,
            shapes = HearthShapes,
            content = content
        )
    }
}
