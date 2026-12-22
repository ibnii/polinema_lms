package id.polinema.lms.core.viewer

import java.io.File
import java.util.Locale

/** Jenis berkas yang bisa dipratinjau langsung di aplikasi. */
enum class FileViewerKind {
    PDF, SPREADSHEET, IMAGE, OTHER;

    companion object {
        fun of(fileName: String, mimeType: String? = null): FileViewerKind {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val mime = mimeType.orEmpty().lowercase(Locale.ROOT)
            return when {
                ext == "pdf" || mime == "application/pdf" -> PDF
                ext == "xlsx" || mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> SPREADSHEET
                ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp") || mime.startsWith("image/") -> IMAGE
                else -> OTHER
            }
        }

        /** Seperti [of], tetapi mengintip isi berkas bila namanya tidak membantu. */
        fun detect(file: File, fileName: String, mimeType: String? = null): FileViewerKind {
            val byName = of(fileName, mimeType)
            if (byName != OTHER) return byName
            val head = runCatching {
                file.inputStream().use { input -> ByteArray(12).let { it.copyOf(input.read(it).coerceAtLeast(0)) } }
            }.getOrNull() ?: return OTHER
            val text = String(head, Charsets.ISO_8859_1)
            return when {
                text.startsWith("%PDF-") -> PDF
                text.startsWith("\u0089PNG") || text.startsWith("\u00ff\u00d8\u00ff") || text.startsWith("GIF8") ||
                    (text.startsWith("RIFF") && text.endsWith("WEBP")) -> IMAGE
                else -> OTHER
            }
        }
    }
}

/** Permintaan membuka berkas hasil unduhan (path di cache aplikasi) di viewer in-app. */
data class ViewerTarget(val path: String, val displayName: String)
