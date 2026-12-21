package id.polinema.lms.core.domain

import java.time.LocalDate

/** Hari libur nasional & cuti bersama yang dicetak merah di kalender akademik Polinema. */
object NationalHolidays {

    private val HOLIDAYS: Map<LocalDate, String> = mapOf(
        // Tahun ajaran 2026/2027 (lampiran kalender akademik resmi).
        LocalDate.of(2026, 8, 17) to "HUT Kemerdekaan RI",
        LocalDate.of(2026, 8, 25) to "Maulid Nabi Muhammad SAW",
        LocalDate.of(2026, 12, 25) to "Hari Raya Natal 2026",
        LocalDate.of(2027, 1, 1) to "Tahun Baru Masehi 2027",
        LocalDate.of(2027, 1, 5) to "Isra Mi'raj Nabi Muhammad SAW",
        LocalDate.of(2027, 2, 6) to "Tahun Baru Imlek 2578",
        LocalDate.of(2027, 3, 8) to "Hari Raya Nyepi Tahun Baru Saka 1949",
        LocalDate.of(2027, 3, 10) to "Hari Raya Idul Fitri 1448 H",
        // Ditandai merah di kalender, tidak tercantum di daftar lampiran.
        LocalDate.of(2027, 3, 11) to "Libur Idul Fitri 1448 H",
        LocalDate.of(2027, 3, 26) to "Wafat Yesus Kristus (Isa Al Masih)",
        LocalDate.of(2027, 5, 1) to "Hari Buruh Sedunia",
        LocalDate.of(2027, 5, 6) to "Kenaikan Isa Almasih",
        LocalDate.of(2027, 5, 17) to "Hari Raya Idul Adha 1448 H",
        LocalDate.of(2027, 5, 20) to "Hari Raya Waisak 2571",
        LocalDate.of(2027, 6, 1) to "Hari Lahir Pancasila",
        LocalDate.of(2027, 6, 6) to "Tahun Baru Hijriah (1 Muharram 1449 H)",
    )

    fun nameOf(date: LocalDate): String? = HOLIDAYS[date]

    fun inMonth(year: Int, month: Int): Map<LocalDate, String> =
        HOLIDAYS.filterKeys { it.year == year && it.monthValue == month }
}
