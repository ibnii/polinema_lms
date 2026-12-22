package id.polinema.lms.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UrgencyLevel
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import kotlinx.coroutines.delay

// ------------------------------------------------------------------------------- waktu hidup

/**
 * "Sekarang" yang berdetak tepat saat sisa menitnya berganti. [seconds] hanya untuk hitung mundur
 * besar yang menampilkan detik; daftar cukup per menit supaya tidak menggambar ulang tiap detik.
 */
@Composable
fun rememberLiveNow(deadlineMs: Long?, seconds: Boolean = false): State<Long> =
    produceState(System.currentTimeMillis(), deadlineMs, seconds) {
        while (true) {
            val now = System.currentTimeMillis()
            value = now
            delay(nextTickDelay(deadlineMs, now, seconds))
        }
    }

internal fun nextTickDelay(deadlineMs: Long?, nowMs: Long, seconds: Boolean): Long {
    val remaining = (deadlineMs ?: return 60_000L - nowMs % 60_000L) - nowMs
    if (seconds && remaining in 0..SECONDS_WINDOW_MS) return 1_000L - nowMs % 1_000L
    return Math.floorMod(remaining, 60_000L) + 1L
}

private const val SECONDS_WINDOW_MS = 48L * 3_600_000

/** "29:45:12" bila < 48 jam (detik berdetak), "3 hari 5 jam" bila lebih; null bila lewat/tanpa deadline. */
fun formatLiveCountdown(deadlineMs: Long?, nowMs: Long): String? {
    if (deadlineMs == null) return null
    val diff = deadlineMs - nowMs
    if (diff <= 0) return null
    val totalSec = diff / 1_000
    val h = totalSec / 3_600
    val m = (totalSec % 3_600) / 60
    val s = totalSec % 60
    return if (h < 48) {
        "%02d:%02d:%02d".format(h, m, s)
    } else {
        val d = h / 24
        val rh = h % 24
        if (rh == 0L) "$d hari" else "$d hari $rh jam"
    }
}

// ----------------------------------------------------------------------------- kartu terdekat

private const val WINDOW_MS = 7L * 24 * 3_600_000

/**
 * Signature move: kartu "Paling dekat" dengan countdown hidup. Digit tabular berdetak, bar sisa
 * waktu menyusut, warna bergeser biru → amber (< 24 jam) → merah (< 3 jam), dan HP bergetar
 * halus saat ambang terlewati selama kartu terlihat.
 */
@Composable
fun NextUpCard(
    task: TaskEntity,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()
    val now by rememberLiveNow(task.deadlineEpochMs, seconds = true)
    val countdown = DateUtils.formatCountdownLabel(task.deadlineEpochMs, now)
    val live = formatLiveCountdown(task.deadlineEpochMs, now)
    val remaining = (task.deadlineEpochMs ?: now) - now
    val fraction = (remaining.toFloat() / WINDOW_MS).coerceIn(0.02f, 1f)
    val reduced = LocalReducedMotion.current

    val tone by animateColorAsState(
        targetValue = when (countdown.urgency) {
            UrgencyLevel.CRITICAL, UrgencyLevel.OVERDUE -> colors.dangerFg
            UrgencyLevel.WARNING -> colors.draftAmberFg
            else -> colors.primaryBlue
        },
        animationSpec = tween(if (reduced) 0 else PolinemaMotion.LONG),
        label = "tone",
    )
    val bar by animateFloatAsState(fraction, tween(if (reduced) 0 else PolinemaMotion.LONG), label = "bar")

    var lastUrgency by remember(task.cmid) { mutableStateOf<UrgencyLevel?>(null) }
    LaunchedEffect(countdown.urgency) {
        val prev = lastUrgency
        lastUrgency = countdown.urgency
        if (prev != null && prev != countdown.urgency) haptics.threshold()
    }

    WarmCard(modifier = modifier.fillMaxWidth().sharedTaskBounds(task.cmid), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CourseTag(task.courseTitle, modifier = Modifier.weight(1f))
            if (task.status == TaskStatus.DRAFT) {
                StatusPill(status = task.status, urgency = countdown.urgency, relativeCountdown = countdown.relativeLabel)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = task.title,
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = CourseFilter.cleanCourseName(task.courseTitle),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = live ?: countdown.relativeLabel,
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = TABULAR),
                color = tone,
                modifier = Modifier.semantics {
                    // Pembaca layar mendapat kalimat, bukan detik yang terus berubah.
                    this.contentDescription = "${countdown.relativeLabel}, tutup ${DateUtils.formatDeadlineDayAndClock(task.deadlineEpochMs, now)}"
                },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (live != null) "lagi" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Text(
            text = "Tutup ${DateUtils.formatDeadlineDayAndClock(task.deadlineEpochMs, now)}",
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR),
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)).background(colors.surfaceSubtle),
        ) {
            Box(Modifier.fillMaxWidth(bar).fillMaxHeight().clip(RoundedCornerShape(99.dp)).background(tone))
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                haptics.confirm()
                onOpen()
            },
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.primaryBlue, contentColor = colors.onPrimaryBlue),
        ) {
            Text(
                text = when (task.status) {
                    TaskStatus.DRAFT -> "Kirim final"
                    TaskStatus.SUBMITTED -> "Lihat pengumpulan"
                    TaskStatus.PENDING -> "Kumpulkan sekarang"
                },
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** Keadaan saat tidak ada tugas mendatang: tenang, bukan perayaan berlebihan. */
@Composable
fun AllClearNote(submittedCount: Int, modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.submittedGreenBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = colors.submittedGreenFg)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Tidak ada tenggat mendatang", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(
                if (submittedCount > 0) "$submittedCount tugas sudah terkumpul. Istirahat dulu." else "Tarik ke bawah untuk cek tugas baru dari SPADA.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

// --------------------------------------------------------------------------------- baris tugas

/**
 * Tugas sebagai baris tanpa kartu, untuk panel Beranda dan kartu mata kuliah di Tugas. Tekan = buka
 * detail, tekan-tahan = pratinjau cepat. Tidak ada gestur geser agar tidak bertabrakan dengan geser
 * antar halaman. Tugas tersembunyi tetap tampil, hanya diredupkan.
 *
 * [sharedBounds] dimatikan bila tugas yang sama sudah tampil di bagian lain layar. [showCourse]
 * dimatikan di dalam kartu mata kuliah: monogram hilang dan judul pertemuan menggantikan nama MK.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TaskRow(
    task: TaskEntity,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    isNew: Boolean = false,
    onPreview: (() -> Unit)? = null,
    onOpenInMoodle: (() -> Unit)? = null,
    isHidden: Boolean = false,
    onToggleHidden: (() -> Unit)? = null,
    sharedBounds: Boolean = true,
    showCourse: Boolean = true,
    showSubmittedPill: Boolean = true,
) {
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()
    val now by rememberLiveNow(task.deadlineEpochMs)
    val countdown = DateUtils.formatCountdownLabel(task.deadlineEpochMs, now)
    val reduced = LocalReducedMotion.current
    val dim by animateFloatAsState(
        targetValue = if (isHidden) 0.45f else 1f,
        animationSpec = if (reduced) snap() else tween(PolinemaMotion.MEDIUM),
        label = "hiddenDim",
    )
    val submitted = task.status == TaskStatus.SUBMITTED
    val deadlineColor = when {
        submitted -> colors.textSecondary
        countdown.urgency == UrgencyLevel.OVERDUE || countdown.urgency == UrgencyLevel.CRITICAL -> colors.dangerFg
        countdown.urgency == UrgencyLevel.WARNING -> colors.draftAmberFg
        else -> colors.textPrimary
    }
    val clock = task.deadlineEpochMs?.let(DateUtils::formatClockWib)
    val unreadable = DateUtils.unreadableDeadline(task.deadlineRaw, task.deadlineEpochMs)
    val day = DateUtils.formatDeadlineDayAndClock(task.deadlineEpochMs, now).removeSuffix(clock.orEmpty()).trimEnd(' ', ',', '·')
    // Sisa hari sudah terbaca dari kalender: pil hanya untuk status dan urgensi.
    val showPill = (submitted && showSubmittedPill) || task.status == TaskStatus.DRAFT || (isNew && !submitted) ||
        (!submitted && countdown.urgency != UrgencyLevel.NORMAL && countdown.urgency != UrgencyLevel.NONE)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (sharedBounds) Modifier.sharedTaskBounds(task.cmid) else Modifier)
            .combinedClickable(
                onClick = onOpen,
                onLongClickLabel = "Pratinjau cepat",
                onLongClick = onPreview?.let { p -> { haptics.longPress(); p() } },
            )
            .semantics {
                customActions = buildList {
                    onOpenInMoodle?.let { add(CustomAccessibilityAction("Buka di Moodle") { it(); true }) }
                    onPreview?.let { add(CustomAccessibilityAction("Pratinjau cepat") { it(); true }) }
                }
            }
            .defaultMinSize(minHeight = 68.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).alpha(dim), verticalAlignment = Alignment.CenterVertically) {
            // Tanpa monogram, judul tetap sejajar dengan nama MK di kepala kartu.
            if (showCourse) CourseMonogram(task.courseTitle) else Spacer(Modifier.width(44.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (showCourse) CourseFilter.cleanCourseName(task.courseTitle) else task.meetingTitle
                if (subtitle.isNotBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    unreadable ?: if (clock == null) "Tanpa batas" else day,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                    color = deadlineColor,
                    maxLines = if (unreadable != null) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                if (unreadable != null && !submitted) {
                    Text("Tanpa pengingat", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1)
                }
                if (clock != null) {
                    Text(
                        clock,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                        color = deadlineColor,
                        maxLines = 1,
                    )
                }
                if (showPill) {
                    Spacer(Modifier.height(4.dp))
                    StatusPill(status = task.status, urgency = countdown.urgency, relativeCountdown = countdown.relativeLabel, isNew = isNew)
                }
            }
        }
        if (onToggleHidden != null) {
            IconButton(onClick = { haptics.confirm(); onToggleHidden() }, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                    contentDescription = if (isHidden) "Tampilkan lagi tugas ini" else "Sembunyikan tugas ini",
                    tint = if (isHidden) colors.primaryBlue else colors.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------- pratinjau cepat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskPreviewSheet(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onOpenInMoodle: () -> Unit,
    isHidden: Boolean = false,
    onToggleHidden: (() -> Unit)? = null,
) {
    val colors = PolinemaTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val now by rememberLiveNow(task.deadlineEpochMs)
    val countdown = DateUtils.formatCountdownLabel(task.deadlineEpochMs, now)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceCard,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CourseTag(task.courseTitle, showName = true, modifier = Modifier.weight(1f))
                StatusPill(task.status, countdown.urgency, countdown.relativeLabel)
            }
            Spacer(Modifier.height(10.dp))
            Text(task.title, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
            if (task.meetingTitle.isNotBlank()) {
                Text(task.meetingTitle, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            }
            Spacer(Modifier.height(16.dp))
            val unreadable = DateUtils.unreadableDeadline(task.deadlineRaw, task.deadlineEpochMs)
            PreviewRow("Batas waktu", unreadable ?: DateUtils.formatDeadlineDayAndClock(task.deadlineEpochMs, now))
            if (unreadable != null) {
                PreviewRow("Pengingat", "Tidak aktif, tanggalnya tidak bisa dibaca aplikasi")
            } else {
                LiveRemainingRow(task.deadlineEpochMs)
            }
            PreviewRow(
                "Status",
                when (task.status) {
                    TaskStatus.SUBMITTED -> "Terkumpul"
                    TaskStatus.DRAFT -> "Draft, belum dikirim final"
                    TaskStatus.PENDING -> "Belum dikumpulkan"
                },
            )
            task.submissionInfo?.takeIf { it.isNotBlank() }?.let { PreviewRow("Berkas", it) }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryBlue, contentColor = colors.onPrimaryBlue),
            ) { Text("Buka detail tugas", style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenInMoodle,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
                shape = RoundedCornerShape(999.dp),
            ) { Text("Buka di Moodle", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary) }
            if (onToggleHidden != null) {
                TextButton(onClick = onToggleHidden, modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)) {
                    Text(
                        if (isHidden) "Tampilkan lagi" else "Sembunyikan",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primaryBlue,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveRemainingRow(deadlineMs: Long?) {
    val now by rememberLiveNow(deadlineMs, seconds = true)
    PreviewRow("Sisa waktu", formatLiveCountdown(deadlineMs, now) ?: DateUtils.formatCountdownLabel(deadlineMs, now).relativeLabel)
}

/** Hitung mundur besar. Satu-satunya bagian yang berdetak tiap detik, dan dibacakan sebagai kalimat. */
@Composable
fun LiveCountdown(deadlineMs: Long?, color: Color) {
    val now by rememberLiveNow(deadlineMs, seconds = true)
    val live = formatLiveCountdown(deadlineMs, now) ?: return
    val spoken = "Sisa ${DateUtils.formatCountdownLabel(deadlineMs, now).relativeLabel.removeSuffix(" lagi")}"
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Text(live, style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = TABULAR), color = color)
        Spacer(Modifier.width(8.dp))
        Text(
            "lagi",
            style = MaterialTheme.typography.bodyMedium,
            color = PolinemaTheme.colors.textSecondary,
            modifier = Modifier.padding(bottom = 5.dp),
        )
    }
}

@Composable
private fun PreviewRow(label: String, value: String) {
    val colors = PolinemaTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary, modifier = Modifier.width(110.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR),
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}
