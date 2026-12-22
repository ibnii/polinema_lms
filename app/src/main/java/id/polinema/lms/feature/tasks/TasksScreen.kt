package id.polinema.lms.feature.tasks

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.TaskAlt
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
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UrgencyLevel
import id.polinema.lms.core.ui.components.CourseMonogram
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.EmptyState
import id.polinema.lms.core.ui.components.ScreenHeader
import id.polinema.lms.core.ui.components.SectionHeader
import id.polinema.lms.core.ui.components.SkeletonCard
import id.polinema.lms.core.ui.components.SyncErrorCard
import id.polinema.lms.core.ui.components.TaskPreviewSheet
import id.polinema.lms.core.ui.components.TaskRow
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.rememberLiveNow
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.feature.dashboard.DashboardMetricsCalculator
import id.polinema.lms.feature.viewer.openExternally
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    viewModel: TasksViewModel,
    onOpenTask: (String) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val queryText by viewModel.queryText.collectAsState()
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<TaskEntity?>(null) }
    val openCourses by viewModel.openCourses.collectAsState()
    val openSubmitted by viewModel.openSubmitted.collectAsState()
    LaunchedEffect(state.hasLoaded, state.courses.isEmpty()) {
        state.courses.firstOrNull()?.let { viewModel.openInitialCourse(it.courseTitle) }
    }

    val openInMoodle: (TaskEntity) -> Unit = { task ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(viewModel.moodleUrlFor(task)))) }
    }
    val listState = rememberLazyListState()
    // LazyColumn menjaga posisi lewat key item teratas; kalau item itu disembunyikan dan turun ke
    // bawah, daftar ikut melompat ke sana. Simpan posisi layar sebelum berubah, lalu pulihkan.
    // Dipanggil saat komposisi (bukan di efek) agar berlaku di pass measure yang sama dengan
    // urutan baru, jadi tidak ada satu frame yang sempat melompat.
    val pendingAnchor = remember { arrayOfNulls<Pair<Int, Int>>(1) }
    val lastHidden = remember { arrayOf(state.hiddenCmids) }
    if (lastHidden[0] != state.hiddenCmids) {
        lastHidden[0] = state.hiddenCmids
        pendingAnchor[0]?.let { (index, offset) -> listState.requestScrollToItem(index, offset) }
        pendingAnchor[0] = null
    }
    var undoJob by remember { mutableStateOf<Job?>(null) }
    val setHiddenKeepingPosition: (String, Boolean) -> Unit = { cmid, hide ->
        pendingAnchor[0] = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        viewModel.setHidden(cmid, hide)
    }
    val toggleHidden: (TaskEntity) -> Unit = { task ->
        val hide = task.cmid !in state.hiddenCmids
        setHiddenKeepingPosition(task.cmid, hide)
        // Hanya satu snackbar sekaligus: membatalkan job lama langsung menutup snackbar sebelumnya,
        // jadi tidak ada antrean yang muncul bergantian setelah tombol silang ditekan.
        undoJob?.cancel()
        undoJob = if (!hide) null else scope.launch {
            val res = snackbar.showSnackbar(
                message = "\"${task.title}\" disembunyikan dan tidak diingatkan lagi",
                actionLabel = "Urungkan",
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) setHiddenKeepingPosition(task.cmid, false)
        }
    }

    val row: @Composable (TaskEntity, Boolean) -> Unit = { task, inCourse ->
        val hidden = task.cmid in state.hiddenCmids
        val now = System.currentTimeMillis()
        val overdue = task.status != TaskStatus.SUBMITTED && (task.deadlineEpochMs ?: Long.MAX_VALUE) <= now
        TaskRow(
            task = task,
            onOpen = { onOpenTask(task.cmid) },
            isNew = DashboardMetricsCalculator.isNewlyDetected(task, state.initialSeedAtMs, now),
            onPreview = { preview = task },
            onOpenInMoodle = { openInMoodle(task) },
            isHidden = hidden,
            // Tombol mata hanya di tugas lama; tugas lain disembunyikan lewat pratinjau.
            onToggleHidden = if (overdue || hidden) ({ toggleHidden(task) }) else null,
            showCourse = !inCourse,
            showSubmittedPill = !inCourse,
        )
    }

    Box(Modifier.fillMaxSize().background(colors.ground)) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "Tugas",
                subtitle = when {
                    state.isRefreshing -> "Mengambil daftar tugas…"
                    state.isVerifying -> "Memeriksa status di Moodle…"
                    !state.hasLoaded -> null
                    else -> "${state.remainingCount} belum beres dari ${state.totalCount} · ${state.lastSyncLabel}"
                },
            ) {
                IconButton(
                    onClick = {
                        scope.launch {
                            val file = viewModel.exportCalendar(context.cacheDir)
                            val problem = when {
                                file == null -> "Tidak ada tenggat mendatang untuk diekspor"
                                !openExternally(context, file) -> "Tidak ada aplikasi kalender yang bisa membuka berkas ini"
                                else -> null
                            }
                            problem?.let { snackbar.showSnackbar(it) }
                        }
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Outlined.EventNote, contentDescription = "Ekspor tenggat ke kalender", tint = colors.textSecondary)
                }
                IconButton(onClick = viewModel::refreshNow, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Segarkan tugas", tint = colors.textSecondary)
                }
            }

            SearchField(
                value = queryText,
                onValueChange = viewModel::updateQuery,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(6.dp))

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refreshNow,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val error = state.errorMessage ?: state.failedVerificationCount.takeIf { it > 0 && !state.isVerifying }
                        ?.let { "Status $it tugas belum bisa dicek di Moodle, jadi mungkin belum yang terbaru." }
                    error?.let { msg ->
                        item(key = "error") { Box(ItemGap) { SyncErrorCard(msg, onRetry = viewModel::refreshNow) } }
                    }

                    when {
                        !state.hasLoaded || (state.isRefreshing && state.totalCount == 0) -> items(4) { Box(ItemGap) { SkeletonCard() } }

                        state.query.isNotBlank() -> if (state.results.isEmpty()) {
                            item(key = "noMatch") {
                                EmptyState(
                                    icon = Icons.Outlined.SearchOff,
                                    title = "Tidak ada yang cocok",
                                    body = "Tidak ada tugas berisi \"${state.query}\". Coba nama mata kuliah atau \"minggu 8\".",
                                    actionLabel = "Hapus pencarian",
                                    onAction = { viewModel.updateQuery("") },
                                )
                            }
                        } else {
                            item(key = "resultHeader") { SectionHeader("${state.results.size} tugas ditemukan", modifier = ItemGap) }
                            taskRows("result", state.results) { row(it, false) }
                        }

                        state.courses.isEmpty() -> item(key = "empty") {
                            EmptyState(
                                icon = Icons.Outlined.TaskAlt,
                                title = "Belum ada tugas",
                                body = "Tugas dari SPADA akan muncul di sini, dikelompokkan per mata kuliah.",
                                actionLabel = "Cek sekarang",
                                onAction = viewModel::refreshNow,
                            )
                        }

                        else -> items(state.courses, key = { "course_${it.courseTitle}" }) { course ->
                            val title = course.courseTitle
                            CourseTasksCard(
                                course = course,
                                open = title in openCourses.orEmpty(),
                                submittedOpen = title in openSubmitted,
                                onToggle = {
                                    haptics.tick()
                                    viewModel.toggleCourse(title)
                                },
                                onToggleSubmitted = {
                                    haptics.tick()
                                    viewModel.toggleSubmitted(title)
                                },
                                row = { row(it, true) },
                                modifier = ItemGap.animateItem(),
                            )
                        }
                    }

                    if (state.hasLoaded && state.query.isBlank() && state.otherClassTasks.isNotEmpty()) {
                        item(key = "otherClass") {
                            OtherClassRow(state.otherClassTasks.size, state.showOtherClass) {
                                haptics.tick()
                                viewModel.toggleOtherClass()
                            }
                        }
                        if (state.showOtherClass) {
                            taskRows("other", state.otherClassTasks) { row(it, false) }
                        }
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
            isHidden = task.cmid in state.hiddenCmids,
            onToggleHidden = {
                preview = null
                toggleHidden(task)
            },
        )
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    val shape = RoundedCornerShape(999.dp)
    TextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text("Cari tugas atau mata kuliah", color = colors.textSecondary) },
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.textSecondary) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Hapus pencarian", tint = colors.textSecondary)
                }
            }
        },
        singleLine = true,
        shape = shape,
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceCard,
            unfocusedContainerColor = colors.surfaceCard,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            cursorColor = colors.primaryBlue,
        ),
        modifier = modifier.fillMaxWidth().warmShadow(shape, 0.7f),
    )
}

/** Jarak antar kartu. Bukan `spacedBy`, karena baris hasil cari harus menempel jadi satu kartu. */
private val ItemGap = Modifier.padding(bottom = 12.dp)

/** Satu kartu berisi banyak tugas; tiap baris item sendiri supaya hanya yang terlihat yang digambar. */
private fun LazyListScope.taskRows(keyPrefix: String, tasks: List<TaskEntity>, row: @Composable (TaskEntity) -> Unit) {
    itemsIndexed(tasks, key = { _, task -> "${keyPrefix}_${task.cmid}" }) { index, task ->
        val top = if (index == 0) 24.dp else 0.dp
        val bottom = if (index == tasks.lastIndex) 24.dp else 0.dp
        Box(
            Modifier
                .fillMaxWidth()
                .padding(bottom = if (index == tasks.lastIndex) 12.dp else 0.dp)
                .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                .background(PolinemaTheme.colors.surfaceCard)
                .padding(top = if (index == 0) 4.dp else 0.dp, bottom = if (index == tasks.lastIndex) 4.dp else 0.dp),
        ) { row(task) }
    }
}

/**
 * Satu mata kuliah: tenggat terdekat dan satu batang kecil per tugas. Dibuka = tugas yang belum
 * beres, lalu yang terlewat; tugas terkumpul dilipat di bawahnya.
 */
@Composable
private fun CourseTasksCard(
    course: CourseTasks,
    open: Boolean,
    submittedOpen: Boolean,
    onToggle: () -> Unit,
    onToggleSubmitted: () -> Unit,
    row: @Composable (TaskEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    val reduced = LocalReducedMotion.current
    WarmCard(modifier = modifier.fillMaxWidth(), contentPadding = Dp4.None) {
        Column(if (reduced) Modifier else Modifier.animateContentSize(tween(PolinemaMotion.MEDIUM, easing = PolinemaMotion.EaseOut))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = if (open) "Tutup daftar tugas" else "Buka daftar tugas", role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = if (open) "Terbuka" else "Tertutup" }
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CourseMonogram(course.courseTitle)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        course.courseTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CourseDeadlineLine(course)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TaskPips(course, Modifier.weight(1f, fill = false))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${course.submitted.size} dari ${course.total} terkumpul",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
                Chevron(open, Modifier.padding(start = 8.dp))
            }
            if (open) {
                (course.pending + course.overdue).forEach { task -> key(task.cmid) { row(task) } }
                if (course.submitted.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button, onClick = onToggleSubmitted)
                            .semantics { stateDescription = if (submittedOpen) "Terbuka" else "Tertutup" }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(start = 72.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${course.submitted.size} terkumpul",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        Chevron(submittedOpen)
                    }
                    if (submittedOpen) course.submitted.forEach { task -> key(task.cmid) { row(task) } }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** "Besok, 23:59 WIB · 1 terlewat", dengan warna urgensi seperti baris tugas. */
@Composable
private fun CourseDeadlineLine(course: CourseTasks) {
    val colors = PolinemaTheme.colors
    val next = course.next
    val now by rememberLiveNow(next?.deadlineEpochMs)
    val nextColor = when (DateUtils.formatCountdownLabel(next?.deadlineEpochMs, now).urgency) {
        UrgencyLevel.OVERDUE, UrgencyLevel.CRITICAL -> colors.dangerFg
        UrgencyLevel.WARNING -> colors.draftAmberFg
        else -> colors.textSecondary
    }
    val hiddenCount = course.pending.size + course.overdue.size - course.remainingCount
    val text = buildAnnotatedString {
        fun part(value: String, color: Color) {
            if (length > 0) append(" · ")
            withStyle(SpanStyle(color = color)) { append(value) }
        }
        if (next != null) part(DateUtils.formatDeadlineDayAndClock(next.deadlineEpochMs, now), nextColor)
        if (course.overdueCount > 0) part("${course.overdueCount} terlewat", colors.dangerFg)
        if (length == 0) part(if (hiddenCount > 0) "$hiddenCount disembunyikan" else "Semua terkumpul", colors.textSecondary)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
        color = colors.textSecondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Satu batang per tugas: hijau terkumpul, merah terlewat, amber draft, pudar belum. Hiasan bagi
 * pembaca layar; jumlah dan tenggatnya sudah ada sebagai teks.
 */
@Composable
private fun TaskPips(course: CourseTasks, modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    val tones = remember(course, colors) {
        course.submitted.map { colors.submittedGreenFg } +
            course.overdue.map { colors.dangerFg } +
            course.pending.map { if (it.status == TaskStatus.DRAFT) colors.draftAmberFg else colors.hairline }
    }
    Canvas(modifier.widthIn(max = 25.dp * tones.size).fillMaxWidth().height(6.dp)) {
        val gap = (if (tones.size > 16) 2.dp else 3.dp).toPx()
        val width = ((size.width - gap * (tones.size - 1)) / tones.size).coerceAtLeast(1f)
        val radius = CornerRadius(minOf(width, size.height) / 2)
        tones.forEachIndexed { i, tone ->
            drawRoundRect(tone, Offset(i * (width + gap), 0f), Size(width, size.height), radius)
        }
    }
}

@Composable
private fun Chevron(open: Boolean, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val rotation by animateFloatAsState(if (open) 180f else 0f, tween(if (reduced) 0 else PolinemaMotion.MEDIUM), label = "chev")
    Icon(
        Icons.Outlined.ExpandMore,
        contentDescription = null,
        tint = PolinemaTheme.colors.textSecondary,
        modifier = modifier.rotate(rotation),
    )
}

@Composable
private fun OtherClassRow(count: Int, shown: Boolean, onToggle: () -> Unit) {
    val colors = PolinemaTheme.colors
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$count tugas kelas lain ${if (shown) "ditampilkan" else "disembunyikan"}",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
            color = colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onToggle, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
            Text(if (shown) "Sembunyikan" else "Tampilkan", style = MaterialTheme.typography.labelMedium, color = colors.primaryBlue)
        }
    }
}
