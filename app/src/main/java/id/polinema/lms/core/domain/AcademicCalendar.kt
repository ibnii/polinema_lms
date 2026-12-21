package id.polinema.lms.core.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * Minggu perkuliahan menurut kalender akademik Polinema.
 *
 * Satu semester punya 17 minggu bernomor (baris Minggu–Sabtu di kalender resmi). Minggu 1–16
 * adalah kuliah; minggu 17 untuk UAS/remedial dan tidak dihitung, jadi angkanya berhenti di 16.
 * Minggu libur di tengah semester (mis. Lebaran) tidak diberi nomor, jadi hitungan berhenti di
 * minggu terakhir sebelum libur.
 *
 * Tahun ajaran setelah kalender resmi terakhir dinonaktifkan sampai kalendernya terbit: tambahkan
 * semesternya ke [OFFICIAL], perbarui [LAST_OFFICIAL_DAY], dan isi liburnya di [NationalHolidays].
 */
object AcademicCalendar {

    const val LECTURE_WEEKS = 16
    private const val NUMBERED_WEEKS = 17

    enum class Term(val label: String) { GANJIL("Ganjil"), GENAP("Genap") }

    enum class Phase {
        /** Minggu kuliah 1–16. */
        LECTURE,
        /** Minggu libur tanpa nomor di tengah semester. */
        BREAK,
        /** Minggu ke-17: UAS / remedial. */
        EXAM,
        /** Setelah minggu ke-17 sampai semester berikutnya mulai. */
        HOLIDAY,
    }

    data class Semester(
        /** Tahun pertama tahun ajaran: 2026 untuk 2026/2027. */
        val startYear: Int,
        val term: Term,
        /** Senin hari pertama kuliah. */
        val firstDay: LocalDate,
        /** Hari Minggu pembuka tiap minggu libur tanpa nomor. */
        val breakWeeks: Set<LocalDate> = emptySet(),
        /** true bila tanggal diperkirakan, bukan dari kalender resmi. */
        val isEstimate: Boolean = false,
    ) {
        val academicYear: String get() = "$startYear/${startYear + 1}"
        val label: String get() = "${term.label} $academicYear"
    }

    data class Position(val semester: Semester, val week: Int, val phase: Phase)

    /** Dari kalender akademik resmi Polinema. */
    private val OFFICIAL = listOf(
        // Sen 24 Agu '26 – Jum 18 Des '26, minggu 1–17.
        Semester(2026, Term.GANJIL, LocalDate.of(2026, 8, 24)),
        // Sen 8 Feb '27 – Jum 18 Jun '27, minggu 1–17; 7–20 Mar '27 (Nyepi & Idul Fitri) tanpa nomor.
        Semester(
            2026, Term.GENAP, LocalDate.of(2027, 2, 8),
            breakWeeks = setOf(LocalDate.of(2027, 3, 7), LocalDate.of(2027, 3, 14)),
        ),
    )

    /** Hari terakhir kalender resmi: Sab 21 Agu '27, akhir libur semester Genap (baris minggu ke-26). */
    val LAST_OFFICIAL_DAY: LocalDate = LocalDate.of(2027, 8, 21)

    /** Keterangan untuk tanggal setelah [LAST_OFFICIAL_DAY]. */
    val UNAVAILABLE_LABEL: String = OFFICIAL.last().startYear.let { "Kalender akademik ${it + 1}/${it + 2} belum tersedia" }

    /**
     * Tanggal terakhir yang bisa dibuka di kalender. `null` (tanpa batas) bila [today] sudah melewati
     * kalender resmi, supaya tenggat mendatang tetap bisa dilihat walau tanpa nomor minggu.
     */
    fun browseLimit(today: LocalDate): LocalDate? = LAST_OFFICIAL_DAY.takeIf { today <= it }

    private fun semester(startYear: Int, term: Term): Semester =
        OFFICIAL.firstOrNull { it.startYear == startYear && it.term == term } ?: estimate(startYear, term)

    /**
     * Perkiraan untuk tahun ajaran lama yang kalendernya tidak dimasukkan, mengikuti pola 2026/2027:
     * Ganjil mulai Senin ke-4 Agustus, Genap mulai Senin ke-2 Februari, tanpa data libur.
     */
    private fun estimate(startYear: Int, term: Term): Semester {
        val firstDay = when (term) {
            Term.GANJIL -> LocalDate.of(startYear, 8, 1).with(TemporalAdjusters.dayOfWeekInMonth(4, DayOfWeek.MONDAY))
            Term.GENAP -> LocalDate.of(startYear + 1, 2, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.MONDAY))
        }
        return Semester(startYear, term, firstDay, isEstimate = true)
    }

    /**
     * Semester yang sedang berjalan (atau baru selesai) pada [date], beserta minggunya. `null` bila
     * kalender akademik untuk tanggal itu belum tersedia.
     */
    fun positionAt(date: LocalDate): Position? {
        if (date > LAST_OFFICIAL_DAY) return null
        // Semester terakhir yang sudah dimulai pada tanggal ini.
        val candidates = listOf(date.year - 1, date.year).flatMap { y ->
            listOf(semester(y, Term.GANJIL), semester(y, Term.GENAP))
        }
        val current = candidates.filter { weekStart(it.firstDay) <= date }.maxBy { it.firstDay }
        return positionIn(current, date)
    }

    private fun positionIn(semester: Semester, date: LocalDate): Position {
        val thisWeek = weekStart(date)
        val firstWeek = weekStart(semester.firstDay)
        val elapsedWeeks = ChronoUnit.WEEKS.between(firstWeek, thisWeek).toInt()
        val breaksSoFar = semester.breakWeeks.count { it < thisWeek }
        val numbered = elapsedWeeks - breaksSoFar + 1
        return when {
            thisWeek in semester.breakWeeks -> Position(semester, (numbered - 1).coerceIn(1, LECTURE_WEEKS), Phase.BREAK)
            numbered <= LECTURE_WEEKS -> Position(semester, numbered.coerceAtLeast(1), Phase.LECTURE)
            numbered == NUMBERED_WEEKS -> Position(semester, LECTURE_WEEKS, Phase.EXAM)
            else -> Position(semester, LECTURE_WEEKS, Phase.HOLIDAY)
        }
    }

    /**
     * Angka di kolom "Minggu ke" kalender resmi untuk baris yang memuat [date]. Berbeda dari
     * [Position.week], angka ini tidak berhenti di 16: setelah UAS hitungan berlanjut sampai semester
     * berikutnya dimulai. `null` untuk minggu libur tanpa nomor dan tanggal yang kalendernya belum tersedia.
     */
    fun weekNumberAt(date: LocalDate): Int? {
        val semester = positionAt(date)?.semester ?: return null
        val thisWeek = weekStart(date)
        if (thisWeek in semester.breakWeeks) return null
        val elapsed = ChronoUnit.WEEKS.between(weekStart(semester.firstDay), thisWeek).toInt()
        return elapsed - semester.breakWeeks.count { it < thisWeek } + 1
    }

    /** Kalender Polinema memakai baris Minggu–Sabtu. */
    fun weekStart(date: LocalDate): LocalDate = date.minusDays((date.dayOfWeek.value % 7).toLong())
}
