package id.polinema.lms.feature.assignment

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UrgencyLevel
import id.polinema.lms.core.scraper.MoodleUrlSecurity
import id.polinema.lms.PolinemaLmsApp
import id.polinema.lms.core.ui.components.RichHtmlView
import id.polinema.lms.core.viewer.ViewerTarget
import id.polinema.lms.core.ui.components.StatusPill
import id.polinema.lms.core.ui.theme.PolinemaTheme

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        Surface(color = colors.surfaceCard) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(48.dp, 48.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                }
                Text(
                    text = state.detail?.courseTitle ?: "Detail Tugas",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                state.detail?.let { detail ->
                    IconButton(
                        onClick = {
                            val url = viewModel.ssoUrlFor(detail.moodleUrl)
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }.onFailure {
                                viewModel.showError("Tidak ada browser untuk membuka Moodle.")
                            }
                        },
                        modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = "Buka di Moodle")
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)

        if (state.isLoading || state.isSubmitting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }

        val detail = state.detail
        if (detail == null) {
            if (!state.isLoading && state.feedbackBanner != null) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = colors.dangerBg) {
                        Text(
                            text = state.feedbackBanner.orEmpty(),
                            color = colors.dangerFg,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                        )
                    }
                }
            }
            return@Column
        }

        val countdown = DateUtils.formatCountdownLabel(detail.dueEpochMs)
        val deadlineLabel = DateUtils.formatDeadlineDayAndClock(detail.dueEpochMs)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Deadline & Status ALWAYS visible above the fold
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surfaceCard,
                border = BorderStroke(1.dp, colors.hairline),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = detail.title,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        StatusPill(
                            status = detail.status,
                            urgency = countdown.urgency,
                            relativeCountdown = countdown.relativeLabel,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val dueColor = when {
                        detail.status == TaskStatus.SUBMITTED -> colors.textSecondary
                        countdown.urgency == UrgencyLevel.OVERDUE || countdown.urgency == UrgencyLevel.CRITICAL -> colors.dangerFg
                        detail.status == TaskStatus.DRAFT || countdown.urgency == UrgencyLevel.WARNING -> colors.draftAmberFg
                        else -> colors.textSecondary
                    }
                    Text(
                        text = "Batas waktu: ${detail.dueDateRaw ?: deadlineLabel}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = dueColor,
                    )
                    Text(
                        text = "${detail.submissionStatusLabel} · ${detail.gradingStatusLabel}",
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
                    shape = RoundedCornerShape(10.dp),
                    color = if (state.isError) colors.dangerBg else if (detail.status == TaskStatus.DRAFT) colors.draftAmberBg else colors.submittedGreenBg,
                ) {
                    Text(
                        text = state.feedbackBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.isError) colors.dangerFg else if (detail.status == TaskStatus.DRAFT) colors.draftAmberFg else colors.submittedGreenFg,
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }
            }

            if (!detail.gradeValue.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.hairline),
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
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.hairline),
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
                                    .clickable { viewModel.downloadAttachment(context, att) }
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
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.hairline),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hasil Pengumpulan Anda", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        detail.submittedOnlineTextHtml?.takeIf { it.isNotBlank() }?.let { html ->
                            RichHtmlView(html = html, imageLoader = imageLoader, onOpenLink = openLink)
                        }
                        detail.submittedFiles.forEach { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable { viewModel.downloadAttachment(context, file) }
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

            if (detail.editConfig.canEdit) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceCard,
                    border = BorderStroke(1.dp, colors.hairline),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Pengumpulan Tugas", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)

                        if (detail.editConfig.allowOnlineText) {
                            OutlinedTextField(
                                value = state.onlineTextPlain,
                                onValueChange = viewModel::updateOnlineText,
                                label = { Text("Teks Jawaban (Online Text)") },
                                minLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                                supportingText = {
                                    Text("Format: **tebal**, *miring*, - butir, 1. nomor, [teks](https://tautan)")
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
                                text = "Maks ${detail.editConfig.maxFiles} file · maks ${SubmissionValidator.formatSizeLimit(detail.editConfig.maxBytes)} per file",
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
                                            text = "${file.name} (${(file.bytes.size / 1024).coerceAtLeast(1)} KB)" +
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
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(Icons.Outlined.AttachFile, contentDescription = null)
                                Text(" Pilih Berkas dari HP")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { viewModel.saveDraft() },
                                enabled = !state.isSubmitting,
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
                                    enabled = !state.isSubmitting,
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

    if (state.groupOverwriteDialogVisible) {
        val team = state.detail?.teamName?.let { "Kelompok $it" } ?: "Kelompok Anda"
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
                TextButton(onClick = { viewModel.saveDraft(confirmedGroupOverwrite = true) }) {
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
            text = { Text("Setelah dikirim final, Anda mungkin tidak dapat mengubah berkas pengumpulan lagi.") },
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
