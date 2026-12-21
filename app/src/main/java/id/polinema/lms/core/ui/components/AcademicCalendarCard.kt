package id.polinema.lms.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ripple
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.sp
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
 * Kalender akademik: di kiri tanggal terpilih ditulis besar beserta minggu ke-N dan keterangan
 * libur, di kanan grid satu bulan (baris Minggu–Sabtu seperti kalender resmi Polinema).
 * Tanggal merah = hari Minggu & libur nasional; ketuk tanggal untuk keterangannya.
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
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SelectedDayHero(
                date = selected,
                isToday = selected == today,
                onBackToToday = { goTo(YearMonth.from(today)) },
                modifier = Modifier.width(104.dp).fillMaxHeight(),
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        MONTHS[month.monthValue - 1] + if (month.year != today.year) " ${month.year}" else "",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f).padding(start = 2.dp).semantics { heading() },
                    )
                    IconButton(onClick = { goTo(month.minusMonths(1)) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.ChevronLeft, contentDescription = "Bulan sebelumnya", tint = colors.primaryBlue)
                    }
                    IconButton(onClick = { goTo(month.plusMonths(1)) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.ChevronRight, contentDescription = "Bulan berikutnya", tint = colors.primaryBlue)
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    DAY_INITIALS.forEachIndexed { i, d ->
                        Text(
                            d,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (i == 0) colors.dangerFg else colors.textSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))

                var rowStart = AcademicCalendar.weekStart(month.atDay(1))
                while (rowStart <= month.atEndOfMonth()) {
                    val start = rowStart
                    Row(Modifier.fillMaxWidth()) {
                        for (i in 0..6) {
                            val date = start.plusDays(i.toLong())
                            Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.Center) {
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
            }
        }
    }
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
    // Lingkarannya kecil (28dp) agar muat di samping kolom tanggal besar; area sentuhnya selebar sel.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 18.dp),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = description
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .then(if (bg != null) Modifier.background(bg) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${date.dayOfMonth}",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = TABULAR,
                    fontWeight = if (today || holiday != null) FontWeight.Bold else null,
                ),
                color = fg,
            )
            if (holiday != null) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp)
                        .size(3.dp)
                        .clip(CircleShape)
                        .background(if (today) colors.onPrimaryBlue else colors.dangerFg),
                )
            }
        }
    }
}

/**
 * Kolom kiri: tanggal terpilih ditulis besar, keterangan libur/hari Minggu, dan posisinya di
 * semester. Ketuk untuk kembali ke hari ini.
 */
@Composable
private fun SelectedDayHero(date: LocalDate, isToday: Boolean, onBackToToday: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    val holiday = NationalHolidays.nameOf(date)
    val sunday = date.dayOfWeek == DayOfWeek.SUNDAY
    val red = holiday != null || sunday
    val position = AcademicCalendar.positionAt(date)
    val week = AcademicCalendar.weekNumberAt(date)
    val note = holiday ?: if (sunday) "Hari Minggu" else null
    val phase = when (position.phase) {
        AcademicCalendar.Phase.LECTURE -> week?.let { "Minggu ke-$it" } ?: "Kuliah"
        AcademicCalendar.Phase.EXAM -> "UAS/remedial"
        AcademicCalendar.Phase.BREAK -> "Libur tengah semester"
        AcademicCalendar.Phase.HOLIDAY -> "Libur semester"
    }
    val description = buildString {
        append("${DAYS[date.sundayIndex()]}, ${date.dayOfMonth} ${MONTHS[date.monthValue - 1]} ${date.year}")
        if (isToday) append(", hari ini")
        note?.let { append(", $it") }
        append(", $phase, ${position.semester.label}")
        if (!isToday) append(". Ketuk untuk kembali ke hari ini")
    }
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (holiday != null) colors.dangerBg else colors.surfaceSubtle)
            .then(if (isToday) Modifier else Modifier.clickable(role = Role.Button, onClick = onBackToToday))
            .clearAndSetSemantics { contentDescription = description }
            .padding(12.dp),
    ) {
        Text(
            if (isToday) "Hari ini" else DAYS[date.sundayIndex()],
            style = MaterialTheme.typography.labelMedium,
            color = if (red && !isToday) colors.dangerFg else colors.textSecondary,
        )
        Text(
            "${date.dayOfMonth}",
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = 48.sp,
                lineHeight = 50.sp,
                letterSpacing = (-1.5).sp,
                fontFeatureSettings = TABULAR,
            ),
            color = if (red) colors.dangerFg else colors.textPrimary,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            "${MONTHS[date.monthValue - 1]} ${date.year}",
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary,
        )
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.labelSmall,
                color = colors.dangerFg,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.weight(1f).height(8.dp))
        Text(
            phase,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR),
            color = colors.primarySoftFg,
            modifier = Modifier
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(colors.primarySoftBg)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        Text(
            position.semester.label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp),
        )
    }
}
