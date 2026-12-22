package id.polinema.lms.core.viewer

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfViewportTest {
    /** Layar 1000x2000, halaman persegi 1000x1000 dengan celah 10. */
    private fun viewport(pages: Int = 10) = PdfViewport().apply {
        setPages(List(pages) { 1f })
        resize(1000f, 2000f, 10f)
    }

    @Test
    fun `zoom mempertahankan titik di bawah jari`() {
        val v = viewport()
        v.panBy(Offset(0f, -3000f))
        val focus = Offset(700f, 900f)
        val before = Offset(v.x + focus.x / v.scale, v.y + focus.y / v.scale)
        v.zoomTo(3f, focus)
        assertEquals(before.x, v.x + focus.x / v.scale, 0.01f)
        assertEquals(before.y, v.y + focus.y / v.scale, 0.01f)
    }

    @Test
    fun `zoom dibatasi dan kembali ke lebar penuh tanpa sisa geser`() {
        val v = viewport()
        v.zoomTo(100f, Offset(1000f, 500f))
        assertEquals(PdfViewport.MAX_SCALE, v.scale, 0f)
        v.zoomTo(0.1f, Offset(500f, 500f))
        assertEquals(1f, v.scale, 0f)
        assertEquals(0f, v.x, 0f)
    }

    @Test
    fun `geser berhenti di tepi dokumen`() {
        val v = viewport()
        assertFalse(v.panBy(Offset(50f, 50f)))
        assertTrue(v.panBy(Offset(0f, -1_000_000f)))
        assertEquals(10 * 1000f + 9 * 10f - 2000f, v.y, 0.01f)
        assertFalse(v.panBy(Offset(0f, -1f)))
    }

    @Test
    fun `nomor halaman mencapai halaman pertama dan terakhir`() {
        val v = viewport()
        assertEquals(0, v.currentPage)
        v.scrollToProgress(1f)
        assertEquals(9, v.currentPage)
        assertEquals(1f, v.progress, 0f)
    }

    @Test
    fun `dokumen pendek diletakkan di tengah`() {
        val v = viewport(pages = 1)
        assertEquals(-500f, v.y, 0.01f)
        assertEquals(0..0, v.visiblePages)
        assertEquals(0, v.currentPage)
    }

    @Test
    fun `halaman terlihat mengikuti posisi dan zoom`() {
        val v = viewport()
        assertEquals(0..1, v.visiblePages)
        v.zoomTo(4f, Offset.Zero)
        assertEquals(0..0, v.visiblePages)
    }

    @Test
    fun `ukuran halaman yang menyusul tidak menggeser bacaan`() {
        val v = viewport()
        v.panBy(Offset(0f, -(5 * 1010f + 250f)))
        v.setPages(List(10) { if (it < 5) 0.5f else 1f })
        assertEquals(5 * 2010f + 250f, v.y, 0.05f)
    }

    @Test
    fun `putar layar mempertahankan halaman dan zoom`() {
        val v = viewport()
        v.zoomTo(2f, Offset.Zero)
        v.panBy(Offset(-400f, -2 * (4 * 1010f + 500f)))
        val saved = with(PdfViewport.Saver) { SaverScope { true }.save(v) }!!
        val restored = PdfViewport.Saver.restore(saved)!!
        restored.resize(2000f, 1000f, 10f)
        restored.setPages(List(10) { 1f })
        assertEquals(2f, restored.scale, 0f)
        assertEquals(4, restored.visiblePages.first)
        assertEquals(4 * 2010f + 1000f, restored.y, 0.5f)
        assertEquals(400f, restored.x, 0.1f)
    }
}
