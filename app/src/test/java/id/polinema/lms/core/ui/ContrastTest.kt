package id.polinema.lms.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.ui.theme.DarkPolinemaColors
import id.polinema.lms.core.ui.theme.GithubDarkPolinemaColors
import id.polinema.lms.core.ui.theme.LightPolinemaColors
import id.polinema.lms.core.ui.theme.courseColorFor
import org.junit.Assert.assertTrue
import org.junit.Test

/** Poin 43: teks kecil di pil dan monogram minimal 4,5:1 (WCAG AA). */
class ContrastTest {

    private fun ratio(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun smallTextIsReadableInEveryTheme() {
        val failures = mutableListOf<String>()
        fun check(name: String, fg: Color, bg: Color) = ratio(fg, bg).let { if (it < 4.5f) failures += "$name $it" }
        for ((theme, c) in mapOf("terang" to LightPolinemaColors, "gelap" to DarkPolinemaColors, "github" to GithubDarkPolinemaColors)) {
            check("$theme terkumpul", c.submittedGreenFg, c.submittedGreenBg)
            check("$theme draft", c.draftAmberFg, c.draftAmberBg)
            check("$theme terlewat", c.dangerFg, c.dangerBg)
            check("$theme biru lembut", c.primarySoftFg, c.primarySoftBg)
            check("$theme netral", c.textSecondary, c.surfaceSubtle)
            check("$theme sekunder", c.textSecondary, c.ground)
        }
        for (token in CourseFilter.COURSE_COLOR_TOKENS) for (dark in listOf(false, true)) {
            courseColorFor(token, dark).let { check("matkul $token gelap=$dark", it.accent, it.soft) }
        }
        assertTrue(failures.joinToString(), failures.isEmpty())
    }
}
