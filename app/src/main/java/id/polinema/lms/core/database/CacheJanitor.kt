package id.polinema.lms.core.database

import id.polinema.lms.core.network.DownloadPaths
import id.polinema.lms.core.network.FileSource
import id.polinema.lms.core.security.LocalFileWiper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Menjaga cache tidak tumbuh terus sampai logout. */
class CacheJanitor(
    private val cacheDir: File,
    private val database: AppDatabase,
    private val maxFileBytes: Long = MAX_FILE_BYTES,
) {
    private val fileDirs = LocalFileWiper.ACCOUNT_CACHE_DIRS.filter { it != FileSource.DIR }.map { File(cacheDir, it) }

    /** Dijalankan sekali tiap aplikasi dibuka. */
    suspend fun trim(nowMs: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        // Pilihan berkas tidak bertahan setelah proses mati, jadi salinannya sudah tidak terpakai.
        File(cacheDir, FileSource.DIR).listFiles()?.filter { nowMs - it.lastModified() > ONE_DAY_MS }?.forEach { it.delete() }
        trimFiles()
        database.pageCacheDao().deleteOlderThan(nowMs - KEEP_ROWS_MS)
        database.notificationLogDao().deleteOlderThan(nowMs - KEEP_ROWS_MS)
        database.syncMetaDao().deleteOlderThan("wrong_class_at_%", nowMs - 7 * ONE_DAY_MS)
    }

    /** Buang yang paling lama tidak dipakai sampai totalnya di bawah batas. */
    private fun trimFiles() {
        val files = cachedFiles().sortedBy { it.lastModified() }.toMutableList()
        var total = files.sumOf { it.length() }
        while (total > maxFileBytes && files.isNotEmpty()) {
            val oldest = files.removeAt(0)
            total -= oldest.length()
            oldest.delete()
            File(oldest.path + DownloadPaths.ETAG_SUFFIX).delete()
            oldest.parentFile?.takeIf { it.parentFile?.name == DownloadPaths.DIR && it.list().isNullOrEmpty() }?.delete()
        }
    }

    suspend fun sizeBytes(): Long = withContext(Dispatchers.IO) { cachedFiles().sumOf { it.length() } }

    /** Tombol di Pengaturan: berkas dan isi layar tersimpan, tetapi jawaban yang belum dikirim tetap ada. */
    suspend fun clear() = withContext(Dispatchers.IO) {
        fileDirs.forEach { it.deleteRecursively() }
        database.pageCacheDao().clearExcept("%|unsaved_text_%")
    }

    private fun cachedFiles(): List<File> = fileDirs.flatMap { dir ->
        dir.walkTopDown().filter { it.isFile && !it.name.endsWith(DownloadPaths.ETAG_SUFFIX) && !it.name.endsWith(DownloadPaths.PARTIAL_SUFFIX) }
    }

    companion object {
        const val MAX_FILE_BYTES = 300L * 1024 * 1024
        private const val ONE_DAY_MS = 24L * 60 * 60 * 1000
        private const val KEEP_ROWS_MS = 180 * ONE_DAY_MS
    }
}
