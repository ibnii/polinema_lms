package id.polinema.lms.feature.presensi

import id.polinema.lms.core.scraper.PresensiRecord
import id.polinema.lms.core.scraper.PresensiReport
import id.polinema.lms.core.scraper.PresensiSemesterOption
import id.polinema.lms.core.scraper.SemesterPresensi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresensiTableTest {

    private fun semester(label: String, vararg records: PresensiRecord, a: String = "0:0", i: String = "0:0", s: String = "0:0", ais: String = "0:0", hasTable: Boolean = true) =
        SemesterPresensi(PresensiSemesterOption(label, label), PresensiReport(records.toList(), a, i, s, ais, hasTable))

    private fun record(name: String, date: String, a: String = "0:0", i: String = "0:0", s: String = "0:0") =
        PresensiRecord(name, "Minggu Ke-3", date, a, i, s)

    @Test
    fun ordersFromSemesterOneAndSumsTotals() {
        val table = PresensiTable.from(
            listOf(
                semester("2025/2026 Genap", a = "2:30", s = "1:0", ais = "3:30"),
                semester("2025/2026 Ganjil", i = "4:0", ais = "4:0"),
            ),
        )
        assertEquals(listOf("Semester 1" to "2025/2026 Ganjil", "Semester 2" to "2025/2026 Genap"), table.semesters.map { it.name to it.academicYear })
        assertEquals(PresensiTotals(alpha = 150, sakit = 60, izin = 240, total = 450), table.totals)
    }

    @Test
    fun semesterWithoutTableHasNoTotals() {
        val table = PresensiTable.from(listOf(semester("2025/2026 Ganjil", hasTable = false)))
        assertNull(table.semesters.single().totals)
        assertEquals(0, table.totals.total)
    }

    @Test
    fun detailsAreSortedByDateWithReadableNote() {
        val rows = PresensiTable.from(
            listOf(semester("x", record("B", "2/Mei/2026", s = "2:0"), record("A", "23/Feb/2026", a = "4:0"), record("C", "1/Aug/2026", i = "1:0"))),
        ).semesters.single().details
        assertEquals(listOf("A", "B", "C"), rows.map { it.courseName })
        assertEquals(PresensiDetailRow("A", "23 Feb 2026, minggu ke-3", AbsenceKind.ALPHA, 240), rows.first())
    }

    @Test
    fun keepsSiakadOrderWhenADateIsUnreadable() {
        val rows = PresensiTable.from(listOf(semester("x", record("B", "2/Mei/2026", s = "2:0"), record("A", "", a = "4:0")))).semesters.single().details
        assertEquals(listOf("B", "A"), rows.map { it.courseName })
        assertEquals("minggu ke-3", rows.last().note)
    }

    @Test
    fun recordWithTwoKindsBecomesTwoRows() {
        val rows = PresensiTable.from(listOf(semester("x", record("A", "23/Feb/2026", a = "1:0", s = "2:0")))).semesters.single().details
        assertEquals(listOf(AbsenceKind.ALPHA to 60, AbsenceKind.SAKIT to 120), rows.map { it.kind to it.minutes })
    }

    @Test
    fun formatsHours() {
        assertEquals(listOf("0", "4", "2:30", "0:05"), listOf(0, 240, 150, 5).map(::formatHours))
        assertEquals(listOf("4 jam", "2 jam 30 menit", "30 menit"), listOf(240, 150, 30).map(::spokenHours))
    }
}
