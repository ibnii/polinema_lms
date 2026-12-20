package id.polinema.lms.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Palet "Aplikasi Hangat": dasar krem hangat, kartu putih, satu warna aksi biru yang hanya
 * dipakai untuk elemen yang bisa ditekan, dan warna status (amber Draft, hijau Terkumpul,
 * merah Terlewat) yang hanya muncul di tempat yang membawa makna.
 */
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
    /** Warna bayangan lembut kartu (cokelat hangat, bukan abu netral). */
    val shadow: Color,
    val isDark: Boolean,
)

val LightPolinemaColors = PolinemaSemanticColors(
    ground = Color(0xFFFBF7F2),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceSubtle = Color(0xFFF3ECE3),
    hairline = Color(0xFFEADFD2),
    textPrimary = Color(0xFF1F1B16),
    textSecondary = Color(0xFF6B6259),
    primaryBlue = Color(0xFF3D5AFE),
    onPrimaryBlue = Color(0xFFFFFFFF),
    primarySoftBg = Color(0xFFE7EAFF),
    primarySoftFg = Color(0xFF2638C7),
    dangerFg = Color(0xFFC0261C),
    dangerBg = Color(0xFFFDE5E1),
    draftAmberFg = Color(0xFFA75A06),
    draftAmberBg = Color(0xFFFEF1CF),
    submittedGreenFg = Color(0xFF15803D),
    submittedGreenBg = Color(0xFFDDF5E5),
    shadow = Color(0xFF5B3A1A),
    isDark = false,
)

val DarkPolinemaColors = PolinemaSemanticColors(
    ground = Color(0xFF16120E),
    surfaceCard = Color(0xFF231E19),
    surfaceSubtle = Color(0xFF2E2822),
    hairline = Color(0xFF3B342C),
    textPrimary = Color(0xFFF7F1E9),
    textSecondary = Color(0xFFB8AEA2),
    primaryBlue = Color(0xFF93A3FF),
    onPrimaryBlue = Color(0xFF0E1446),
    primarySoftBg = Color(0xFF283062),
    primarySoftFg = Color(0xFFD9DEFF),
    dangerFg = Color(0xFFFF9C91),
    dangerBg = Color(0xFF42201B),
    draftAmberFg = Color(0xFFFBC04B),
    draftAmberBg = Color(0xFF3D2D10),
    submittedGreenFg = Color(0xFF7BE3A9),
    submittedGreenBg = Color(0xFF15372A),
    shadow = Color(0xFF000000),
    isDark = true,
)

val LocalPolinemaColors = staticCompositionLocalOf { LightPolinemaColors }

/** Warna identitas mata kuliah: [accent] untuk titik/teks kode, [soft] untuk latar lembut. Token "slate" (warisan) dipetakan ke koral agar tidak ada MK berwarna abu. */
@Immutable
data class CourseColor(val accent: Color, val soft: Color)

private val LIGHT_COURSE = mapOf(
    "blue" to CourseColor(Color(0xFF2F6FDE), Color(0xFFE3EDFF)),
    "indigo" to CourseColor(Color(0xFF5B4BDB), Color(0xFFEAE7FF)),
    "violet" to CourseColor(Color(0xFF9333C9), Color(0xFFF4E6FF)),
    "emerald" to CourseColor(Color(0xFF0E8A5F), Color(0xFFDDF5EA)),
    "teal" to CourseColor(Color(0xFF0B7F86), Color(0xFFDDF3F3)),
    "amber" to CourseColor(Color(0xFFB45F06), Color(0xFFFFF0D6)),
    "rose" to CourseColor(Color(0xFFD03A63), Color(0xFFFFE4EB)),
    "slate" to CourseColor(Color(0xFFC8501F), Color(0xFFFFE7DA)),
)

private val DARK_COURSE = mapOf(
    "blue" to CourseColor(Color(0xFF8FB4FF), Color(0xFF1F2C45)),
    "indigo" to CourseColor(Color(0xFFADA4FF), Color(0xFF29254A)),
    "violet" to CourseColor(Color(0xFFD9A5FF), Color(0xFF34224A)),
    "emerald" to CourseColor(Color(0xFF7FDDB6), Color(0xFF143A2D)),
    "teal" to CourseColor(Color(0xFF7FD6DA), Color(0xFF123839)),
    "amber" to CourseColor(Color(0xFFF7C46C), Color(0xFF3D2E12)),
    "rose" to CourseColor(Color(0xFFFF9DB6), Color(0xFF441E2A)),
    "slate" to CourseColor(Color(0xFFFFA27C), Color(0xFF45241A)),
)

fun courseColorFor(token: String, dark: Boolean): CourseColor =
    (if (dark) DARK_COURSE else LIGHT_COURSE)[token] ?: (if (dark) DARK_COURSE else LIGHT_COURSE).getValue("slate")
