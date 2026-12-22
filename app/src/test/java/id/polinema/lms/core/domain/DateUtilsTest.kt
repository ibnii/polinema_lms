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

    /** Poin 97 */
    @Test
    fun parsesLessCommonIndonesianMonthAbbreviations() {
        val expected = mapOf("Agt" to 8, "Ags" to 8, "Agust" to 8, "Sept" to 9, "Nop" to 11, "Nopember" to 11, "Peb" to 2, "Pebruari" to 2)
        for ((name, month) in expected) {
            val epoch = DateUtils.parseIndonesianDateEpochMs("5 $name 2026 23:59")
            assertEquals(name, month, epoch?.let { DateUtils.currentTimeWib(it).monthValue })
        }
    }

    @Test
    fun unreadableDeadlineIsReportedInsteadOfHidden() {
        assertEquals("5 Xyz 2026", DateUtils.unreadableDeadline("5 Xyz 2026", null))
        assertNull(DateUtils.unreadableDeadline("5 Mei 2026", 1L))
        assertNull(DateUtils.unreadableDeadline(DateUtils.NO_DEADLINE_RAW, null))
        assertNull(DateUtils.unreadableDeadline(" ", null))
        assertNull(DateUtils.unreadableDeadline("-", null))
    }

    /** Poin 107 */
    @Test
    fun fetchedAtLabelDoesNotDependOnThePhoneTimeZone() {
        val previous = java.util.TimeZone.getDefault()
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/New_York"))
            assertEquals("22 Des 2026, 06:30 WIB", DateUtils.formatDateTimeWib(java.time.Instant.parse("2026-12-21T23:30:00Z").toEpochMilli()))
        } finally {
            java.util.TimeZone.setDefault(previous)
        }
    }
}
