package id.polinema.lms.feature.more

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.ScreenHeader
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR

@Composable
fun MoreMenuScreen(
    studentName: String,
    nim: String,
    onOpenGrades: () -> Unit,
    onOpenPresensi: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenSettings: () -> Unit,
    installedVersion: String,
    /** Versi baru yang tersedia; bukan null = tampilkan titik merah. */
    availableUpdate: String?,
    onOpenUpdate: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground)
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader(title = "Lainnya")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            WarmCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(colors.primarySoftBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            studentName.split(" ").filter { it.isNotBlank() && !it.all(Char::isDigit) }.take(2)
                                .joinToString("") { it.first().uppercase() }.ifBlank { "PL" },
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.primarySoftFg,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            studentName.ifBlank { "Mahasiswa Polinema" }.lowercase().split(" ")
                                .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                        )
                        if (nim.isNotBlank()) {
                            Text(
                                "NIM $nim",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR),
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }

            WarmCard(contentPadding = Dp4(8.dp, 6.dp)) {
                MenuRow(Icons.Outlined.Assessment, colors.submittedGreenFg, colors.submittedGreenBg, "Nilai", "Ringkasan & rincian per mata kuliah", onOpenGrades)
                HorizontalDivider(color = colors.hairline, modifier = Modifier.padding(start = 64.dp, end = 12.dp))
                MenuRow(Icons.Outlined.EventAvailable, colors.dangerFg, colors.dangerBg, "Presensi", "Alpha, ijin, dan sakit dari SiAkad", onOpenPresensi)
                HorizontalDivider(color = colors.hairline, modifier = Modifier.padding(start = 64.dp, end = 12.dp))
                MenuRow(Icons.AutoMirrored.Outlined.Chat, colors.primarySoftFg, colors.primarySoftBg, "Pesan Moodle", "Chat dengan dosen dan teman sekelas", onOpenChat)
                HorizontalDivider(color = colors.hairline, modifier = Modifier.padding(start = 64.dp, end = 12.dp))
                MenuRow(Icons.Outlined.Settings, colors.draftAmberFg, colors.draftAmberBg, "Pengaturan", "Pengingat, tema, baterai, dan akun", onOpenSettings)
            }

            Box {
                WarmCard(contentPadding = Dp4(8.dp, 6.dp)) {
                    MenuRow(
                        icon = Icons.Outlined.SystemUpdate,
                        tint = colors.primarySoftFg,
                        tintBg = colors.primarySoftBg,
                        title = "Pembaruan Aplikasi",
                        subtitle = availableUpdate?.let { "Versi $it tersedia · terpasang v$installedVersion" }
                            ?: "Versi terpasang v$installedVersion",
                        onClick = onOpenUpdate,
                    )
                }
                if (availableUpdate != null) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 10.dp, end = 12.dp)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceCard)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(colors.dangerFg)
                            .semantics { contentDescription = "Pembaruan tersedia" },
                    )
                }
            }

            WarmCard(contentPadding = Dp4(8.dp, 6.dp)) {
                MenuRow(
                    icon = Icons.Outlined.Info,
                    tint = colors.textSecondary,
                    tintBg = colors.ground,
                    title = "About",
                    subtitle = "Tentang aplikasi, privasi, dan lisensi",
                    onClick = onOpenAbout,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Data kuliahmu hanya tersimpan di HP ini. Password SiAkad tidak pernah disimpan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    tint: Color,
    tintBg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = 64.dp)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(tintBg), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
    }
}
