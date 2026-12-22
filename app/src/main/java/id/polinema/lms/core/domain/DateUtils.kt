package id.polinema.lms.core.domain

import id.polinema.lms.core.model.UrgencyLevel
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CountdownDisplay(
    val relativeLabel: String,
    val clockLabel: String,
    val urgency: UrgencyLevel,
)

object DateUtils {
    private val WIB_ZONE: ZoneId = ZoneId.of("Asia/Jakarta")
    private val ISO_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
    private val CLOCK_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm 'WIB'", Locale.forLanguageTag("id-ID"))
    private val DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.forLanguageTag("id-ID"))

    private val DATE_TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm 'WIB'", Locale.forLanguageTag("id-ID"))

    private val MONTH_MAP = mapOf(
        "januari" to 1, "january" to 1, "jan" to 1,
        "februari" to 2, "february" to 2, "feb" to 2, "pebruari" to 2, "peb" to 2,
        "maret" to 3, "march" to 3, "mar" to 3,
        "april" to 4, "apr" to 4,
        "mei" to 5, "may" to 5,
        "juni" to 6, "june" to 6, "jun" to 6,
        "juli" to 7, "july" to 7, "jul" to 7,
        "agustus" to 8, "august" to 8, "agu" to 8, "aug" to 8,
        "agt" to 8, "ags" to 8, "agust" to 8, "agus" to 8,
        "september" to 9, "sep" to 9, "sept" to 9,
        "oktober" to 10, "october" to 10, "okt" to 10, "oct" to 10,
        "november" to 11, "nov" to 11, "nopember" to 11, "nop" to 11,
        "desember" to 12, "december" to 12, "des" to 12, "dec" to 12,
    )

    private val DATE_REGEX = Regex(
        """(\d{1,2})\s+([A-Za-z]+)\s+(\d{4})(?:(?:\s+(?:Jam|Pukul)|\s*,)?\s+(\d{1,2})[:.](\d{2})(?:[:.](\d{2}))?(?:\s*(AM|PM))?)?""",
        RegexOption.IGNORE_CASE,
    )

    fun parseIndonesianDateEpochMs(dateStr: String?): Long? {
        if (dateStr.isNullOrBlank()) return null
        val match = DATE_REGEX.find(dateStr.trim()) ?: return null

        val day = match.groupValues[1].toIntOrNull() ?: return null
        val month = MONTH_MAP[match.groupValues[2].lowercase(Locale.ROOT)] ?: return null
        val year = match.groupValues[3].toIntOrNull() ?: return null

        var hour = match.groupValues[4].toIntOrNull() ?: 23
        val minute = match.groupValues[5].toIntOrNull() ?: 59
        val second = match.groupValues[6].toIntOrNull() ?: 0
        val meridiem = match.groupValues[7].uppercase(Locale.ROOT)

        if (meridiem == "PM" && hour < 12) hour += 12
        if (meridiem == "AM" && hour == 12) hour = 0
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null

        return try {
            val ldt = LocalDateTime.of(year, month, day, hour, minute, second)
            ldt.atZone(WIB_ZONE).toInstant().toEpochMilli()
        } catch (_: DateTimeException) {
            null
        }
    }

    fun formatIsoWib(epochMs: Long): String {
        return Instant.ofEpochMilli(epochMs).atZone(WIB_ZONE).format(ISO_FORMATTER)
    }

    fun formatClockWib(epochMs: Long): String {
        return Instant.ofEpochMilli(epochMs).atZone(WIB_ZONE).format(CLOCK_FORMATTER)
    }

    /** "5 Des 2026, 14:05 WIB", tidak bergantung pada zona waktu HP. */
    fun formatDateTimeWib(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(WIB_ZONE).format(DATE_TIME_FORMATTER)

    fun formatDeadlineDayAndClock(epochMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
        if (epochMs == null) return "Tanpa batas waktu"
        val target = Instant.ofEpochMilli(epochMs).atZone(WIB_ZONE)
        val today = Instant.ofEpochMilli(nowMs).atZone(WIB_ZONE).toLocalDate()
        val targetDate: LocalDate = target.toLocalDate()
        val clock = target.format(CLOCK_FORMATTER)
        return when (targetDate) {
            today -> "Hari ini, $clock"
            today.plusDays(1) -> "Besok, $clock"
            else -> "${target.format(DAY_FORMATTER)} · $clock"
        }
    }

    fun formatCountdownLabel(deadlineEpochMs: Long?, nowMs: Long = System.currentTimeMillis()): CountdownDisplay {
        if (deadlineEpochMs == null) {
            return CountdownDisplay("Tanpa batas", "", UrgencyLevel.NONE)
        }
        val diffMs = deadlineEpochMs - nowMs
        val clock = formatClockWib(deadlineEpochMs)

        if (diffMs < 0) {
            val absMinutes = (-diffMs) / 60_000L
            val label = when {
                absMinutes < 60 -> "Terlewat ${absMinutes.coerceAtLeast(1)} mnt"
                absMinutes < 24 * 60 -> "Terlewat ${absMinutes / 60} jam"
                else -> "Terlewat ${absMinutes / (24 * 60)} hari"
            }
            return CountdownDisplay(label, clock, UrgencyLevel.OVERDUE)
        }

        val minutes = diffMs / 60_000L
        return when {
            minutes < 60 -> CountdownDisplay(
                relativeLabel = "${minutes.coerceAtLeast(1)} mnt lagi",
                clockLabel = clock,
                urgency = UrgencyLevel.CRITICAL,
            )
            minutes < 3 * 60 -> CountdownDisplay(
                relativeLabel = "${minutes / 60} jam ${minutes % 60} mnt",
                clockLabel = clock,
                urgency = UrgencyLevel.CRITICAL,
            )
            minutes < 24 * 60 -> CountdownDisplay(
                relativeLabel = "${minutes / 60} jam lagi",
                clockLabel = clock,
                urgency = UrgencyLevel.WARNING,
            )
            else -> CountdownDisplay(
                relativeLabel = "${minutes / (24 * 60)} hari lagi",
                clockLabel = clock,
                urgency = UrgencyLevel.NORMAL,
            )
        }
    }

    fun isDueTodayOrOverdue(deadlineEpochMs: Long?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (deadlineEpochMs == null) return false
        if (deadlineEpochMs < nowMs) return true
        val targetDate = Instant.ofEpochMilli(deadlineEpochMs).atZone(WIB_ZONE).toLocalDate()
        val today = Instant.ofEpochMilli(nowMs).atZone(WIB_ZONE).toLocalDate()
        return targetDate == today
    }

    fun formatRelativeSyncTime(lastSyncedMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
        if (lastSyncedMs == null || lastSyncedMs <= 0L) return "Belum disinkronkan"
        val diffMin = ((nowMs - lastSyncedMs).coerceAtLeast(0L)) / 60_000L
        return when {
            diffMin < 1 -> "Baru saja"
            diffMin < 60 -> "$diffMin mnt lalu"
            diffMin < 24 * 60 -> "${diffMin / 60} jam lalu"
            else -> "${diffMin / (24 * 60)} hari lalu"
        }
    }

    /** Isi `deadlineRaw` bila SPADA tidak memberi batas waktu. */
    const val NO_DEADLINE_RAW = "Tidak ada batas waktu"

    /**
     * Teks batas waktu asli yang tidak bisa dibaca sebagai tanggal, atau null bila terbaca / memang
     * tidak ada. Tugas seperti ini tidak punya pengingat, jadi layar harus memberi tahu.
     */
    fun unreadableDeadline(raw: String?, epochMs: Long?): String? =
        raw?.trim()?.takeIf { epochMs == null && it != NO_DEADLINE_RAW && it.any(Char::isLetterOrDigit) }

    fun currentTimeWib(nowMs: Long = System.currentTimeMillis()): ZonedDateTime {
        return Instant.ofEpochMilli(nowMs).atZone(WIB_ZONE)
    }
}
