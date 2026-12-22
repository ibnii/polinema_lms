package id.polinema.lms.core.scraper

import android.util.Log
import id.polinema.lms.BuildConfig
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.CourseSummary
import id.polinema.lms.core.model.TaskItem
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.network.HttpResponseData
import id.polinema.lms.core.network.PolinemaHttpClient
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup

data class EstablishedCookies(
    val spadaCookie: String,
    val moodleSession: String,
    val moodleUserName: String? = null,
)

data class TaskTreeResult(
    val tasks: List<TaskItem>,
    val detectedClass: String?,
)

class SpadaScraper(
    private val client: PolinemaHttpClient,
    private val spadaBaseUrl: String = SPADA_BASE_URL,
    val moodleBaseUrl: String = MOODLE_BASE_URL,
) {
    private val spadaHost: String
        get() = spadaBaseUrl.toHttpUrlOrNull()?.host ?: "slc.polinema.ac.id"

    private val moodleHost: String
        get() = moodleBaseUrl.toHttpUrlOrNull()?.host ?: "lmsslc.polinema.ac.id"

    suspend fun establishSpadaAndMoodleSession(profile: UserProfile): EstablishedCookies = withContext(Dispatchers.Default) {
        // Mulai handshake dari konteks cookie SPADA/Moodle yang bersih, seperti referensi web yang
        // memakai CookieJar baru. Cookie domain-wide `.polinema.ac.id` hasil login SiAkad atau sesi
        // lama membuat halaman utama SPADA membalas stub pendek tanpa IDXPG (HTTP 200, len=57).
        resetSpadaMoodleCookies()
        val idxpg = fetchSpadaHomeIdxpgWithRetry()

        val origin = spadaBaseUrl.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}" } ?: "https://slc.polinema.ac.id"
        val lgRes = client.postForm(
            url = "${spadaBaseUrl}?lg=1",
            fields = listOf(
                "sesi" to idxpg,
                "email" to profile.email,
                "name" to profile.name,
                "pic" to "",
            ),
            headers = mapOf(
                "Origin" to origin,
                "Referer" to spadaBaseUrl,
            ),
        )
        if (!lgRes.isSuccessful) {
            throw IllegalStateException("Gagal membuat sesi SPADA (HTTP ${lgRes.code}). Silakan coba lagi.")
        }

        val encodedMoodle = URLEncoder.encode(moodleBaseUrl, StandardCharsets.UTF_8.name())
        // gotourl memasang cookie SESSIONKEY/SESSIONSIAK lalu membalas redirect JS ke Moodle.
        client.followSoftRedirects(client.get("${spadaBaseUrl}?gotourl=$encodedMoodle"))

        val moodleUserName = try {
            extractMoodleUserName(client.followSoftRedirects(client.get(moodleBaseUrl)).body)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null // nama hanya pelengkap; sesinya sudah terbentuk
        }

        val spadaCookie = client.cookieJar.exportHeaderForHost(
            spadaHost,
            names = setOf("POLIMASPADA", "PHPSESSID", "SESSIONKEY", "SESSIONSIAK"),
        )
        val moodleSession = client.cookieJar.exportHeaderForHost(
            moodleHost,
            names = setOf("MoodleSession"),
        )
        EstablishedCookies(
            spadaCookie = spadaCookie,
            moodleSession = moodleSession,
            moodleUserName = moodleUserName,
        )
    }

    private suspend fun fetchSpadaHomeIdxpgWithRetry(): String {
        var homeRes: HttpResponseData = client.get(spadaBaseUrl, headers = SPADA_HTML_HEADERS)
        var idxpg = if (homeRes.isSuccessful) extractIdxpg(homeRes.body) else null
        if (idxpg != null) return idxpg

        logUnexpectedSpadaHome("attempt-1", homeRes)
        resetSpadaMoodleCookies()
        delay(300)

        homeRes = client.get(spadaBaseUrl, headers = SPADA_HTML_HEADERS)
        idxpg = if (homeRes.isSuccessful) extractIdxpg(homeRes.body) else null
        if (idxpg != null) return idxpg

        logUnexpectedSpadaHome("attempt-2", homeRes)
        val pageTitle = extractPageTitle(homeRes.body)
        if (!homeRes.isSuccessful) {
            val titleNote = pageTitle?.let { " ($it)" }.orEmpty()
            throw IllegalStateException("Server SPADA Polinema mengembalikan HTTP ${homeRes.code}$titleNote. Silakan coba lagi.")
        }
        throw ScraperParseException(
            targetName = "halaman utama SPADA (IDXPG)",
            sourceUrl = spadaBaseUrl,
            detail = "HTTP ${homeRes.code}, judul='${pageTitle ?: "-"}', len=${homeRes.body.length}",
        )
    }

    private fun resetSpadaMoodleCookies() {
        client.cookieJar.clearCookiesVisibleTo(spadaHost)
        client.cookieJar.clearCookiesVisibleTo(moodleHost)
    }

    private fun logUnexpectedSpadaHome(attempt: String, res: HttpResponseData) {
        // Cuplikan halaman bisa memuat nama/NIM: hanya dicatat di build debug.
        if (!BuildConfig.DEBUG) return
        val title = extractPageTitle(res.body) ?: "-"
        // Cuplikan body (token panjang disamarkan) membantu diagnosis bila SPADA mengubah strukturnya.
        val snippet = res.body.take(160)
            .replace(Regex("""[A-Za-z0-9_\-]{16,}"""), "***")
            .replace(Regex("""\s+"""), " ")
        Log.w(
            TAG,
            "$attempt unexpected SPADA home: code=${res.code}, url=${res.finalUrl}, len=${res.body.length}, title=$title, body=$snippet",
        )
    }

    private fun extractPageTitle(html: String): String? {
        if (html.isBlank()) return null
        return Jsoup.parse(html).title().replace(Regex("""\s+"""), " ").trim().takeIf { it.isNotBlank() }?.take(80)
    }

    suspend fun fetchCourses(): List<CourseSummary> = withContext(Dispatchers.Default) {
        val res = client.get(spadaBaseUrl)
        parseCourses(res.body, spadaBaseUrl)
    }

    suspend fun fetchTaskTreeRaw(): String {
        val res = client.get(
            url = "${spadaBaseUrl}?get_tree_ugas=1",
            headers = mapOf(
                "X-Requested-With" to "XMLHttpRequest",
                "Referer" to spadaBaseUrl,
            ),
        )
        return res.body
    }

    fun resolveGatewaySsoUrl(moodleTargetUrl: String): String = gatewayUrl(moodleTargetUrl, spadaBaseUrl)

    companion object {
        const val SPADA_BASE_URL = "https://slc.polinema.ac.id/spada/"
        const val MOODLE_BASE_URL = "https://lmsslc.polinema.ac.id/"

        /** Buka halaman Moodle lewat SPADA supaya browser ikut masuk. */
        fun gatewayUrl(moodleTargetUrl: String, spadaBaseUrl: String = SPADA_BASE_URL): String {
            val once = URLEncoder.encode(moodleTargetUrl, StandardCharsets.UTF_8.name())
            val twice = URLEncoder.encode(once, StandardCharsets.UTF_8.name())
            return "${spadaBaseUrl}?gotourl=$twice"
        }

        /**
         * Nama lengkap pengguna dari halaman Moodle yang sudah login (menu pengguna `.usertext`,
         * cadangan: tautan profil di "Anda masuk sebagai …"). Huruf kapital, atau null bila tidak ada.
         */
        fun extractMoodleUserName(html: String): String? {
            val doc = Jsoup.parse(html)
            val candidates = listOfNotNull(
                doc.selectFirst(".usermenu .usertext, .usertext")?.text(),
                doc.selectFirst(".logininfo a[href*=/user/profile.php]")?.text(),
            )
            return candidates
                .map { it.replace(Regex("""\s+"""), " ").replace(Regex("""\s*\(\d+\)\s*$"""), "").trim() }
                .firstOrNull { it.length >= 2 }
                ?.uppercase(Locale.ROOT)
        }
        private const val TAG = "SpadaScraper"
        private val IDXPG_REGEX = Regex("""(?:(?:var|let|const)\s+|window\.)?IDXPG\s*=\s*['"]([^'"]+)['"]""")
        private val SPADA_HTML_HEADERS = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7",
            "Cache-Control" to "no-cache",
        )
        private val COURSE_ID_REGEX = Regex("""course/view\.php\?id=(\d+)""", RegexOption.IGNORE_CASE)
        private val json = Json { ignoreUnknownKeys = true }

        fun extractIdxpg(html: String): String? = IDXPG_REGEX.find(html)?.groupValues?.getOrNull(1)

        private fun decodeMoodleTarget(href: String, baseUrl: String): String {
            if (href.isBlank()) return ""
            return runCatching {
                val url = java.net.URI(baseUrl).resolve(href).toString().toHttpUrlOrNull() ?: return href
                val gotourl = url.queryParameter("gotourl")
                if (!gotourl.isNullOrBlank()) {
                    var decoded = URLDecoder.decode(gotourl, StandardCharsets.UTF_8.name())
                    if (decoded.startsWith("http%3A", ignoreCase = true) || decoded.startsWith("https%3A", ignoreCase = true)) {
                        decoded = URLDecoder.decode(decoded, StandardCharsets.UTF_8.name())
                    }
                    decoded
                } else {
                    url.toString()
                }
            }.getOrDefault(href)
        }

        fun parseCourses(html: String, baseUrl: String = SPADA_BASE_URL): List<CourseSummary> {
            val doc = Jsoup.parse(html)
            val seen = HashSet<String>()
            val courses = mutableListOf<CourseSummary>()

            for (a in doc.select("a[href]")) {
                val resolved = decodeMoodleTarget(a.attr("href"), baseUrl)
                val id = COURSE_ID_REGEX.find(resolved)?.groupValues?.getOrNull(1) ?: continue
                if (!seen.add(id)) continue

                val cardContainer = a.closest(".gallery_grid_item, .md-card, .course-card")
                val rawTitle = a.selectFirst(".card-title, .title, h3, h4, h5, p")?.text()?.trim().orEmpty()
                    .ifBlank { a.text().trim() }
                    .ifBlank {
                        cardContainer?.selectFirst(".gallery_image_title, .gallery_grid_image_caption, .card-title, .title")
                            ?.text()?.replace(Regex("""\s+"""), " ")?.trim().orEmpty()
                    }
                    .ifBlank { cardContainer?.attr("title")?.trim().orEmpty() }
                    .ifBlank { a.attr("title").trim() }
                    .ifBlank { "Mata Kuliah #$id" }

                val cleanTitle = CourseFilter.cleanCourseName(rawTitle)
                val classCode = CourseFilter.detectStudentClass(listOf(rawTitle))
                courses += CourseSummary(
                    id = id,
                    title = cleanTitle,
                    rawTitle = rawTitle,
                    classCode = classCode,
                    url = "${MOODLE_BASE_URL}course/view.php?id=$id",
                    colorToken = CourseFilter.courseColorToken(cleanTitle),
                )
            }
            return courses
        }

        fun parseTaskTree(rawJson: String, userClassHint: String? = null): TaskTreeResult {
            val element: JsonElement = runCatching { json.parseToJsonElement(rawJson.trim()) }
                .getOrNull() ?: throw ScraperParseException("daftar tugas SPADA", SPADA_BASE_URL)
            val array = element as? JsonArray
                ?: throw ScraperParseException("daftar tugas SPADA", SPADA_BASE_URL)

            val rawCourseTitles = mutableListOf<String>()
            val tasks = mutableListOf<TaskItem>()

            for (courseEl in array) {
                val courseObj = courseEl.jsonObject
                val rawCourseId = courseObj["id"]?.jsonPrimitive?.content
                    ?: courseObj["key"]?.jsonPrimitive?.content
                val rawTitle = Jsoup.parse(courseObj["title"]?.jsonPrimitive?.content.orEmpty())
                    .text().replace(Regex("""\s+"""), " ").trim()
                rawCourseTitles += rawTitle
                val courseName = CourseFilter.cleanCourseName(rawTitle)

                val meetings = courseObj["children"] as? JsonArray ?: continue
                for (meetingEl in meetings) {
                    val meetingObj = meetingEl.jsonObject
                    val meetingName = Jsoup.parse(meetingObj["title"]?.jsonPrimitive?.content.orEmpty())
                        .text().replace(Regex("""\s+"""), " ").trim()
                    val items = meetingObj["children"] as? JsonArray ?: continue

                    for (itemEl in items) {
                        val itemHtml = itemEl.jsonObject["title"]?.jsonPrimitive?.content.orEmpty()
                        val span = Jsoup.parseBodyFragment(itemHtml).selectFirst("span") ?: continue
                        val cmid = span.attr("idmodule").trim()
                        val title = span.attr("title").trim().ifBlank { span.text().trim() }.ifBlank { "Tugas" }
                        val deadlineRaw = span.attr("duedate").trim()
                        val rawJawaban = span.attr("jawaban")

                        var status = TaskStatus.PENDING
                        var submissionInfo: String? = null
                        if (rawJawaban.isNotBlank()) {
                            runCatching {
                                val decoded = URLDecoder.decode(rawJawaban, StandardCharsets.UTF_8.name())
                                val jArr = json.parseToJsonElement(decoded).jsonArray
                                if (jArr.isNotEmpty()) {
                                    val first = jArr[0].jsonObject
                                    val st = first["status"]?.jsonPrimitive?.content?.uppercase(Locale.ROOT) ?: "SUBMITTED"
                                    status = when (st) {
                                        "SUBMITTED" -> TaskStatus.SUBMITTED
                                        "DRAFT" -> TaskStatus.DRAFT
                                        else -> TaskStatus.PENDING
                                    }
                                    val txt = Jsoup.parse(first["txt"]?.jsonPrimitive?.content.orEmpty())
                                        .text().replace(Regex("""\s+"""), " ").trim()
                                    if (txt.isNotBlank()) submissionInfo = txt
                                }
                            }
                        }

                        val deadlineEpochMs = DateUtils.parseIndonesianDateEpochMs(deadlineRaw)
                        val url = if (cmid.isNotBlank()) {
                            "${MOODLE_BASE_URL}mod/assign/view.php?id=$cmid"
                        } else {
                            MOODLE_BASE_URL
                        }

                        tasks += TaskItem(
                            id = if (cmid.isNotBlank()) "mod_$cmid" else "task_${courseName}_$title",
                            cmid = cmid,
                            courseId = rawCourseId,
                            course = courseName,
                            meeting = meetingName,
                            title = title,
                            deadlineRaw = deadlineRaw.ifBlank { DateUtils.NO_DEADLINE_RAW },
                            deadlineEpochMs = deadlineEpochMs,
                            status = status,
                            submissionInfo = submissionInfo,
                            url = url,
                            isWrongClass = false,
                            verified = status == TaskStatus.SUBMITTED,
                        )
                    }
                }
            }

            val submittedTitles = tasks.filter { it.status == TaskStatus.SUBMITTED }.map { it.title }
            val detectedClass = userClassHint ?: CourseFilter.detectStudentClass(rawCourseTitles, submittedTitles)

            val resolvedTasks = tasks.map { task ->
                if (task.status == TaskStatus.SUBMITTED) {
                    task
                } else {
                    task.copy(isWrongClass = CourseFilter.isTaskWrongClass(task.title, task.meeting, detectedClass))
                }
            }.sortedWith(
                compareBy<TaskItem>(
                    { when (it.status) { TaskStatus.PENDING -> 0; TaskStatus.DRAFT -> 1; TaskStatus.SUBMITTED -> 2 } },
                    { it.deadlineEpochMs ?: Long.MAX_VALUE },
                ),
            )

            return TaskTreeResult(tasks = resolvedTasks, detectedClass = detectedClass)
        }
    }
}
