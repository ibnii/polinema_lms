package id.polinema.lms.core.scraper

class ScraperParseException(
    val targetName: String,
    val sourceUrl: String,
    val detail: String? = null,
) : Exception(buildMessage(targetName, detail)) {
    companion object {
        private fun buildMessage(targetName: String, detail: String?): String {
            val normalizedTarget = targetName.trim()
            val prefix = if (normalizedTarget.startsWith("halaman ", ignoreCase = true)) {
                "Struktur $normalizedTarget tidak dikenali"
            } else {
                "Struktur halaman $normalizedTarget tidak dikenali"
            }
            val suffix = detail?.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
            return "$prefix$suffix. Silakan periksa halaman asli."
        }
    }
}
