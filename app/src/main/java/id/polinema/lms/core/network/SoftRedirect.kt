package id.polinema.lms.core.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Deteksi redirect berbasis JS / meta refresh pada halaman stub SPADA ↔ Moodle. */
object SoftRedirect {
    private const val MAX_STUB_LENGTH = 4_096
    private val BARE_SCHEME = Regex("""^https?:/{0,2}$""", RegexOption.IGNORE_CASE)

    private val JS_PATTERNS = listOf(
        Regex("""(?:window\.|document\.|top\.)?location(?:\.href)?\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE),
        Regex("""location\.(?:replace|assign)\(\s*['"]([^'"]+)['"]\s*\)""", RegexOption.IGNORE_CASE),
    )
    private val META_REFRESH = Regex(
        """<meta[^>]+http-equiv\s*=\s*['"]?refresh['"]?[^>]*content\s*=\s*['"]\s*\d+\s*;\s*url\s*=\s*([^'">]+)""",
        RegexOption.IGNORE_CASE,
    )

    /** @return URL absolut tujuan redirect, atau null bila bukan halaman stub redirect. */
    fun extract(body: String, baseUrl: String): String? {
        if (body.isBlank() || body.length > MAX_STUB_LENGTH) return null
        val raw = (JS_PATTERNS.asSequence().mapNotNull { it.find(body)?.groupValues?.get(1) } +
            sequenceOf(META_REFRESH.find(body)?.groupValues?.get(1)).filterNotNull())
            .map { it.trim().replace("&amp;", "&") }
            .firstOrNull { it.isNotBlank() && !it.startsWith("javascript:", ignoreCase = true) && !BARE_SCHEME.matches(it) }
            ?: return null
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        val resolved = base.resolve(raw) ?: return null
        if (resolved.scheme != "https" && base.scheme == "https") return null
        return resolved.toString()
    }
}
