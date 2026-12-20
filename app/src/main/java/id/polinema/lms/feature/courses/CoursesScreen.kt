package id.polinema.lms.feature.courses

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.ui.components.StatusBadgeRaw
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        Surface(color = colors.surfaceCard) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Mata Kuliah",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "${courses.size} mata kuliah semester aktif",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
                IconButton(
                    onClick = viewModel::refreshCourses,
                    modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Segarkan matkul", tint = colors.primaryBlue)
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = viewModel::refreshCourses,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (courses.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.hairline),
                        ) {
                            Text(
                                text = "Daftar mata kuliah belum tersinkron. Tarik ke bawah untuk memuat dari SPADA.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                    }
                } else {
                    items(courses, key = { it.id }) { course ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surfaceCard,
                            border = BorderStroke(1.dp, colors.hairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenCourse(course.id) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatusBadgeRaw(
                                            text = CourseFilter.shortCourseCode(course.title),
                                            bg = colors.primarySoftBg,
                                            fg = colors.primarySoftFg,
                                        )
                                        if (!course.classCode.isNullOrBlank()) {
                                            StatusBadgeRaw(
                                                text = course.classCode,
                                                bg = colors.surfaceSubtle,
                                                fg = colors.textSecondary,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = course.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary,
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.togglePin(course.id, course.isPinned) },
                                    modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                                ) {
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
            }
        }
    }
}
