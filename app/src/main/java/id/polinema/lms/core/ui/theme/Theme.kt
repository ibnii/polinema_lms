package id.polinema.lms.core.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import id.polinema.lms.core.model.ThemeMode

private fun toLightScheme(c: PolinemaSemanticColors) = lightColorScheme(
    primary = c.primaryBlue,
    onPrimary = c.onPrimaryBlue,
    primaryContainer = c.primarySoftBg,
    onPrimaryContainer = c.primarySoftFg,
    background = c.ground,
    onBackground = c.textPrimary,
    surface = c.surfaceCard,
    onSurface = c.textPrimary,
    surfaceVariant = c.surfaceSubtle,
    onSurfaceVariant = c.textSecondary,
    outline = c.hairline,
    outlineVariant = c.hairline,
    error = c.dangerFg,
    errorContainer = c.dangerBg,
)

private fun toDarkScheme(c: PolinemaSemanticColors) = darkColorScheme(
    primary = c.primaryBlue,
    onPrimary = c.onPrimaryBlue,
    primaryContainer = c.primarySoftBg,
    onPrimaryContainer = c.primarySoftFg,
    background = c.ground,
    onBackground = c.textPrimary,
    surface = c.surfaceCard,
    onSurface = c.textPrimary,
    surfaceVariant = c.surfaceSubtle,
    onSurfaceVariant = c.textSecondary,
    outline = c.hairline,
    outlineVariant = c.hairline,
    error = c.dangerFg,
    errorContainer = c.dangerBg,
)

@Composable
fun PolinemaLmsTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val semantic = if (isDark) DarkPolinemaColors else LightPolinemaColors
    val colorScheme = if (isDark) toDarkScheme(semantic) else toLightScheme(semantic)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(LocalPolinemaColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PolinemaTypography,
            content = content,
        )
    }
}

object PolinemaTheme {
    val colors: PolinemaSemanticColors
        @Composable get() = LocalPolinemaColors.current
}
