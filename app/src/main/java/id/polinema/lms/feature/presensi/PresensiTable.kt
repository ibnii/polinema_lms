package id.polinema.lms.feature.presensi

import id.polinema.lms.core.scraper.PresensiDuration
import id.polinema.lms.core.scraper.SemesterPresensi
import java.time.LocalDate

enum class AbsenceKind(val label: String) { ALPHA("Alpha"), SAKIT("Sakit"), IZIN("Izin") }

data class PresensiTotals(val alpha: Int, val sakit: Int, val izin: Int, val total: Int)

data class PresensiDetailRow(val courseName: String, val note: String, val kind: AbsenceKind?, val minutes: Int)

data class PresensiSemesterRow(
    val name: String,
    val academicYear: String,
    /** Null bila SiAkad tidak mengirim tabel semester ini. */
    val totals: PresensiTotals?,
    val details: List<PresensiDetailRow>,
)

/** Isi kedua tabel Presensi, urut dari Semester 1. Semua durasi dalam menit. */
data class PresensiTable(val semesters: List<PresensiSemesterRow>, val totals: PresensiTotals) {
    companion object {
        /** [newestFirst] = urutan dari scraper, jadi entri terakhir (tahun ajaran tertua) adalah Semester 1. */
        fun from(newestFirst: List<SemesterPresensi>): PresensiTable {
            val rows = newestFirst.reversed().mapIndexed { index, entry ->
                val report = entry.report
                PresensiSemesterRow(
                    name = "Semester ${index + 1}",
                    academicYear = entry.semester.label + if (entry.isFromCache) " · data lama" else "",
                    totals = if (!report.hasTable) null else PresensiTotals(
                        alpha = PresensiDuration.toMinutes(report.totalAlpha),
                        sakit = PresensiDuration.toMinutes(report.totalSakit),
                        izin = PresensiDuration.toMinutes(report.totalIjin),
                        total = PresensiDuration.toMinutes(report.totalAis),
                    ),
                    details = detailRows(entry),
                )
            }
            val known = rows.mapNotNull { it.totals }
            return PresensiTable(
                rows,
                PresensiTotals(known.sumOf { it.alpha }, known.sumOf { it.sakit }, known.sumOf { it.izin }, known.sumOf { it.total }),
            )
        }

        private fun detailRows(entry: SemesterPresensi): List<PresensiDetailRow> {
            val records = entry.report.records
            val dates = records.map { parseDate(it.date) }
            // Satu tanggal saja tidak terbaca: pertahankan urutan SiAkad daripada mengurutkan sebagian.
            val ordered = if (dates.any { it == null }) records else records.zip(dates).sortedBy { it.second }.map { it.first }
            return ordered.flatMap { r ->
                val note = listOf(r.date.trim().replace('/', ' '), r.meeting.trim().lowercase())
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                val parts = listOf(
                    AbsenceKind.ALPHA to PresensiDuration.toMinutes(r.alpha),
                    AbsenceKind.SAKIT to PresensiDuration.toMinutes(r.sakit),
                    AbsenceKind.IZIN to PresensiDuration.toMinutes(r.ijin),
                ).filter { it.second > 0 }
                if (parts.isEmpty()) listOf(PresensiDetailRow(r.courseName, note, null, 0))
                else parts.map { (kind, minutes) -> PresensiDetailRow(r.courseName, note, kind, minutes) }
            }
        }

        private val MONTHS = listOf(
            listOf("jan"), listOf("feb"), listOf("mar"), listOf("apr"), listOf("may", "mei"), listOf("jun"),
            listOf("jul"), listOf("aug", "agu"), listOf("sep"), listOf("oct", "okt"), listOf("nov"), listOf("dec", "des"),
        )

        /** Tanggal SiAkad, mis. "23/Feb/2026"; nama bulan Inggris maupun Indonesia. */
        internal fun parseDate(raw: String): LocalDate? {
            val parts = raw.trim().split('/', ' ', '-').filter { it.isNotBlank() }
            if (parts.size != 3) return null
            val day = parts[0].toIntOrNull() ?: return null
            val year = parts[2].toIntOrNull() ?: return null
            val key = parts[1].lowercase().take(3)
            val month = parts[1].toIntOrNull() ?: (MONTHS.indexOfFirst { key in it } + 1)
            return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        }
    }
}

/** 240 → "4", 150 → "2:30". */
fun formatHours(minutes: Int): String =
    if (minutes % 60 == 0) "${minutes / 60}" else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"

/** Versi untuk pembaca layar: 150 → "2 jam 30 menit". */
fun spokenHours(minutes: Int): String = when {
    minutes % 60 == 0 -> "${minutes / 60} jam"
    minutes < 60 -> "$minutes menit"
    else -> "${minutes / 60} jam ${minutes % 60} menit"
}
