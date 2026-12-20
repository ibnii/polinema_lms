package id.polinema.lms.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.components.SemesterRibbon
import id.polinema.lms.core.ui.components.TaskLedgerCard
import id.polinema.lms.core.ui.theme.PolinemaTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenTask: (String) -> Unit,
    onOpenTasksWithFilter: (String) -> Unit,
    onOpenCourse: (String) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        Surface(color = colors.surfaceCard) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PolinemaLMS",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "${state.classCode} · Sync ${state.lastSyncLabel}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.textSecondary,
                        )
                    }
                    IconButton(
                        onClick = viewModel::refreshNow,
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Segarkan tugas",
                            tint = colors.primaryBlue,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                SemesterRibbon(currentWeek = state.currentWeek)
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)

        if (state.isRefreshing) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = colors.primaryBlue,
                trackColor = colors.surfaceSubtle,
            )
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refreshNow,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (state.errorMessage != null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.dangerBg,
                        ) {
                            Text(
                                text = state.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.dangerFg,
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        KpiActionCard(
                            count = state.dueTodayOrOverdueCount,
                            label = "Deadline Hari Ini",
                            accent = if (state.dueTodayOrOverdueCount > 0) colors.dangerFg else colors.textPrimary,
                            onClick = { onOpenTasksWithFilter("TODAY") },
                            modifier = Modifier.weight(1f),
                        )
                        KpiActionCard(
                            count = state.newTaskCount,
                            label = "Tugas Baru",
                            accent = colors.primaryBlue,
                            onClick = { onOpenTasksWithFilter(if (state.newTaskCount > 0) "NEW" else "PENDING") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (state.pinnedCourses.isNotEmpty()) {
                    item {
                        Text(
                            text = "Mata Kuliah Disematkan",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.pinnedCourses, key = { it.id }) { course ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colors.surfaceCard,
                                    border = BorderStroke(1.dp, colors.hairline),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable { onOpenCourse(course.id) },
                                ) {
                                    Text(
                                        text = course.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Daftar Tugas Aktif",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "Semua →",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primaryBlue,
                            modifier = Modifier
                                .clickable { onOpenTasksWithFilter("ALL") }
                                .padding(vertical = 4.dp),
                        )
                    }
                }

                if (state.activeTasks.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.hairline),
                        ) {
                            Text(
                                text = "Belum ada tugas aktif yang tertunda. Tarik ke bawah untuk menyegarkan dari SPADA.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(state.activeTasks, key = { it.cmid }) { task ->
                        val isNew = DashboardMetricsCalculator.isNewlyDetected(
                            task = task,
                            initialSeedAtMs = state.initialSeedAtMs,
                            nowMs = System.currentTimeMillis(),
                        )
                        TaskLedgerCard(
                            task = task,
                            isNew = isNew,
                            onClick = { onOpenTask(task.cmid) },
                        )
                    }
                }

                if (state.completedTasks.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Baru Dikumpulkan",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textSecondary,
                        )
                    }
                    items(state.completedTasks, key = { "done_${it.cmid}" }) { task ->
                        TaskLedgerCard(
                            task = task,
                            onClick = { onOpenTask(task.cmid) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiActionCard(
    count: Int,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 68.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.hairline),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}
