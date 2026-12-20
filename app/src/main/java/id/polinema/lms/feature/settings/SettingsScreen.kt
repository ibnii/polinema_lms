package id.polinema.lms.feature.settings

import androidx.compose.foundation.layout.navigationBarsPadding
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.components.CardShape
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.notification.ExactAlarmScheduler
import id.polinema.lms.core.notification.OemBatteryGuide
import id.polinema.lms.core.ui.theme.PolinemaTheme

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors
    val context = LocalContext.current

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
                IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(48.dp, 48.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                }
                Text("Pengaturan & Akun", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            }
        }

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
                    Text("Pengingat Deadline Lokal", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Sinkronisasi background berjalan tiap ±15 menit saat online (terakhir: ${state.lastSyncLabel}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    listOf(24 to "24 jam sebelum deadline", 6 to "6 jam sebelum deadline", 1 to "1 jam sebelum deadline").forEach { (h, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { viewModel.toggleReminderHour(h) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = state.reminderHours.contains(h),
                                onCheckedChange = { viewModel.toggleReminderHour(h) },
                            )
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                        }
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

                    var resumeTick by remember { mutableIntStateOf(0) }
                    LifecycleResumeEffect(Unit) {
                        resumeTick++
                        onPauseOrDispose { }
                    }
                    val exactGranted = remember(resumeTick) { ExactAlarmScheduler(context).canScheduleExact() }
                    val exactIntent = remember { OemBatteryGuide.exactAlarmSettingsIntent(context) }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (exactGranted) {
                            "Alarm presisi aktif: pengingat 1 jam & 30 menit sebelum deadline tepat waktu walau HP sedang hemat daya."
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
                    Text("Tampilan Aplikasi", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.SYSTEM to "Sistem",
                            ThemeMode.LIGHT to "Terang",
                            ThemeMode.DARK to "Gelap",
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
                        text = state.manualWeek?.let { "Manual: Minggu $it" } ?: "Otomatis mengikuti jadwal materi/tugas",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.setManualWeek(null) }) { Text("Otomatis") }
                        OutlinedButton(onClick = { viewModel.setManualWeek(((state.manualWeek ?: 1) - 1).coerceIn(1, 16)) }) { Text("-1") }
                        OutlinedButton(onClick = { viewModel.setManualWeek(((state.manualWeek ?: 1) + 1).coerceIn(1, 16)) }) { Text("+1") }
                    }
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

    if (state.confirmLogoutVisible) {
        AlertDialog(
            onDismissRequest = { viewModel.requestLogoutDialog(false) },
            title = { Text("Keluar dari PolinemaLMS?") },
            text = { Text("Sesi dan cache lokal di HP akan dihapus. Anda perlu login SiAkad kembali saat masuk nanti.") },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmLogout(onLoggedOut) }) {
                    Text("Keluar", color = colors.dangerFg)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.requestLogoutDialog(false) }) { Text("Batal") }
            },
        )
    }
}
