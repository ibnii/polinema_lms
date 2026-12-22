package id.polinema.lms.core.domain

import java.util.Locale
import kotlin.math.abs

object CourseFilter {
    internal val COURSE_COLOR_TOKENS = listOf(
        "blue", "indigo", "violet", "emerald", "teal", "amber", "rose", "slate",
    )

    /** Token yang juga lazim berarti hal lain ("gambar 3D", "jaringan 4G") bila berdiri sendiri. */
    private val NON_CLASS_TOKENS = setOf("2D", "3D", "4D", "4G", "5G", "1X", "2X", "3X", "4X")

    private val DIPLOMA_RE = Regex(
        """\s*:\s*(?:Diploma\s+(?:III|IV)|D-?(?:III|IV|3|4))\s+[A-Za-z\s]+?(?=\s*[-–]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val DIPLOMA_TI_RE = Regex(
        """\s*:\s*Diploma\s+(?:III|IV)\s+Teknik\s+Informatika\s*[-–]?\s*""",
        RegexOption.IGNORE_CASE,
    )
    private val DIPLOMA_IV_TI_RE = Regex(
        """\bDiploma\s+IV\s+Teknik\s+Informatika\b""",
        RegexOption.IGNORE_CASE,
    )

    private val COURSE_CLASS_RE = Regex("""[-–]\s*([A-Z]{1,4}\s*[-–]?\s*\d[A-Z]|\d[A-Z])""", RegexOption.IGNORE_CASE)
    private val TITLE_CLASS_RE = Regex("""\b([A-Z]{1,4}\s*[-–]?\s*\d[A-Z]|\d[A-Z]\s*[-–]?\s*[A-Z]{1,4})\b""", RegexOption.IGNORE_CASE)
    private val CORE_CLASS_RE = Regex("""\b(\d[A-Za-z])\b""")
    private val CLASS_EXPLICIT_RE = Regex(
        """\b(?:(?:TI|SIB|MI|TE|TM|TS|TK|AK|AB|KELAS|KLS)\s*[-–]?\s*([1-4][A-I])|(?:[-–(]\s*([1-4][A-I])\s*\)?))""",
        RegexOption.IGNORE_CASE,
    )

    fun cleanCourseName(courseName: String): String {
        if (courseName.isBlank()) return "-"
        var cleaned = DIPLOMA_RE.replace(courseName, "")
        cleaned = DIPLOMA_TI_RE.replace(cleaned) { match ->
            if (match.value.contains("-") || match.value.contains("–")) " - " else ""
        }
        cleaned = DIPLOMA_IV_TI_RE.replace(cleaned, "")
        cleaned = cleaned.replace(Regex("""\s*[-–]\s*"""), " - ")
        cleaned = cleaned.replace(Regex("""\s+"""), " ")
            .trim()
            .trim(':', '–', '-', ' ')
        return cleaned.ifBlank { courseName.trim() }
    }

    fun courseColorToken(title: String): String {
        var hash = 0
        for (ch in title) {
            hash = ((hash shl 5) - hash + ch.code)
        }
        val idx = abs(hash) % COURSE_COLOR_TOKENS.size
        return COURSE_COLOR_TOKENS[idx]
    }

    fun extractCoreClass(classStr: String?): String {
        if (classStr.isNullOrBlank()) return ""
        val match = CORE_CLASS_RE.find(classStr)
        return match?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
            ?: classStr.trim().uppercase(Locale.ROOT)
    }

    fun detectStudentClass(
        courseTitles: List<String>,
        submittedTaskTitles: List<String> = emptyList(),
    ): String? {
        for (title in courseTitles) {
            val match = COURSE_CLASS_RE.find(title)
            if (match != null) {
                return match.groupValues[1].replace(Regex("""[-–]"""), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .uppercase(Locale.ROOT)
            }
        }
        for (title in submittedTaskTitles) {
            val match = TITLE_CLASS_RE.find(title)
            if (match != null) {
                val cand = match.groupValues[1].replace(Regex("""[-–]"""), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                    .uppercase(Locale.ROOT)
                if (!NON_CLASS_TOKENS.contains(cand)) return cand
            }
        }
        return null
    }

    fun isTaskWrongClass(title: String, meeting: String, userClass: String?): Boolean {
        val userCore = extractCoreClass(userClass)
        if (userCore.isBlank()) return false
        val combined = "$title $meeting"
        val found = CLASS_EXPLICIT_RE.findAll(combined)
            .mapNotNull { m ->
                val withProgram = m.groupValues[1].uppercase(Locale.ROOT)
                val bare = m.groupValues[2].uppercase(Locale.ROOT)
                // "TI-2D" pasti kelas; "- 2D" tanpa kode prodi hanya bila itu kelas pengguna.
                withProgram.ifBlank { null } ?: bare.takeIf { it.isNotBlank() && isClassToken(it, userCore) }
            }
            .toList()
        return found.isNotEmpty() && !found.contains(userCore)
    }

    private fun isClassToken(token: String, userCore: String): Boolean =
        token == userCore || token !in NON_CLASS_TOKENS

    fun isClassAllowed(restrictionText: String, userClass: String?, isBlocked: Boolean = false): Boolean {
        val userCore = extractCoreClass(userClass)
        val withProgram = CLASS_EXPLICIT_RE.findAll(restrictionText).map { it.groupValues[1].uppercase(Locale.ROOT) }
        val bare = CORE_CLASS_RE.findAll(restrictionText)
            .map { it.groupValues[1].uppercase(Locale.ROOT) }
            .filter { isClassToken(it, userCore) }
        val classesInRestriction = (withProgram + bare).filter { it.isNotBlank() }.toSet()

        if (userCore.isNotBlank()) {
            if (classesInRestriction.isNotEmpty()) {
                return classesInRestriction.contains(userCore)
            }
            val cleanUser = (userClass ?: "").lowercase(Locale.ROOT).replace(Regex("""[-–]"""), " ")
            val cleanRestriction = restrictionText.lowercase(Locale.ROOT).replace(Regex("""[-–]"""), " ")
            return cleanRestriction.contains(cleanUser) || cleanRestriction.contains(userCore.lowercase(Locale.ROOT))
        }
        return !isBlocked
    }

    /** Kata sambung yang tidak ikut disingkat (mis. "Desain dan Pemrograman Web" -> "DPW"). */
    private val CODE_STOPWORDS = setOf(
        "dan", "di", "ke", "dari", "untuk", "yang", "pada", "dengan", "atau", "serta",
        "and", "of", "the", "for", "in", "to", "&",
    )

    fun shortCourseCode(courseTitle: String): String {
        val base = cleanCourseName(courseTitle).substringBefore(" - ").trim()
        val words = base.split(Regex("""\s+"""))
            .filter { it.lowercase(Locale.ROOT) !in CODE_STOPWORDS }
            .filter { it.length > 2 || it.any(Char::isDigit) }
        return when {
            words.size >= 2 -> words.take(4).joinToString("") { it.first().uppercaseChar().toString() }
            base.length >= 4 -> base.take(4).uppercase(Locale.ROOT)
            else -> base.uppercase(Locale.ROOT).ifBlank { "MK" }
        }
    }
}
