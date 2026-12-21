package id.polinema.lms.core.scraper

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.network.SessionCoordinator
import org.jsoup.Jsoup
import java.io.IOException
import java.util.Locale

data class VerifiedTaskStatus(
    val status: TaskStatus,
    val submissionInfo: String?,
    val isWrongClass: Boolean,
)

/** Server Moodle kampus sedang sibuk/throttling; dipakai limiter adaptif untuk menurunkan laju. */
class MoodleServerBusyException(val httpCode: Int) :
    IOException("Server Moodle sedang sibuk (HTTP $httpCode). Silakan coba lagi.")

class MoodleAssignStatusScraper(
    private val coordinator: SessionCoordinator,
    private val moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
) {
    suspend fun verifyTaskStatus(cmid: String, userClass: String?): VerifiedTaskStatus = withContext(Dispatchers.Default) {
        val url = "${moodleBaseUrl}mod/assign/view.php?id=${MoodleUrlSecurity.requireMoodleId(cmid)}"
        val res = coordinator.fetchMoodleResponse(url)
        if (res.code == 429 || res.code in 500..599) throw MoodleServerBusyException(res.code)
        parseStatus(res.body, res.finalUrl, userClass, cmid)
    }

    companion object {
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

            return VerifiedTaskStatus(status, submissionInfo, isWrongClass = false)
        }
    }
}
