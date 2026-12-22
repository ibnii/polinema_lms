package id.polinema.lms.core.scraper

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.model.ActivityType
import id.polinema.lms.core.model.AssignmentFile
import id.polinema.lms.core.model.CourseActivity
import id.polinema.lms.core.model.CourseDetail
import id.polinema.lms.core.model.CourseMeeting
import id.polinema.lms.core.model.FolderModuleData
import id.polinema.lms.core.model.PageModuleData
import id.polinema.lms.core.network.SessionCoordinator
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.util.Locale

class MoodleCourseScraper(
    private val coordinator: SessionCoordinator,
    private val moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
) {
    suspend fun fetchCourseDetail(courseId: String): CourseDetail = withContext(Dispatchers.Default) {
        val url = "${moodleBaseUrl}course/view.php?id=${MoodleUrlSecurity.requireMoodleId(courseId)}"
        val html = coordinator.fetchMoodleHtml(url)
        parseCoursePage(html, courseId, moodleBaseUrl)
    }

    suspend fun fetchFolderModule(cmid: String): FolderModuleData = withContext(Dispatchers.Default) {
        val url = "${moodleBaseUrl}mod/folder/view.php?id=${MoodleUrlSecurity.requireMoodleId(cmid)}"
        val html = coordinator.fetchMoodleHtml(url)
        parseFolderPage(html, cmid, moodleBaseUrl)
    }

    suspend fun fetchPageModule(cmid: String): PageModuleData = withContext(Dispatchers.Default) {
        val url = "${moodleBaseUrl}mod/page/view.php?id=${MoodleUrlSecurity.requireMoodleId(cmid)}"
        val html = coordinator.fetchMoodleHtml(url)
        parsePageModule(html, cmid)
    }

    companion object {
        private val MODULE_ID_RE = Regex("""module-(\d+)""")
        private val QUERY_ID_RE = Regex("""[?&]id=(\d+)""")

        private fun detectActivityType(classes: String, href: String): ActivityType {
            val combined = "$classes $href".lowercase(Locale.ROOT)
            return when {
                combined.contains("modtype_assign") || combined.contains("/mod/assign/") -> ActivityType.ASSIGN
                combined.contains("modtype_resource") || combined.contains("/mod/resource/") -> ActivityType.RESOURCE
                combined.contains("modtype_url") || combined.contains("/mod/url/") -> ActivityType.URL
                combined.contains("modtype_folder") || combined.contains("/mod/folder/") -> ActivityType.FOLDER
                combined.contains("modtype_page") || combined.contains("/mod/page/") -> ActivityType.PAGE
                combined.contains("modtype_quiz") || combined.contains("/mod/quiz/") -> ActivityType.QUIZ
                combined.contains("modtype_forum") || combined.contains("/mod/forum/") -> ActivityType.FORUM
                else -> ActivityType.OTHER
            }
        }

        private fun extractCmid(elementId: String?, href: String): String? {
            if (!elementId.isNullOrBlank()) {
                MODULE_ID_RE.find(elementId)?.groupValues?.getOrNull(1)?.let { return it }
            }
            return QUERY_ID_RE.find(href)?.groupValues?.getOrNull(1)
        }

        private fun extractTopicAndCompetencies(summaryEl: Element?): Pair<String?, List<String>> {
            if (summaryEl == null) return null to emptyList()
            var topic: String? = null
            val competencies = mutableListOf<String>()
            for (tr in summaryEl.select("tr")) {
                val cells = tr.select("td, th")
                if (cells.size < 2) continue
                val label = cells.first()!!.text().replace(Regex("""\s+"""), " ").trim().lowercase(Locale.ROOT)
                val valCell = cells.last()!!
                if (label.contains("topik")) {
                    val text = valCell.text().replace(Regex("""\s+"""), " ").trim()
                    if (text.isNotBlank()) topic = text
                } else if (label.contains("kompetensi")) {
                    val items = valCell.select("li")
                    if (items.isNotEmpty()) {
                        items.mapNotNull { it.text().replace(Regex("""\s+"""), " ").trim().takeIf(String::isNotBlank) }
                            .forEach { competencies += it }
                    } else {
                        val text = valCell.text().replace(Regex("""\s+"""), " ").trim()
                        if (text.isNotBlank()) competencies += text
                    }
                }
            }
            return topic to competencies
        }

        fun parseCoursePage(
            html: String,
            courseId: String,
            moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
        ): CourseDetail {
            val doc = Jsoup.parse(html)
            val sections = doc.select("li.section.main")
            if (sections.isEmpty()) {
                throw ScraperParseException("mata kuliah Moodle", "${moodleBaseUrl}course/view.php?id=$courseId")
            }

            val rawTitle = doc.selectFirst("#page-header h1")?.text()?.trim()
                ?.ifBlank { doc.selectFirst("h1")?.text()?.trim() }
                ?: "Mata Kuliah #$courseId"
            val shortCode = doc.select(".breadcrumb a").lastOrNull()?.text()?.trim()?.ifBlank { rawTitle } ?: rawTitle

            val meetings = sections.mapIndexed { idx, section ->
                val sectionId = section.id().ifBlank { "section-$idx" }
                val title = section.selectFirst(".sectionname")?.text()?.replace(Regex("""\s+"""), " ")?.trim()
                    ?.ifBlank { if (idx == 0) "General" else "Pertemuan $idx" }
                    ?: if (idx == 0) "General" else "Pertemuan $idx"
                val summaryEl = section.selectFirst(".summary")
                val (topic, competencies) = extractTopicAndCompetencies(summaryEl)
                val summaryHtml = MoodleUrlSecurity.sanitizeHtml(summaryEl?.html().orEmpty())

                val activities = mutableListOf<CourseActivity>()
                section.select("li.activity").forEachIndexed { aIdx, act ->
                    val classes = act.className()
                    val linkEl = act.selectFirst("a[href]")
                    val href = linkEl?.attr("href").orEmpty()
                    val type = detectActivityType(classes, href)
                    val cmid = extractCmid(act.id(), href)

                    val instClone = act.selectFirst(".instancename")?.clone()
                    instClone?.select(".accesshide")?.remove()
                    val actTitle = instClone?.text()?.replace(Regex("""\s+"""), " ")?.trim()
                        ?.ifBlank { linkEl?.text()?.replace(Regex("""\s+"""), " ")?.trim() }
                        ?: linkEl?.text()?.replace(Regex("""\s+"""), " ")?.trim()
                        ?.ifBlank { "Aktivitas ${aIdx + 1}" }
                        ?: "Aktivitas ${aIdx + 1}"

                    val descRaw = act.selectFirst(".contentafterlink, .contentwithoutlink")?.html().orEmpty()
                    val descriptionHtml = descRaw.takeIf { it.isNotBlank() }?.let { MoodleUrlSecurity.sanitizeHtml(it) }
                    val restrictionText = act.selectFirst(".availabilityinfo")?.text()?.replace(Regex("""\s+"""), " ")?.trim()
                    val isRestricted = !restrictionText.isNullOrBlank() && href.isBlank()

                    if (href.isBlank() && descriptionHtml == null) return@forEachIndexed

                    activities += CourseActivity(
                        id = if (cmid != null) "cm_$cmid" else "${sectionId}_act_$aIdx",
                        cmid = cmid,
                        title = actTitle,
                        type = type,
                        url = if (href.isNotBlank()) MoodleUrlSecurity.safeResolveMoodleUrl(href, moodleBaseUrl) else "",
                        descriptionHtml = descriptionHtml,
                        isRestricted = isRestricted,
                        restrictionText = restrictionText?.takeIf { isRestricted },
                    )
                }

                CourseMeeting(
                    id = sectionId,
                    index = idx,
                    title = title,
                    topic = topic,
                    competencies = competencies,
                    summaryHtml = summaryHtml,
                    activities = activities,
                )
            }

            return CourseDetail(
                id = courseId,
                title = CourseFilter.cleanCourseName(rawTitle),
                shortCode = shortCode,
                url = "${moodleBaseUrl}course/view.php?id=$courseId",
                meetings = meetings,
            )
        }

        fun parseFolderPage(
            html: String,
            cmid: String,
            moodleBaseUrl: String = SpadaScraper.MOODLE_BASE_URL,
        ): FolderModuleData {
            val doc = Jsoup.parse(html)
            val title = doc.selectFirst("[role=main] h2")?.text()?.trim()
                ?: doc.selectFirst("h2")?.text()?.trim()
                ?: "Folder #$cmid"
            val seen = HashSet<String>()
            val files = mutableListOf<AssignmentFile>()
            for (el in doc.select("[role=main] a[href*=pluginfile.php]")) {
                val href = el.attr("href")
                if (href.isBlank() || !seen.add(href)) continue
                val name = el.selectFirst(".fp-filename")?.text()?.trim()
                    ?.ifBlank { el.text().replace(Regex("""\s+"""), " ").trim() }
                    ?: "Berkas"
                val resolved = MoodleUrlSecurity.safeResolveMoodleUrl(href, moodleBaseUrl)
                if (resolved.isNotBlank()) files += AssignmentFile(name = name, url = resolved)
            }
            return FolderModuleData(cmid = cmid, title = title, files = files)
        }

        /** Berkas di halaman perantara `mod/resource` (tautan, bingkai PDF, atau gambar), atau null. */
        fun findResourceFile(html: String, pageUrl: String): String? {
            val doc = Jsoup.parse(html, pageUrl)
            val candidates = doc.select(
                ".resourceworkaround a[href], object[data], iframe[src], embed[src], .resourcecontent img[src], [role=main] a[href]",
            )
            return candidates.asSequence()
                .map { el -> listOf("href", "data", "src").map(el::absUrl).firstOrNull(String::isNotBlank).orEmpty() }
                .firstOrNull { it.contains("/pluginfile.php/") && MoodleUrlSecurity.safeResolveMoodleUrl(it, pageUrl).isNotBlank() }
        }

        fun parsePageModule(html: String, cmid: String): PageModuleData {
            val doc = Jsoup.parse(html)
            val title = doc.selectFirst("[role=main] h2")?.text()?.trim()
                ?: doc.selectFirst("h2")?.text()?.trim()
                ?: "Halaman #$cmid"
            val raw = doc.selectFirst("[role=main] .generalbox .no-overflow")?.html()
                ?: doc.selectFirst("[role=main] .generalbox")?.html()
                ?: ""
            val lastModified = doc.selectFirst("[role=main] .modified")?.text()?.replace(Regex("""\s+"""), " ")?.trim()
                ?.takeIf { it.isNotBlank() }
            return PageModuleData(
                cmid = cmid,
                title = title,
                contentHtml = MoodleUrlSecurity.sanitizeHtml(raw),
                lastModified = lastModified,
            )
        }
    }
}
