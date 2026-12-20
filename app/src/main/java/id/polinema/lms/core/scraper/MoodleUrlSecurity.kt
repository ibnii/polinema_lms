package id.polinema.lms.core.scraper

import org.jsoup.Jsoup
import org.jsoup.safety.Safelist
import java.net.URI

object MoodleUrlSecurity {
    val DEFAULT_ALLOWED_HOSTS = setOf("lmsslc.polinema.ac.id", "slc.polinema.ac.id")

    fun safeResolveMoodleUrl(
        rawHref: String,
        baseUrl: String = SpadaScraper.MOODLE_BASE_URL,
    ): String {
        if (rawHref.isBlank()) return ""
        return runCatching {
            val baseUri = URI(baseUrl)
            val resolved = baseUri.resolve(rawHref.trim())
            val scheme = resolved.scheme?.lowercase()
            val host = resolved.host?.lowercase() ?: return ""
            val customBaseHost = baseUri.host?.lowercase()?.takeIf { !DEFAULT_ALLOWED_HOSTS.contains(it) }
            val allowed = DEFAULT_ALLOWED_HOSTS.contains(host) || (customBaseHost != null && host == customBaseHost)
            val validScheme = scheme == "https" || (scheme == "http" && customBaseHost != null && host == customBaseHost)
            if (allowed && validScheme) resolved.toString() else ""
        }.getOrDefault("")
    }

    private val NUMERIC_ID = Regex("""^\d{1,12}$""")

    /** ID Moodle (cmid/courseId) hanya boleh angka: mencegah sisipan parameter lewat deep link. */
    fun isValidMoodleId(raw: String?): Boolean = raw != null && NUMERIC_ID.matches(raw)

    /** @throws IllegalArgumentException bila [raw] bukan ID numerik Moodle. */
    fun requireMoodleId(raw: String): String {
        require(isValidMoodleId(raw)) { "ID Moodle tidak valid." }
        return raw
    }

    fun sanitizeHtml(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        return Jsoup.clean(
            rawHtml,
            Safelist.basicWithImages().addTags("h1", "h2", "h3", "h4", "table", "tr", "td", "th", "thead", "tbody"),
        )
    }

    fun htmlToReadableText(rawHtml: String): String {
        if (rawHtml.isBlank()) return ""
        val withNewlines = rawHtml
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(p|div|li|tr|h[1-6])>""", RegexOption.IGNORE_CASE), "\n")
        return Jsoup.parse(withNewlines).text()
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    fun plainTextToHtml(plain: String): String {
        val trimmed = plain.trim()
        if (trimmed.isBlank()) return ""
        return trimmed.split(Regex("""\r?\n\r?\n+""")).joinToString("") { para ->
            val escaped = org.jsoup.nodes.Entities.escape(para.trim()).replace("\n", "<br>")
            "<p>$escaped</p>"
        }
    }
}
