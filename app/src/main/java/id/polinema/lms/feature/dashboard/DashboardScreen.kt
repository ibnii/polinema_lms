package id.polinema.lms.feature.dashboard

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.AcademicCalendar
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.NationalHolidays
import id.polinema.lms.core.ui.components.AcademicMonthCalendar
import id.polinema.lms.core.ui.components.AllClearNote
import id.polinema.lms.core.ui.components.CourseMonogram
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.SectionHeader
import id.polinema.lms.core.ui.components.SkeletonCard
import id.polinema.lms.core.ui.components.TaskPreviewSheet
import id.polinema.lms.core.ui.components.TaskRow
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.academicDateLabel
import id.polinema.lms.core.ui.components.containHorizontalScroll
import id.polinema.lms.core.ui.components.dayName
import id.polinema.lms.core.ui.components.monthName
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.rememberLiveNow
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.PolinemaMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val PANEL_KEY = "panel"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenTask: (String) -> Unit,
    onOpenTasksWithFilter: (String) -> Unit,
    onOpenCourse: (String) -> Unit,
    onOpenProfile: () -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val now by rememberLiveNow(null)
    val today = DateUtils.currentTimeWib(now).toLocalDate()
    // Kosong = ikuti hari ini, sehingga pilihan tidak basi setelah lewat tengah malam.
    var selectedKey by rememberSaveable { mutableStateOf("") }
    var monthKey by rememberSaveable { mutableStateOf("") }
    val selected = if (selectedKey.isEmpty()) today else LocalDate.parse(selectedKey)
    val month = if (monthKey.isEmpty()) YearMonth.from(today) else YearMonth.parse(monthKey)
    val collapsed = state.calendarCollapsed
    val limit = AcademicCalendar.browseLimit(today)
    val nextStart = if (collapsed) AcademicCalendar.weekStart(selected).plusWeeks(1) else month.plusMonths(1).atDay(1)
    val canStepNext = limit == null || nextStart <= limit
    val select: (LocalDate) -> Unit = { date ->
        haptics.tick()
        selectedKey = if (date == today) "" else date.toString()
        monthKey = if (YearMonth.from(date) == YearMonth.from(today)) "" else YearMonth.from(date).toString()
    }
    val step: (Long) -> Unit = { delta ->
        if (collapsed) {
            select(selected.plusWeeks(delta))
        } else {
            // Hari ini bila kembali ke bulan berjalan, selain itu libur pertama atau tanggal 1.
            val target = month.plusMonths(delta)
            select(
                if (target == YearMonth.from(today)) today
                else NationalHolidays.inMonth(target.year, target.monthValue).keys.minOrNull() ?: target.atDay(1),
            )
        }
    }
    var preview by remember { mutableStateOf<TaskEntity?>(null) }
    var overdueOpen by rememberSaveable { mutableStateOf(false) }

    val openInMoodle: (TaskEntity) -> Unit = { task ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(viewModel.moodleUrlFor(task)))) }
    }
    var undoJob by remember { mutableStateOf<Job?>(null) }
    val setHidden: (TaskEntity, Boolean) -> Unit = { task, hide ->
        viewModel.setHidden(task.cmid, hide)
        // Satu snackbar sekaligus: job lama dibatalkan sehingga snackbar sebelumnya langsung tertutup.
        undoJob?.cancel()
        undoJob = if (!hide) null else scope.launch {
            val res = snackbar.showSnackbar(
                message = "\"${task.title}\" disembunyikan",
                actionLabel = "Urungkan",
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) viewModel.setHidden(task.cmid, false)
        }
    }

    val dayTasks = state.tasksByDate[selected].orEmpty()
    val dayIds = dayTasks.mapTo(HashSet()) { it.cmid }
    val upcoming = state.upcoming.filter { it.cmid !in dayIds }
    val panel = Modifier.fillMaxWidth().background(colors.surfaceCard)
    val isNew: (TaskEntity) -> Boolean = { DashboardMetricsCalculator.isNewlyDetected(it, state.initialSeedAtMs, now) }

    Box(Modifier.fillMaxSize().background(colors.ground)) {
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = {
                haptics.tick()
                viewModel.refreshNow()
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().panelBackdrop(listState, colors.surfaceCard),
            ) {
                item(key = "header") {
                    CalendarHeader(
                        month = month,
                        showYear = month.year != today.year,
                        subtitle = academicDateLabel(selected) + if (canStepNext) "" else "\n${AcademicCalendar.UNAVAILABLE_LABEL}",
                        name = state.studentName,
                        refreshing = state.isRefreshing,
                        collapsed = collapsed,
                        canStepNext = canStepNext,
                        onStep = step,
                        onRefresh = viewModel::refreshNow,
                        onProfile = onOpenProfile,
                    )
                }

                state.errorMessage?.let { msg ->
                    item(key = "error") {
                        WarmCard(
                            color = colors.dangerBg,
                            contentPadding = Dp4.Compact,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                        ) {
                            Text("Sinkronisasi gagal", style = MaterialTheme.typography.titleSmall, color = colors.dangerFg)
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = colors.dangerFg)
                            Row {
                                TextButton(onClick = viewModel::refreshNow) { Text("Coba lagi", color = colors.dangerFg) }
                                TextButton(onClick = viewModel::dismissError) { Text("Tutup", color = colors.dangerFg) }
                            }
                        }
                    }
                }

                item(key = "calendar") {
                    AcademicMonthCalendar(
                        month = month,
                        selected = selected,
                        today = today,
                        collapsed = collapsed,
                        limit = limit,
                        marksOf = { date -> state.tasksByDate[date].orEmpty().map { dayMarkOf(it, now) } },
                        onSelect = select,
                        modifier = Modifier.padding(start = 8.dp, end = 12.dp, bottom = 12.dp),
                    )
                }

                item(key = PANEL_KEY) {
                    PanelHandle(collapsed) {
                        haptics.tick()
                        viewModel.setCalendarCollapsed(!collapsed)
                    }
                }

                item(key = "dayHeader") {
                    DayHeader(
                        date = selected,
                        isToday = selected == today,
                        onBackToToday = { select(today) },
                        modifier = panel.padding(start = 20.dp, end = 12.dp),
                    )
                }

                if (!state.hasLoaded || (state.isRefreshing && state.tasksByDate.isEmpty() && state.upcoming.isEmpty())) {
                    item(key = "loading") { Box(panel.padding(16.dp)) { SkeletonCard(lines = 4) } }
                } else {
                    if (dayTasks.isEmpty()) {
                        item(key = "dayEmpty") {
                            Text(
                                "Tidak ada tenggat di tanggal ini.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = panel.padding(horizontal = 20.dp, vertical = 8.dp),
                            )
                        }
                    }
                    items(dayTasks, key = { "day_${it.cmid}" }) { task ->
                        TaskRow(
                            task = task,
                            onOpen = { onOpenTask(task.cmid) },
                            isNew = isNew(task),
                            onPreview = { preview = task },
                            onOpenInMoodle = { openInMoodle(task) },
                            modifier = panel,
                        )
                    }

                    if (upcoming.isNotEmpty()) {
                        item(key = "upcomingHeader") {
                            SectionHeader(
                                "Berikutnya",
                                actionLabel = "Semua tugas",
                                onAction = { onOpenTasksWithFilter("ALL") },
                                modifier = panel.padding(start = 20.dp, end = 8.dp),
                            )
                        }
                        items(upcoming, key = { "up_${it.cmid}" }) { task ->
                            TaskRow(
                                task = task,
                                onOpen = { onOpenTask(task.cmid) },
                                isNew = isNew(task),
                                onPreview = { preview = task },
                                onOpenInMoodle = { openInMoodle(task) },
                                modifier = panel,
                            )
                        }
                    } else if (state.upcoming.isEmpty()) {
                        item(key = "allClear") {
                            AllClearNote(state.submittedCount, modifier = panel.padding(horizontal = 16.dp, vertical = 12.dp))
                        }
                    }
                }

                if (state.pinnedCourses.isNotEmpty()) {
                    item(key = "pinned") {
                        Column(panel) {
                            SectionHeader("Mata kuliah disematkan", modifier = Modifier.padding(horizontal = 20.dp).padding(top = 8.dp))
                            val pinnedRowState = rememberLazyListState()
                            LazyRow(
                                state = pinnedRowState,
                                modifier = Modifier.containHorizontalScroll(pinnedRowState),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                items(state.pinnedCourses, key = { it.id }) { course ->
                                    PinnedCourseChip(course) { onOpenCourse(course.id) }
                                }
                            }
                        }
                    }
                }

                if (state.overdue.isNotEmpty() || state.hiddenOverdue.isNotEmpty()) {
                    item(key = "overdueHeader") {
                        OverdueHeader(count = state.overdue.size, open = overdueOpen, modifier = panel) {
                            haptics.tick()
                            overdueOpen = !overdueOpen
                        }
                    }
                    if (overdueOpen) {
                        item(key = "overdueHint") {
                            Text(
                                "Ketuk ikon mata untuk menyembunyikan tugas lama atau menampilkannya lagi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                modifier = panel.padding(horizontal = 20.dp, vertical = 4.dp),
                            )
                        }
                        items(state.overdue + state.hiddenOverdue, key = { "late_${it.cmid}" }) { task ->
                            val hidden = state.hiddenOverdue.any { it.cmid == task.cmid }
                            TaskRow(
                                task = task,
                                onOpen = { onOpenTask(task.cmid) },
                                onPreview = { preview = task },
                                onOpenInMoodle = { openInMoodle(task) },
                                isHidden = hidden,
                                onToggleHidden = { setHidden(task, !hidden) },
                                sharedBounds = task.cmid !in dayIds,
                                modifier = panel,
                            )
                        }
                    }
                }

                item(key = "sync") {
                    Text(
                        "Sinkron ${state.lastSyncLabel}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                        color = colors.textSecondary,
                        modifier = panel.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
                    )
                }
            }
        }

        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp))
    }

    preview?.let { task ->
        TaskPreviewSheet(
            task = task,
            onDismiss = { preview = null },
            onOpen = {
                preview = null
                onOpenTask(task.cmid)
            },
            onOpenInMoodle = {
                preview = null
                openInMoodle(task)
            },
        )
    }
}

/** Mengisi sisa layar di bawah awal panel, agar panel tetap utuh saat daftarnya pendek. */
private fun Modifier.panelBackdrop(state: LazyListState, color: Color): Modifier = drawBehind {
    val visible = state.layoutInfo.visibleItemsInfo
    val handle = visible.firstOrNull { it.key == PANEL_KEY }
    val top = when {
        handle != null -> (handle.offset + handle.size).toFloat()
        // Pegangan panel sudah tergulir lewat atas: seluruh layar adalah panel.
        state.firstVisibleItemIndex > 1 -> 0f
        else -> return@drawBehind
    }
    if (top < size.height) drawRect(color, topLeft = Offset(0f, top), size = Size(size.width, size.height - top))
}

@Composable
private fun CalendarHeader(
    month: YearMonth,
    showYear: Boolean,
    subtitle: String,
    name: String,
    refreshing: Boolean,
    collapsed: Boolean,
    canStepNext: Boolean,
    onStep: (Long) -> Unit,
    onRefresh: () -> Unit,
    onProfile: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val spin by animateFloatAsState(if (refreshing) 360f else 0f, tween(if (refreshing) 900 else 0), label = "spin")
    val unit = if (collapsed) "Minggu" else "Bulan"
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = monthName(month) + if (showYear) " ${month.year}" else "",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Segarkan", tint = colors.textSecondary, modifier = Modifier.rotate(spin))
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClickLabel = "Buka profil", role = Role.Button, onClick = onProfile)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(colors.primarySoftBg),
                contentAlignment = Alignment.Center,
            ) {
                Text(initials(name), style = MaterialTheme.typography.labelLarge, color = colors.primarySoftFg)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onStep(-1) }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "$unit sebelumnya", tint = colors.primaryBlue)
            }
            IconButton(onClick = { onStep(1) }, enabled = canStepNext, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = "$unit berikutnya",
                    tint = if (canStepNext) colors.primaryBlue else colors.textSecondary.copy(alpha = 0.38f),
                )
            }
        }
    }
}

/** Tepi atas panel tugas; ketuk untuk melipat kalender jadi satu minggu atau membukanya lagi. */
@Composable
private fun PanelHandle(collapsed: Boolean, onToggle: () -> Unit) {
    val colors = PolinemaTheme.colors
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .warmShadow(shape)
            .clip(shape)
            .background(colors.surfaceCard)
            .clickable(
                onClickLabel = if (collapsed) "Tampilkan satu bulan" else "Lipat jadi satu minggu",
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics { contentDescription = if (collapsed) "Kalender satu minggu" else "Kalender satu bulan" }
            .height(48.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier.padding(top = 14.dp).size(width = 36.dp, height = 4.dp).clip(CircleShape)
                .background(colors.textSecondary.copy(alpha = 0.55f)),
        )
    }
}

@Composable
private fun DayHeader(date: LocalDate, isToday: Boolean, onBackToToday: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    // Tinggi minimal sama dengan tombol "Hari ini", agar judul tidak bergeser saat tombolnya muncul.
    Row(modifier.defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                if (isToday) "Hari ini, ${dayName(date).substringAfter(", ")}" else dayName(date),
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = TABULAR),
                color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            NationalHolidays.nameOf(date)?.let {
                Text(it, style = MaterialTheme.typography.titleSmall, color = colors.dangerFg)
            }
        }
        if (!isToday) {
            TextButton(onClick = onBackToToday, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Hari ini", style = MaterialTheme.typography.labelMedium, color = colors.primaryBlue)
            }
        }
    }
}

@Composable
private fun OverdueHeader(count: Int, open: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val colors = PolinemaTheme.colors
    val rotation by animateFloatAsState(if (open) 180f else 0f, tween(PolinemaMotion.MEDIUM), label = "chev")
    Row(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onToggle)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Terlewat", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
        Text(
            "$count",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
            color = colors.dangerFg,
            modifier = Modifier.clip(CircleShape).background(colors.dangerBg).padding(horizontal = 10.dp, vertical = 3.dp),
        )
        Icon(
            Icons.Outlined.ExpandMore,
            contentDescription = if (open) "Ciutkan" else "Tampilkan tugas terlewat",
            tint = colors.textSecondary,
            modifier = Modifier.padding(start = 8.dp).rotate(rotation),
        )
    }
}

private fun initials(name: String): String {
    val parts = name.split(" ").filter { it.isNotBlank() && !it.all(Char::isDigit) && it != "MAHASISWA" }
    return parts.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "PL" }
}

@Composable
private fun PinnedCourseChip(course: CourseEntity, onClick: () -> Unit) {
    val colors = PolinemaTheme.colors
    Row(
        modifier = Modifier
            .width(200.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceSubtle)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CourseMonogram(course.rawTitle.ifBlank { course.title }, size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            course.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
