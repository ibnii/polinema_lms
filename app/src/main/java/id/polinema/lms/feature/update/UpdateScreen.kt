package id.polinema.lms.feature.update

import android.content.ActivityNotFoundException
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import id.polinema.lms.core.ui.components.CardShape
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.theme.PolinemaTheme
import java.util.Locale

@Composable
fun UpdateScreen(
    viewModel: UpdateViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val launch by viewModel.launch.collectAsState()
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()

    LaunchedEffect(launch) {
        val intent = launch ?: return@LaunchedEffect
        viewModel.consumeLaunch()
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Perangkat tanpa layar pengaturan/installer standar: biarkan pengguna mencoba lagi.
        }
    }
    LifecycleResumeEffect(Unit) {
        viewModel.onResumed()
        onPauseOrDispose { }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.defaultMinSize(48.dp, 48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
            }
            Text("Pembaruan Aplikasi", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = CardShape, color = colors.surfaceCard, modifier = Modifier.warmShadow()) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        text = statusTitle(state.phase),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Versi terpasang: v${state.installedVersion}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )

                    val release = when (val p = state.phase) {
                        is UpdatePhase.Available -> p.release
                        is UpdatePhase.Downloading -> p.release
                        is UpdatePhase.Ready -> p.release
                        is UpdatePhase.Failed -> p.release
                        else -> null
                    }
                    if (release != null && release.apkSizeBytes > 0) {
                        Text(
                            text = "Ukuran unduhan: ${formatMegabytes(release.apkSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                    }

                    when (val p = state.phase) {
                        is UpdatePhase.Downloading -> {
                            Spacer(Modifier.height(14.dp))
                            if (p.progress != null) {
                                LinearProgressIndicator(
                                    progress = { p.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.primaryBlue,
                                    trackColor = colors.surfaceSubtle,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "${(p.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.primaryBlue,
                                    trackColor = colors.surfaceSubtle,
                                )
                            }
                        }
                        is UpdatePhase.Failed -> {
                            Spacer(Modifier.height(10.dp))
                            Text(p.message, style = MaterialTheme.typography.bodySmall, color = colors.dangerFg)
                        }
                        else -> Unit
                    }

                    if (state.awaitingInstallPermission) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Izinkan PolinemaLMS memasang aplikasi (\"Izinkan dari sumber ini\"), lalu kembali ke sini. Unduhan akan dilanjutkan otomatis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.draftAmberFg,
                        )
                    }

                    val canDownload = state.phase is UpdatePhase.Available ||
                        state.phase is UpdatePhase.Ready ||
                        (state.phase as? UpdatePhase.Failed)?.release != null
                    if (canDownload) {
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                haptics.confirm()
                                viewModel.downloadAndInstall()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primaryBlue,
                                contentColor = colors.onPrimaryBlue,
                            ),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
                        ) {
                            Text(
                                when (state.phase) {
                                    is UpdatePhase.Ready -> "Pasang Sekarang"
                                    is UpdatePhase.Failed -> "Coba Unduh Lagi"
                                    else -> "Unduh & Pasang"
                                },
                            )
                        }
                    }

                    val canRecheck = state.phase is UpdatePhase.UpToDate ||
                        (state.phase as? UpdatePhase.Failed)?.release == null && state.phase is UpdatePhase.Failed
                    if (canRecheck) {
                        Spacer(Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = {
                                haptics.tick()
                                viewModel.check()
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Cek Lagi")
                        }
                    }
                }
            }

            val notes = when (val p = state.phase) {
                is UpdatePhase.Available -> p.release.notes
                is UpdatePhase.Downloading -> p.release.notes
                is UpdatePhase.Ready -> p.release.notes
                is UpdatePhase.Failed -> p.release?.notes
                else -> null
            }
            if (!notes.isNullOrBlank()) {
                Surface(shape = CardShape, color = colors.surfaceCard, modifier = Modifier.warmShadow()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Yang baru", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(notes, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    }
                }
            }

            Text(
                text = if (state.isDebugBuild) {
                    "Ini build pengembangan: APK rilis memakai tanda tangan berbeda, jadi hapus aplikasi ini dulu sebelum memasang hasil unduhan."
                } else {
                    "Data dan login tetap tersimpan setelah diperbarui. Android akan meminta konfirmasi sebelum memasang."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.isDebugBuild) colors.draftAmberFg else colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private fun statusTitle(phase: UpdatePhase): String = when (phase) {
    UpdatePhase.Checking -> "Memeriksa pembaruan…"
    UpdatePhase.UpToDate -> "Aplikasi sudah versi terbaru"
    is UpdatePhase.Available -> "Versi v${phase.release.versionName} tersedia"
    is UpdatePhase.Downloading -> "Mengunduh v${phase.release.versionName}…"
    is UpdatePhase.Ready -> "v${phase.release.versionName} siap dipasang"
    is UpdatePhase.Failed -> phase.release?.let { "Versi v${it.versionName} tersedia" } ?: "Gagal memeriksa pembaruan"
}

private fun formatMegabytes(bytes: Long): String =
    String.format(Locale("id", "ID"), "%.1f MB", bytes / (1024.0 * 1024.0))
