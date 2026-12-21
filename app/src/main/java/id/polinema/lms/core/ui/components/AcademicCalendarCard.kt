package id.polinema.lms.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.domain.AcademicCalendar
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.NationalHolidays
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.delay

private val MONTHS = listOf(
    "Januari", "Februari", "Maret", "April", "Mei", "Juni",
    "Juli", "Agustus", "September", "Oktober", "November", "Desember",
)
private val DAYS = listOf("Minggu", "Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu")
private val DAY_INITIALS = listOf("M", "S", "S", "R", "K", "J", "S")

private const val RETURN_TO_TODAY_MS = 5_000L

private fun LocalDate.sundayIndex(): Int = dayOfWeek.value % 7

/**
 * Kalender akademik satu bulan (baris Minggu–Sabtu seperti kalender resmi Polinema) dengan kolom
 * "minggu ke" di kiri. Tanggal merah = hari Minggu & libur nasional; ketuk tanggal untuk keterangannya.
 */
@Composable
fun AcademicCalendarCard(modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()
    val today = remember { DateUtils.currentTimeWib().toLocalDate() }
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedKey by rememberSaveable { mutableStateOf(today.toString()) }
    val month = YearMonth.parse(monthKey)
    val selected = LocalDate.parse(selectedKey)

    // Setelah 5 detik tanpa interaksi, kembali ke hari ini. Tiap ketukan/pindah bulan memulai ulang hitungan.
    LaunchedEffect(monthKey, selectedKey) {
        if (selectedKey == today.toString() && monthKey == YearMonth.from(today).toString()) return@LaunchedEffect
        delay(RETURN_TO_TODAY_MS)
        monthKey = YearMonth.from(today).toString()
        selectedKey = today.toString()
    }

    val goTo: (YearMonth) -> Unit = { target ->
        haptics.tick()
        monthKey = target.toString()
        // Hari ini bila kembali ke bulan berjalan, selain itu libur pertama atau tanggal 1.
        val firstHoliday = NationalHolidays.inMonth(target.year, target.monthValue).keys.minOrNull()
        selectedKey = when {
            target == YearMonth.from(today) -> today
            firstHoliday != null -> firstHoliday
            else -> target.atDay(1)
        }.toString()
    }

    WarmCard(modifier = modifier, contentPadding = Dp4.Compact) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 2.dp)) {
                Text(
                    "${MONTHS[month.monthValue - 1]} ${month.year}",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    AcademicCalendar.positionAt(month.atDay(15)).semester.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                )
            }
            if (month != YearMonth.from(today)) {
                Text(
                    "Hari ini",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primaryBlue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .clickable(role = Role.Button) { goTo(YearMonth.from(today)) }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                )
            }
            IconButton(onClick = { goTo(month.minusMonths(1)) }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "Bulan sebelumnya", tint = colors.primaryBlue)
            }
            IconButton(onClick = { goTo(month.plusMonths(1)) }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = "Bulan berikutnya", tint = colors.primaryBlue)
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WeekLabel("Ke", header = true)
            DAY_INITIALS.forEachIndexed { i, d ->
                Text(
                    d,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == 0) colors.dangerFg else colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))

        val first = month.atDay(1)
        var rowStart = AcademicCalendar.weekStart(first)
        while (rowStart <= month.atEndOfMonth()) {
            val start = rowStart
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WeekLabel(AcademicCalendar.weekNumberAt(start)?.toString() ?: "–")
                for (i in 0..6) {
                    val date = start.plusDays(i.toLong())
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (date.month == month.month) {
                            DayCell(date, today = date == today, selected = date == selected) {
                                haptics.tick()
                                selectedKey = date.toString()
                            }
                        }
                    }
                }
            }
            rowStart = rowStart.plusWeeks(1)
        }

        Spacer(Modifier.height(10.dp))
        SelectedDayInfo(selected, isToday = selected == today)
    }
}

@Composable
private fun WeekLabel(text: String, header: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR),
        color = PolinemaTheme.colors.textSecondary.copy(alpha = if (header) 1f else 0.8f),
        textAlign = TextAlign.Center,
        modifier = Modifier.width(28.dp),
    )
}

@Composable
private fun DayCell(date: LocalDate, today: Boolean, selected: Boolean, onClick: () -> Unit) {
    val colors = PolinemaTheme.colors
    val holiday = NationalHolidays.nameOf(date)
    val red = holiday != null || date.dayOfWeek == DayOfWeek.SUNDAY
    val bg = when {
        today -> colors.primaryBlue
        selected -> if (holiday != null) colors.dangerBg else colors.primarySoftBg
        else -> null
    }
    val fg = when {
        today -> colors.onPrimaryBlue
        red -> colors.dangerFg
        else -> colors.textPrimary
    }
    val description = buildString {
        append("${DAYS[date.sundayIndex()]}, ${date.dayOfMonth} ${MONTHS[date.monthValue - 1]}")
        if (today) append(", hari ini")
        holiday?.let { append(", libur: $it") }
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .then(if (bg != null) Modifier.background(bg) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = description
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${date.dayOfMonth}",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontFeatureSettings = TABULAR,
                fontWeight = if (today || holiday != null) FontWeight.Bold else null,
            ),
            color = fg,
        )
        if (holiday != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(if (today) colors.onPrimaryBlue else colors.dangerFg),
            )
        }
    }
}

@Composable
private fun SelectedDayInfo(date: LocalDate, isToday: Boolean) {
    val colors = PolinemaTheme.colors
    val holiday = NationalHolidays.nameOf(date)
    val position = AcademicCalendar.positionAt(date)
    val week = AcademicCalendar.weekNumberAt(date)
    val status = when {
        holiday != null -> holiday
        date.dayOfWeek == DayOfWeek.SUNDAY -> "Hari Minggu"
        else -> null
    }
    val weekLine = listOfNotNull(
        week?.let { "Minggu ke-$it" },
        when (position.phase) {
            AcademicCalendar.Phase.BREAK -> "Libur tengah semester"
            AcademicCalendar.Phase.EXAM -> "UAS/remedial"
            AcademicCalendar.Phase.HOLIDAY -> "libur semester"
            else -> null
        },
        position.semester.label,
    ).joinToString(" · ")

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (holiday != null) colors.dangerBg else colors.surfaceSubtle)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            buildString {
                append("${DAYS[date.sundayIndex()]}, ${date.dayOfMonth} ${MONTHS[date.monthValue - 1]} ${date.year}")
                if (isToday) append(" · hari ini")
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (holiday != null) colors.dangerFg else colors.textSecondary,
        )
        if (status != null) {
            Text(
                status,
                style = MaterialTheme.typography.titleSmall,
                color = if (holiday != null || date.dayOfWeek == DayOfWeek.SUNDAY) colors.dangerFg else colors.textPrimary,
            )
        }
        Text(weekLine, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
    }
}
