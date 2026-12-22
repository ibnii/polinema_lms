package id.polinema.lms.feature.chat

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Waktu pesan dalam WIB. Moodle mengirimnya sebagai detik sejak epoch. */
object ChatTime {
    private val ZONE = ZoneId.of("Asia/Jakarta")
    private val LOCALE = Locale.forLanguageTag("id-ID")
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", LOCALE)
    private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", LOCALE)
    private val FULL_DATE = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", LOCALE)

    private fun at(epochSec: Long): ZonedDateTime = Instant.ofEpochSecond(epochSec).atZone(ZONE)

    fun clock(epochSec: Long): String = if (epochSec <= 0L) "" else at(epochSec).format(CLOCK)

    /** Pemisah hari di dalam percakapan. */
    fun dayLabel(epochSec: Long, today: LocalDate = LocalDate.now(ZONE)): String {
        val date = at(epochSec).toLocalDate()
        return when (date) {
            today -> "Hari ini"
            today.minusDays(1) -> "Kemarin"
            else -> date.format(FULL_DATE)
        }
    }

    /** Di daftar percakapan: jam untuk hari ini, selain itu tanggalnya. */
    fun listLabel(epochSec: Long, today: LocalDate = LocalDate.now(ZONE)): String {
        if (epochSec <= 0L) return ""
        val time = at(epochSec)
        return when (time.toLocalDate()) {
            today -> time.format(CLOCK)
            today.minusDays(1) -> "Kemarin"
            else -> time.format(SHORT_DATE)
        }
    }
}
