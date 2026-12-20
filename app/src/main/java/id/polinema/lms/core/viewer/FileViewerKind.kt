package id.polinema.lms.core.viewer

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
    }
}

/** Permintaan membuka berkas hasil unduhan (path di cache aplikasi) di viewer in-app. */
data class ViewerTarget(val path: String, val displayName: String)
