package id.polinema.lms.feature.presensi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.StatusBadgeRaw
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.style.TextAlign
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
            Column(Modifier.weight(1f)) {
                Text("Presensi", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                val fetchedAt = state.fetchedAtMs
                if (fetchedAt != null && !state.showPasswordPrompt) {
                    Text(
                        when {
                            state.isLoading -> "Memperbarui dari SiAkad…"
                            state.sessionExpired -> "Data tersimpan ${formatFetchedAt(fetchedAt)}"
                            else -> "Diperbarui ${formatFetchedAt(fetchedAt)}"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                        color = colors.textSecondary,
                    )
                }
            }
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
                    item(key = "expired") { ExpiredBanner(onRenew = viewModel::renew) }
                }
                val semesters = state.semesters
                if (semesters != null) {
                    item(key = "hours") {
                        val table = remember(semesters) { PresensiTable.from(semesters) }
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            HoursTableCard(table)
                            when {
                                table.semesters.any { it.details.isNotEmpty() } -> DetailTableCard(table.semesters)
                                table.totals.total == 0 && table.semesters.any { it.totals != null } -> NoAbsenceNote()
                            }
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

private val TableEdge = 22.dp

// Lebar kolom tabel jam, dibagi dengan bobot supaya tetap sejajar di semua lebar layar.
private const val COL_SEMESTER = 2.3f
private const val COL_KIND = 1f
private const val COL_IZIN = 0.75f
private const val COL_TOTAL = 1.1f

/** Tabel "Jam tidak hadir": satu baris per semester, total di baris "Semua". */
@Composable
private fun HoursTableCard(table: PresensiTable) {
    val colors = PolinemaTheme.colors
    WarmCard(contentPadding = Dp4(0.dp, 18.dp)) {
        TableTitle("Jam tidak hadir")
        Row(Modifier.fillMaxWidth().padding(horizontal = TableEdge, vertical = 6.dp).clearAndSetSemantics {}) {
            HeaderCell("Semester", Modifier.weight(COL_SEMESTER), TextAlign.Start)
            HeaderCell(AbsenceKind.ALPHA.label, Modifier.weight(COL_KIND))
            HeaderCell(AbsenceKind.SAKIT.label, Modifier.weight(COL_KIND))
            HeaderCell(AbsenceKind.IZIN.label, Modifier.weight(COL_IZIN))
            HeaderCell("Total", Modifier.weight(COL_TOTAL))
        }
        table.semesters.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = TableEdge), color = colors.hairline)
            HoursRow(row.name, row.academicYear, row.totals)
        }
        HorizontalDivider(Modifier.padding(horizontal = TableEdge), thickness = 2.dp, color = colors.textPrimary)
        HoursRow("Semua", null, table.totals, bold = true)
    }
}

@Composable
private fun HoursRow(name: String, academicYear: String?, totals: PresensiTotals?, bold: Boolean = false) {
    val colors = PolinemaTheme.colors
    val spoken = "$name. " + if (totals == null) {
        "Data tidak tersedia"
    } else {
        "Total ${spokenHours(totals.total)}. Alpha ${spokenHours(totals.alpha)}, sakit ${spokenHours(totals.sakit)}, izin ${spokenHours(totals.izin)}"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(start = TableEdge, end = TableEdge, top = if (bold) 13.dp else 10.dp, bottom = if (bold) 0.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(COL_SEMESTER)) {
            Text(name, style = if (bold) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            if (!academicYear.isNullOrBlank()) {
                Text(academicYear, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR), color = colors.textSecondary)
            }
        }
        if (totals == null) {
            Text(
                "Data tidak tersedia",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(COL_KIND * 2 + COL_IZIN + COL_TOTAL),
            )
        } else {
            HoursCell(totals.alpha, AbsenceKind.ALPHA, bold, Modifier.weight(COL_KIND))
            HoursCell(totals.sakit, AbsenceKind.SAKIT, bold, Modifier.weight(COL_KIND))
            HoursCell(totals.izin, AbsenceKind.IZIN, bold, Modifier.weight(COL_IZIN))
            HoursCell(totals.total, null, bold = true, Modifier.weight(COL_TOTAL))
        }
    }
}

/** [kind] null = kolom total: selalu angka dan berwarna teks utama. */
@Composable
private fun HoursCell(minutes: Int, kind: AbsenceKind?, bold: Boolean, modifier: Modifier) {
    val colors = PolinemaTheme.colors
    Text(
        if (kind != null && minutes == 0) "–" else formatHours(minutes),
        style = (if (bold) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall).copy(fontFeatureSettings = TABULAR),
        color = when {
            kind == null -> colors.textPrimary
            minutes == 0 -> colors.textSecondary
            else -> kindColors(kind).first
        },
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = modifier,
    )
}

/** Tabel "Rincian": satu baris per ketidakhadiran, dikelompokkan per semester. */
@Composable
private fun DetailTableCard(semesters: List<PresensiSemesterRow>) {
    val colors = PolinemaTheme.colors
    WarmCard(contentPadding = Dp4(0.dp, 18.dp)) {
        TableTitle("Rincian")
        Row(Modifier.fillMaxWidth().padding(horizontal = TableEdge, vertical = 6.dp).clearAndSetSemantics {}) {
            HeaderCell("Mata kuliah", Modifier.weight(1f), TextAlign.Start)
            HeaderCell("Jenis", Modifier)
            HeaderCell("Jam", Modifier.widthIn(min = HoursColumn))
        }
        semesters.filter { it.details.isNotEmpty() }.forEachIndexed { group, semester ->
            if (group > 0) HorizontalDivider(Modifier.padding(horizontal = TableEdge), thickness = 2.dp, color = colors.textPrimary)
            Text(
                semester.name,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                modifier = Modifier.padding(start = TableEdge, end = TableEdge, top = 12.dp, bottom = 2.dp).semantics { heading() },
            )
            semester.details.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = TableEdge), color = colors.hairline)
                DetailRow(row)
            }
        }
    }
}

private val HoursColumn = 48.dp

@Composable
private fun DetailRow(row: PresensiDetailRow) {
    val colors = PolinemaTheme.colors
    val spoken = listOfNotNull(row.courseName, row.note.ifBlank { null }, row.kind?.let { "${it.label} ${spokenHours(row.minutes)}" }).joinToString(", ")
    Row(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(horizontal = TableEdge, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.courseName, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            if (row.note.isNotBlank()) {
                Text(row.note, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR), color = colors.textSecondary)
            }
        }
        Spacer(Modifier.width(8.dp))
        row.kind?.let { kind ->
            val (fg, bg) = kindColors(kind)
            StatusBadgeRaw(text = kind.label, bg = bg, fg = fg)
        }
        Text(
            if (row.kind == null) "–" else formatHours(row.minutes),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR),
            color = colors.textPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = HoursColumn),
        )
    }
}

@Composable
private fun TableTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = PolinemaTheme.colors.textPrimary,
        modifier = Modifier.padding(start = TableEdge, end = TableEdge, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun HeaderCell(text: String, modifier: Modifier, align: TextAlign = TextAlign.End) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = PolinemaTheme.colors.textSecondary,
        textAlign = align,
        maxLines = 1,
        modifier = modifier,
    )
}

/** Warna teks dan latar per jenis. Izin netral: biru hanya untuk elemen yang bisa ditekan. */
@Composable
private fun kindColors(kind: AbsenceKind): Pair<Color, Color> {
    val colors = PolinemaTheme.colors
    return when (kind) {
        AbsenceKind.ALPHA -> colors.dangerFg to colors.dangerBg
        AbsenceKind.SAKIT -> colors.draftAmberFg to colors.draftAmberBg
        AbsenceKind.IZIN -> colors.textSecondary to colors.surfaceSubtle
    }
}

@Composable
private fun NoAbsenceNote() {
    val colors = PolinemaTheme.colors
    WarmCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colors.submittedGreenBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = colors.submittedGreenFg)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Tidak ada catatan", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Text("Tidak ada alpha, sakit, atau izin.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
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

@Composable
private fun ExpiredBanner(onRenew: () -> Unit) {
    val colors = PolinemaTheme.colors
    Surface(shape = RoundedCornerShape(16.dp), color = colors.draftAmberBg) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Sesi SiAkad berakhir. Masuk lagi untuk memperbarui.",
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
