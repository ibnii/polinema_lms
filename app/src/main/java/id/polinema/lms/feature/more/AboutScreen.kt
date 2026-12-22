package id.polinema.lms.feature.more

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.polinema.lms.BuildConfig
import id.polinema.lms.R
import id.polinema.lms.core.ui.components.BackTopBar
import id.polinema.lms.core.ui.components.Dp4
import id.polinema.lms.core.ui.components.WarmCard
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR

private const val REPO_URL = "https://github.com/ibnii/polinema_lms"
private const val DEVELOPER_NAME = "Ibni Andarta"
private const val DEVELOPER_URL = "https://github.com/ibnii"

internal enum class ThirdPartyLicense(val components: String, val licenseName: String, val asset: String) {
    APACHE(
        "Kotlin, kotlinx (coroutines, serialization), AndroidX dan Jetpack Compose, Material Icons, OkHttp, Okio, Tink",
        "Apache License 2.0",
        "apache-2.0.txt",
    ),
    JSOUP("jsoup", "MIT License", "jsoup-MIT.txt"),
    NUNITO("Font Nunito", "SIL Open Font License 1.1", "nunito-OFL.txt"),
}

/** Layar "Tentang": identitas aplikasi, versi, cara kerja & privasi, kode sumber, dan lisensi. */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var openLicense by rememberSaveable { mutableStateOf<ThirdPartyLicense?>(null) }

    val openUrl: (String) -> Unit = { url ->
        haptics.tick()
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            // Tanpa browser: tidak ada yang bisa dibuka.
        }
    }

    Column(Modifier.fillMaxSize().background(colors.ground)) {
        BackTopBar(title = "Tentang", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Identitas aplikasi
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(88.dp).clip(RoundedCornerShape(24.dp))) {
                    Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.fillMaxSize())
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(14.dp))
                Text("PolinemaLMS", style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                Text(
                    "Versi ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR),
                    color = colors.textSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Tugas, materi, nilai, dan pesan LMS Politeknik Negeri Malang dalam satu aplikasi. " +
                        "SiAkad, SPADA, dan Moodle langsung dari HP-mu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            // Cara kerja & privasi
            WarmCard {
                Text("Cara kerja & privasi", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FactRow(
                        Icons.Outlined.PhoneAndroid,
                        "Tanpa server perantara",
                        "Aplikasi terhubung langsung ke SiAkad, SPADA, dan Moodle Polinema. Pembaruan aplikasi diambil dari GitHub.",
                    )
                    FactRow(
                        Icons.Outlined.Lock,
                        "Password tidak disimpan",
                        "Password SiAkad hanya dipakai sekali saat login. Sesi login dienkripsi oleh Android Keystore.",
                    )
                    FactRow(
                        Icons.Outlined.VerifiedUser,
                        "Data tetap di HP ini",
                        "Tugas, materi, dan nilai hanya tersimpan di perangkat dan dihapus saat logout.",
                    )
                }
            }

            // Tautan
            WarmCard(contentPadding = Dp4(8.dp, 6.dp)) {
                LinkRow(
                    icon = Icons.Outlined.Code,
                    title = "Kode sumber",
                    subtitle = "github.com/ibnii/polinema_lms",
                    trailing = Icons.AutoMirrored.Outlined.OpenInNew,
                    onClick = { openUrl(REPO_URL) },
                )
                HorizontalDivider(color = colors.hairline, modifier = Modifier.padding(start = 64.dp, end = 12.dp))
                LinkRow(
                    icon = Icons.Outlined.Description,
                    title = "Catatan rilis",
                    subtitle = "Perubahan di setiap versi",
                    trailing = Icons.AutoMirrored.Outlined.OpenInNew,
                    onClick = { openUrl("$REPO_URL/releases") },
                )
            }

            WarmCard {
                Text("Lisensi pihak ketiga", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                Spacer(Modifier.height(4.dp))
                ThirdPartyLicense.entries.forEach { license ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = "Baca lisensi") {
                                haptics.tick()
                                openLicense = license
                            }
                            .defaultMinSize(minHeight = 48.dp)
                            .padding(vertical = 8.dp),
                    ) {
                        Text(license.components, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                        Text(license.licenseName, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }

            // Pengembang
            WarmCard(contentPadding = Dp4(8.dp, 6.dp)) {
                Text(
                    "Pengembang",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 2.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { openUrl(DEVELOPER_URL) }
                        .defaultMinSize(minHeight = 64.dp)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(colors.primarySoftBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("IA", style = MaterialTheme.typography.titleSmall, color = colors.primarySoftFg)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(DEVELOPER_NAME, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Text("github.com/ibnii", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                }
            }

            Text(
                "Proyek mahasiswa, bukan aplikasi resmi Politeknik Negeri Malang.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    openLicense?.let { opened ->
        val license = remember(opened) {
            runCatching { context.assets.open("licenses/${opened.asset}").bufferedReader().use { it.readText() } }
                .getOrDefault("Teks lisensi tidak dapat dibaca.")
        }
        AlertDialog(
            onDismissRequest = { openLicense = null },
            confirmButton = { TextButton(onClick = { openLicense = null }) { Text("Tutup") } },
            title = { Text(opened.licenseName) },
            text = {
                Text(
                    license,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                )
            },
            containerColor = colors.surfaceCard,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
        )
    }
}

@Composable
private fun FactRow(icon: ImageVector, title: String, body: String) {
    val colors = PolinemaTheme.colors
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(colors.primarySoftBg), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.primarySoftFg, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
    }
}

@Composable
private fun LinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: ImageVector,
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
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(colors.primarySoftBg), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.primarySoftFg)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Icon(trailing, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
    }
}
