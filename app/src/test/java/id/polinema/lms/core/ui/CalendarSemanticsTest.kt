package id.polinema.lms.core.ui

import id.polinema.lms.core.ui.components.DayMark
import id.polinema.lms.core.ui.components.describeMarks
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarSemanticsTest {
    /** Poin 96 */
    @Test
    fun screenReaderHearsWhatTheDotColorsMean() {
        assertEquals("1 tugas belum dikumpulkan", describeMarks(listOf(DayMark.PENDING)))
        assertEquals(
            "4 tugas: 1 terlewat, 2 belum dikumpulkan, 1 terkumpul",
            describeMarks(listOf(DayMark.PENDING, DayMark.SUBMITTED, DayMark.PENDING, DayMark.OVERDUE)),
        )
        assertEquals("", describeMarks(emptyList()))
    }
}
