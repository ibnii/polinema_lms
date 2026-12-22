package id.polinema.lms.core.domain

import java.util.Locale

/** Batas ukuran berkas seperti yang ditulis Moodle: "5 MB", "1.5 MB", "300 KB". */
fun formatSizeLimit(bytes: Long): String {
    val mb = 1024L * 1024L
    return when {
        bytes < mb -> "${(bytes / 1024L).coerceAtLeast(1)} KB"
        bytes % mb == 0L -> "${bytes / mb} MB"
        else -> String.format(Locale.US, "%.1f MB", bytes.toDouble() / mb)
    }
}
