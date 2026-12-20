package id.polinema.lms.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    private val sampleRelease = """
        {
          "tag_name": "v1.2.0",
          "html_url": "https://github.com/ibnii/polinema_lms/releases/tag/v1.2.0",
          "draft": false,
          "prerelease": false,
          "body": "## Perubahan\n- Pengingat kustom\n* Tema terang\n\n**Full Changelog**: https://github.com/x",
          "assets": [
            {"name": "PolinemaLMS-v1.2.0.apk", "size": 100, "browser_download_url": "https://github.com/ibnii/polinema_lms/releases/download/v1.2.0/PolinemaLMS-v1.2.0.apk"},
            {"name": "PolinemaLMS.apk", "size": 16043695, "browser_download_url": "https://github.com/ibnii/polinema_lms/releases/download/v1.2.0/PolinemaLMS.apk"},
            {"name": "SHA256SUMS.txt", "size": 171, "browser_download_url": "https://github.com/ibnii/polinema_lms/releases/download/v1.2.0/SHA256SUMS.txt"}
          ]
        }
    """.trimIndent()

    @Test
    fun parsesLatestReleaseAndPicksMainApk() {
        val release = AppUpdater.parseLatestRelease(sampleRelease)
        assertNotNull(release)
        release!!
        assertEquals("v1.2.0", release.tag)
        assertEquals("1.2.0", release.versionName)
        assertTrue(release.apkUrl.endsWith("/PolinemaLMS.apk"))
        assertEquals(16043695L, release.apkSizeBytes)
        assertTrue(release.checksumsUrl!!.endsWith("SHA256SUMS.txt"))
        assertEquals("Perubahan\n• Pengingat kustom\n• Tema terang", release.notes)
    }

    @Test
    fun rejectsReleasesWithoutApkOrFromUntrustedHosts() {
        assertNull(AppUpdater.parseLatestRelease("""{"tag_name":"v2.0.0","assets":[]}"""))
        assertNull(
            AppUpdater.parseLatestRelease(
                """{"tag_name":"v2.0.0","assets":[{"name":"PolinemaLMS.apk","browser_download_url":"https://evil.example/PolinemaLMS.apk"}]}""",
            ),
        )
        assertNull(
            AppUpdater.parseLatestRelease(
                """{"tag_name":"v2.0.0","prerelease":true,"assets":[{"name":"PolinemaLMS.apk","browser_download_url":"https://github.com/a.apk"}]}""",
            ),
        )
        assertNull(AppUpdater.parseLatestRelease("bukan json"))
        assertFalse(AppUpdater.isTrustedUrl("http://github.com/x.apk"))
        assertTrue(AppUpdater.isTrustedUrl("https://release-assets.githubusercontent.com/x"))
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(AppUpdater.isNewer("1.2.0", "1.1.0"))
        assertTrue(AppUpdater.isNewer("v1.10.0", "1.9.3"))
        assertTrue(AppUpdater.isNewer("2.0", "1.99.99"))
        assertFalse(AppUpdater.isNewer("1.1.0", "1.1.0"))
        assertFalse(AppUpdater.isNewer("1.1", "1.1.0"))
        assertFalse(AppUpdater.isNewer("1.0.9", "1.1.0"))
    }

    @Test
    fun readsChecksumForTheRequestedFile() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val sums = "$a  PolinemaLMS-v1.2.0.apk\n$b  PolinemaLMS.apk\n"
        assertEquals(b, AppUpdater.parseSha256(sums, "PolinemaLMS.apk"))
        assertEquals(a, AppUpdater.parseSha256(sums, "PolinemaLMS-v1.2.0.apk"))
        assertNull(AppUpdater.parseSha256(sums, "lain.apk"))
    }

    @Test
    fun signerCheckRequiresSharedCertificate() {
        assertTrue(AppUpdater.signersMatch(setOf("aa"), setOf("aa")))
        // Rotasi kunci: riwayat APK baru memuat sertifikat lama + baru.
        assertTrue(AppUpdater.signersMatch(setOf("aa"), setOf("aa", "bb")))
        assertFalse(AppUpdater.signersMatch(setOf("aa"), setOf("bb")))
        assertFalse(AppUpdater.signersMatch(setOf("aa"), null))
        assertFalse(AppUpdater.signersMatch(null, setOf("aa")))
        assertFalse(AppUpdater.signersMatch(emptySet(), emptySet()))
    }
}
