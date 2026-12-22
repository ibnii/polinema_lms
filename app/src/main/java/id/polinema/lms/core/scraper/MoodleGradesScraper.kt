package id.polinema.lms.core.scraper

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.model.CourseGradeReport
import id.polinema.lms.core.model.GradeItem
import id.polinema.lms.core.model.OverviewGradeRow
import id.polinema.lms.core.network.SessionCoordinator
import org.jsoup.Jsoup
import java.util.Locale

class MoodleGradesScraper(
    private val coordinator: SessionCoordinator,
    private val moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
) {
    suspend fun fetchOverviewGrades(activeCourseIds: Set<String>): List<OverviewGradeRow> = withContext(Dispatchers.Default) {
        val html = coordinator.fetchMoodleHtml("${moodleBaseUrl}grade/report/overview/index.php")
        parseOverviewGradeReport(html, activeCourseIds)
    }

    suspend fun fetchCourseGrades(courseId: String): CourseGradeReport = withContext(Dispatchers.Default) {
        val html = coordinator.fetchMoodleHtml("${moodleBaseUrl}grade/report/user/index.php?id=${MoodleUrlSecurity.requireMoodleId(courseId)}")
        parseUserGradeReport(html, courseId, moodleBaseUrl)
    }

    companion object {
        private fun cleanCell(raw: String): String = raw.replace(Regex("""\s+"""), " ").trim().ifBlank { "-" }

        fun parseUserGradeReport(
            html: String,
            courseId: String,
            moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
        ): CourseGradeReport {
            val doc = Jsoup.parse(html)
            if (doc.select("table.user-grade").isEmpty()) {
                throw ScraperParseException("nilai Moodle", "${moodleBaseUrl}grade/report/user/index.php?id=$courseId")
            }

            val rawHeading = doc.selectFirst("[role=main] h1, #page-header h1, h1")?.text()?.trim()
                ?: "Mata Kuliah #$courseId"
            val cleanedHeading = rawHeading.replace(Regex(""":\s*View:\s*User report.*$""", RegexOption.IGNORE_CASE), "").trim()

            val items = mutableListOf<GradeItem>()
            var totalGrade = "-"
            var totalRange = "0–100"
            var totalPercentage = "-"

            doc.select("table.user-grade tbody tr").forEachIndexed { idx, row ->
                val th = row.selectFirst("th") ?: return@forEachIndexed
                if (th.hasClass("category")) return@forEachIndexed
                val titleText = th.text().replace(Regex("""\s+"""), " ").trim()
                if (titleText.isBlank()) return@forEachIndexed

                val lower = titleText.lowercase(Locale.ROOT)
                val isTotal = th.hasClass("baggt") || th.hasClass("baggb") ||
                    lower.contains("course total") || lower.contains("total kursus")

                val link = th.selectFirst("a[href]")
                val href = link?.attr("href")
                val cmid = href?.let { Regex("""mod/assign/view\.php\?id=(\d+)""").find(it)?.groupValues?.getOrNull(1) }

                val weight = cleanCell(row.select("td.column-weight").text())
                val grade = cleanCell(row.select("td.column-grade").text())
                val range = cleanCell(row.select("td.column-range").text())
                val percentage = cleanCell(row.select("td.column-percentage").text())
                val feedbackHtml = MoodleUrlSecurity.sanitizeHtml(row.select("td.column-feedback").html())
                val contribution = cleanCell(row.select("td.column-contributiontocoursetotal").text())

                if (isTotal) {
                    totalGrade = grade
                    totalRange = range
                    totalPercentage = percentage
                    return@forEachIndexed
                }

                items += GradeItem(
                    id = if (cmid != null) "grade_$cmid" else "grade_$idx",
                    title = link?.text()?.trim()?.ifBlank { titleText } ?: titleText,
                    url = href?.let { MoodleUrlSecurity.safeResolveMoodleUrl(it, moodleBaseUrl).takeIf(String::isNotBlank) },
                    cmid = cmid,
                    weight = weight,
                    grade = grade,
                    range = range,
                    percentage = percentage,
                    feedbackHtml = feedbackHtml,
                    contribution = contribution,
                    isTotal = false,
                )
            }

            return CourseGradeReport(
                courseId = courseId,
                courseTitle = CourseFilter.cleanCourseName(cleanedHeading),
                totalGrade = totalGrade,
                totalRange = totalRange,
                totalPercentage = totalPercentage,
                items = items,
            )
        }

        fun parseOverviewGradeReport(html: String, activeCourseIds: Set<String>): List<OverviewGradeRow> {
            val doc = Jsoup.parse(html)
            val rows = mutableListOf<OverviewGradeRow>()
            for (tr in doc.select("table#overview-grade tbody tr")) {
                val cells = tr.select("td")
                if (cells.size < 2) continue
                val link = cells[0].selectFirst("a[href]") ?: continue
                val courseId = Regex("""[?&]id=(\d+)""").find(link.attr("href"))?.groupValues?.getOrNull(1) ?: continue
                val rawTitle = link.text().replace(Regex("""\s+"""), " ").trim()
                val grade = cleanCell(cells[1].text())
                rows += OverviewGradeRow(
                    courseId = courseId,
                    courseTitle = CourseFilter.cleanCourseName(rawTitle),
                    grade = grade,
                    isActiveSemester = activeCourseIds.contains(courseId),
                )
            }
            return rows
        }
    }
}
