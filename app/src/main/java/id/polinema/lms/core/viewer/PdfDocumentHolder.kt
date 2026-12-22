package id.polinema.lms.core.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Pembungkus [PdfRenderer] yang aman dipakai dari coroutine: PdfRenderer tidak thread-safe dan
 * hanya boleh membuka satu halaman sekaligus, jadi semua akses diserialkan lewat [mutex].
 * Bitmap halaman di-cache (LRU berbasis byte) dan dirender ulang hanya saat resolusi naik.
 */
class PdfDocumentHolder private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {
    private val mutex = Mutex()
    private var closed = false

    val pageCount: Int = renderer.pageCount

    /** Rasio tinggi/lebar tiap halaman, dibaca sekali agar placeholder punya ukuran tepat. */
    val aspectRatios: List<Float> = (0 until pageCount).map { i ->
        runCatching { renderer.openPage(i).use { page -> page.width.toFloat() / page.height.coerceAtLeast(1) } }
            .getOrNull()?.takeIf { it > 0f } ?: A4_RATIO
    }

    private val cache = object : LruCache<Int, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    suspend fun render(index: Int, targetWidthPx: Int): Bitmap? = mutex.withLock {
        try {
            renderLocked(index, targetWidthPx)
        } finally {
            // Penutupan yang diminta saat render berjalan dieksekusi setelah render selesai.
            if (closed) releaseNow()
        }
    }

    private suspend fun renderLocked(index: Int, targetWidthPx: Int): Bitmap? {
        if (closed) return null
        val width = targetWidthPx.coerceIn(200, MAX_RENDER_WIDTH)
        cache.get(index)?.let { cached ->
            // Pakai cache bila resolusinya sudah memadai (toleransi 15%).
            if (cached.width >= width * 0.85f) return cached
        }
        return withContext(Dispatchers.IO) {
            try {
                renderPage(index, width)
            } catch (_: Exception) {
                null // halaman rusak: halaman lain tetap bisa dibaca
            } catch (_: OutOfMemoryError) {
                null
            }
        }
    }

    private fun renderPage(index: Int, width: Int): Bitmap =
        renderer.openPage(index).use { page ->
            val height = (width / (page.width.toFloat() / page.height.coerceAtLeast(1))).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            cache.put(index, bmp)
            bmp
        }

    /** Aman dipanggil dari main thread; bila render sedang berjalan, pelepasan ditunda sampai selesai. */
    override fun close() {
        if (closed) return
        closed = true
        if (mutex.tryLock()) {
            try {
                releaseNow()
            } finally {
                mutex.unlock()
            }
        }
    }

    private var released = false

    private fun releaseNow() {
        if (released) return
        released = true
        cache.evictAll()
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }

    companion object {
        private const val MAX_RENDER_WIDTH = 2_400
        private const val A4_RATIO = 210f / 297f

        /** Membaca ukuran semua halaman, jadi dijalankan di latar. Null bila PDF rusak atau terkunci. */
        suspend fun open(file: File): PdfDocumentHolder? {
            var opened: PdfDocumentHolder? = null
            return try {
                withContext(Dispatchers.IO) { openBlocking(file).also { opened = it } }
            } catch (e: CancellationException) {
                opened?.close() // layar ditutup tepat saat berkas selesai dibuka
                throw e
            }
        }

        private fun openBlocking(file: File): PdfDocumentHolder? {
            val pfd = runCatching { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }.getOrNull() ?: return null
            return runCatching { PdfDocumentHolder(pfd, PdfRenderer(pfd)) }
                .onFailure { runCatching { pfd.close() } }
                .getOrNull()
        }
    }
}
