package id.polinema.lms.core.domain

import java.time.Instant
import java.time.ZoneId

/**
 * Minggu kuliah (1–16) sebuah tugas, untuk filter "Minggu" di halaman Tugas.
 *
 * Sumber utama adalah judul pertemuan di Moodle ("Pertemuan ke 8 UTS", "Meeting 7", "M12"), karena
 * itulah minggu yang dimaksud dosen. Bila judul tidak memuat nomor, dipakai minggu kalender akademik
 * tempat deadline jatuh, asalkan masih di minggu kuliah. Selain itu tugas tidak punya minggu.
 */
object TaskWeek {

    private val WIB: ZoneId = ZoneId.of("Asia/Jakarta")

    private val TITLE_PATTERN = Regex(
        """(?:\b(?:pertemuan|meeting|minggu|week|pekan|sesi)\s*(?:ke)?[\s\-.:]*|\bm)(\d{1,2})\b""",
        RegexOption.IGNORE_CASE,
    )

    fun fromMeetingTitle(meetingTitle: String): Int? =
        TITLE_PATTERN.find(meetingTitle)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it >= 1 }

    fun fromDeadline(deadlineEpochMs: Long?): Int? {
        val ms = deadlineEpochMs ?: return null
        val date = Instant.ofEpochMilli(ms).atZone(WIB).toLocalDate()
        val pos = AcademicCalendar.positionAt(date) ?: return null
        return pos.week.takeIf { pos.phase == AcademicCalendar.Phase.LECTURE }
    }

    fun of(meetingTitle: String, deadlineEpochMs: Long?): Int? =
        fromMeetingTitle(meetingTitle) ?: fromDeadline(deadlineEpochMs)
}
