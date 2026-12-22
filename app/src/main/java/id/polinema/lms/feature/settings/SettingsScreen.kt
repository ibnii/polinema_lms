package id.polinema.lms.feature.settings

import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import id.polinema.lms.core.model.ReminderRules
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.notification.ExactAlarmScheduler
import id.polinema.lms.core.notification.OemBatteryGuide
import id.polinema.lms.core.notification.SyncInterval
import id.polinema.lms.core.ui.components.BackTopBar
import id.polinema.lms.core.ui.components.CardShape
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.PolinemaTheme

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    // Ambil ulang waktu sinkron dan nama setiap kali layar dibuka.
    LaunchedEffect(Unit) { viewModel.reload() }
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var addDialogVisible by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        BackTopBar(title = "Pengaturan & Akun", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.user?.let { user ->
                Surface(
                    shape = CardShape,
                    color = colors.surfaceCard,
            modifier = Modifier.warmShadow(),
        ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(
                            user.name.takeIf { n -> n.isNotBlank() && !n.startsWith("MAHASISWA ") }
                                ?.lowercase()?.split(" ")?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                                ?: "Mahasiswa Polinema",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = listOfNotNull("NIM ${user.nim}", user.classCode?.takeIf { it.isNotBlank() }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        Text(user.prodi, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }

            Surface(
                shape = CardShape,
                color = colors.surfaceCard,
            modifier = Modifier.warmShadow(),
        ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    var resumeTick by remember { mutableIntStateOf(0) }
                    LifecycleResumeEffect(Unit) {
                        resumeTick++
                        onPauseOrDispose { }
                    }
                    val notificationsOn = remember(resumeTick) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
                    LaunchedEffect(notificationsOn) { if (notificationsOn) viewModel.onNotificationsEnabled() }

                    Text("Pengingat Deadline Lokal", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Cek tugas baru berjalan tiap ±${SyncInterval.label(state.syncIntervalMinutes)} saat online (terakhir: ${state.lastSyncLabel}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    state.syncProblem?.let { reason ->
                        Text(
                            text = "Percobaan terakhir gagal. $reason",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.draftAmberFg,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (notificationsOn) {
                            "Notifikasi aktif."
                        } else {
                            "Notifikasi dimatikan, jadi pengingat dan kabar tugas baru tidak akan tampil."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (notificationsOn) colors.textSecondary else colors.dangerFg,
                    )
                    if (!notificationsOn) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) { Text("Aktifkan notifikasi") }
                    }
                    Spacer(Modifier.height(4.dp))
                    if (state.reminderRules.isEmpty()) {
                        Text(
                            text = "Belum ada pengingat. Tambahkan minimal satu agar deadline tidak terlewat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.draftAmberFg,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    state.reminderRules.forEach { rule ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            // Satu kontrol untuk pembaca layar; tombol hapus tetap terpisah.
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .toggleable(value = rule.enabled, role = Role.Checkbox) {
                                        haptics.tick()
                                        viewModel.toggleReminder(rule.offsetMinutes)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = rule.enabled, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                                Text(
                                    text = "${ReminderRules.durationLabel(rule.offsetMinutes)} sebelum deadline",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                )
                            }
                            IconButton(
                                onClick = {
                                    haptics.confirm()
                                    viewModel.removeReminder(rule.offsetMinutes)
                                },
                                modifier = Modifier.defaultMinSize(48.dp, 48.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "Hapus pengingat ${ReminderRules.durationLabel(rule.offsetMinutes)}",
                                    tint = colors.textSecondary,
                                )
                            }
                        }
                    }
                    val canAdd = state.reminderRules.size < ReminderRules.MAX_COUNT
                    TextButton(
                        onClick = { addDialogVisible = true },
                        enabled = canAdd,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (canAdd) "Tambah pengingat" else "Maksimal ${ReminderRules.MAX_COUNT} pengingat")
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Atur Optimasi Baterai Android")
                    }

                    val exactGranted = remember(resumeTick) { ExactAlarmScheduler(context).canScheduleExact() }
                    val exactIntent = remember { OemBatteryGuide.exactAlarmSettingsIntent(context) }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (exactGranted) {
                            "Alarm presisi aktif: pengingat 1 jam atau kurang sebelum deadline tetap tepat waktu walau HP sedang hemat daya."
                        } else {
                            "Alarm presisi nonaktif: pengingat menit-menit terakhir bisa terlambat saat HP dalam mode hemat daya."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (exactGranted) colors.textSecondary else colors.draftAmberFg,
                    )
                    if (!exactGranted && exactIntent != null) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(exactIntent) } },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Izinkan Alarm Presisi")
                        }
                    }

                    val oemGuide = remember { OemBatteryGuide.forDevice() }
                    if (oemGuide != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Perangkat ${oemGuide.vendorName}: ${oemGuide.steps}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { OemBatteryGuide.open(context, oemGuide) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Buka Pengaturan ${oemGuide.vendorName}")
                        }
                    }
                }
            }

            Surface(
                shape = CardShape,
                color = colors.surfaceCard,
                modifier = Modifier.warmShadow(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("Cek Tugas Baru Otomatis", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Seberapa sering aplikasi mengecek LMS di latar belakang. Makin jarang, makin hemat baterai dan kuota; notifikasi tugas baru bisa datang lebih lambat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SyncInterval.OPTIONS.forEach { minutes ->
                            FilterChip(
                                selected = state.syncIntervalMinutes == minutes,
                                onClick = {
                                    haptics.tick()
                                    viewModel.setSyncInterval(minutes)
                                },
                                label = { Text(SyncInterval.label(minutes)) },
                            )
                        }
                    }
                }
            }

            Surface(
                shape = CardShape,
                color = colors.surfaceCard,
            modifier = Modifier.warmShadow(),
        ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("Tampilan Aplikasi", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.SYSTEM to "Sistem",
                            ThemeMode.LIGHT to "Terang",
                            ThemeMode.DARK to "Gelap",
                            ThemeMode.GITHUB_DARK to "GitHub Dark",
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = state.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            Surface(
                shape = CardShape,
                color = colors.surfaceCard,
            modifier = Modifier.warmShadow(),
        ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("Minggu Perkuliahan Aktif", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = listOfNotNull(state.calendarWeek?.let { "Minggu $it" }, state.calendarLabel).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = "Mengikuti kalender akademik Polinema.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }

            Surface(
                shape = CardShape,
                color = colors.surfaceCard,
                modifier = Modifier.warmShadow(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("Penyimpanan", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Materi dan gambar tersimpan memakai ${Formatter.formatShortFileSize(context, state.cacheBytes)}. " +
                            "Yang paling lama tidak dibuka dihapus otomatis di atas 300 MB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    TextButton(
                        onClick = {
                            haptics.confirm()
                            viewModel.clearCache()
                        },
                        enabled = state.cacheBytes > 0L,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text("Hapus cache") }
                }
            }

            OutlinedButton(
                onClick = { viewModel.requestLogoutDialog(true) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.dangerFg),
                border = BorderStroke(1.dp, colors.dangerFg),
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
            ) {
                Text("Keluar dari Akun")
            }
        }
    }

    if (addDialogVisible) {
        AddReminderDialog(
            onAdd = { minutes -> viewModel.addReminder(minutes).also { if (it == null) addDialogVisible = false } },
            onDismiss = { addDialogVisible = false },
        )
    }

    if (state.confirmLogoutVisible) {
        AlertDialog(
            onDismissRequest = { if (!state.isLoggingOut) viewModel.requestLogoutDialog(false) },
            title = { Text(if (state.isLoggingOut) "Menghapus data akun…" else "Keluar dari PolinemaLMS?") },
            text = { Text("Sesi dan cache lokal di HP akan dihapus. Kamu perlu login SiAkad lagi saat masuk nanti.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmLogout, enabled = !state.isLoggingOut) {
                    if (state.isLoggingOut) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = colors.dangerFg, strokeWidth = 2.dp)
                    } else {
                        Text("Keluar", color = colors.dangerFg)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.requestLogoutDialog(false) }, enabled = !state.isLoggingOut) { Text("Batal") }
            },
        )
    }
}

private enum class ReminderUnit(val label: String, val minutes: Int) {
    MINUTES("Menit", 1),
    HOURS("Jam", 60),
    DAYS("Hari", 24 * 60),
}

/** Dialog tambah pengingat: angka + satuan (menit/jam/hari) sebelum deadline. */
@Composable
private fun AddReminderDialog(
    onAdd: (offsetMinutes: Int) -> String?,
    onDismiss: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()
    var amount by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(ReminderUnit.HOURS) }
    var error by remember { mutableStateOf<String?>(null) }
    val value = amount.toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah pengingat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Ingatkan saya sebelum deadline:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { input ->
                        amount = input.filter { it.isDigit() }.take(4)
                        error = null
                    },
                    singleLine = true,
                    placeholder = { Text("Contoh: 3") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReminderUnit.entries.forEach { option ->
                        FilterChip(
                            selected = unit == option,
                            onClick = {
                                unit = option
                                error = null
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = value != null && value > 0,
                onClick = {
                    val minutes = (value ?: 0).toLong() * unit.minutes
                    val result = onAdd(minutes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    if (result == null) haptics.confirm() else haptics.reject()
                    error = result
                },
            ) { Text("Tambah") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    )
}
