package id.polinema.lms.feature.presensi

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import id.polinema.lms.feature.auth.SavePasswordDialog
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.input.clearText
import id.polinema.lms.core.security.SiakadCredentials
import id.polinema.lms.core.scraper.PresensiDuration
import id.polinema.lms.core.scraper.PresensiRecord
import id.polinema.lms.core.scraper.SemesterPresensi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.style.TextAlign
import id.polinema.lms.core.scraper.PresensiReport
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR

@Composable
fun PresensiScreen(
    viewModel: PresensiViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors

    LaunchedEffect(Unit) { viewModel.loadIfNeeded() }

    // Sesi SiAkad berakhir: minta password tersimpan ke Credential Manager (otomatis bila hanya
    // ada satu akun), lalu login ulang di latar. Tidak ada/ditolak → form cadangan.
    val context = LocalContext.current
    LaunchedEffect(state.credentialRequestPending) {
        if (state.credentialRequestPending) {
            viewModel.onCredentialResult(SiakadCredentials.request(context, state.nim))
        }
    }

    Column(Modifier.fillMaxSize().background(colors.ground)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(48.dp, 48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
            }
            Text(
                "Presensi",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (!state.showPasswordPrompt) {
                IconButton(
                    onClick = { viewModel.load() },
                    enabled = !state.isLoading,
                    modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Muat ulang")
                }
            }
        }
        if (state.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = colors.primaryBlue,
                trackColor = colors.hairline,
            )
        }

        when {
            state.showPasswordPrompt -> PasswordPrompt(
                nim = state.nim,
                isAuthenticating = state.isAuthenticating,
                error = state.authError,
                onSubmit = viewModel::signIn,
                onCancel = if (state.semesters != null) viewModel::closePasswordPrompt else null,
                authSucceeded = state.formAuthSucceeded,
                shouldOfferSave = viewModel.shouldOfferCredentialSave(),
                onCredentialSaved = viewModel::markCredentialSaved,
                onSaveOffered = viewModel::onSaveOffered,
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.errorMessage?.let { msg ->
                    item { ErrorBanner(msg) }
                }
                if (state.sessionExpired && state.semesters != null) {
                    item(key = "expired") { ExpiredBanner(state.fetchedAtMs, onRenew = viewModel::renew) }
                } else if (state.fetchedAtMs != null) {
                    item(key = "updated") {
                        Text(
                            if (state.isLoading) "Memperbarui dari SiAkad…" else "Diperbarui ${formatFetchedAt(state.fetchedAtMs!!)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
                val semesters = state.semesters
                if (semesters != null) {
                    val reports = semesters.map { it.report }
                    item(key = "summary") {
                        SummaryCard(
                            caption = "Semua semester · ${reports.sumOf { it.records.size }} catatan",
                            totalAis = PresensiDuration.sum(reports.map { it.totalAis }),
                            alpha = PresensiDuration.sum(reports.map { it.totalAlpha }),
                            ijin = PresensiDuration.sum(reports.map { it.totalIjin }),
                            sakit = PresensiDuration.sum(reports.map { it.totalSakit }),
                        )
                    }
                    item(key = "per-semester") { SemesterTableCard(semesters) }
                    val details = semesters.flatMapIndexed { index, entry ->
                        entry.report.records.map { semesterName(index, semesters.size) to it }
                    }
                    if (details.isNotEmpty()) {
                        item(key = "detail-title") {
                            Text(
                                "Rincian",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                            )
                        }
                        items(details.size, key = { "r-$it" }) { i ->
                            RecordCard(details[i].first, details[i].second)
                        }
                    }
                } else if (!state.isLoading && state.errorMessage == null) {
                    item {
                        Text(
                            "Belum ada data presensi.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(caption: String, totalAis: String, alpha: String, ijin: String, sakit: String) {
    val colors = PolinemaTheme.colors
    WarmCard {
        Text("Total AIS", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        Text(
            totalAis,
            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = TABULAR),
            color = if (isZero(totalAis)) colors.submittedGreenFg else colors.dangerFg,
        )
        Text(caption, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR), color = colors.textSecondary)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            StatPill("Alpha", alpha, colors.dangerFg, colors.dangerBg, Modifier.weight(1f))
            StatPill("Ijin", ijin, colors.primarySoftFg, colors.primarySoftBg, Modifier.weight(1f))
            StatPill("Sakit", sakit, colors.draftAmberFg, colors.draftAmberBg, Modifier.weight(1f))
        }
    }
}

/** Daftar presensi selalu urut terbaru dulu, jadi entri terakhir (tahun ajaran tertua) = Semester 1. */
private fun semesterName(index: Int, total: Int): String = "Semester ${total - index}"

@Composable
private fun SemesterTableCard(semesters: List<SemesterPresensi>) {
    val colors = PolinemaTheme.colors
    WarmCard {
        Text("Per semester", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        Spacer(Modifier.height(10.dp))
        val header = MaterialTheme.typography.labelMedium
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Semester", style = header, color = colors.textSecondary, modifier = Modifier.weight(2.2f))
            listOf("A", "I", "S", "AIS").forEach { h ->
                Text(h, style = header, color = colors.textSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
        semesters.forEachIndexed { index, entry ->
            val r = entry.report
            HorizontalDivider(color = colors.hairline)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(2.2f)) {
                    Text(semesterName(index, semesters.size), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR), color = colors.textPrimary)
                    Text(semesterNote(r), style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                TableValue(r.totalAlpha, colors.dangerFg, Modifier.weight(1f))
                TableValue(r.totalIjin, colors.primarySoftFg, Modifier.weight(1f))
                TableValue(r.totalSakit, colors.draftAmberFg, Modifier.weight(1f))
                TableValue(r.totalAis, colors.dangerFg, Modifier.weight(1f), bold = true)
            }
        }
    }
}

@Composable
private fun TableValue(value: String?, accent: Color, modifier: Modifier, bold: Boolean = false) {
    val colors = PolinemaTheme.colors
    val zero = isZero(value)
    val base = if (bold) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
    Text(
        value?.takeIf { it.isNotBlank() } ?: "0",
        style = base.copy(fontFeatureSettings = TABULAR),
        color = if (zero) colors.textSecondary else accent,
        textAlign = TextAlign.End,
        modifier = modifier,
    )
}

@Composable
private fun StatPill(label: String, value: String?, fg: Color, bg: Color, modifier: Modifier) {
    val colors = PolinemaTheme.colors
    val zero = isZero(value)
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (zero) colors.ground else bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        Text(
            value ?: "0",
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR),
            color = if (zero) colors.textSecondary else fg,
        )
    }
}

@Composable
private fun RecordCard(semesterLabel: String, record: PresensiRecord) {
    val colors = PolinemaTheme.colors
    val kind = when {
        !isZero(record.alpha) -> Triple("Alpha ${record.alpha}", colors.dangerFg, colors.dangerBg)
        !isZero(record.sakit) -> Triple("Sakit ${record.sakit}", colors.draftAmberFg, colors.draftAmberBg)
        !isZero(record.ijin) -> Triple("Ijin ${record.ijin}", colors.primarySoftFg, colors.primarySoftBg)
        else -> Triple("—", colors.textSecondary, colors.ground)
    }
    WarmCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(kind.second))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(record.courseName, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Text(
                    listOf(semesterLabel, record.meeting, record.date).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                    color = colors.textSecondary,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                kind.first,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                color = kind.second,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(kind.third)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    val colors = PolinemaTheme.colors
    Surface(shape = RoundedCornerShape(16.dp), color = colors.dangerBg) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.dangerFg,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun PasswordPrompt(
    nim: String,
    isAuthenticating: Boolean,
    error: String?,
    onSubmit: (String) -> Unit,
    onCancel: (() -> Unit)?,
    authSucceeded: Boolean,
    shouldOfferSave: Boolean,
    onCredentialSaved: () -> Unit,
    onSaveOffered: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    // Hanya disimpan sementara di state layar; tidak pernah ditulis ke penyimpanan.
    // Sengaja bukan rememberSaveable: password tidak boleh masuk saved instance state.
    val passwordState = remember { TextFieldState() }
    val nimState = rememberTextFieldState(nim)
    val password = passwordState.text.toString()
    // Password diterima SiAkad: tawarkan simpan ke Credential Manager supaya berikutnya otomatis.
    val scope = rememberCoroutineScope()
    val finish: () -> Unit = {
        passwordState.clearText()
        onSaveOffered()
    }
    var saveAnswered by remember { mutableStateOf(false) }
    // Autofill hanya untuk mengisi; penyimpanan lewat Credential Manager, jadi jangan ada pop up simpan kedua.
    val autofillManager = LocalAutofillManager.current
    // Password sudah ada di password manager: lewati dialog, langsung lanjut.
    LaunchedEffect(authSucceeded) {
        if (authSucceeded) autofillManager?.cancel()
        if (authSucceeded && !shouldOfferSave && !saveAnswered) {
            saveAnswered = true
            finish()
        }
    }
    if (authSucceeded && shouldOfferSave && !saveAnswered) {
        SavePasswordDialog(
            onContinue = {
                saveAnswered = true
                scope.launch {
                    if (SiakadCredentials.offerToSave(context, nim, passwordState.text.toString())) onCredentialSaved()
                    finish()
                }
            },
        )
    }
    var visible by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(16.dp)) {
        WarmCard {
            Text("Masuk ke SiAkad", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "Sesi SiAkad sudah berakhir di server. Masukkan password SiAkad untuk NIM $nim " +
                    "agar presensi bisa diperbarui. Password hanya dipakai sekali dan tidak disimpan.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                state = nimState,
                label = { Text("NIM") },
                readOnly = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
            )
            Spacer(Modifier.height(12.dp))
            OutlinedSecureTextField(
                state = passwordState,
                label = { Text("Password SiAkad") },
                enabled = !isAuthenticating,
                textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (visible) "Sembunyikan password" else "Tampilkan password",
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                onKeyboardAction = { onSubmit(passwordState.text.toString()) },
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
            )
            if (error != null) {
                Spacer(Modifier.height(12.dp))
                ErrorBanner(error)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSubmit(password) },
                enabled = !isAuthenticating && password.isNotEmpty(),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primaryBlue, contentColor = colors.onPrimaryBlue),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
            ) {
                if (isAuthenticating) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.onPrimaryBlue)
                } else {
                    Text("Lihat Presensi", style = MaterialTheme.typography.labelLarge)
                }
            }
            if (onCancel != null) {
                TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Nanti saja, pakai data tersimpan", color = colors.primaryBlue)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.padding(horizontal = 8.dp)) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Hanya cookie sesi SiAkad yang disimpan terenkripsi di HP ini, password tidak pernah disimpan.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

private fun semesterNote(report: PresensiReport): String = when {
    !report.hasTable -> "Data tidak tersedia"
    report.records.isEmpty() -> "Tanpa catatan"
    else -> "${report.records.size} catatan"
}

@Composable
private fun ExpiredBanner(fetchedAtMs: Long?, onRenew: () -> Unit) {
    val colors = PolinemaTheme.colors
    Surface(shape = RoundedCornerShape(16.dp), color = colors.draftAmberBg) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Data tersimpan" + (fetchedAtMs?.let { " · ${formatFetchedAt(it)}" } ?: "") + ". Sesi SiAkad berakhir.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.draftAmberFg,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRenew) { Text("Perbarui", color = colors.primaryBlue) }
        }
    }
}

private fun formatFetchedAt(ms: Long): String =
    java.text.SimpleDateFormat("d MMM yyyy, HH.mm", java.util.Locale("id", "ID")).format(java.util.Date(ms))

/** "0", "0:0", "00:00", kosong → nol. */
private fun isZero(value: String?): Boolean =
    value.isNullOrBlank() || value.split(':', '.', ',').all { part -> part.trim().all { it == '0' } }
