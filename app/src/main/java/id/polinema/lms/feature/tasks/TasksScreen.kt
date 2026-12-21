package id.polinema.lms.feature.tasks

import id.polinema.lms.core.model.TaskStatus
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.animation.core.animateFloatAsState
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.EmptyState
import id.polinema.lms.core.ui.components.ScreenHeader
import id.polinema.lms.core.ui.components.SkeletonCard
import id.polinema.lms.core.ui.components.TaskCard
import id.polinema.lms.core.ui.components.TaskPreviewSheet
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.PolinemaMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.feature.dashboard.DashboardMetricsCalculator
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    viewModel: TasksViewModel,
    onOpenTask: (String) -> Unit,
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
                message = "\"${task.title}\" disembunyikan",
                actionLabel = "Urungkan",
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) setHiddenKeepingPosition(task.cmid, false)
        }
    }

    Box(Modifier.fillMaxSize().background(colors.ground)) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "Tugas",
                subtitle = if (state.isRefreshing) {
                    "Memeriksa status di Moodle…"
                } else {
                    "${state.tabCounts[TaskFilterTab.ALL] ?: 0} tugas · ${state.verifiedCount} terverifikasi Moodle" +
                        if (state.hiddenCount > 0) " · ${state.hiddenCount} disembunyikan" else ""
                },
            ) {
                IconButton(onClick = viewModel::refreshNow, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Segarkan tugas", tint = colors.textSecondary)
                }
            }

            SearchField(
                value = state.query,
                onValueChange = viewModel::updateQuery,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TaskFilterTab.entries) { tab ->
                    FilterPill(
                        label = tab.label,
                        count = state.tabCounts[tab] ?: 0,
                        selected = tab == state.selectedTab,
                        onClick = {
                            haptics.tick()
                            viewModel.selectTab(tab)
                        },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = viewModel::refreshNow,
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    state.errorMessage?.let { msg ->
                        item(key = "error") {
                            WarmCard(color = colors.dangerBg, contentPadding = Dp4.Compact) {
                                Text(msg, style = MaterialTheme.typography.bodySmall, color = colors.dangerFg)
                            }
                        }
                    }

                    if (state.hiddenWrongClassCount > 0) {
                        item(key = "toggles") {
                            WarmCard(contentPadding = Dp4(16.dp, 6.dp)) {
                                if (state.hiddenWrongClassCount > 0) {
                                    ToggleRow(
                                        title = "Sembunyikan kelas lain",
                                        body = "${state.hiddenWrongClassCount} tugas kelas paralel",
                                        checked = state.hideWrongClass,
                                        onToggle = viewModel::toggleHideWrongClass,
                                    )
                                }
                            }
                        }
                    }

                    if (!state.hasLoaded) {
                        items(3) { SkeletonCard() }
                    } else if (state.items.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                icon = Icons.Outlined.FilterAltOff,
                                title = if (state.query.isNotBlank()) "Tidak ada yang cocok" else "Kosong di filter ini",
                                body = if (state.query.isNotBlank()) {
                                    "Tidak ada tugas berisi \"${state.query}\". Coba kata lain atau filter Semua."
                                } else {
                                    "Belum ada tugas \"${state.selectedTab.label}\". Pilih filter lain atau tarik ke bawah untuk sinkron."
                                },
                                actionLabel = if (state.selectedTab != TaskFilterTab.ALL || state.query.isNotBlank()) "Lihat semua tugas" else null,
                                onAction = {
                                    viewModel.updateQuery("")
                                    viewModel.selectTab(TaskFilterTab.ALL)
                                },
                            )
                        }
                    } else {
                        // Yang masih bisa dikejar di atas (deadline terdekat dulu); yang terlewat dilipat di bawah.
                        val now = System.currentTimeMillis()
                        val (overdue, current) = state.items.partition {
                            it.status != TaskStatus.SUBMITTED && (it.deadlineEpochMs ?: Long.MAX_VALUE) <= now
                        }
                        // Tugas tersembunyi turun ke bawah (diredupkan), sisanya urut deadline.
                        val ordered = current.sortedWith(
                            compareBy<TaskEntity>(
                                { if (it.cmid in state.hiddenCmids) 1 else 0 },
                                { if (it.status == TaskStatus.SUBMITTED) 1 else 0 },
                                { it.deadlineEpochMs ?: Long.MAX_VALUE },
                            ),
                        )
                        itemsIndexed(ordered, key = { _, t -> t.cmid }) { _, task ->
                            TaskCard(
                                task = task,
                                onOpen = { onOpenTask(task.cmid) },
                                isNew = DashboardMetricsCalculator.isNewlyDetected(task, state.initialSeedAtMs, now),
                                onPreview = { preview = task },
                                onOpenInMoodle = { openInMoodle(task) },
                                isHidden = task.cmid in state.hiddenCmids,
                                onToggleHidden = { toggleHidden(task) },
                            )
                        }
                        if (overdue.isNotEmpty()) {
                            item(key = "overdueHeader") {
                                OverdueHeader(count = overdue.size, open = overdueOpen) {
                                    haptics.tick()
                                    overdueOpen = !overdueOpen
                                }
                            }
                            if (overdueOpen) {
                                itemsIndexed(overdue.sortedWith(compareBy<TaskEntity>({ if (it.cmid in state.hiddenCmids) 1 else 0 }, { -(it.deadlineEpochMs ?: 0L) })), key = { _, t -> "od_${t.cmid}" }) { _, task ->
                                    TaskCard(
                                        task = task,
                                        onOpen = { onOpenTask(task.cmid) },
                                        onPreview = { preview = task },
                                        onOpenInMoodle = { openInMoodle(task) },
                                        isHidden = task.cmid in state.hiddenCmids,
                                        onToggleHidden = { toggleHidden(task) },
                                    )
                                }
                            }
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
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            cursorColor = colors.primaryBlue,
        ),
        modifier = modifier.fillMaxWidth().warmShadow(shape, 0.7f),
    )
}

@Composable
private fun FilterPill(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = PolinemaTheme.colors
    val bg by animateColorAsState(if (selected) colors.textPrimary else colors.surfaceCard, tween(PolinemaMotion.SHORT), label = "pillBg")
    val fg by animateColorAsState(if (selected) colors.ground else colors.textPrimary, tween(PolinemaMotion.SHORT), label = "pillFg")
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = Modifier
            .then(if (selected) Modifier else Modifier.warmShadow(shape, 0.6f))
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = fg)
        if (count > 0) {
            Spacer(Modifier.width(6.dp))
            AnimatedContent(
                targetState = count,
                transitionSpec = { fadeIn(tween(PolinemaMotion.SHORT)) togetherWith fadeOut(tween(PolinemaMotion.SHORT)) },
                label = "count",
            ) { c ->
                Text("$c", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR), color = fg.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    body: String,
    checked: Boolean,
    onToggle: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val colors = PolinemaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .defaultMinSize(minHeight = 56.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.padding(end = 12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(checkedTrackColor = colors.primaryBlue, checkedThumbColor = colors.onPrimaryBlue),
        )
    }
}

@Composable
private fun OverdueHeader(count: Int, open: Boolean, onToggle: () -> Unit) {
    val colors = PolinemaTheme.colors
    val rotation by animateFloatAsState(if (open) 180f else 0f, tween(PolinemaMotion.MEDIUM), label = "chev")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onToggle)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Terlewat", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text("Ketuk ikon mata untuk menyembunyikan tugas lama", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Text(
            "$count",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
            color = colors.dangerFg,
            modifier = Modifier.clip(RoundedCornerShape(99.dp)).background(colors.dangerBg).padding(horizontal = 10.dp, vertical = 3.dp),
        )
        Icon(
            Icons.Outlined.ExpandMore,
            contentDescription = if (open) "Ciutkan tugas terlewat" else "Tampilkan tugas terlewat",
            tint = colors.textSecondary,
            modifier = Modifier.padding(start = 8.dp).rotate(rotation),
        )
    }
}
