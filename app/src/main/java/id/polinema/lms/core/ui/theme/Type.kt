package id.polinema.lms.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import id.polinema.lms.R

/** Nunito variable (SIL OFL), dibundel di res/font; setiap bobot memilih sumbu `wght` sendiri. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun nunito(weight: FontWeight) = Font(
    resId = R.font.nunito,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Nunito = FontFamily(
    nunito(FontWeight.Normal),
    nunito(FontWeight.Medium),
    nunito(FontWeight.SemiBold),
    nunito(FontWeight.Bold),
    nunito(FontWeight.ExtraBold),
)

/** Angka tabular untuk jam, countdown, minggu, dan nilai. */
const val TABULAR = "tnum, lnum"

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = Nunito,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

val PolinemaTypography = Typography(
    displaySmall = style(34, 40, FontWeight.ExtraBold, -0.8),
    headlineLarge = style(30, 36, FontWeight.ExtraBold, -0.6),
    headlineMedium = style(26, 32, FontWeight.ExtraBold, -0.5),
    headlineSmall = style(22, 28, FontWeight.Bold, -0.3),
    titleLarge = style(20, 26, FontWeight.Bold, -0.2),
    titleMedium = style(17, 23, FontWeight.Bold, -0.1),
    titleSmall = style(15, 20, FontWeight.Bold),
    bodyLarge = style(16, 24, FontWeight.Medium),
    bodyMedium = style(14, 21, FontWeight.Medium),
    bodySmall = style(13, 18, FontWeight.Medium),
    labelLarge = style(15, 20, FontWeight.ExtraBold, 0.1),
    labelMedium = style(13, 16, FontWeight.Bold, 0.1),
    labelSmall = style(11, 14, FontWeight.ExtraBold, 0.3),
)
