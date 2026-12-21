package id.polinema.lms.core.network

import java.io.File
import java.security.MessageDigest

/** Lokasi aman untuk berkas unduhan di `cache/downloads/` (dibagikan lewat FileProvider). */
object DownloadPaths {
    const val DIR = "downloads"
    private const val MAX_NAME_LENGTH = 120

    /** `pluginfile.php/<ctx>/mod_resource/content/<revisi>/...`: Moodle menaikkan revisi saat berkas diganti. */
    private val REVISIONED_URL = Regex("/pluginfile\\.php/\\d+/mod_(resource|folder|page)/content/[1-9]\\d*/")

    fun isImmutable(url: String): Boolean = REVISIONED_URL.containsMatchIn(url)

    /** Nama berkas tanpa pemisah path, tidak berupa `.`/`..`, dan tidak lebih dari 120 karakter. */
    fun safeFileName(raw: String, fallback: String): String {
        val cleaned = raw.replace(Regex("""[^\w.\- ]"""), "_").trim().trimStart('.')
        if (cleaned.isBlank()) return fallback
        if (cleaned.length <= MAX_NAME_LENGTH) return cleaned
        val ext = cleaned.substringAfterLast('.', "").take(10)
        val base = cleaned.take(MAX_NAME_LENGTH - ext.length - 1)
        return if (ext.isEmpty()) cleaned.take(MAX_NAME_LENGTH) else "$base.$ext"
    }

    /**
     * `cache/downloads/<hash url>/<nama>`: berkas berbeda dengan nama sama tidak saling menimpa,
     * sementara nama asli tetap terlihat di aplikasi pembuka.
     */
    fun targetFor(cacheDir: File, url: String, rawName: String, fallback: String): File {
        val bucket = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }
        return File(File(File(cacheDir, DIR), bucket), safeFileName(rawName, fallback))
    }
}
