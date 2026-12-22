package id.polinema.lms.feature.assignment

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.polinema.lms.PolinemaLmsApp
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.formatSizeLimit
import id.polinema.lms.core.model.AssignmentDetail
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UrgencyLevel
import id.polinema.lms.core.scraper.MoodleUrlSecurity
import id.polinema.lms.core.ui.components.BackTopBar
import id.polinema.lms.core.ui.components.CardShape
import id.polinema.lms.core.ui.components.CourseTag
import id.polinema.lms.core.ui.components.LiveCountdown
import id.polinema.lms.core.ui.components.RichHtmlView
import id.polinema.lms.core.ui.components.StatusPill
import id.polinema.lms.core.ui.components.SyncErrorCard
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.rememberLiveNow
import id.polinema.lms.core.ui.components.sharedTaskBounds
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.core.viewer.ViewerTarget
import id.polinema.lms.feature.viewer.DownloadBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignmentDetailScreen(
    cmid: String,
    viewModel: AssignmentViewModel,
    onBack: () -> Unit,
    onOpenViewer: (ViewerTarget) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val imageLoader = remember { (context.applicationContext as? PolinemaLmsApp)?.container?.imageLoader }
    val openLink: (String) -> Unit = { url ->
        val target = if (MoodleUrlSecurity.safeResolveMoodleUrl(url).isNotBlank()) viewModel.ssoUrlFor(url) else url
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target))) }
    }
    val openInMoodle: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(viewModel.ssoUrlFor(url)))) }
            .onFailure { viewModel.showError("Tidak ada browser untuk membuka Moodle.") }
    }
    val haptics = rememberHaptics()
    LaunchedEffect(state.feedbackBanner, state.isError) {
        if (state.feedbackBanner != null && state.detail != null) {
            if (state.isError) haptics.reject() else haptics.confirm()
        }
    }
    LaunchedEffect(state.viewerTarget) {
        state.viewerTarget?.let {
            onOpenViewer(it)
            viewModel.consumeViewerTarget()
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addFilesFromUris(context, uris)
        }
    }

    LaunchedEffect(cmid) {
        viewModel.load(cmid)
    }

    var leaveDialogVisible by remember { mutableStateOf(false) }
    // Unggahan yang sedang berjalan tetap selesai walau halaman ditinggalkan.
    val askBeforeLeaving = state.cmid == cmid && state.hasUnsavedChanges && !state.isSubmitting
    val leave = { if (askBeforeLeaving) leaveDialogVisible = true else onBack() }
    BackHandler(enabled = askBeforeLeaving) { leaveDialogVisible = true }
    if (leaveDialogVisible) {
        AlertDialog(
            onDismissRequest = { leaveDialogVisible = false },
            title = { Text("Tinggalkan halaman ini?") },
            text = { Text("Perubahan pada pengumpulan belum disimpan ke Moodle dan akan dibuang.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        leaveDialogVisible = false
                        viewModel.discardChanges()
                        onBack()
                    },
                ) { Text("Buang perubahan", color = colors.dangerFg) }
            },
            dismissButton = { TextButton(onClick = { leaveDialogVisible = false }) { Text("Tetap di sini") } },
        )
    }

    // Tombol simpan ada di bawah, pesan hasilnya di atas: bawa pengguna ke pesannya.
    val scrollState = rememberScrollState()
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(state.feedbackBanner, state.isError) {
        val isPickerInfo = !state.isError && state.pendingFiles.isNotEmpty()
        if (state.feedbackBanner == null || state.detail == null || isPickerInfo) return@LaunchedEffect
        if (reducedMotion) scrollState.scrollTo(0) else scrollState.animateScrollTo(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground)
            .imePadding(),
    ) {
        BackTopBar(title = "Detail tugas", onBack = leave) {
            state.detail?.let { detail ->
                IconButton(onClick = { openInMoodle(detail.moodleUrl) }, modifier = Modifier.defaultMinSize(48.dp, 48.dp)) {
                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = "Buka di Moodle")
                }
            }
        }

        if (state.isLoading || state.isSubmitting || state.isReadingFiles) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }

        val download by viewModel.files.state.collectAsState()
        DownloadBar(download, onCancel = viewModel.files::cancel)

        val detail = state.detail
        if (detail == null) {
            if (!state.isLoading && state.feedbackBanner != null) {
                Box(Modifier.padding(16.dp)) { SyncErrorCard(state.feedbackBanner.orEmpty(), onRetry = viewModel::retry) }
            }
            return@Column
        }

        val countdown = DateUtils.formatCountdownLabel(detail.dueEpochMs)
        val deadlineLabel = DateUtils.formatDeadlineDayAndClock(detail.dueEpochMs)

        PullToRefreshBox(
            // Bilah di atas sudah menunjukkan pemuatan; isian yang belum disimpan tetap ada.
            isRefreshing = false,
            onRefresh = viewModel::retry,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Deadline & status selalu terlihat di atas lipatan; kartu ini berbagi batas dengan kartu asal.
                val liveNow by rememberLiveNow(detail.dueEpochMs)
                val liveCountdown = DateUtils.formatCountdownLabel(detail.dueEpochMs, liveNow)
                val live = detail.dueEpochMs?.takeIf { it > liveNow }
                Surface(
                    shape = CardShape,
                    color = colors.surfaceCard,
                    modifier = Modifier.fillMaxWidth().sharedTaskBounds(cmid).warmShadow(),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CourseTag(detail.courseTitle, showName = true, modifier = Modifier.weight(1f).padding(end = 8.dp))
                            StatusPill(
                                status = detail.status,
                                urgency = liveCountdown.urgency,
                                relativeCountdown = liveCountdown.relativeLabel,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = detail.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(10.dp))
                        val dueColor = when {
                            detail.status == TaskStatus.SUBMITTED -> colors.textSecondary
                            liveCountdown.urgency == UrgencyLevel.OVERDUE || liveCountdown.urgency == UrgencyLevel.CRITICAL -> colors.dangerFg
                            detail.status == TaskStatus.DRAFT || liveCountdown.urgency == UrgencyLevel.WARNING -> colors.draftAmberFg
                            else -> colors.primaryBlue
                        }
                        if (live != null && detail.status != TaskStatus.SUBMITTED) {
                            LiveCountdown(detail.dueEpochMs, dueColor)
                        }
                        Text(
                            text = DateUtils.unreadableDeadline(detail.dueDateRaw, detail.dueEpochMs)
                                ?.let { "Tutup $it. Pengingat tidak aktif karena tanggalnya tidak bisa dibaca." }
                                ?: "Tutup ${detail.dueDateRaw?.let { DateUtils.formatDeadlineDayAndClock(detail.dueEpochMs, liveNow) } ?: deadlineLabel}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR),
                            fontWeight = FontWeight.SemiBold,
                            color = if (live != null) colors.textSecondary else dueColor,
                        )
                        submissionWindowNote(detail, liveNow)?.let { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                                color = colors.textSecondary,
                            )
                        }
                        Text(
                            text = "${localizeMoodleStatus(detail.submissionStatusLabel)} · ${localizeMoodleStatus(detail.gradingStatusLabel)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        if (detail.isGroupAssignment) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = buildString {
                                    append("Tugas Kelompok")
                                    detail.teamName?.let { append(" (").append(it).append(")") }
                                    append(": pengumpulan berlaku untuk satu kelompok.")
                                    if (detail.hasExistingTeamSubmission) append(" Kelompok sudah memiliki pengumpulan.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.draftAmberFg,
                            )
                            if (detail.teamMembersPendingSubmit.isNotEmpty()) {
                                Text(
                                    text = "Menunggu konfirmasi: ${detail.teamMembersPendingSubmit.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )
                            }
                        }
                    }
                }

                if (state.feedbackBanner != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (state.isError) colors.dangerBg else if (detail.status == TaskStatus.DRAFT) colors.draftAmberBg else colors.submittedGreenBg,
                    ) {
                        Text(
                            text = state.feedbackBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.isError) colors.dangerFg else if (detail.status == TaskStatus.DRAFT) colors.draftAmberFg else colors.submittedGreenFg,
                            modifier = Modifier.fillMaxWidth().padding(12.dp).semantics { liveRegion = if (state.isError) LiveRegionMode.Assertive else LiveRegionMode.Polite },
                        )
                    }
                }

                if (!detail.gradeValue.isNullOrBlank()) {
                    Surface(
                        shape = CardShape,
                        color = colors.surfaceCard,
                    modifier = Modifier.fillMaxWidth().warmShadow(),
                ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Nilai: ${detail.gradeValue}", style = MaterialTheme.typography.titleSmall, color = colors.submittedGreenFg)
                            detail.feedbackHtml?.takeIf { it.isNotBlank() }?.let { fb ->
                                Spacer(Modifier.height(4.dp))
                                RichHtmlView(html = fb, imageLoader = imageLoader, onOpenLink = openLink)
                            }
                        }
                    }
                }

                if (detail.instructionsHtml.isNotBlank() || detail.attachments.isNotEmpty()) {
                    Surface(
                        shape = CardShape,
                        color = colors.surfaceCard,
                    modifier = Modifier.fillMaxWidth().warmShadow(),
                ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Instruksi Tugas", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            if (detail.instructionsHtml.isNotBlank()) {
                                RichHtmlView(html = detail.instructionsHtml, imageLoader = imageLoader, onOpenLink = openLink)
                            }
                            detail.attachments.forEach { att ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable { viewModel.files.open(context, att.name, att.url, att.mimeType) }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = colors.primaryBlue)
                                    Text(att.name, style = MaterialTheme.typography.bodyMedium, color = colors.primaryBlue)
                                }
                            }
                        }
                    }
                }

                if (!detail.submittedOnlineTextHtml.isNullOrBlank() || detail.submittedFiles.isNotEmpty() || detail.comments.isNotEmpty()) {
                    Surface(
                        shape = CardShape,
                        color = colors.surfaceCard,
                    modifier = Modifier.fillMaxWidth().warmShadow(),
                ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Hasil pengumpulanmu", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            detail.submittedOnlineTextHtml?.takeIf { it.isNotBlank() }?.let { html ->
                                RichHtmlView(html = html, imageLoader = imageLoader, onOpenLink = openLink)
                            }
                            detail.submittedFiles.forEach { file ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable { viewModel.files.open(context, file.name, file.url, file.mimeType) }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = colors.primaryBlue)
                                    Text(file.name, style = MaterialTheme.typography.bodyMedium, color = colors.primaryBlue)
                                }
                            }
                            if (detail.comments.isNotEmpty()) {
                                HorizontalDivider(thickness = 1.dp, color = colors.surfaceSubtle)
                                detail.comments.forEach { c ->
                                    Text("${c.author} (${c.time}): ${c.content}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                }
                            }
                        }
                    }
                }

                if (state.form != SubmissionFormState.READY) {
                    SubmissionFormPlaceholder(loading = state.form == SubmissionFormState.LOADING, onRetry = viewModel::retry)
                }

                val hasSubmissionInput = state.form == SubmissionFormState.READY &&
                    (detail.editConfig.allowOnlineText || detail.editConfig.allowFileUpload)
                if (state.form == SubmissionFormState.READY && detail.editConfig.canEdit && !hasSubmissionInput) {
                    Surface(shape = CardShape, color = colors.surfaceCard, modifier = Modifier.fillMaxWidth().warmShadow()) {
                        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                            Text("Kumpulkan lewat Moodle", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Form pengumpulan tugas ini belum bisa dibaca aplikasi (mis. kuis atau jenis pengumpulan khusus). Buka di Moodle untuk mengumpulkan; statusnya akan tersinkron di sini.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                            Spacer(Modifier.height(14.dp))
                            Button(
                                onClick = { openInMoodle(detail.moodleUrl) },
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryBlue, contentColor = colors.onPrimaryBlue),
                            ) { Text("Buka di Moodle", style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                }

                if (detail.editConfig.canEdit && hasSubmissionInput) {
                    Surface(
                        shape = CardShape,
                        color = colors.surfaceCard,
                    modifier = Modifier.fillMaxWidth().warmShadow(),
                ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Pengumpulan Tugas", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)

                            if (detail.editConfig.allowOnlineText) {
                                OutlinedTextField(
                                    value = state.onlineTextPlain,
                                    onValueChange = viewModel::updateOnlineText,
                                    label = { Text("Teks Jawaban (Online Text)") },
                                    minLines = 4,
                                    enabled = !state.isSubmitting,
                                    modifier = Modifier.fillMaxWidth(),
                                    supportingText = {
                                        Text("Format: **tebal**, *miring*, - butir, 1. nomor, [teks](https://tautan). Untuk kode program, tulis ``` di baris sebelum dan sesudah kodenya.")
                                    },
                                )
                                if (state.richTextLossWarning && state.onlineTextEdited) {
                                    Text(
                                        text = "Draft ini dibuat di web dan memuat tabel/gambar. Mengedit di sini akan menyimpannya sebagai teks berformat sederhana.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.draftAmberFg,
                                    )
                                }
                            }

                            if (detail.editConfig.allowFileUpload) {
                                Text(
                                    text = "Maks ${detail.editConfig.maxFiles} file · maks ${formatSizeLimit(detail.editConfig.maxBytes)} per file",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )

                                detail.editConfig.existingFiles.forEach { existing ->
                                    val markedRemoved = state.removedFileNames.contains(existing.name)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (markedRemoved) "${existing.name} (akan dihapus)" else existing.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (markedRemoved) colors.dangerFg else colors.textPrimary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = { viewModel.toggleRemoveExistingFile(existing.name) }) {
                                            Text(if (markedRemoved) "Batal" else "Hapus")
                                        }
                                    }
                                }

                                state.pendingFiles.forEach { file ->
                                    val replacing = SubmissionValidator.replacesExisting(file.name, detail.editConfig.existingFiles)
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "${file.name} (${(file.source.size / 1024).coerceAtLeast(1)} KB)" +
                                                    if (replacing) " · mengganti berkas lama" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.primaryBlue,
                                                modifier = Modifier.weight(1f),
                                            )
                                            IconButton(
                                                onClick = { viewModel.removePendingFile(file.name) },
                                                enabled = !state.isSubmitting,
                                            ) {
                                                Icon(Icons.Outlined.Delete, contentDescription = "Hapus file")
                                            }
                                        }
                                        state.uploadProgress[file.name]?.let { fraction ->
                                            LinearProgressIndicator(
                                                progress = { fraction },
                                                modifier = Modifier.fillMaxWidth(),
                                                color = colors.primaryBlue,
                                            )
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                    enabled = !state.isSubmitting && !state.isReadingFiles,
                                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Icon(Icons.Outlined.AttachFile, contentDescription = null)
                                    Text(if (state.isReadingFiles) " Membaca berkas…" else " Pilih Berkas dari HP")
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { viewModel.saveDraft() },
                                    enabled = !state.isSubmitting && !state.isReadingFiles,
                                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text(
                                        when {
                                            detail.needsFinalConfirm -> "Simpan Draft"
                                            detail.editConfig.existingFiles.isEmpty() -> "Simpan Pengumpulan"
                                            else -> "Simpan Perubahan"
                                        },
                                    )
                                }

                                if (detail.needsFinalConfirm) {
                                    Button(
                                        onClick = viewModel::requestConfirmFinal,
                                        enabled = !state.isSubmitting && !state.isReadingFiles,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.primaryBlue,
                                            contentColor = colors.onPrimaryBlue,
                                        ),
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                    ) {
                                        Text("Kirim Final")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.groupOverwriteDialogVisible) {
        val team = state.detail?.teamName?.let { "Kelompok $it" } ?: "Kelompokmu"
        AlertDialog(
            onDismissRequest = viewModel::dismissGroupOverwriteDialog,
            title = { Text("Timpa Pengumpulan Kelompok?") },
            text = {
                Text(
                    "$team sudah memiliki pengumpulan (mungkin diunggah anggota lain). " +
                        "Menyimpan akan mengganti pengumpulan bersama untuk semua anggota kelompok.",
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.saveDraft(confirmedGroupOverwrite = true, thenConfirmFinal = state.finalAfterSave) }) {
                    Text("Ya, Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissGroupOverwriteDialog) { Text("Batal") }
            },
        )
    }

    if (state.confirmFinalDialogVisible) {
        AlertDialog(
            onDismissRequest = viewModel::dismissConfirmDialogs,
            title = { Text("Kirim Tugas Secara Final?") },
            text = { Text("Setelah dikirim final, kamu mungkin tidak dapat mengubah berkas pengumpulan lagi.") },
            confirmButton = {
                TextButton(onClick = { viewModel.submitFinal(acceptStatement = false) }) {
                    Text("Ya, Kirim Final")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissConfirmDialogs) { Text("Batal") }
            },
        )
    }

    state.statementDialogText?.let { stmt ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConfirmDialogs,
            title = { Text("Pernyataan Keaslian Tugas") },
            text = { Text(stmt) },
            confirmButton = {
                TextButton(onClick = { viewModel.submitFinal(acceptStatement = true) }) {
                    Text("Setuju & Kirim Final")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissConfirmDialogs) { Text("Batal") }
            },
        )
    }
}

/** Pengganti form selama belum ada data terbaru dari Moodle (yang tampil di atas bisa dari cache). */
@Composable
private fun SubmissionFormPlaceholder(loading: Boolean, onRetry: () -> Unit) {
    val colors = PolinemaTheme.colors
    Surface(shape = CardShape, color = colors.surfaceCard, modifier = Modifier.fillMaxWidth().warmShadow()) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text("Pengumpulan Tugas", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                if (loading) "Memuat form pengumpulan…" else "Form pengumpulan belum bisa dimuat. Periksa koneksi lalu coba lagi.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
            if (!loading) TextButton(onClick = onRetry) { Text("Coba lagi") }
        }
    }
}

/** Label status bawaan Moodle (EN) → Bahasa Indonesia yang ramah. */
internal fun localizeMoodleStatus(label: String): String {
    val l = label.trim().lowercase()
    return when {
        l.isBlank() -> label
        l == "no attempt" || l.contains("no submission") -> "Belum ada pengumpulan"
        l.contains("draft") -> "Draft, belum dikirim final"
        l.contains("submitted for grading") -> "Sudah dikirim untuk dinilai"
        l == "not graded" -> "Belum dinilai"
        l == "graded" -> "Sudah dinilai"
        l.contains("new attempt") -> "Percobaan baru"
        else -> label
    }
}

/** Tanggal buka dan batas akhir yang tidak terlihat dari batas waktu saja, atau null bila tidak ada. */
internal fun submissionWindowNote(detail: AssignmentDetail, nowMs: Long): String? {
    val opens = detail.opensEpochMs
    val cutoff = detail.cutoffEpochMs
    val due = detail.dueEpochMs
    return when {
        opens != null && opens > nowMs -> "Pengumpulan dibuka ${DateUtils.formatDeadlineDayAndClock(opens, nowMs)}"
        cutoff == null -> null
        cutoff <= nowMs -> "Pengumpulan sudah ditutup ${DateUtils.formatDeadlineDayAndClock(cutoff, nowMs)}"
        due != null && cutoff <= due -> "Tidak menerima pengumpulan terlambat"
        else -> "Terlambat masih diterima sampai ${DateUtils.formatDeadlineDayAndClock(cutoff, nowMs)}"
    }
}
