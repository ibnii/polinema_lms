package id.polinema.lms.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Rilis terbaru di GitHub yang membawa APK siap pasang. */
data class ReleaseInfo(
    val tag: String,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val checksumsUrl: String?,
    val pageUrl: String,
)

/**
 * Pembaruan dalam aplikasi dari GitHub Releases (`ibnii/polinema_lms`).
 *
 * Satu-satunya jaringan di luar `*.polinema.ac.id`: permintaan publik tanpa cookie ke
 * `api.github.com`/`github.com` (klien OkHttp terpisah, tidak memakai `PersistentCookieJar`).
 * APK diverifikasi terhadap `SHA256SUMS.txt` rilis yang sama sebelum dipasang; pemasangan
 * tetap dikonfirmasi pengguna lewat installer Android.
 */
class AppUpdater(
    private val context: Context,
    private val client: OkHttpClient = defaultClient(),
    private val latestReleaseUrl: String = LATEST_RELEASE_API,
    private val signerDigests: (apkPath: String?) -> Set<String>? = { path -> readSignerDigests(context, path) },
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val installedVersion: String
        get() = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "0" }

    /** Build debug lokal ditandatangani kunci lain, jadi tidak bisa ditimpa APK rilis. */
    val isDebugBuild: Boolean
        get() = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** @return rilis yang lebih baru dari versi terpasang, atau null bila sudah terbaru. */
    suspend fun checkForUpdate(): ReleaseInfo? = withContext(Dispatchers.IO) {
        val body = fetchText(latestReleaseUrl, accept = "application/vnd.github+json")
        prefs.edit().putLong(KEY_LAST_CHECK_AT, System.currentTimeMillis()).apply()
        val release = parseLatestRelease(body)?.takeIf { isNewer(it.versionName, installedVersion) }
        prefs.edit().putString(KEY_AVAILABLE_VERSION, release?.versionName).apply()
        release
    }

    /**
     * Versi lebih baru yang ditemukan pengecekan terakhir (untuk titik merah di menu), atau null.
     * Otomatis null lagi setelah versi itu terpasang.
     */
    fun availableVersion(): String? =
        prefs.getString(KEY_AVAILABLE_VERSION, null)?.takeIf { isNewer(it, installedVersion) }

    fun lastCheckAtMs(): Long = prefs.getLong(KEY_LAST_CHECK_AT, 0L)

    /** Pop up pembaruan perlu tampil untuk [tag]? (belum pernah ditunda, atau penundaan sudah lewat). */
    fun shouldPrompt(tag: String, nowMs: Long = System.currentTimeMillis()): Boolean = shouldPrompt(
        tag = tag,
        dismissedTag = prefs.getString(KEY_PROMPT_DISMISSED_TAG, null),
        dismissedAtMs = prefs.getLong(KEY_PROMPT_DISMISSED_AT, 0L),
        nowMs = nowMs,
    )

    /** "Nanti": jangan tampilkan pop up versi ini lagi selama [PROMPT_SNOOZE_MS]. */
    fun markPromptDismissed(tag: String, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(KEY_PROMPT_DISMISSED_TAG, tag)
            .putLong(KEY_PROMPT_DISMISSED_AT, nowMs)
            .apply()
    }

    /** Tandai versi yang sudah diberitahukan agar notifikasi tidak berulang. @return true bila baru. */
    fun markNotified(tag: String): Boolean {
        if (prefs.getString(KEY_NOTIFIED_TAG, null) == tag) return false
        prefs.edit().putString(KEY_NOTIFIED_TAG, tag).apply()
        return true
    }

    /**
     * Unduh APK ke `cache/downloads/` (sudah dibagikan lewat FileProvider) dan cocokkan SHA-256.
     * @throws IOException bila gagal diunduh atau checksum tidak cocok.
     */
    suspend fun download(
        release: ReleaseInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        requireTrustedUrl(release.apkUrl)
        val expectedSha = release.checksumsUrl?.let { url ->
            requireTrustedUrl(url)
            val sums = fetchText(url)
            parseSha256(sums, APK_ASSET_NAME) ?: parseSha256(sums, "PolinemaLMS-${release.tag}.apk")
        } ?: throw IOException("Checksum rilis tidak ditemukan; unduhan dibatalkan demi keamanan.")

        val dir = File(context.cacheDir, "downloads").apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("PolinemaLMS-update") }?.forEach { it.delete() }
        val target = File(dir, "PolinemaLMS-update-${release.tag}.apk")
        val partial = File(dir, "${target.name}.part")

        val request = Request.Builder().url(release.apkUrl).build()
        client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IOException("Gagal mengunduh pembaruan (HTTP ${res.code}).")
            requireTrustedUrl(res.request.url.toString())
            val body = res.body ?: throw IOException("Unduhan kosong.")
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = 0L
                    var lastReport = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReport >= 128 * 1024 || downloaded == total) {
                            lastReport = downloaded
                            onProgress(downloaded, total)
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expectedSha, ignoreCase = true)) {
                partial.delete()
                throw IOException("File pembaruan tidak cocok dengan checksum rilis. Coba unduh ulang.")
            }
        }
        if (!partial.renameTo(target)) throw IOException("Gagal menyimpan file pembaruan.")
        if (!isDebugBuild) requireSameSigner(target)
        target
    }

    /**
     * Lapisan tambahan di atas checksum: APK harus ditandatangani kunci yang sama dengan aplikasi
     * terpasang. Checksum hanya membuktikan file utuh; kunci rilis tidak ada di GitHub, jadi rilis
     * palsu (mis. akun GitHub dibobol) ditolak di sini dengan pesan jelas sebelum installer dibuka.
     */
    private fun requireSameSigner(apk: File) {
        val installed = signerDigests(null)
        val downloaded = signerDigests(apk.path)
        if (!signersMatch(installed, downloaded)) {
            apk.delete()
            throw IOException("Tanda tangan file pembaruan tidak cocok dengan aplikasi terpasang. Pemasangan dibatalkan.")
        }
    }

    /** Android 8+: izin "Instal aplikasi tidak dikenal" khusus untuk aplikasi ini. */
    fun canInstallPackages(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun fetchText(url: String, accept: String? = null): String {
        val request = Request.Builder().url(url)
            .header("User-Agent", "PolinemaLMS-Android/${installedVersion} (${Build.VERSION.SDK_INT})")
            .apply { accept?.let { header("Accept", it) } }
            .build()
        client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IOException("Gagal memeriksa pembaruan (HTTP ${res.code}).")
            return res.body?.string().orEmpty()
        }
    }

    companion object {
        const val LATEST_RELEASE_API = "https://api.github.com/repos/ibnii/polinema_lms/releases/latest"
        const val APK_ASSET_NAME = "PolinemaLMS.apk"
        private const val CHECKSUM_ASSET_NAME = "SHA256SUMS.txt"
        private const val PREFS = "polinema_app_update"
        private const val KEY_LAST_CHECK_AT = "last_check_at"
        private const val KEY_NOTIFIED_TAG = "notified_tag"
        private const val KEY_AVAILABLE_VERSION = "available_version"
        private const val KEY_PROMPT_DISMISSED_TAG = "prompt_dismissed_tag"
        private const val KEY_PROMPT_DISMISSED_AT = "prompt_dismissed_at"

        /** Setelah "Nanti", pop up versi yang sama muncul lagi paling cepat 24 jam kemudian. */
        const val PROMPT_SNOOZE_MS = 24L * 60 * 60 * 1000

        fun shouldPrompt(tag: String, dismissedTag: String?, dismissedAtMs: Long, nowMs: Long): Boolean =
            tag != dismissedTag || nowMs - dismissedAtMs !in 0 until PROMPT_SNOOZE_MS

        /** Host GitHub yang boleh dipakai untuk unduhan (aset rilis dialihkan ke CDN GitHub). */
        private val TRUSTED_HOSTS = setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        )

        private val json = Json { ignoreUnknownKeys = true }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        /**
         * Cocok bila keduanya terbaca dan berbagi sertifikat penandatangan. Irisan (bukan kesamaan)
         * supaya rotasi kunci APK v3 (riwayat sertifikat bertambah) tetap lolos.
         */
        fun signersMatch(installed: Set<String>?, downloaded: Set<String>?): Boolean =
            !installed.isNullOrEmpty() && !downloaded.isNullOrEmpty() && installed.any { it in downloaded }

        /**
         * SHA-256 sertifikat penandatangan aplikasi terpasang ([apkPath] null) atau file APK.
         * @return null bila tidak bisa dibaca.
         */
        @Suppress("DEPRECATION")
        fun readSignerDigests(context: Context, apkPath: String?): Set<String>? = runCatching {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = if (apkPath == null) {
                pm.getPackageInfo(context.packageName, flags)
            } else {
                pm.getPackageArchiveInfo(apkPath, flags)
            } ?: return@runCatching null
            if (apkPath != null && info.packageName != context.packageName) return@runCatching null
            val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signing = info.signingInfo ?: return@runCatching null
                if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
            } else {
                info.signatures
            } ?: return@runCatching null
            sigs.mapTo(HashSet()) { sig ->
                MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }
        }.getOrNull()

        fun isTrustedUrl(url: String): Boolean {
            val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
            return uri.scheme == "https" && uri.host?.lowercase() in TRUSTED_HOSTS
        }

        private fun requireTrustedUrl(url: String) {
            if (!isTrustedUrl(url)) throw IOException("Alamat unduhan pembaruan tidak dikenal.")
        }

        /** "v1.2.0" / "1.2" → [1, 2, 0]; bagian non-angka (mis. "-beta") diabaikan. */
        private fun versionParts(raw: String): List<Int> = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-').substringBefore('+')
            .split('.')
            .map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

        fun isNewer(remote: String, installed: String): Boolean {
            val a = versionParts(remote)
            val b = versionParts(installed)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        fun parseLatestRelease(body: String): ReleaseInfo? {
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
            fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull
            if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
            if (root["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
            val tag = root.str("tag_name")?.takeIf { it.isNotBlank() } ?: return null
            val assets = runCatching { root["assets"]!!.jsonArray.map { it.jsonObject } }.getOrDefault(emptyList())
            val apk = assets.firstOrNull { it.str("name") == APK_ASSET_NAME }
                ?: assets.firstOrNull { it.str("name")?.endsWith(".apk", ignoreCase = true) == true }
                ?: return null
            val apkUrl = apk.str("browser_download_url")?.takeIf(::isTrustedUrl) ?: return null
            val sums = assets.firstOrNull { it.str("name") == CHECKSUM_ASSET_NAME }
            return ReleaseInfo(
                tag = tag,
                versionName = tag.removePrefix("v").removePrefix("V"),
                notes = cleanNotes(root.str("body").orEmpty()),
                apkUrl = apkUrl,
                apkSizeBytes = apk["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                checksumsUrl = sums?.str("browser_download_url")?.takeIf(::isTrustedUrl),
                pageUrl = root.str("html_url").orEmpty(),
            )
        }

        /** Catatan rilis GitHub (Markdown) → teks polos yang enak dibaca di HP. */
        fun cleanNotes(markdown: String): String = markdown.lines()
            .map { it.trim() }
            .filterNot { it.startsWith("**Full Changelog**") || it.startsWith("<!--") }
            .map { line ->
                line.removePrefix("## ").removePrefix("### ").removePrefix("# ")
                    .replace(Regex("""^[*-]\s+"""), "• ")
                    .replace("**", "")
            }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

        /** Baris `sha256sum`: "<hash>  <nama file>". */
        fun parseSha256(sums: String, fileName: String): String? = sums.lines()
            .map { it.trim().split(Regex("""\s+"""), limit = 2) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("*") == fileName && it[0].length == 64 }
            ?.get(0)
    }
}
