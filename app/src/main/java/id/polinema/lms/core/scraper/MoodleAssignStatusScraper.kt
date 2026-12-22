package id.polinema.lms.core.scraper

import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.network.HasUserMessage
import id.polinema.lms.core.network.SessionCoordinator
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

data class VerifiedTaskStatus(
    val status: TaskStatus,
    val submissionInfo: String?,
    val isWrongClass: Boolean,
)

/** Server Moodle kampus sedang sibuk/throttling; dipakai limiter adaptif untuk menurunkan laju. */
class MoodleServerBusyException(val httpCode: Int) :
    IOException("Server Moodle sedang sibuk (HTTP $httpCode). Silakan coba lagi."), HasUserMessage

class MoodleAssignStatusScraper(
    private val coordinator: SessionCoordinator,
    private val moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
) {
    suspend fun verifyTaskStatus(cmid: String, userClass: String?): VerifiedTaskStatus = withContext(Dispatchers.Default) {
        val url = "${moodleBaseUrl}mod/assign/view.php?id=${MoodleUrlSecurity.requireMoodleId(cmid)}"
        val res = coordinator.fetchMoodleResponse(url)
        if (res.code == 429 || res.code in 500..599) throw MoodleServerBusyException(res.code)
        if (!res.isSuccessful) throw ScraperParseException(PAGE_NAME, url, "HTTP ${res.code}")
        parseStatus(res.body, res.finalUrl, userClass, cmid)
    }

    companion object {
        internal const val PAGE_NAME = "tugas Moodle"

        /** Penanda bawaan Moodle bahwa halaman ini benar-benar halaman tugas (`mod/assign`). */
        private val ASSIGN_PAGE_MARKERS = listOf(
            "page-mod-assign", "path-mod-assign", "submissionstatus", "id=\"intro\"", "editsubmission",
        )
        private val ERROR_PAGE_MARKERS = listOf("data-rel=\"fatalerror\"", "id=\"page-login")

        private fun isAssignmentPage(lowerHtml: String): Boolean =
            ASSIGN_PAGE_MARKERS.any { it in lowerHtml } && ERROR_PAGE_MARKERS.none { it in lowerHtml }

        private val DRAFT_MARKERS = listOf("submissionstatusdraft", "draft (not submitted)", "draf (belum")
        private val SUBMIT_MARKERS = listOf(
            "submissionstatussubmitted",
            "submitted for grading",
            "assignment was submitted",
            "sudah dikumpulkan untuk dinilai",
            "diserahkan untuk dinilai",
            "diajukan untuk dinilai",
            "telah dikumpulkan",
            "telah diserahkan",
        )
        private val RESTRICTION_RE = Regex(
            """(?:you\s+belong\s+to|anda\s+termasuk\s+dalam)\s+([^.\n]+)""",
            RegexOption.IGNORE_CASE,
        )

        /**
         * @throws ScraperParseException bila [html] bukan halaman tugas (login, error, atau struktur
         *   asing): status yang sudah diketahui harus dipertahankan, bukan ditimpa "belum dikumpulkan".
         */
        fun parseStatus(
            html: String,
            finalUrl: String,
            userClass: String?,
            cmid: String? = null,
        ): VerifiedTaskStatus {
            val lower = html.lowercase(Locale.ROOT)
            val isRedirected = finalUrl.contains("course/view.php") || finalUrl.contains("enrol")
            val needsDom = DRAFT_MARKERS.any { lower.contains(it) } ||
                SUBMIT_MARKERS.any { lower.contains(it) } ||
                lower.contains("submissionstatustable") ||
                lower.contains("fileuploadsubmission") ||
                lower.contains("you belong to") ||
                lower.contains("anda termasuk dalam")

            if (!needsDom) {
                if (!isAssignmentPage(lower)) throw ScraperParseException(PAGE_NAME, finalUrl)
                return VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = false)
            }

            val doc = Jsoup.parse(html)
            val statusTable = doc.selectFirst(".submissionstatustable")
            val hasTable = statusTable != null
            var status = TaskStatus.PENDING

            val draftNodes = if (hasTable) statusTable!!.select(".submissionstatusdraft") else doc.select(".submissionstatusdraft")
            val submittedNodes = if (hasTable) statusTable!!.select(".submissionstatussubmitted") else doc.select(".submissionstatussubmitted")
            val statusRows = if (hasTable) statusTable!!.select("tr") else doc.select("tr")

            if (draftNodes.isNotEmpty() || (!hasTable && lower.contains("submissionstatusdraft"))) {
                status = TaskStatus.DRAFT
            } else if (submittedNodes.isNotEmpty() || (!hasTable && lower.contains("submissionstatussubmitted"))) {
                status = TaskStatus.SUBMITTED
            } else {
                for (tr in statusRows) {
                    val cells = tr.select("th, td")
                    if (cells.size < 2) continue
                    val key = cells[0].text().trim().lowercase(Locale.ROOT)
                    val value = cells[1].text().trim().lowercase(Locale.ROOT)
                    if (listOf("submission status", "status pengajuan", "status penyerahan", "status tugas").any { key.contains(it) }) {
                        if (value.contains("draft") || value.contains("draf")) {
                            status = TaskStatus.DRAFT
                        } else if (
                            listOf("submitted for grading", "sudah dikumpulkan", "diserahkan", "diajukan", "submitted").any { value.contains(it) } &&
                            listOf("not submitted", "belum", "no attempt").none { value.contains(it) }
                        ) {
                            status = TaskStatus.SUBMITTED
                        }
                    }
                }
            }

            val fileNames = if (hasTable) {
                statusTable!!.select(".fileuploadsubmission a")
            } else {
                doc.select(".submissionstatustable .fileuploadsubmission a")
            }.mapNotNull { it.text().trim().takeIf(String::isNotBlank) }
            val submissionInfo = if (fileNames.isNotEmpty()) fileNames.joinToString(", ") else null
            if (fileNames.isNotEmpty() && status == TaskStatus.PENDING) {
                status = TaskStatus.SUBMITTED
            }

            if (status == TaskStatus.SUBMITTED) {
                return VerifiedTaskStatus(status, submissionInfo, isWrongClass = false)
            }

            val scopedText = (cmid?.let { doc.selectFirst("#module-$it")?.text() } ?: "").ifBlank { doc.text() }
            val restrMatch = RESTRICTION_RE.find(scopedText)
            if (restrMatch != null) {
                val allowed = CourseFilter.isClassAllowed(restrMatch.groupValues[0].trim(), userClass, isRedirected)
                if (!allowed) {
                    return VerifiedTaskStatus(status, submissionInfo, isWrongClass = true)
                }
            }
            if (!isAssignmentPage(lower)) throw ScraperParseException(PAGE_NAME, finalUrl)

            return VerifiedTaskStatus(status, submissionInfo, isWrongClass = false)
        }
    }
}
