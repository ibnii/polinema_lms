package id.polinema.lms.core.domain

import id.polinema.lms.core.model.UrgencyLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DateUtilsTest {

    @Test
    fun parsesIndonesianDateWithWibTime() {
        val epoch = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 Jam 23:59")
        val iso = DateUtils.formatIsoWib(epoch!!)
        assertEquals("2026-12-20T23:59:00+07:00", iso)
    }

    @Test
    fun rejectsInvalidCalendarDateLikeFeb31() {
        assertNull(DateUtils.parseIndonesianDateEpochMs("31 Februari 2026 23:59"))
    }

    @Test
    fun subHourCountdownUsesMinutePrecisionAndNeverSaysOneHour() {
        val deadline = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 23:59")!!
        val now = deadline - (4 * 60_000L)
        val display = DateUtils.formatCountdownLabel(deadline, now)
        assertEquals("4 mnt lagi", display.relativeLabel)
        assertEquals("23:59 WIB", display.clockLabel)
        assertEquals(UrgencyLevel.CRITICAL, display.urgency)
    }

    @Test
    fun overdueCountdownReportsOverdueAndMinutesOrHours() {
        val deadline = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 23:59")!!
        val now = deadline + (12 * 60_000L)
        val display = DateUtils.formatCountdownLabel(deadline, now)
        assertEquals("Terlewat 12 mnt", display.relativeLabel)
        assertEquals(UrgencyLevel.OVERDUE, display.urgency)
    }

    @Test
    fun infersCurrentWeekClampedToOneToSixteen() {
        assertEquals(12, DateUtils.inferCurrentWeek(listOf("Pertemuan 3", "Minggu 12 - Praktikum", "Minggu 8")))
        assertEquals(16, DateUtils.inferCurrentWeek(listOf("Pertemuan 20")))
        assertEquals(1, DateUtils.inferCurrentWeek(emptyList()))
    }
}
