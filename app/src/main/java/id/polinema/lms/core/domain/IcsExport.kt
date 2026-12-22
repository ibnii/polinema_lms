package id.polinema.lms.core.domain

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Tenggat tugas sebagai berkas iCalendar (RFC 5545) untuk dibuka di aplikasi kalender HP. */
object IcsExport {
    private val UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    private const val EVENT_MS = 30L * 60_000
    private const val MAX_LINE_BYTES = 75

    /** @return null bila tidak ada tugas mendatang yang belum dikumpulkan. */
    fun build(tasks: List<TaskEntity>, nowMs: Long): String? {
        val events = tasks
            .filter { !it.isWrongClass && !it.isArchived && it.status != TaskStatus.SUBMITTED && (it.deadlineEpochMs ?: 0L) > nowMs }
            .sortedBy { it.deadlineEpochMs }
        if (events.isEmpty()) return null
        val lines = buildList {
            add("BEGIN:VCALENDAR")
            add("VERSION:2.0")
            add("PRODID:-//PolinemaLMS//ID")
            for (task in events) {
                val deadline = task.deadlineEpochMs!!
                add("BEGIN:VEVENT")
                // UID tetap per tugas: mengimpor ulang memperbarui acara, bukan menggandakannya.
                add("UID:tugas-${task.cmid}@polinema-lms")
                add("DTSTAMP:${format(nowMs)}")
                add("DTSTART:${format(deadline - EVENT_MS)}")
                add("DTEND:${format(deadline)}")
                add("SUMMARY:${escape("${task.title} (${CourseFilter.cleanCourseName(task.courseTitle)})")}")
                add("DESCRIPTION:${escape("${task.meetingTitle}\n${task.url}")}")
                add("END:VEVENT")
            }
            add("END:VCALENDAR")
        }
        return lines.joinToString("") { fold(it) + "\r\n" }
    }

    private fun format(ms: Long): String = UTC.format(Instant.ofEpochMilli(ms))

    private fun escape(text: String): String =
        text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n")

    /** Baris panjang dilipat per 75 oktet, tanpa memotong karakter di tengah. */
    private fun fold(line: String): String {
        val out = StringBuilder()
        var bytes = 0
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            val char = String(Character.toChars(cp))
            val size = char.toByteArray().size
            if (bytes + size > MAX_LINE_BYTES) {
                out.append("\r\n ")
                bytes = 1
            }
            out.append(char)
            bytes += size
            i += Character.charCount(cp)
        }
        return out.toString()
    }
}
