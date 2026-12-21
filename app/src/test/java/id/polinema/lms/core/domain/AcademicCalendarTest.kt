package id.polinema.lms.core.domain

import id.polinema.lms.core.domain.AcademicCalendar.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AcademicCalendarTest {

    private fun at(y: Int, m: Int, d: Int) = AcademicCalendar.positionAt(LocalDate.of(y, m, d))!!

    private fun assertAt(date: AcademicCalendar.Position, label: String, week: Int, phase: Phase) {
        assertEquals(label, date.semester.label)
        assertEquals(week, date.week)
        assertEquals(phase, date.phase)
    }

    @Test
    fun ganjil2026FollowsOfficialCalendar() {
        assertAt(at(2026, 8, 24), "Ganjil 2026/2027", 1, Phase.LECTURE) // Sen 24 Agu: hari pertama
        assertAt(at(2026, 8, 30), "Ganjil 2026/2027", 2, Phase.LECTURE) // Minggu 30 Agu: baris minggu ke-2
        assertAt(at(2026, 12, 11), "Ganjil 2026/2027", 16, Phase.LECTURE)
        assertAt(at(2026, 12, 18), "Ganjil 2026/2027", 16, Phase.EXAM) // Jum 18 Des: minggu ke-17 (UAS)
        assertAt(at(2026, 12, 21), "Ganjil 2026/2027", 16, Phase.HOLIDAY)
        assertAt(at(2027, 2, 6), "Ganjil 2026/2027", 16, Phase.HOLIDAY)
        assertFalse(at(2026, 9, 1).semester.isEstimate)
    }

    @Test
    fun genap2027SkipsLebaranBreakLikeOfficialCalendar() {
        assertAt(at(2027, 2, 7), "Genap 2026/2027", 1, Phase.LECTURE) // baris 7–13 Feb = minggu 1
        assertAt(at(2027, 2, 28), "Genap 2026/2027", 4, Phase.LECTURE)
        assertAt(at(2027, 3, 6), "Genap 2026/2027", 4, Phase.LECTURE)
        assertAt(at(2027, 3, 10), "Genap 2026/2027", 4, Phase.BREAK) // Idul Fitri: tanpa nomor
        assertAt(at(2027, 3, 17), "Genap 2026/2027", 4, Phase.BREAK)
        assertAt(at(2027, 3, 21), "Genap 2026/2027", 5, Phase.LECTURE) // 21 Mar = minggu 5
        assertAt(at(2027, 4, 18), "Genap 2026/2027", 9, Phase.LECTURE)
        assertAt(at(2027, 5, 30), "Genap 2026/2027", 15, Phase.LECTURE)
        assertAt(at(2027, 6, 7), "Genap 2026/2027", 16, Phase.LECTURE)
        assertAt(at(2027, 6, 15), "Genap 2026/2027", 16, Phase.EXAM) // 13–19 Jun = minggu 17
        assertAt(at(2027, 6, 21), "Genap 2026/2027", 16, Phase.HOLIDAY)
        assertAt(at(2027, 8, 20), "Genap 2026/2027", 16, Phase.HOLIDAY)
    }

    @Test
    fun yearsAfterOfficialCalendarAreUnavailable() {
        assertEquals(LocalDate.of(2027, 8, 21), AcademicCalendar.LAST_OFFICIAL_DAY) // Sab, akhir libur semester Genap
        assertAt(at(2027, 8, 21), "Genap 2026/2027", 16, Phase.HOLIDAY)
        assertNull(AcademicCalendar.positionAt(LocalDate.of(2027, 8, 22)))
        assertNull(AcademicCalendar.positionAt(LocalDate.of(2028, 2, 14)))
        assertNull(col(2027, 8, 22))
        assertEquals("Kalender akademik 2027/2028 belum tersedia", AcademicCalendar.UNAVAILABLE_LABEL)
    }

    @Test
    fun browsingStopsAtOfficialEndUntilThatDayHasPassed() {
        assertEquals(LocalDate.of(2027, 8, 21), AcademicCalendar.browseLimit(LocalDate.of(2026, 12, 22)))
        assertEquals(LocalDate.of(2027, 8, 21), AcademicCalendar.browseLimit(LocalDate.of(2027, 8, 21)))
        assertNull(AcademicCalendar.browseLimit(LocalDate.of(2027, 8, 22)))
    }

    @Test
    fun earlierYearsStillUseEstimatedStartDates() {
        val position = at(2025, 9, 1)
        assertAt(position, "Ganjil 2025/2026", 2, Phase.LECTURE)
        assertTrue(position.semester.isEstimate)
    }

    private fun col(y: Int, m: Int, d: Int) = AcademicCalendar.weekNumberAt(LocalDate.of(y, m, d))

    @Test
    fun weekColumnMatchesOfficialCalendarRows() {
        assertEquals(1, col(2026, 8, 23)) // baris 23–29 Agu
        assertEquals(17, col(2026, 12, 13))
        assertEquals(18, col(2026, 12, 21)) // hitungan berlanjut setelah UAS
        assertEquals(24, col(2027, 1, 31))
        assertEquals(24, col(2027, 2, 6)) // baris 1–6 Feb masih Ganjil
        assertEquals(1, col(2027, 2, 7))
        assertEquals(4, col(2027, 3, 6))
        assertEquals(null, col(2027, 3, 10)) // libur Lebaran tanpa nomor
        assertEquals(null, col(2027, 3, 14))
        assertEquals(5, col(2027, 3, 21))
        assertEquals(26, col(2027, 8, 21))
    }

    @Test
    fun holidaysFromOfficialList() {
        assertEquals("Hari Raya Idul Fitri 1448 H", NationalHolidays.nameOf(LocalDate.of(2027, 3, 10)))
        assertEquals(null, NationalHolidays.nameOf(LocalDate.of(2027, 3, 9)))
        assertEquals(1, NationalHolidays.inMonth(2026, 12).size)
        assertEquals(4, NationalHolidays.inMonth(2027, 3).size)
    }
}
