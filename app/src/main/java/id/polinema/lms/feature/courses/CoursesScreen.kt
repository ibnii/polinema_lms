package id.polinema.lms.feature.courses

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.ui.components.CourseMonogram
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.EmptyState
import id.polinema.lms.core.ui.components.ScreenHeader
import id.polinema.lms.core.ui.components.SectionHeader
import id.polinema.lms.core.ui.components.SkeletonCard
import id.polinema.lms.core.ui.components.StatusBadgeRaw
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.staggeredEntrance
import id.polinema.lms.core.ui.theme.PolinemaTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoursesScreen(
    viewModel: CoursesViewModel,
    onOpenCourse: (String) -> Unit,
) {
    val courses by viewModel.courses.collectAsState()
    val refreshing by viewModel.isRefreshing.collectAsState()
    val colors = PolinemaTheme.colors
    val pinned = courses.filter { it.isPinned }
    val others = courses.filterNot { it.isPinned }

    Column(Modifier.fillMaxSize().background(colors.ground)) {
        ScreenHeader(
            title = "Mata kuliah",
            subtitle = if (courses.isEmpty()) "Semester aktif" else "${courses.size} mata kuliah semester ini",
        ) {
            IconButton(onClick = viewModel::refreshCourses, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Segarkan mata kuliah", tint = colors.textSecondary)
            }
        }
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = viewModel::refreshCourses, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (courses.isEmpty()) {
                    if (refreshing) {
                        items(4) { SkeletonCard(lines = 2) }
                    } else {
                        item {
                            EmptyState(
                                icon = Icons.AutoMirrored.Outlined.MenuBook,
                                title = "Belum ada mata kuliah",
                                body = "Tarik ke bawah untuk memuat daftar mata kuliah dari SPADA.",
                                actionLabel = "Muat sekarang",
                                onAction = viewModel::refreshCourses,
                            )
                        }
                    }
                } else {
                    if (pinned.isNotEmpty()) {
                        item(key = "pinnedHeader") { SectionHeader("Disematkan") }
                        itemsIndexed(pinned, key = { _, c -> "p_${c.id}" }) { i, c ->
                            CourseRow(c, viewModel, onOpenCourse, Modifier.animateItem().staggeredEntrance(i, c.id))
                        }
                        item(key = "allHeader") { SectionHeader("Semua mata kuliah") }
                    }
                    itemsIndexed(others, key = { _, c -> c.id }) { i, c ->
                        CourseRow(c, viewModel, onOpenCourse, Modifier.animateItem().staggeredEntrance(i + pinned.size, c.id))
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.items(count: Int, content: @Composable () -> Unit) {
    repeat(count) { i -> item(key = "sk_$i") { content() } }
}

@Composable
private fun CourseRow(
    course: CourseEntity,
    viewModel: CoursesViewModel,
    onOpenCourse: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()
    val pinScale by animateFloatAsState(if (course.isPinned) 1f else 0.9f, spring(dampingRatio = 0.5f), label = "pin")
    WarmCard(modifier = modifier, onClick = { onOpenCourse(course.id) }, contentPadding = Dp4(14.dp, 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CourseMonogram(course.rawTitle.ifBlank { course.title })
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    course.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!course.classCode.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    StatusBadgeRaw(text = "Kelas ${course.classCode}", bg = colors.surfaceSubtle, fg = colors.textSecondary)
                }
            }
            IconButton(
                onClick = {
                    haptics.tick()
                    viewModel.togglePin(course.id, course.isPinned)
                },
                modifier = Modifier.size(48.dp),
            ) {
                Box(Modifier.graphicsLayer { scaleX = pinScale; scaleY = pinScale }) {
                    Icon(
                        imageVector = if (course.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (course.isPinned) "Lepas sematan" else "Sematkan mata kuliah",
                        tint = if (course.isPinned) colors.primaryBlue else colors.textSecondary,
                    )
                }
            }
        }
    }
}
