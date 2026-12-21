package id.polinema.lms.feature.grades

import androidx.compose.foundation.layout.width
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.core.ui.components.CourseMonogram
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.components.CardShape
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.scraper.MoodleUrlSecurity
import id.polinema.lms.core.ui.theme.PolinemaSemanticColors
import id.polinema.lms.core.ui.theme.PolinemaTheme

@Composable
fun GradesScreen(
    viewModel: GradesViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors

    LaunchedEffect(Unit) {
        viewModel.loadOverview()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        Surface(color = colors.ground) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        if (state.selectedCourseReport != null) viewModel.closeCourseReport() else onBack()
                    },
                    modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                }
                Text(
                    text = state.selectedCourseReport?.courseTitle ?: "Nilai",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }

        state.selectedCourseReport?.let { report ->
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.primarySoftBg,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Total Nilai", style = MaterialTheme.typography.titleSmall, color = colors.primarySoftFg)
                            Text(
                                text = "${report.totalGrade} (${report.totalPercentage})",
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = colors.primarySoftFg,
                            )
                        }
                    }
                }

                errorItem(state.errorMessage, colors)

                items(report.items, key = { it.id }) { item ->
                    Surface(
                        shape = CardShape,
                        color = colors.surfaceCard,
            modifier = Modifier.warmShadow(),
        ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                GradeValue(item.grade)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Bobot ${item.weight} · Rentang ${item.range} · Persen ${item.percentage}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = colors.textSecondary,
                            )
                            val fb = remember(item.feedbackHtml) { MoodleUrlSecurity.htmlToReadableText(item.feedbackHtml) }
                            if (fb.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(fb, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                    }
                }
            }
            return@Column
        }

        val displayed = if (state.activeOnly && state.overview.any { it.isActiveSemester }) {
            state.overview.filter { it.isActiveSemester }
        } else {
            state.overview
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.activeOnly,
                        onClick = { if (!state.activeOnly) viewModel.toggleActiveOnly() },
                        label = { Text("Semester Aktif") },
                    )
                    FilterChip(
                        selected = !state.activeOnly,
                        onClick = { if (state.activeOnly) viewModel.toggleActiveOnly() },
                        label = { Text("Semua Semester") },
                    )
                }
            }

            errorItem(state.errorMessage, colors)

            items(displayed, key = { it.courseId }) { row ->
                Surface(
                    shape = CardShape,
                    color = colors.surfaceCard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clickable { viewModel.openCourseReport(row.courseId) }.warmShadow(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CourseMonogram(row.courseTitle, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = row.courseTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        GradeValue(row.grade)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.errorItem(message: String?, colors: PolinemaSemanticColors) {
    if (message == null) return
    item {
        Surface(shape = RoundedCornerShape(16.dp), color = colors.dangerBg) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.dangerFg,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
        }
    }
}

/** Nilai ditampilkan netral & tabular; nilai kosong ("-") tampil redup, bukan biru aksi. */
@Composable
private fun GradeValue(raw: String) {
    val colors = PolinemaTheme.colors
    val empty = raw.isBlank() || raw.trim() == "-"
    Text(
        text = if (empty) "Belum ada nilai" else raw,
        style = (if (empty) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleMedium)
            .copy(fontFeatureSettings = TABULAR),
        color = if (empty) colors.textSecondary else colors.textPrimary,
    )
}
