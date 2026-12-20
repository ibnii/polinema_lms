package id.polinema.lms.core.notification

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

/**
 * Panduan khusus OEM yang agresif mematikan aplikasi latar (MIUI/HyperOS, ColorOS, OneUI, dll.).
 * Membuka halaman autostart/baterai vendor bila ada, dengan fallback aman ke detail aplikasi.
 */
object OemBatteryGuide {

    data class Guide(
        val vendorName: String,
        val steps: String,
        val candidates: List<ComponentName>,
    )

    fun forDevice(manufacturer: String = Build.MANUFACTURER, brand: String = Build.BRAND): Guide? {
        val m = "${manufacturer.lowercase(Locale.ROOT)} ${brand.lowercase(Locale.ROOT)}"
        return when {
            listOf("xiaomi", "redmi", "poco").any { it in m } -> Guide(
                vendorName = "MIUI / HyperOS",
                steps = "Aktifkan \"Mulai otomatis\" (Autostart), lalu di Penghemat baterai pilih \"Tanpa batasan\" untuk PolinemaLMS.",
                candidates = listOf(
                    ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                    ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"),
                ),
            )
            listOf("oppo", "realme", "oneplus").any { it in m } -> Guide(
                vendorName = "ColorOS / realme UI / OxygenOS",
                steps = "Izinkan \"Mulai otomatis\" dan \"Aktivitas latar belakang\", lalu set penggunaan baterai ke \"Izinkan aktivitas latar\".",
                candidates = listOf(
                    ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                    ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                    ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                    ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
                ),
            )
            "samsung" in m -> Guide(
                vendorName = "Samsung One UI",
                steps = "Di Baterai → Batas penggunaan latar belakang, keluarkan PolinemaLMS dari \"Aplikasi tidur\" / \"Tidur dalam\" dan set ke \"Tidak dibatasi\".",
                candidates = listOf(
                    ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                    ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                ),
            )
            listOf("vivo", "iqoo").any { it in m } -> Guide(
                vendorName = "Funtouch OS / OriginOS",
                steps = "Izinkan \"Mulai otomatis\" dan \"Konsumsi daya latar belakang tinggi\" untuk PolinemaLMS.",
                candidates = listOf(
                    ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                    ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                ),
            )
            listOf("huawei", "honor").any { it in m } -> Guide(
                vendorName = "EMUI / MagicOS",
                steps = "Di Peluncuran aplikasi, matikan \"Kelola otomatis\" lalu aktifkan mulai otomatis, mulai sekunder, dan jalankan di latar.",
                candidates = listOf(
                    ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                ),
            )
            else -> null
        }
    }

    /** Coba halaman vendor satu per satu; fallback ke detail aplikasi. @return true bila ada yang terbuka. */
    fun open(context: Context, guide: Guide?): Boolean {
        val intents = guide?.candidates.orEmpty().map { Intent().setComponent(it) } +
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }

    fun exactAlarmSettingsIntent(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            null
        }
}
