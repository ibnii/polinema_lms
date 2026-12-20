package id.polinema.lms.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class PolinemaSemanticColors(
    val ground: Color,
    val surfaceCard: Color,
    val surfaceSubtle: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val primaryBlue: Color,
    val onPrimaryBlue: Color,
    val primarySoftBg: Color,
    val primarySoftFg: Color,
    val dangerFg: Color,
    val dangerBg: Color,
    val draftAmberFg: Color,
    val draftAmberBg: Color,
    val submittedGreenFg: Color,
    val submittedGreenBg: Color,
)

val LightPolinemaColors = PolinemaSemanticColors(
    ground = Color(0xFFF6F7F9),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFF4F4F5),
    hairline = Color(0xFFE4E4E7),
    textPrimary = Color(0xFF09090B),
    textSecondary = Color(0xFF52525B),
    primaryBlue = Color(0xFF1D4ED8),
    onPrimaryBlue = Color(0xFFFFFFFF),
    primarySoftBg = Color(0xFFDBEAFE),
    primarySoftFg = Color(0xFF1E40AF),
    dangerFg = Color(0xFFB91C1C),
    dangerBg = Color(0xFFFEE2E2),
    draftAmberFg = Color(0xFFB45309),
    draftAmberBg = Color(0xFFFEF3C7),
    submittedGreenFg = Color(0xFF15803D),
    submittedGreenBg = Color(0xFFDCFCE7),
)

val DarkPolinemaColors = PolinemaSemanticColors(
    ground = Color(0xFF0B0E14),
    surfaceCard = Color(0xFF141923),
    surfaceSubtle = Color(0xFF1C2230),
    hairline = Color(0xFF2A3244),
    textPrimary = Color(0xFFF4F4F6),
    textSecondary = Color(0xFFA1A7B8),
    primaryBlue = Color(0xFF60A5FA),
    onPrimaryBlue = Color(0xFF0B1120),
    primarySoftBg = Color(0xFF1E3A5F),
    primarySoftFg = Color(0xFFDBEAFE),
    dangerFg = Color(0xFFFDA4AF),
    dangerBg = Color(0xFF3B1220),
    draftAmberFg = Color(0xFFFBBF24),
    draftAmberBg = Color(0xFF362409),
    submittedGreenFg = Color(0xFF6EE7B7),
    submittedGreenBg = Color(0xFF0A2E22),
)

val LocalPolinemaColors = staticCompositionLocalOf { LightPolinemaColors }
