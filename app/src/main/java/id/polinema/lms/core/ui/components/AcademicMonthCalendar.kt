package id.polinema.lms.core.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.domain.AcademicCalendar
import id.polinema.lms.core.domain.NationalHolidays
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

private val MONTHS = listOf(
    "Januari", "Februari", "Maret", "April", "Mei", "Juni",
    "Juli", "Agustus", "September", "Oktober", "November", "Desember",
)
private val DAYS = listOf("Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu")
private val DAY_INITIALS = listOf("M", "S", "S", "R", "K", "J", "S")
private val WEEK_COLUMN = 28.dp
private const val MAX_DOTS = 3
private const val DISABLED_ALPHA = 0.38f

/** Titik tenggat di bawah angka tanggal. */
enum class DayMark { PENDING, SUBMITTED, OVERDUE }

fun monthName(month: YearMonth): String = MONTHS[month.monthValue - 1]

/** "Jumat, 4 Desember". */
fun dayName(date: LocalDate): String = "${DAYS[date.sundayIndex()]}, ${date.dayOfMonth} ${MONTHS[date.monthValue - 1]}"

/** "Minggu ke-15 · Ganjil 2026/2027", dengan nama fase di luar minggu kuliah. */
fun academicDateLabel(date: LocalDate): String {
    val position = AcademicCalendar.positionAt(date) ?: return AcademicCalendar.UNAVAILABLE_LABEL
    val week = when (position.phase) {
        AcademicCalendar.Phase.LECTURE -> "Minggu ke-${position.week}"
        AcademicCalendar.Phase.EXAM -> "UAS/remedial"
        AcademicCalendar.Phase.BREAK -> "Libur tengah semester"
        AcademicCalendar.Phase.HOLIDAY -> "Libur semester"
    }
    return "$week · ${position.semester.label}"
}

private fun LocalDate.sundayIndex(): Int = dayOfWeek.value % 7

/**
 * Kalender akademik selebar layar (baris Minggu-Sabtu dan kolom "Ke" seperti kalender resmi
 * Polinema). Setiap tenggat tampil sebagai titik; tanggal merah = hari Minggu dan libur nasional.
 * Saat [collapsed], hanya minggu yang memuat [selected] yang tampil. Tanggal setelah [limit]
 * redup dan tidak bisa dipilih karena kalender akademiknya belum tersedia.
 */
@Composable
fun AcademicMonthCalendar(
    month: YearMonth,
    selected: LocalDate,
    today: LocalDate,
    collapsed: Boolean,
    limit: LocalDate?,
    marksOf: (LocalDate) -> List<DayMark>,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    val reduced = LocalReducedMotion.current
    val firstRow = AcademicCalendar.weekStart(if (collapsed) selected else month.atDay(1))
    val lastDay = if (collapsed) firstRow else month.atEndOfMonth()
    val rows = generateSequence(firstRow) { it.plusWeeks(1) }.takeWhile { it <= lastDay }.toList()

    Column(
        modifier.fillMaxWidth()
            .animateContentSize(if (reduced) snap() else tween(PolinemaMotion.MEDIUM, easing = PolinemaMotion.EaseOut)),
    ) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
            HeaderCell("Ke", Modifier.width(WEEK_COLUMN), isSunday = false)
            DAY_INITIALS.forEachIndexed { i, d -> HeaderCell(d, Modifier.weight(1f), isSunday = i == 0) }
        }
        rows.forEach { start ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    AcademicCalendar.weekNumberAt(start)?.toString().orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR),
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(WEEK_COLUMN).clearAndSetSemantics {},
                )
                for (i in 0..6) {
                    val date = start.plusDays(i.toLong())
                    Box(Modifier.weight(1f).height(48.dp)) {
                        if (collapsed || YearMonth.from(date) == month) {
                            DayCell(
                                date,
                                today = date == today,
                                selected = date == selected,
                                enabled = limit == null || date <= limit,
                                marks = marksOf(date),
                            ) { onSelect(date) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier, isSunday: Boolean) {
    val colors = PolinemaTheme.colors
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = if (isSunday) colors.dangerFg else colors.textSecondary,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

@Composable
private fun DayCell(
    date: LocalDate,
    today: Boolean,
    selected: Boolean,
    enabled: Boolean,
    marks: List<DayMark>,
    onClick: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val holiday = NationalHolidays.nameOf(date)
    val bg = when {
        today -> colors.primaryBlue
        selected -> if (holiday != null) colors.dangerBg else colors.primarySoftBg
        else -> null
    }
    val fg = when {
        today -> colors.onPrimaryBlue
        holiday != null || date.dayOfWeek == DayOfWeek.SUNDAY -> colors.dangerFg
        selected -> colors.primarySoftFg
        else -> colors.textPrimary
    }
    val description = buildString {
        append(dayName(date))
        if (today) append(", hari ini")
        holiday?.let { append(", libur: $it") }
        if (marks.isNotEmpty()) append(", ${describeMarks(marks)}")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp),
                role = Role.Button,
                onClick = onClick,
            )
            .clearAndSetSemantics {
                contentDescription = description
                this.selected = selected
                if (!enabled) disabled()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).then(if (bg != null) Modifier.background(bg) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${date.dayOfMonth}",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontFeatureSettings = TABULAR,
                    fontWeight = if (today || selected || holiday != null) FontWeight.ExtraBold else FontWeight.SemiBold,
                ),
                color = fg,
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(Modifier.height(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (holiday != null) Dot(colors.dangerFg)
            marks.take(MAX_DOTS).forEach { mark ->
                Dot(
                    when (mark) {
                        DayMark.PENDING -> colors.textPrimary
                        DayMark.SUBMITTED -> colors.submittedGreenFg
                        DayMark.OVERDUE -> colors.dangerFg
                    },
                )
            }
        }
    }
}

/** Arti warna titik untuk pembaca layar: "3 tugas: 1 terlewat, 2 terkumpul". */
internal fun describeMarks(marks: List<DayMark>): String {
    if (marks.isEmpty()) return ""
    val parts = listOf(DayMark.OVERDUE to "terlewat", DayMark.PENDING to "belum dikumpulkan", DayMark.SUBMITTED to "terkumpul")
        .map { (mark, label) -> marks.count { it == mark } to label }
        .filter { it.first > 0 }
    return if (parts.size == 1) "${marks.size} tugas ${parts.single().second}"
    else "${marks.size} tugas: " + parts.joinToString(", ") { "${it.first} ${it.second}" }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(5.dp).clip(CircleShape).background(color))
}
