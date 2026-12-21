package id.polinema.lms.core.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.LocalAutofillHighlightColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import id.polinema.lms.core.model.ThemeMode

private fun toLightScheme(c: PolinemaSemanticColors) = lightColorScheme(
    primary = c.primaryBlue,
    onPrimary = c.onPrimaryBlue,
    primaryContainer = c.primarySoftBg,
    onPrimaryContainer = c.primarySoftFg,
    secondaryContainer = c.primarySoftBg,
    onSecondaryContainer = c.primarySoftFg,
    background = c.ground,
    onBackground = c.textPrimary,
    surface = c.surfaceCard,
    onSurface = c.textPrimary,
    surfaceVariant = c.surfaceSubtle,
    onSurfaceVariant = c.textSecondary,
    surfaceContainerLowest = c.surfaceCard,
    surfaceContainerLow = c.ground,
    surfaceContainer = c.surfaceCard,
    surfaceContainerHigh = c.surfaceCard,
    surfaceContainerHighest = c.surfaceSubtle,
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
    secondaryContainer = c.primarySoftBg,
    onSecondaryContainer = c.primarySoftFg,
    background = c.ground,
    onBackground = c.textPrimary,
    surface = c.surfaceCard,
    onSurface = c.textPrimary,
    surfaceVariant = c.surfaceSubtle,
    onSurfaceVariant = c.textSecondary,
    surfaceContainerLowest = c.ground,
    surfaceContainerLow = c.ground,
    surfaceContainer = c.surfaceCard,
    surfaceContainerHigh = c.surfaceCard,
    surfaceContainerHighest = c.surfaceSubtle,
    outline = c.hairline,
    outlineVariant = c.hairline,
    error = c.dangerFg,
    errorContainer = c.dangerBg,
)

val PolinemaShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Token gerak: ease-out eksponensial, durasi produk (150–250 ms). */
object PolinemaMotion {
    val EaseOut: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    const val SHORT = 160
    const val MEDIUM = 240
    const val LONG = 360
}

/** True bila pengguna mematikan animasi sistem (Opsi Developer / Aksesibilitas). */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun PolinemaLmsTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val semantic = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) DarkPolinemaColors else LightPolinemaColors
        ThemeMode.DARK -> DarkPolinemaColors
        ThemeMode.LIGHT -> LightPolinemaColors
        ThemeMode.GITHUB_DARK -> GithubDarkPolinemaColors
    }
    val isDark = semantic.isDark
    val colorScheme = if (isDark) toDarkScheme(semantic) else toLightScheme(semantic)
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    CompositionLocalProvider(
        LocalPolinemaColors provides semantic,
        LocalReducedMotion provides reducedMotion,
        // Sorotan autofill Compose digambar sebagai kotak di ATAS isian (menutupi teks, garis tepi,
        // dan sudut bulat), jadi dimatikan; isian yang terisi sudah jelas dari teksnya.
        LocalAutofillHighlightColor provides Color.Transparent,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PolinemaTypography,
            shapes = PolinemaShapes,
            content = content,
        )
    }
}

object PolinemaTheme {
    val colors: PolinemaSemanticColors
        @Composable get() = LocalPolinemaColors.current
}
