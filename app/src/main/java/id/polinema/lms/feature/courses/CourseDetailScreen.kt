package id.polinema.lms.feature.courses

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.PolinemaLmsApp
import id.polinema.lms.core.model.ActivityType
import id.polinema.lms.core.model.CourseActivity
import id.polinema.lms.core.model.hasVisibleContent
import id.polinema.lms.core.scraper.MoodleUrlSecurity
import id.polinema.lms.core.ui.components.BackTopBar
import id.polinema.lms.core.ui.components.CardShape
import id.polinema.lms.core.ui.components.EmptyState
import id.polinema.lms.core.ui.components.RichHtmlView
import id.polinema.lms.core.ui.components.StatusBadgeRaw
import id.polinema.lms.core.ui.components.SyncErrorCard
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.viewer.ViewerTarget
import id.polinema.lms.feature.viewer.DownloadBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailScreen(
    courseId: String,
    viewModel: CoursesViewModel,
    onBack: () -> Unit,
    onOpenAssignment: (String) -> Unit,
    onOpenViewer: (ViewerTarget) -> Unit = {},
) {
    val state by viewModel.detailState.collectAsState()
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val imageLoader = remember { (context.applicationContext as? PolinemaLmsApp)?.container?.imageLoader }
    val openLink: (String) -> Unit = { url ->
        val target = if (MoodleUrlSecurity.safeResolveMoodleUrl(url).isNotBlank()) viewModel.ssoUrlFor(url) else url
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
    }
    LaunchedEffect(state.viewerTarget) {
        state.viewerTarget?.let {
            onOpenViewer(it)
            viewModel.consumeViewerTarget()
        }
    }

    LaunchedEffect(courseId) {
        viewModel.loadCourseDetail(courseId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        Surface(color = colors.ground) {
            Column {
                BackTopBar(title = state.courseTitle, onBack = onBack, maxLines = 2)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = state.tasksOnly,
                        onClick = viewModel::toggleTasksOnly,
                        label = { Text("Tugas saja") },
                    )
                    if (!state.showNoTasks) {
                        TextButton(onClick = viewModel::expandOrCollapseAll) {
                            val allOpen = state.expandedIds.size == state.meetings.size && state.meetings.isNotEmpty()
                            Text(if (allOpen) "Tutup Semua" else "Buka Semua")
                        }
                    }
                }
            }
        }

        val download by viewModel.files.state.collectAsState()
        DownloadBar(download, onCancel = viewModel.files::cancel)
        if (download == null && (state.isLoading || state.busyLabel != null)) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
            state.busyLabel?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }

        state.notice?.let { message ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.dangerBg,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.dangerFg,
                        modifier = Modifier.weight(1f).padding(vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    TextButton(onClick = viewModel::dismissNotice, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Text("Tutup", color = colors.dangerFg)
                    }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = false,
            onRefresh = { viewModel.loadCourseDetail(courseId, force = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (state.errorMessage != null) {
                    item {
                        SyncErrorCard(state.errorMessage.orEmpty(), onRetry = { viewModel.loadCourseDetail(courseId, force = true) })
                    }
                }

                if (state.showNoTasks) {
                    item(key = "noTasks") {
                        Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                            EmptyState(
                                icon = Icons.Outlined.TaskAlt,
                                title = "Tidak ada tugas",
                                body = "Belum ada tugas di mata kuliah ini. Materinya tetap bisa dilihat di semua pertemuan.",
                                actionLabel = "Tampilkan semua pertemuan",
                                onAction = viewModel::toggleTasksOnly,
                            )
                        }
                    }
                }

                items(state.visibleMeetings, key = { it.id }) { meeting ->
                    val filteredActivities = if (state.tasksOnly) {
                        meeting.activities.filter { it.type == ActivityType.ASSIGN }
                    } else {
                        meeting.activities
                    }

                    val isExpanded = state.expandedIds.contains(meeting.id)
                    Surface(
                        shape = CardShape,
                        color = colors.surfaceCard,
                        modifier = Modifier.fillMaxWidth().warmShadow(),
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .clickable { viewModel.toggleMeeting(meeting.id) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = meeting.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.textPrimary,
                                    )
                                    if (!meeting.topic.isNullOrBlank() && meeting.topic.any { it.isLetterOrDigit() }) {
                                        Text(
                                            text = meeting.topic,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (isExpanded) "Tutup pertemuan" else "Buka pertemuan",
                                    tint = colors.textSecondary,
                                )
                            }

                            if (isExpanded) {
                                HorizontalDivider(thickness = 1.dp, color = colors.surfaceSubtle)
                                val hasSummary = !state.tasksOnly && meeting.hasVisibleSummary
                                if (hasSummary) {
                                    RichHtmlView(
                                        html = meeting.summaryHtml,
                                        imageLoader = imageLoader,
                                        onOpenLink = openLink,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                    if (filteredActivities.isNotEmpty()) HorizontalDivider(thickness = 1.dp, color = colors.surfaceSubtle)
                                }
                                if (filteredActivities.isEmpty()) {
                                    if (!hasSummary) {
                                        Text(
                                            text = "Belum ada materi atau aktivitas di pertemuan ini.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary,
                                            modifier = Modifier.padding(14.dp),
                                        )
                                    }
                                } else {
                                    filteredActivities.forEachIndexed { idx, activity ->
                                        ActivityItemRow(
                                            activity = activity,
                                            description = {
                                                activity.descriptionHtml?.takeIf(::hasVisibleContent)?.let { html ->
                                                    RichHtmlView(html = html, imageLoader = imageLoader, onOpenLink = openLink)
                                                }
                                            },
                                            onClick = {
                                                when (activity.type) {
                                                    ActivityType.ASSIGN -> activity.cmid?.let(onOpenAssignment)
                                                    ActivityType.PAGE -> activity.cmid?.let(viewModel::openPage)
                                                    ActivityType.FOLDER -> activity.cmid?.let(viewModel::openFolder)
                                                    ActivityType.RESOURCE -> {
                                                        if (activity.url.isNotBlank()) {
                                                            viewModel.openFile(context, activity.title, activity.url)
                                                        }
                                                    }
                                                    else -> {
                                                        if (activity.url.isNotBlank()) {
                                                            val target = viewModel.ssoUrlFor(activity.url)
                                                            runCatching {
                                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
                                                            }.onFailure {
                                                                viewModel.showNotice("Tidak ada browser untuk membuka tautan Moodle.")
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                        )
                                        if (idx < filteredActivities.lastIndex) {
                                            HorizontalDivider(thickness = 1.dp, color = colors.surfaceSubtle)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.pagePreview?.let { page ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPreview,
            title = { Text(page.title) },
            text = {
                if (page.contentHtml.isBlank()) {
                    Text("Halaman kosong.")
                } else {
                    RichHtmlView(
                        html = page.contentHtml,
                        imageLoader = imageLoader,
                        onOpenLink = openLink,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissPreview) { Text("Tutup") }
            },
        )
    }

    state.folderPreview?.let { folder ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPreview,
            title = { Text(folder.title) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    if (folder.files.isEmpty()) {
                        Text("Folder ini kosong.")
                    } else {
                        folder.files.forEach { file ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.surfaceSubtle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable {
                                        viewModel.openFile(context, file.name, file.url)
                                    },
                            ) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.primaryBlue,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissPreview) { Text("Tutup") }
            },
        )
    }
}

@Composable
private fun ActivityItemRow(
    activity: CourseActivity,
    description: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    if (activity.isLabel) {
        // Label Moodle hanyalah teks dari dosen: tidak punya halaman, jadi tidak bisa ditekan.
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) { description() }
        return
    }
    val badgeLabel = when (activity.type) {
        ActivityType.ASSIGN -> "TUGAS"
        ActivityType.RESOURCE -> "FILE"
        ActivityType.PAGE -> "HALAMAN"
        ActivityType.FOLDER -> "FOLDER"
        ActivityType.URL -> "TAUTAN"
        ActivityType.QUIZ -> "UJIAN (SSO)"
        ActivityType.FORUM -> "FORUM"
        ActivityType.OTHER -> "INFO"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(enabled = !activity.isRestricted, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusBadgeRaw(
            text = badgeLabel,
            bg = if (activity.type == ActivityType.ASSIGN) colors.primarySoftBg else colors.surfaceSubtle,
            fg = if (activity.type == ActivityType.ASSIGN) colors.primarySoftFg else colors.textSecondary,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = activity.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (activity.isRestricted) colors.textSecondary else colors.textPrimary,
            )
            if (!activity.restrictionText.isNullOrBlank()) {
                Text(
                    text = activity.restrictionText,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.draftAmberFg,
                )
            }
            description()
        }
    }
}
