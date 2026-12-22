package id.polinema.lms.core.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.Closeable
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Pembungkus [PdfRenderer] yang aman dipakai dari coroutine: PdfRenderer tidak thread-safe dan
 * hanya boleh membuka satu halaman sekaligus, jadi semua akses diserialkan lewat [mutex].
 *
 * Ada dua jenis gambar: halaman utuh selebar layar ([render], di-cache) dan potongan yang
 * sedang terlihat pada resolusi zoom sebenarnya ([renderRegion]). Dengan begitu memori tidak
 * ikut membesar saat di-zoom.
 */
class PdfDocumentHolder private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {
    private val mutex = Mutex()

    @Volatile
    private var closed = false

    val pageCount: Int = renderer.pageCount

    /** Perkiraan awal: semua halaman dianggap seukuran halaman pertama sampai [measurePages] selesai. */
    val estimatedRatios: List<Float> = if (pageCount == 0) emptyList() else readRatio(0).let { first -> List(pageCount) { first } }

    private val cache = object : LruCache<Int, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    /** Rasio lebar/tinggi tiap halaman. Dibaca bertahap supaya render halaman tidak ikut menunggu. */
    suspend fun measurePages(): List<Float> {
        val ratios = estimatedRatios.toMutableList()
        for (batch in (1 until pageCount).chunked(MEASURE_BATCH)) {
            exclusive { batch.forEach { ratios[it] = readRatio(it) } } ?: break
        }
        return ratios
    }

    /** Gambar halaman yang sudah siap, tanpa menunggu. */
    fun cached(index: Int): Bitmap? = cache.get(index)

    /** Halaman utuh selebar [widthPx]. Null bila halaman rusak. */
    suspend fun render(index: Int, widthPx: Int): Bitmap? = exclusive {
        cache.get(index)?.takeIf { it.width >= widthPx * 0.85f } ?: renderPage(index, widthPx).also { cache.put(index, it) }
    }

    /**
     * Potongan [region] dari halaman yang seolah-olah dirender sebesar [pageWidthPx] x [pageHeightPx].
     * Hanya potongan itu yang memakan memori.
     */
    suspend fun renderRegion(index: Int, pageWidthPx: Float, pageHeightPx: Float, region: Rect): Bitmap? = exclusive {
        renderer.openPage(index).use { page ->
            val matrix = Matrix().apply {
                setScale(pageWidthPx / page.width, pageHeightPx / page.height)
                postTranslate(-region.left.toFloat(), -region.top.toFloat())
            }
            draw(page, region.width(), region.height(), matrix)
        }
    }

    /** Null bila dokumen sudah ditutup atau [block] gagal: halaman lain tetap bisa dibaca. */
    private suspend fun <T> exclusive(block: () -> T): T? = mutex.withLock {
        try {
            if (closed) return@withLock null
            withContext(Dispatchers.IO) {
                try {
                    block()
                } catch (_: Exception) {
                    null
                } catch (_: OutOfMemoryError) {
                    null
                }
            }
        } finally {
            // Penutupan yang diminta saat render berjalan dieksekusi setelah render selesai.
            if (closed) releaseNow()
        }
    }

    private fun readRatio(index: Int): Float =
        runCatching { renderer.openPage(index).use { page -> page.width.toFloat() / page.height.coerceAtLeast(1) } }
            .getOrNull()?.takeIf { it > 0f } ?: A4_RATIO

    private fun renderPage(index: Int, requestedWidth: Int): Bitmap =
        renderer.openPage(index).use { page ->
            val ratio = page.width.toFloat() / page.height.coerceAtLeast(1)
            // Halaman yang sangat panjang diperkecil agar satu gambar tidak menghabiskan memori.
            val width = minOf(requestedWidth.toFloat(), sqrt(MAX_PAGE_PIXELS * ratio)).toInt().coerceAtLeast(1)
            draw(page, width, (width / ratio).toInt().coerceAtLeast(1), null)
        }

    private fun draw(page: PdfRenderer.Page, width: Int, height: Int, matrix: Matrix?): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        page.render(bmp, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bmp.prepareToDraw() // unggah ke GPU lebih awal, bukan di frame pertama yang menampilkannya
        return bmp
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
        private const val MAX_PAGE_PIXELS = 8_000_000f
        private const val MEASURE_BATCH = 16
        private const val A4_RATIO = 210f / 297f

        private fun cacheBytes(): Int =
            (Runtime.getRuntime().maxMemory() / 4).coerceIn(32L * 1024 * 1024, 96L * 1024 * 1024).toInt()

        /** Null bila PDF rusak atau terkunci. */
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
