package id.polinema.lms.feature.dashboard

import androidx.compose.foundation.lazy.rememberLazyListState
import id.polinema.lms.core.ui.components.containHorizontalScroll
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Today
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.ui.components.AcademicCalendarCard
import id.polinema.lms.core.ui.components.AllClearCard
import id.polinema.lms.core.ui.components.CourseMonogram
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.SectionHeader
import id.polinema.lms.core.ui.components.SemesterRibbon
import id.polinema.lms.core.ui.components.SkeletonCard
import id.polinema.lms.core.ui.components.TaskCard
import id.polinema.lms.core.ui.components.TaskPreviewSheet
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.staggeredEntrance
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.PolinemaMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "header") {
                    GreetingHeader(
                        name = state.studentName,
                        waiting = state.waitingCount,
                        syncLabel = state.lastSyncLabel,
                        classCode = state.classCode,
                        refreshing = state.isRefreshing,
                        onRefresh = viewModel::refreshNow,
                        onProfile = onOpenProfile,
                    )
                }

                state.errorMessage?.let { msg ->
                    item(key = "error") {
                        WarmCard(color = colors.dangerBg, contentPadding = Dp4.Compact) {
                            Text("Sinkronisasi gagal", style = MaterialTheme.typography.titleSmall, color = colors.dangerFg)
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = colors.dangerFg)
                            Row {
                                TextButton(onClick = viewModel::refreshNow) { Text("Coba lagi", color = colors.dangerFg) }
                                TextButton(onClick = viewModel::dismissError) { Text("Tutup", color = colors.dangerFg) }
                            }
                        }
                    }
                }

                item(key = "calendar") { AcademicCalendarCard() }

                item(key = "quick") {
                    val quickRowState = rememberLazyListState()
                    LazyRow(
                        state = quickRowState,
                        modifier = Modifier.containHorizontalScroll(quickRowState),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 10.dp),
                    ) {
                        item {
                            QuickFilter(Icons.Outlined.Today, "Hari ini", state.dueTodayOrOverdueCount) { onOpenTasksWithFilter("TODAY") }
                        }
                        item {
                            QuickFilter(Icons.Outlined.EditNote, "Draft", state.draftCount) { onOpenTasksWithFilter("DRAFT") }
                        }
                        item {
                            QuickFilter(Icons.Outlined.NewReleases, "Baru", state.newTaskCount) { onOpenTasksWithFilter("NEW") }
                        }
                    }
                }

                item(key = "week") {
                    WarmCard(contentPadding = Dp4.Compact) { SemesterRibbon(currentWeek = state.currentWeek, semesterLabel = state.semesterLabel) }
                }

                val upcoming = listOfNotNull(state.nextUp) + state.upcoming
                if (upcoming.isNotEmpty()) {
                    item(key = "upcomingHeader") {
                        SectionHeader("Berikutnya", actionLabel = "Semua tugas", onAction = { onOpenTasksWithFilter("ALL") })
                    }
                    itemsIndexed(upcoming, key = { _, t -> "up_${t.cmid}" }) { index, task ->
                        TaskCard(
                            task = task,
                            onOpen = { onOpenTask(task.cmid) },
                            isNew = DashboardMetricsCalculator.isNewlyDetected(task, state.initialSeedAtMs, System.currentTimeMillis()),
                            onPreview = { preview = task },
                            onOpenInMoodle = { openInMoodle(task) },
                            modifier = Modifier.animateItem().staggeredEntrance(index, task.cmid),
                        )
                    }
                }

                if (upcoming.isEmpty()) {
                    item(key = "upcomingEmpty") {
                        if (!state.hasLoaded || state.isRefreshing) SkeletonCard(lines = 4)
                        else AllClearCard(submittedThisWeek = state.completedTasks.size)
                    }
                }

                if (state.pinnedCourses.isNotEmpty()) {
                    item(key = "pinned") {
                        Column {
                            SectionHeader("Mata kuliah disematkan")
                            val pinnedRowState = rememberLazyListState()
                            LazyRow(
                                state = pinnedRowState,
                                modifier = Modifier.containHorizontalScroll(pinnedRowState),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 12.dp),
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
                        val rotation by animateFloatAsState(if (overdueOpen) 180f else 0f, tween(PolinemaMotion.MEDIUM), label = "chev")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    haptics.tick()
                                    overdueOpen = !overdueOpen
                                }
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Terlewat",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${state.overdue.size}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                                color = colors.dangerFg,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(colors.dangerBg)
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                            Icon(
                                Icons.Outlined.ExpandMore,
                                contentDescription = if (overdueOpen) "Ciutkan" else "Tampilkan tugas terlewat",
                                tint = colors.textSecondary,
                                modifier = Modifier.padding(start = 8.dp).rotate(rotation),
                            )
                        }
                    }
                    item(key = "overdueList") {
                        AnimatedVisibility(
                            visible = overdueOpen,
                            enter = expandVertically(tween(PolinemaMotion.MEDIUM, easing = PolinemaMotion.EaseOut)) + fadeIn(),
                            exit = shrinkVertically(tween(PolinemaMotion.SHORT)) + fadeOut(),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    "Ketuk ikon mata untuk menyembunyikan tugas lama atau menampilkannya lagi.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                state.overdue.forEach { task ->
                                    androidx.compose.runtime.key(task.cmid) {
                                        TaskCard(
                                            task = task,
                                            onOpen = { onOpenTask(task.cmid) },
                                            onPreview = { preview = task },
                                            onOpenInMoodle = { openInMoodle(task) },
                                            onToggleHidden = { setHidden(task, true) },
                                        )
                                    }
                                }
                                state.hiddenOverdue.forEach { task ->
                                    androidx.compose.runtime.key("h_${task.cmid}") {
                                        TaskCard(
                                            task = task,
                                            onOpen = { onOpenTask(task.cmid) },
                                            onPreview = { preview = task },
                                            onOpenInMoodle = { openInMoodle(task) },
                                            isHidden = true,
                                            onToggleHidden = { setHidden(task, false) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.completedTasks.isNotEmpty()) {
                    item(key = "doneHeader") { SectionHeader("Baru dikumpulkan") }
                    items(state.completedTasks, key = { "done_${it.cmid}" }) { task ->
                        TaskCard(task = task, onOpen = { onOpenTask(task.cmid) }, onPreview = { preview = task }, modifier = Modifier.animateItem())
                    }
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

@Composable
private fun GreetingHeader(
    name: String,
    waiting: Int,
    syncLabel: String,
    classCode: String,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onProfile: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val hour = remember { ZonedDateTime.now(ZoneId.of("Asia/Jakarta")).hour }
    val greeting = when (hour) {
        in 4..10 -> "Selamat pagi"
        in 11..14 -> "Selamat siang"
        in 15..17 -> "Selamat sore"
        else -> "Selamat malam"
    }
    val firstName = name.split(" ").firstOrNull { it.isNotBlank() && !it.all(Char::isDigit) && it != "MAHASISWA" }
        ?.lowercase()?.replaceFirstChar { it.uppercase() }
    val spin by animateFloatAsState(if (refreshing) 360f else 0f, tween(if (refreshing) 900 else 0), label = "spin")

    Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (firstName != null) "$greeting, $firstName" else greeting,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Segarkan", tint = colors.textSecondary, modifier = Modifier.rotate(spin))
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.primarySoftBg)
                    .clickable(onClick = onProfile),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials(name),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primarySoftFg,
                )
            }
        }
        Text(
            text = when (waiting) {
                0 -> "Semua tugas beres"
                1 -> "1 tugas menunggumu"
                else -> "$waiting tugas menunggumu"
            },
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary,
        )
        Text(
            text = "Sinkron $syncLabel · $classCode",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
            color = colors.textSecondary,
        )
    }
}

private fun initials(name: String): String {
    val parts = name.split(" ").filter { it.isNotBlank() && !it.all(Char::isDigit) && it != "MAHASISWA" }
    return parts.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "PL" }
}

@Composable
private fun QuickFilter(icon: ImageVector, label: String, count: Int, onClick: () -> Unit) {
    val colors = PolinemaTheme.colors
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .warmShadow(shape, 0.7f)
            .clip(shape)
            .background(colors.surfaceCard)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.primaryBlue, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
        Spacer(Modifier.width(6.dp))
        Text(
            "$count",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
            color = if (count > 0) colors.primaryBlue else colors.textSecondary,
        )
    }
}

@Composable
private fun PinnedCourseChip(course: CourseEntity, onClick: () -> Unit) {
    val colors = PolinemaTheme.colors
    WarmCard(onClick = onClick, contentPadding = Dp4(12.dp, 12.dp), modifier = Modifier.width(168.dp)) {
        CourseMonogram(course.rawTitle.ifBlank { course.title }, size = 36.dp)
        Spacer(Modifier.height(10.dp))
        Text(
            course.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
