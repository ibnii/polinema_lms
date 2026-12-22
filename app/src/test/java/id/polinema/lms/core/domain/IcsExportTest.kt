package id.polinema.lms.core.domain

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Poin 78 */
class IcsExportTest {
    private val now = Instant.parse("2026-12-22T00:00:00Z").toEpochMilli()

    private fun task(cmid: String, title: String, deadline: String?, status: TaskStatus = TaskStatus.PENDING, wrongClass: Boolean = false) = TaskEntity(
        cmid, "1", "Basis Data", "Pertemuan 3", title, "-", deadline?.let { Instant.parse(it).toEpochMilli() }, status, null,
        "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=$cmid", wrongClass, true, 1L, 1L,
    )

    @Test
    fun exportsOnlyUpcomingUnfinishedTasksInUtc() {
        val ics = IcsExport.build(
            listOf(
                task("1", "Laporan; bab 1, 2\nakhir", "2026-12-25T16:59:00Z"),
                task("2", "Selesai", "2026-12-25T16:59:00Z", TaskStatus.SUBMITTED),
                task("3", "Lewat", "2026-12-01T16:59:00Z"),
                task("4", "Tanpa batas", null),
                task("5", "Kelas lain", "2026-12-25T16:59:00Z", wrongClass = true),
            ),
            now,
        )!!
        assertEquals(1, Regex("BEGIN:VEVENT").findAll(ics).count())
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"))
        assertTrue(ics.contains("UID:tugas-1@polinema-lms\r\n"))
        assertTrue(ics.contains("DTSTART:20261225T162900Z\r\nDTEND:20261225T165900Z\r\n"))
        assertTrue(ics, ics.contains("""SUMMARY:Laporan\; bab 1\, 2\nakhir (Basis Data)"""))
        assertEquals(null, IcsExport.build(emptyList(), now))
    }

    @Test
    fun longLinesAreFoldedAt75OctetsWithoutSplittingCharacters() {
        val ics = IcsExport.build(listOf(task("1", "é".repeat(120), "2026-12-25T16:59:00Z")), now)!!
        assertTrue(ics.split("\r\n").all { it.toByteArray().size <= 75 })
        assertTrue(ics.replace("\r\n ", "").contains("é".repeat(120)))
    }
}
