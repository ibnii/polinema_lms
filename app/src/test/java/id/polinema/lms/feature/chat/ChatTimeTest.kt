package id.polinema.lms.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ChatTimeTest {
    private val today = LocalDate.of(2026, 12, 22)

    /** Poin 24: 23:30 UTC tanggal 21 sudah tanggal 22 di WIB. */
    @Test
    fun usesWibForClockAndDay() {
        val sent = java.time.Instant.parse("2026-12-21T23:30:00Z").epochSecond
        assertEquals("06:30", ChatTime.clock(sent))
        assertEquals("Hari ini", ChatTime.dayLabel(sent, today))
        assertEquals("06:30", ChatTime.listLabel(sent, today))
        assertEquals("Kemarin", ChatTime.dayLabel(sent - 86_400, today))
        assertEquals("Sabtu, 19 Desember 2026", ChatTime.dayLabel(sent - 3 * 86_400, today))
        assertEquals("", ChatTime.listLabel(0, today))
    }
}
