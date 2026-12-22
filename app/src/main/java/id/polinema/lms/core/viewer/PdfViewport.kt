package id.polinema.lms.core.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

/** Posisi vertikal semua halaman pada skala 1 (lebar halaman = lebar layar), dalam piksel. */
class PdfLayout(ratios: List<Float>, val width: Float, gap: Float) {
    private val tops = FloatArray(ratios.size)
    private val heights = FloatArray(ratios.size)
    val pageCount: Int = ratios.size
    val totalHeight: Float

    init {
        var y = 0f
        ratios.forEachIndexed { i, ratio ->
            tops[i] = y
            heights[i] = width / ratio
            y += heights[i] + gap
        }
        totalHeight = (y - gap).coerceAtLeast(0f)
    }

    fun top(page: Int): Float = tops[page]
    fun height(page: Int): Float = heights[page]

    /** Halaman yang memuat [y]; celah di bawah sebuah halaman dihitung milik halaman itu. */
    fun pageAt(y: Float): Int {
        val found = tops.binarySearch(y)
        return (if (found >= 0) found else -found - 2).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    }
}

/**
 * Jendela pandang di atas dokumen. [x]/[y] adalah pojok kiri atas layar dalam koordinat dokumen
 * (skala 1), jadi zoom tidak menyusun ulang apa pun: cukup menggambar ulang kanvas.
 */
class PdfViewport private constructor(private var anchor: Anchor?) {
    constructor() : this(null)

    /** Tempat membaca yang tidak bergantung pada ukuran layar. */
    private data class Anchor(val page: Int, val pageFraction: Float, val xFraction: Float, val scale: Float)

    var scale by mutableFloatStateOf(MIN_SCALE)
        private set
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(0f)
        private set
    var layout by mutableStateOf<PdfLayout?>(null)
        private set
    var width by mutableFloatStateOf(0f)
        private set
    var height by mutableFloatStateOf(0f)
        private set

    private var ratios: List<Float> = emptyList()
    private var gap = 0f

    private val maxX: Float get() = (width - width / scale).coerceAtLeast(0f)
    private val maxY: Float get() = ((layout?.totalHeight ?: 0f) - height / scale).coerceAtLeast(0f)

    /** Bagian dokumen yang sedang terlihat, dalam koordinat dokumen. */
    val visible: Rect get() = Rect(x, y, x + width / scale, y + height / scale)

    val visiblePages: IntRange
        get() {
            val l = layout ?: return IntRange.EMPTY
            return l.pageAt(y)..l.pageAt(y + height / scale)
        }

    /** 0 di awal dokumen, 1 di akhir. */
    val progress: Float get() = maxY.let { if (it <= 0f) 0f else (y / it).coerceIn(0f, 1f) }

    /** Titik acuannya bergeser dari tepi atas ke tepi bawah layar, sehingga halaman pertama dan terakhir selalu tercapai. */
    val currentPage: Int get() = layout?.pageAt(y + height / scale * progress) ?: 0

    fun resize(width: Float, height: Float, gap: Float) {
        if (width <= 0f || height <= 0f) return
        keepingPlace {
            this.width = width
            this.height = height
            this.gap = gap
        }
    }

    fun setPages(ratios: List<Float>) {
        if (ratios.isEmpty() || ratios == this.ratios) return
        keepingPlace { this.ratios = ratios }
    }

    /** Menggeser isi sejauh [delta] piksel layar. False bila sudah mentok di kedua arah. */
    fun panBy(delta: Offset): Boolean {
        val oldX = x
        val oldY = y
        moveTo(x - delta.x / scale, y - delta.y / scale)
        return x != oldX || y != oldY
    }

    /** Titik dokumen di bawah [focus] (piksel layar) tetap di tempatnya. */
    fun zoomTo(target: Float, focus: Offset) {
        if (layout == null) return
        val docX = x + focus.x / scale
        val docY = y + focus.y / scale
        scale = target.coerceIn(MIN_SCALE, MAX_SCALE)
        moveTo(docX - focus.x / scale, docY - focus.y / scale)
    }

    fun scrollToProgress(progress: Float) = moveTo(x, progress.coerceIn(0f, 1f) * maxY)

    private fun moveTo(newX: Float, newY: Float) {
        val total = layout?.totalHeight ?: return
        x = newX.coerceIn(0f, maxX)
        val spare = height / scale - total
        // Dokumen yang lebih pendek dari layar diletakkan di tengah.
        y = if (spare > 0f) -spare / 2f else newY.coerceIn(0f, maxY)
    }

    private fun keepingPlace(change: () -> Unit) {
        val place = currentAnchor()
        change()
        if (ratios.isEmpty() || width <= 0f) return
        val next = PdfLayout(ratios, width, gap)
        layout = next
        anchor = null
        if (place == null) return moveTo(0f, 0f)
        scale = place.scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val page = place.page.coerceIn(0, next.pageCount - 1)
        moveTo(place.xFraction * width, next.top(page) + place.pageFraction * next.height(page))
    }

    private fun currentAnchor(): Anchor? {
        val l = layout ?: return anchor
        val page = l.pageAt(y)
        return Anchor(page, (y - l.top(page)) / l.height(page), x / width, scale)
    }

    companion object {
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 8f

        /** Halaman dan zoom bertahan saat layar diputar atau proses dimatikan sistem. */
        val Saver: Saver<PdfViewport, Any> = Saver(
            save = { v -> v.currentAnchor()?.let { arrayListOf(it.page.toFloat(), it.pageFraction, it.xFraction, it.scale) } },
            restore = { saved ->
                val v = (saved as List<*>).map { it as Float }
                PdfViewport(Anchor(v[0].toInt(), v[1], v[2], v[3]))
            },
        )
    }
}
