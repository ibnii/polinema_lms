package id.polinema.lms.feature.courses

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.ui.components.CardShape
import id.polinema.lms.core.ui.components.EmptyState
import id.polinema.lms.core.ui.components.ScreenHeader
import id.polinema.lms.core.ui.components.SkeletonCard
import id.polinema.lms.core.ui.components.SyncErrorCard
import id.polinema.lms.core.ui.components.pressScale
import id.polinema.lms.core.ui.components.staggeredEntrance
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.core.ui.theme.courseColorFor

/** Lebar minimal satu petak; ponsel selalu dua kolom, layar lebar menambah kolom. */
private const val MIN_TILE_WIDTH_DP = 180

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoursesScreen(
    viewModel: CoursesViewModel,
    onOpenCourse: (String) -> Unit,
) {
    val state by viewModel.listState.collectAsState()
    val colors = PolinemaTheme.colors
    val columns = (LocalConfiguration.current.screenWidthDp / MIN_TILE_WIDTH_DP).coerceIn(2, 5)

    Column(Modifier.fillMaxSize().background(colors.ground)) {
        ScreenHeader(
            title = "Mata kuliah",
            subtitle = if (state.tiles.isEmpty()) null else "${state.tiles.size} mata kuliah · ${state.lastSyncLabel}",
        ) {
            IconButton(onClick = viewModel::refreshCourses, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Segarkan mata kuliah", tint = colors.textSecondary)
            }
        }
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refreshCourses,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                state.errorMessage?.let { msg ->
                    item(key = "error") { SyncErrorCard(msg, onRetry = viewModel::refreshCourses) }
                }
                when {
                    state.tiles.isNotEmpty() -> {
                        val rows = state.tiles.chunked(columns)
                        itemsIndexed(rows, key = { _, row -> row.first().course.id }) { i, row ->
                            // Petak dalam satu baris sama tinggi walau panjang namanya berbeda.
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .staggeredEntrance(i, row.first().course.id),
                            ) {
                                row.forEach { tile ->
                                    CourseTileCard(
                                        tile = tile,
                                        onClick = { onOpenCourse(tile.course.id) },
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }

                    !state.hasLoaded || state.isRefreshing -> repeat(4) { i ->
                        item(key = "sk_$i") { SkeletonCard(lines = 2) }
                    }

                    state.errorMessage == null -> item(key = "empty") {
                        EmptyState(
                            icon = Icons.AutoMirrored.Outlined.MenuBook,
                            title = "Belum ada mata kuliah",
                            body = "Tarik ke bawah untuk memuat daftar mata kuliah dari SPADA.",
                            actionLabel = "Muat sekarang",
                            onAction = viewModel::refreshCourses,
                        )
                    }
                }
            }
        }
    }
}

/** Petak berwarna identitas MK. Satu-satunya tempat warna MK mengisi satu permukaan penuh. */
@Composable
private fun CourseTileCard(tile: CourseTile, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    val rawTitle = tile.course.rawTitle.ifBlank { tile.course.title }
    val cc = courseColorFor(CourseFilter.courseColorToken(CourseFilter.cleanCourseName(rawTitle)), colors.isDark)
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .pressScale(interaction)
            .clip(CardShape)
            .background(cc.soft)
            .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = onClick)
            .heightIn(min = 116.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            CourseFilter.shortCourseCode(rawTitle).take(4),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = cc.accent,
            maxLines = 1,
        )
        Text(
            tile.course.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f).heightIn(min = 6.dp))
        Text(
            tile.taskHint,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFeatureSettings = TABULAR,
                fontWeight = if (tile.isUrgent) FontWeight.ExtraBold else FontWeight.Medium,
            ),
            color = colors.textPrimary.copy(alpha = if (tile.isUrgent) 1f else 0.8f),
        )
    }
}
