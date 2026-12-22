package id.polinema.lms.core.scraper

import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.AssignmentComment
import id.polinema.lms.core.model.AssignmentDetail
import id.polinema.lms.core.model.AssignmentEditConfig
import id.polinema.lms.core.model.AssignmentFile
import id.polinema.lms.core.network.SessionCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import id.polinema.lms.core.model.TaskStatus
import org.jsoup.Jsoup
import java.util.Locale

data class ParsedEditForm(
    val sesskey: String,
    val hiddenFields: Map<String, String>,
    val allowOnlineText: Boolean,
    val onlineTextItemId: String?,
    val existingOnlineTextHtml: String,
    val allowFileUpload: Boolean,
    val fileManagerItemId: String?,
    val clientId: String?,
    val ctxId: String?,
    val uploadRepoId: String?,
    val maxBytes: Long,
    val maxFiles: Int,
    val existingFiles: List<AssignmentFile>,
    /** HTML Online Text mentah dari textarea; hanya untuk dikirim balik ke Moodle, jangan dirender. */
    val rawOnlineTextHtml: String = "",
)

/** Halaman tugas yang sudah dibaca; form pengumpulannya diambil terpisah bila [hasForm]. */
class AssignmentPage(
    val detail: AssignmentDetail,
    val hasForm: Boolean,
    internal val viewHtml: String = "",
)

class MoodleAssignScraper(
    private val coordinator: SessionCoordinator,
    private val moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
) {
    suspend fun fetchAssignmentDetail(cmid: String): AssignmentDetail {
        val page = fetchAssignmentPage(cmid)
        return if (page.hasForm) fetchSubmissionForm(page) else page.detail
    }

    /** Instruksi, deadline, dan status saja (satu request), supaya bisa tampil sebelum form siap. */
    suspend fun fetchAssignmentPage(cmid: String): AssignmentPage = withContext(Dispatchers.Default) {
        val url = viewUrl(cmid)
        val res = coordinator.fetchMoodleResponse(url)
        if (res.code == 429 || res.code in 500..599) throw MoodleServerBusyException(res.code)
        if (!res.isSuccessful) throw ScraperParseException(MoodleAssignStatusScraper.PAGE_NAME, url, "HTTP ${res.code}")
        val viewHtml = res.body
        AssignmentPage(
            detail = parseAssignmentDetail(viewHtml, cmid, editHtml = null, moodleBaseUrl = moodleBaseUrl),
            hasForm = hasEditSubmissionEntry(viewHtml),
            viewHtml = viewHtml,
        )
    }

    /** Lengkapi [page] dengan form pengumpulannya. */
    suspend fun fetchSubmissionForm(page: AssignmentPage): AssignmentDetail = withContext(Dispatchers.Default) {
        val cmid = page.detail.cmid
        val editHtml = coordinator.fetchMoodleHtml("${viewUrl(cmid)}&action=editsubmission")
        parseAssignmentDetail(page.viewHtml, cmid, editHtml, moodleBaseUrl)
    }

    private fun viewUrl(cmid: String) =
        "${moodleBaseUrl}mod/assign/view.php?id=${MoodleUrlSecurity.requireMoodleId(cmid)}"

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Moodle bisa menampilkan tombol "Tambahkan/Edit pengumpulan" sebagai link
         * (`...&action=editsubmission`) atau sebagai form GET dengan
         * `<input type="hidden" name="action" value="editsubmission">`. Bentuk kedua tidak
         * memuat teks `action=editsubmission`, jadi keduanya harus dikenali.
         */
        fun hasEditSubmissionEntry(viewHtml: String): Boolean =
            viewHtml.contains("action=editsubmission") ||
                Jsoup.parse(viewHtml).select("input[name=action][value=editsubmission]").isNotEmpty()

        private fun parseJsonObjectAt(source: String, startIdx: Int): JsonObject? {
            val braceStart = source.indexOf('{', startIdx)
            if (braceStart < 0) return null
            var depth = 0
            var inStr = false
            var escaped = false
            for (i in braceStart until source.length) {
                val ch = source[i]
                if (inStr) {
                    if (escaped) escaped = false
                    else if (ch == '\\') escaped = true
                    else if (ch == '"') inStr = false
                    continue
                }
                when (ch) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return runCatching { json.parseToJsonElement(source.substring(braceStart, i + 1)).jsonObject }.getOrNull()
                        }
                    }
                }
            }
            return null
        }

        private val TEAM_SUBMISSION_RE = Regex(
            """(?:this is a team submission for|team submission for|pengumpulan kelompok untuk|ini adalah pengumpulan kelompok untuk)\s+([^.\n]{1,80})""",
            RegexOption.IGNORE_CASE,
        )
        private val TEAM_PENDING_RE = Regex(
            """(?:users who need to submit|pengguna yang perlu (?:mengirim(?:kan)?|mengumpulkan))\s*:\s*(.{1,400})""",
            RegexOption.IGNORE_CASE,
        )

        fun parseEditSubmissionForm(
            editHtml: String,
            moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
        ): ParsedEditForm {
            val doc = Jsoup.parse(editHtml)
            val saveForm = doc.select("form.mform").firstOrNull { it.select("input[name=action][value=savesubmission]").isNotEmpty() }
            val form = saveForm ?: doc.selectFirst("form.mform")
            val hiddenFields = LinkedHashMap<String, String>()
            form?.select("input[type=hidden]")?.forEach { el ->
                val name = el.attr("name")
                if (name.isNotBlank()) hiddenFields[name] = el.attr("value")
            }

            val sesskey = hiddenFields["sesskey"].orEmpty()
                .ifBlank { Regex(""""sesskey"\s*:\s*"([^"]+)"""").find(editHtml)?.groupValues?.getOrNull(1).orEmpty() }

            val onlineTextEl = form?.selectFirst("textarea[name=onlinetext_editor[text]]")
            val allowOnlineText = onlineTextEl != null
            val existingOnlineTextHtml = if (allowOnlineText) MoodleUrlSecurity.sanitizeHtml(onlineTextEl?.text().orEmpty()) else ""
            val onlineTextItemId = hiddenFields["onlinetext_editor[itemid]"]

            val fileManagerItemId = hiddenFields["files_filemanager"]
                ?: form?.selectFirst("input[name=files_filemanager]")?.attr("value")?.takeIf(String::isNotBlank)
            val allowFileUpload = !fileManagerItemId.isNullOrBlank()

            var clientId: String? = null
            var ctxId: String? = null
            var uploadRepoId: String? = null
            var maxBytes = 2L * 1024 * 1024
            var maxFiles = 1
            val existingFiles = mutableListOf<AssignmentFile>()

            val initIdx = editHtml.indexOf("M.form_filemanager.init")
            val cfg = if (initIdx >= 0) parseJsonObjectAt(editHtml, initIdx) else null
            if (cfg != null) {
                clientId = cfg["client_id"]?.jsonPrimitive?.content
                cfg["maxbytes"]?.jsonPrimitive?.longOrNull?.let { rawMax ->
                    maxBytes = if (rawMax <= 0L) 50L * 1024L * 1024L else rawMax
                }
                cfg["maxfiles"]?.jsonPrimitive?.longOrNull?.toInt()?.let { rawFiles ->
                    maxFiles = if (rawFiles <= 0) 20 else rawFiles
                }
                val ctx = cfg["context"] as? JsonObject
                ctxId = ctx?.get("id")?.jsonPrimitive?.content
                val fp = cfg["filepicker"] as? JsonObject
                val repos = fp?.get("repositories") as? JsonObject
                if (repos != null) {
                    for (entry in repos.values) {
                        val repoObj = entry as? JsonObject ?: continue
                        if (repoObj["type"]?.jsonPrimitive?.content == "upload") {
                            uploadRepoId = repoObj["id"]?.jsonPrimitive?.content
                            break
                        }
                    }
                }
                val list = cfg["list"] as? JsonArray
                if (list != null) {
                    for (el in list) {
                        val item = el as? JsonObject ?: continue
                        val fname = item["filename"]?.jsonPrimitive?.content ?: continue
                        val furl = item["url"]?.jsonPrimitive?.content.orEmpty()
                        existingFiles += AssignmentFile(
                            name = fname,
                            url = MoodleUrlSecurity.safeResolveMoodleUrl(furl, moodleBaseUrl),
                            sizeBytes = item["size"]?.jsonPrimitive?.longOrNull,
                        )
                    }
                }
            }

            if (uploadRepoId == null && allowFileUpload) uploadRepoId = "4"
            if (cfg == null) {
                Regex("""(?:Maximum file size|Ukuran maksimum[^:]*):\s*(\d+)\s*(MB|KB)""", RegexOption.IGNORE_CASE)
                    .find(editHtml)?.let { m ->
                        val unit = if (m.groupValues[2].equals("KB", true)) 1024L else 1024L * 1024L
                        maxBytes = (m.groupValues[1].toLongOrNull() ?: 2L) * unit
                    }
                Regex("""(?:maximum number of files|jumlah maksimum berkas):\s*(\d+)""", RegexOption.IGNORE_CASE)
                    .find(editHtml)?.let { m ->
                        maxFiles = m.groupValues[1].toIntOrNull() ?: 1
                    }
            }

            return ParsedEditForm(
                sesskey = sesskey,
                hiddenFields = hiddenFields,
                allowOnlineText = allowOnlineText,
                onlineTextItemId = onlineTextItemId,
                existingOnlineTextHtml = existingOnlineTextHtml,
                allowFileUpload = allowFileUpload,
                fileManagerItemId = fileManagerItemId,
                clientId = clientId,
                ctxId = ctxId,
                uploadRepoId = uploadRepoId,
                maxBytes = maxBytes,
                maxFiles = maxFiles,
                existingFiles = existingFiles,
                rawOnlineTextHtml = if (allowOnlineText) onlineTextEl?.text().orEmpty() else "",
            )
        }

        fun parseAssignmentDetail(
            viewHtml: String,
            cmid: String,
            editHtml: String? = null,
            moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
        ): AssignmentDetail {
            val doc = Jsoup.parse(viewHtml)
            val moodleUrl = "${moodleBaseUrl}mod/assign/view.php?id=$cmid"
            val rawCourseTitle = doc.selectFirst("#page-header h1")?.text()?.trim()
                ?.ifBlank { doc.selectFirst(".breadcrumb a[href*=course/view.php]")?.text()?.trim() }
                ?: "Mata Kuliah"
            val courseHref = doc.selectFirst(".breadcrumb a[href*=course/view.php]")?.attr("href").orEmpty()
            val courseId = Regex("""[?&]id=(\d+)""").find(courseHref)?.groupValues?.getOrNull(1)
            val title = doc.selectFirst("[role=main] h2")?.text()?.trim()
                ?: doc.selectFirst("h2")?.text()?.trim()
                ?: "Tugas #$cmid"

            val introHtml = doc.selectFirst("#intro .no-overflow")?.html() ?: doc.selectFirst("#intro")?.html() ?: ""
            val instructionsHtml = MoodleUrlSecurity.sanitizeHtml(introHtml)

            val attachments = doc.select("#intro .fileuploadsubmission a[href]").mapNotNull { el ->
                val resolved = MoodleUrlSecurity.safeResolveMoodleUrl(el.attr("href"), moodleBaseUrl)
                val name = el.text().trim()
                if (resolved.isNotBlank() && name.isNotBlank()) AssignmentFile(name = name, url = resolved) else null
            }

            val statusParsed = MoodleAssignStatusScraper.parseStatus(viewHtml, moodleUrl, null, cmid)
            var submissionStatusLabel = "Belum dikumpulkan"
            var gradingStatusLabel = "Belum dinilai"
            var dueDateRaw: String? = null
            var cutoffRaw: String? = null
            var opensRaw: String? = null
            var timeRemaining: String? = null
            var lastModified: String? = null
            var submittedOnlineTextHtml: String? = null
            val submittedFiles = mutableListOf<AssignmentFile>()
            var gradeValue: String? = null
            var feedbackHtml: String? = null
            var isGroupAssignment = false
            var teamName: String? = null

            for (tr in doc.select(".submissionstatustable tr, .feedbacktable tr")) {
                val cells = tr.select("th, td")
                if (cells.size < 2) continue
                val key = cells[0].text().replace(Regex("""\s+"""), " ").trim().lowercase(Locale.ROOT)
                val valCell = cells[1]
                val valText = valCell.text().replace(Regex("""\s+"""), " ").trim()

                when {
                    key.contains("submission status") || key.contains("status pengajuan") ->
                        if (valText.isNotBlank()) submissionStatusLabel = valText
                    key.contains("grading status") || key.contains("status penilaian") ->
                        if (valText.isNotBlank()) gradingStatusLabel = valText
                    key.contains("due date") || key.contains("batas waktu") ->
                        dueDateRaw = valText.takeIf(String::isNotBlank)
                    key.contains("cut-off") || key.contains("cutoff") || key.contains("batas akhir") || key.contains("tanggal akhir") ->
                        cutoffRaw = valText.takeIf(String::isNotBlank)
                    key.contains("allow submissions from") || key.contains("izinkan pengiriman dari") ->
                        opensRaw = valText.takeIf(String::isNotBlank)
                    key.contains("time remaining") || key.contains("waktu tersisa") ->
                        timeRemaining = valText.takeIf(String::isNotBlank)
                    key.contains("last modified") || key.contains("terakhir diubah") ->
                        lastModified = valText.takeIf(String::isNotBlank)
                    key.contains("online text") || key.contains("teks daring") ->
                        submittedOnlineTextHtml = MoodleUrlSecurity.sanitizeHtml(
                            valCell.selectFirst(".no-overflow")?.html() ?: valCell.html(),
                        ).takeIf(String::isNotBlank)
                    key.contains("file submissions") || key.contains("pengiriman berkas") ->
                        valCell.select("a[href]").forEach { a ->
                            val resolved = MoodleUrlSecurity.safeResolveMoodleUrl(a.attr("href"), moodleBaseUrl)
                            val name = a.text().trim()
                            if (resolved.isNotBlank() && name.isNotBlank()) {
                                submittedFiles += AssignmentFile(name = name, url = resolved)
                            }
                        }
                    key == "grade" || key == "nilai" -> gradeValue = valText.takeIf(String::isNotBlank)
                    key.contains("feedback comments") || key.contains("komentar umpan balik") ->
                        feedbackHtml = MoodleUrlSecurity.sanitizeHtml(valCell.html()).takeIf(String::isNotBlank)
                    key.contains("group") || key.contains("kelompok") -> {
                        isGroupAssignment = true
                        if (teamName == null && valText.isNotBlank() && valText.length <= 80) teamName = valText
                    }
                }
            }

            // Moodle 3.11+ menulis tanggal buka di atas instruksi, bukan di tabel status.
            for (el in doc.select(".activity-dates div, [data-region=activity-dates] div")) {
                val text = el.text()
                if (opensRaw == null && Regex("""^\s*(opened|opens|dibuka)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) opensRaw = text
            }

            val pageText = doc.text()
            TEAM_SUBMISSION_RE.find(pageText)?.let { m ->
                isGroupAssignment = true
                if (teamName == null) teamName = m.groupValues[1].trim().trimEnd('.', ',').takeIf(String::isNotBlank)
            }
            // Diambil dari elemen terkecil yang memuat kalimatnya, bukan teks seluruh halaman,
            // agar daftar nama tidak ikut menelan isi tabel berikutnya.
            val teamMembersPending = doc.select(
                "*:containsOwn(need to submit), *:containsOwn(perlu mengirim), *:containsOwn(perlu mengumpulkan)",
            ).firstOrNull()
                ?.text()
                ?.let { TEAM_PENDING_RE.find(it)?.groupValues?.getOrNull(1) }
                ?.split(',', ';')
                ?.map { it.trim().trimEnd('.') }
                ?.filter { it.isNotBlank() && it.length <= 80 }
                .orEmpty()
            if (teamMembersPending.isNotEmpty()) isGroupAssignment = true

            val comments = doc.select(".comment-list li").mapNotNull { li ->
                val content = li.selectFirst(".text")?.text()?.trim().orEmpty()
                if (content.isBlank()) return@mapNotNull null
                AssignmentComment(
                    author = li.selectFirst(".user")?.text()?.trim().orEmpty().ifBlank { "Pengguna" },
                    time = li.selectFirst(".time")?.text()?.trim().orEmpty(),
                    content = content,
                )
            }

            val canEditFromView = hasEditSubmissionEntry(viewHtml)
            val needsFinalConfirm = doc.select("input[name=action][value=submit]").isNotEmpty() ||
                viewHtml.contains("action=submit&")
            val statementMatch = Regex(
                """name="submissionstatement"[\s\S]{0,400}?<label[^>]*>([\s\S]*?)</label>""",
                RegexOption.IGNORE_CASE,
            ).find(viewHtml)
            val submissionStatement = statementMatch?.groupValues?.getOrNull(1)?.let {
                Jsoup.parse(it).text().replace(Regex("""\s+"""), " ").trim().takeIf(String::isNotBlank)
            }

            var editConfig = AssignmentEditConfig(
                canEdit = canEditFromView,
                allowOnlineText = false,
                allowFileUpload = false,
                maxBytes = 2L * 1024 * 1024,
                maxFiles = 1,
                existingOnlineTextHtml = submittedOnlineTextHtml.orEmpty(),
                existingFiles = submittedFiles,
            )

            if (!editHtml.isNullOrBlank()) {
                val parsedEdit = parseEditSubmissionForm(editHtml, moodleBaseUrl)
                editConfig = AssignmentEditConfig(
                    canEdit = canEditFromView || parsedEdit.sesskey.isNotBlank(),
                    allowOnlineText = parsedEdit.allowOnlineText,
                    allowFileUpload = parsedEdit.allowFileUpload,
                    maxBytes = parsedEdit.maxBytes,
                    maxFiles = parsedEdit.maxFiles,
                    existingOnlineTextHtml = parsedEdit.existingOnlineTextHtml.ifBlank { submittedOnlineTextHtml.orEmpty() },
                    existingFiles = parsedEdit.existingFiles.ifEmpty { submittedFiles },
                )
            }

            return AssignmentDetail(
                cmid = cmid,
                courseId = courseId,
                courseTitle = CourseFilter.cleanCourseName(rawCourseTitle),
                title = title,
                instructionsHtml = instructionsHtml,
                attachments = attachments,
                status = statusParsed.status,
                submissionStatusLabel = submissionStatusLabel,
                gradingStatusLabel = gradingStatusLabel,
                dueDateRaw = dueDateRaw,
                dueEpochMs = DateUtils.parseIndonesianDateEpochMs(dueDateRaw),
                cutoffEpochMs = DateUtils.parseIndonesianDateEpochMs(cutoffRaw),
                opensEpochMs = DateUtils.parseIndonesianDateEpochMs(opensRaw),
                timeRemaining = timeRemaining,
                lastModified = lastModified,
                submittedOnlineTextHtml = submittedOnlineTextHtml,
                submittedFiles = submittedFiles,
                gradeValue = gradeValue,
                feedbackHtml = feedbackHtml,
                comments = comments,
                isGroupAssignment = isGroupAssignment,
                needsFinalConfirm = needsFinalConfirm,
                submissionStatement = submissionStatement,
                editConfig = editConfig,
                moodleUrl = moodleUrl,
                teamName = teamName,
                teamMembersPendingSubmit = teamMembersPending,
                hasExistingTeamSubmission = isGroupAssignment && (
                    statusParsed.status != TaskStatus.PENDING ||
                        submittedFiles.isNotEmpty() ||
                        !submittedOnlineTextHtml.isNullOrBlank()
                    ),
            )
        }
    }
}
