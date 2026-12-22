package id.polinema.lms.core.network

import java.io.File
import java.net.URLDecoder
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
    fun targetFor(cacheDir: File, url: String, rawName: String, fallback: String): File =
        File(bucketFor(cacheDir, url), safeFileName(rawName, fallback))

    private fun bucketFor(cacheDir: File, url: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }
        return File(File(cacheDir, DIR), hash)
    }

    /** Berkas [url] yang sudah pernah diunduh, dengan nama yang waktu itu diberikan server. */
    fun cachedFor(cacheDir: File, url: String): File? = bucketFor(cacheDir, url).listFiles()
        ?.firstOrNull { it.isFile && it.length() > 0L && !it.name.endsWith(ETAG_SUFFIX) && !it.name.endsWith(PARTIAL_SUFFIX) }

    const val ETAG_SUFFIX = ".etag"
    const val PARTIAL_SUFFIX = ".part"

    /**
     * Nama berkas yang sebenarnya. Judul aktivitas Moodle ("Modul Pertemuan 3") biasanya tanpa
     * ekstensi, jadi urutannya: `Content-Disposition`, URL akhir, lalu [title] + `Content-Type`.
     */
    fun resolveName(title: String, contentDisposition: String?, finalUrl: String, contentType: String?): String {
        nameFromDisposition(contentDisposition)?.let { return it }
        if ("pluginfile.php" in finalUrl) {
            val last = finalUrl.substringBefore('?').substringBefore('#').substringAfterLast('/')
            val decoded = runCatching { URLDecoder.decode(last.replace("+", "%2B"), "UTF-8") }.getOrDefault(last)
            if (hasExtension(decoded)) return decoded
        }
        if (hasExtension(title)) return title
        val extension = EXTENSIONS[contentType?.substringBefore(';')?.trim()?.lowercase()] ?: return title
        return "$title.$extension"
    }

    private fun nameFromDisposition(header: String?): String? {
        if (header == null) return null
        val encoded = Regex("""filename\*\s*=\s*[^']*'[^']*'([^;]+)""", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)
            ?.let { runCatching { URLDecoder.decode(it.trim().replace("+", "%2B"), "UTF-8") }.getOrNull() }
        val plain = Regex("""filename\s*=\s*(?:"([^"]*)"|([^;]+))""", RegexOption.IGNORE_CASE).find(header)
            ?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        return (encoded ?: plain)?.trim()?.takeIf(String::isNotEmpty)
    }

    private fun hasExtension(name: String) = Regex("""\.[A-Za-z][A-Za-z0-9]{1,4}$""").containsMatchIn(name)

    private val EXTENSIONS = mapOf(
        "application/pdf" to "pdf",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "application/vnd.ms-excel" to "xls",
        "application/msword" to "doc",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/zip" to "zip",
        "application/x-rar-compressed" to "rar",
        "text/plain" to "txt",
        "text/csv" to "csv",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "video/mp4" to "mp4",
        "audio/mpeg" to "mp3",
    )
}
