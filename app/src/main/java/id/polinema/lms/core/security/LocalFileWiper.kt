package id.polinema.lms.core.security

import java.io.File

/**
 * Berkas akun yang tersimpan di cache aplikasi: materi & lampiran tugas yang diunduh, gambar
 * inline Moodle, dan APK pembaruan. Dihapus saat logout supaya tidak terbaca oleh akun berikutnya
 * di HP yang sama.
 */
object LocalFileWiper {
    val ACCOUNT_CACHE_DIRS = listOf("downloads", "inline_images")

    /** @return true bila semua folder berhasil dihapus (atau memang tidak ada). */
    fun wipeAccountFiles(cacheDir: File): Boolean =
        ACCOUNT_CACHE_DIRS.map { name ->
            val dir = File(cacheDir, name)
            !dir.exists() || dir.deleteRecursively()
        }.all { it }
}
