package id.polinema.lms.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TaskWeekTest {

    private fun epoch(y: Int, m: Int, d: Int): Long =
        LocalDateTime.of(y, m, d, 23, 59).atZone(ZoneId.of("Asia/Jakarta")).toInstant().toEpochMilli()

    @Test
    fun readsWeekFromMeetingTitle() {
        assertEquals(8, TaskWeek.fromMeetingTitle("Pertemuan ke 8 UTS"))
        assertEquals(12, TaskWeek.fromMeetingTitle("Pertemuan ke 12 - Integrasi Numerik - Simpson 1/3"))
        assertEquals(9, TaskWeek.fromMeetingTitle("Pertemuan ke-9 Polimorfisme"))
        assertEquals(7, TaskWeek.fromMeetingTitle("Meeting 7"))
        assertEquals(3, TaskWeek.fromMeetingTitle("Minggu ke 3"))
        assertEquals(4, TaskWeek.fromMeetingTitle("Week 4"))
        assertEquals(12, TaskWeek.fromMeetingTitle("M12"))
    }

    @Test
    fun ignoresTitlesWithoutWeekNumber() {
        assertNull(TaskWeek.fromMeetingTitle("Umum"))
        assertNull(TaskWeek.fromMeetingTitle("Tugas Besar 2026"))
        assertNull(TaskWeek.fromMeetingTitle("Pertemuan ke 0"))
        assertNull(TaskWeek.fromMeetingTitle(""))
    }

    @Test
    fun meetingTitleWinsOverDeadline() {
        // Deadline 22 Des 2026 jatuh di luar minggu kuliah, tapi judul pertemuan jelas minggu 5.
        assertEquals(5, TaskWeek.of("Pertemuan ke 5", epoch(2026, 12, 22)))
    }

    @Test
    fun fallsBackToAcademicWeekOfDeadline() {
        // Ganjil 2026/2027 mulai Sen 24 Agu 2026; Rab 2 Sep 2026 ada di minggu ke-2.
        assertEquals(2, TaskWeek.of("Umum", epoch(2026, 9, 2)))
        // Sen 24 Agu 2026 = minggu ke-1.
        assertEquals(1, TaskWeek.of("Umum", epoch(2026, 8, 24)))
    }

    @Test
    fun noWeekWhenNoTitleNumberAndNoLectureDeadline() {
        assertNull(TaskWeek.of("Umum", null))
        // Setelah minggu 16 (masa UAS/libur) tidak dipetakan ke minggu kuliah.
        assertNull(TaskWeek.of("Umum", epoch(2026, 12, 22)))
    }

    @Test
    fun deadlineAfterOfficialCalendarHasNoWeek() {
        assertNull(TaskWeek.of("Umum", epoch(2027, 9, 6)))
        assertEquals(3, TaskWeek.of("Pertemuan ke 3", epoch(2027, 9, 6)))
    }
}
