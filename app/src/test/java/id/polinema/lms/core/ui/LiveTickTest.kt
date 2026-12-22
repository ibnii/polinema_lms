package id.polinema.lms.core.ui

import id.polinema.lms.core.ui.components.nextTickDelay
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTickTest {
    /** Poin 37: daftar berdetak per menit, tepat setelah sisa menitnya berganti. */
    @Test
    fun rowsTickPerMinuteAndOnlyBigCountdownTicksPerSecond() {
        val now = 1_000_000_250L
        assertEquals(30_001L, nextTickDelay(now + 5 * 60_000 + 30_000, now, seconds = false))
        assertEquals(1L, nextTickDelay(now + 5 * 60_000, now, seconds = false))
        assertEquals(750L, nextTickDelay(now + 5 * 60_000, now, seconds = true))
        // Lebih dari 48 jam tidak menampilkan detik.
        assertEquals(1L, nextTickDelay(now + 72L * 3_600_000, now, seconds = true))
        // Sudah lewat 90 detik: label "Terlewat 2 mnt" berganti 30 detik lagi.
        assertEquals(30_001L, nextTickDelay(now - 90_000, now, seconds = false))
    }
}
