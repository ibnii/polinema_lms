package id.polinema.lms.core.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import id.polinema.lms.core.network.SessionCoordinator
import id.polinema.lms.core.scraper.MoodleUrlSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Memuat gambar inline Moodle (`pluginfile.php`) memakai cookie sesi. Hanya host kampus yang
 * diizinkan (gambar dari host luar tidak dimuat demi privasi). Hasil di-downsample ke [maxWidthPx]
 * dan di-cache di memori + disk cache aplikasi.
 */
class AuthenticatedImageLoader(
    private val coordinator: SessionCoordinator,
    private val cacheDir: File,
    private val maxWidthPx: Int = 1_440,
) {
    private val memory = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val locks = HashMap<String, Mutex>()

    /** Kosongkan cache memori (dipakai saat logout; cache disk dihapus [LocalFileWiper]). */
    fun clearMemory() {
        memory.evictAll()
    }

    fun isAllowed(url: String): Boolean = MoodleUrlSecurity.safeResolveMoodleUrl(url).isNotBlank()

    suspend fun load(url: String): Bitmap? {
        if (!isAllowed(url)) return null
        memory.get(url)?.let { return it }
        val lock = synchronized(locks) { locks.getOrPut(url) { Mutex() } }
        return lock.withLock {
            memory.get(url)?.let { return@withLock it }
            val file = File(File(cacheDir, "inline_images"), sha1(url))
            if (!file.exists() || file.length() == 0L) {
                coordinator.downloadAuthenticatedFile(url, file).getOrNull() ?: return@withLock null
            }
            val bmp = withContext(Dispatchers.IO) { decodeSampled(file) } ?: return@withLock null
            memory.put(url, bmp)
            bmp
        }
    }

    private fun decodeSampled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxWidthPx) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
