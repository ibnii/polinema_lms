package id.polinema.lms.core.network

import id.polinema.lms.core.model.CourseSummary
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.scraper.PresensiSnapshot
import id.polinema.lms.core.scraper.SiakadAuthResult
import id.polinema.lms.core.scraper.SiakadLoginRequiredException
import id.polinema.lms.core.scraper.SiakadPresensiScraper
import id.polinema.lms.core.scraper.SiakadScraper
import id.polinema.lms.core.scraper.SpadaScraper
import id.polinema.lms.core.scraper.TaskTreeResult
import id.polinema.lms.core.security.SessionCredentials
import id.polinema.lms.core.security.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.ProtocolException

class SessionExpiredException : Exception("Sesi mahasiswa tidak ditemukan. Silakan masuk ulang.")

class SessionCoordinator(
    private val sessionStore: SessionStore,
    private val httpClient: PolinemaHttpClient,
    private val cookieJar: PersistentCookieJar,
    private val siakadScraper: SiakadScraper?,
    private val spadaScraper: SpadaScraper,
    private val presensiScraper: SiakadPresensiScraper? = null,
) {
    private val refreshMutex = Mutex()

    init {
        sessionStore.load()?.let { saved ->
            cookieJar.seedCookies(saved.spadaCookie, saved.moodleSession)
            cookieJar.seedHostCookie(SIAKAD_HOST, saved.siakadCookie)
        }
    }

    fun currentUser(): UserProfile? = sessionStore.load()?.user

    suspend fun login(nim: String, password: String): SiakadAuthResult {
        val scraper = siakadScraper ?: return SiakadAuthResult.NetworkError("SiakadScraper tidak tersedia.")
        cookieJar.clear()
        val result = scraper.authenticate(nim, password)
        if (result !is SiakadAuthResult.Success) return result

        // Simpan cookie SiAkad dan ambil presensi sekarang, sebelum handshake SPADA membersihkan
        // cookie domain-wide `.polinema.ac.id`. Gagal di sini tidak membatalkan login.
        val siakadCookie = cookieJar.exportHeaderForHost(SIAKAD_HOST)
        prefetchPresensi()

        return try {
            val established = spadaScraper.establishSpadaAndMoodleSession(result.profile)
            val resolvedName = if (isFallbackName(result.profile) && !established.moodleUserName.isNullOrBlank()) {
                established.moodleUserName
            } else {
                result.profile.name
            }
            val finalProfile = result.profile.copy(name = resolvedName)
            sessionStore.save(
                SessionCredentials(
                    user = finalProfile,
                    spadaCookie = established.spadaCookie,
                    moodleSession = established.moodleSession,
                    lastAuthEpochMs = System.currentTimeMillis(),
                    siakadCookie = siakadCookie,
                ),
            )
            cookieJar.seedHostCookie(SIAKAD_HOST, siakadCookie)
            SiakadAuthResult.Success(finalProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SiakadAuthResult.NetworkError(
                "Login SiAkad berhasil, namun gagal menghubungkan sesi ke SPADA/Moodle: ${e.message ?: "error"}",
            )
        }
    }

    suspend fun refreshSpadaAndMoodle(authTimestampBefore: Long? = null): SessionCredentials = refreshMutex.withLock {
        val current = sessionStore.load() ?: throw SessionExpiredException()
        if (authTimestampBefore != null && current.lastAuthEpochMs > authTimestampBefore) {
            return@withLock current
        }
        val established = spadaScraper.establishSpadaAndMoodleSession(current.user)
        val healedUser = if (isFallbackName(current.user) && !established.moodleUserName.isNullOrBlank()) {
            current.user.copy(name = established.moodleUserName)
        } else {
            current.user
        }
        val updated = current.copy(
            user = healedUser,
            spadaCookie = established.spadaCookie.ifBlank { current.spadaCookie },
            moodleSession = established.moodleSession.ifBlank { current.moodleSession },
            lastAuthEpochMs = System.currentTimeMillis(),
        )
        sessionStore.save(updated)
        updated
    }

    /**
     * Sama seperti `/api/auth/me` di web: bila nama tersimpan masih cadangan ("MAHASISWA <NIM>"),
     * ambil nama asli dari menu pengguna Moodle lalu simpan. Mengembalikan profil terbaru.
     */
    suspend fun healProfileNameIfNeeded(): UserProfile? {
        val saved = sessionStore.load() ?: return null
        if (!isFallbackName(saved.user)) return saved.user
        val html = fetchMoodleHtml(spadaScraper.moodleBaseUrl)
        val name = SpadaScraper.extractMoodleUserName(html) ?: return saved.user
        val latest = sessionStore.load() ?: return null
        val healed = latest.copy(user = latest.user.copy(name = name))
        sessionStore.save(healed)
        return healed.user
    }

    suspend fun fetchMoodleResponse(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData {
        val creds = ensureSeeded()
        val first = try {
            httpClient.get(url, headers = headers)
        } catch (e: ProtocolException) {
            // Redirect berantai SPADA ↔ Moodle yang berputar ("Too many follow-up requests")
            // hampir selalu berarti sesi basi: perbarui sesi sekali lalu coba lagi.
            null
        }
        if (first != null && !isMoodleLoginRequired(first)) return first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return httpClient.get(url, headers = headers)
    }

    suspend fun fetchMoodleHtml(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): String = fetchMoodleResponse(url, headers).body

    suspend fun postMoodleForm(
        url: String,
        fields: List<Pair<String, String>>,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData {
        val creds = ensureSeeded()
        val first = httpClient.postForm(url, fields, headers)
        if (!isMoodleLoginRequired(first)) return first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return httpClient.postForm(url, fields, headers)
    }

    suspend fun postMoodleMultipart(
        url: String,
        fields: Map<String, String>,
        files: List<MultipartFilePart>,
        headers: Map<String, String> = emptyMap(),
        onProgress: ((sentBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): HttpResponseData {
        val creds = ensureSeeded()
        val first = httpClient.postMultipart(url, fields, files, headers, onProgress)
        if (!isMoodleLoginRequired(first)) return first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return httpClient.postMultipart(url, fields, files, headers, onProgress)
    }

    suspend fun postMoodleJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData {
        val creds = ensureSeeded()
        val first = httpClient.postJson(url, jsonBody, headers)
        if (!isMoodleLoginRequired(first)) return first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return httpClient.postJson(url, jsonBody, headers)
    }

    suspend fun downloadAuthenticatedFile(url: String, targetFile: File): Result<File> {
        val creds = ensureSeeded()
        val first = httpClient.downloadToFile(url, targetFile)
        if (first.isSuccess || first.exceptionOrNull() !is SessionExpiredException) return first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return httpClient.downloadToFile(url, targetFile)
    }

    suspend fun fetchTaskTree(): TaskTreeResult {
        val creds = ensureSeeded()
        val raw = runCatching { spadaScraper.fetchTaskTreeRaw() }.getOrElse { "" }
        return runCatching { SpadaScraper.parseTaskTree(raw, creds.user.classCode) }.getOrElse {
            refreshSpadaAndMoodle(creds.lastAuthEpochMs)
            val retried = spadaScraper.fetchTaskTreeRaw()
            SpadaScraper.parseTaskTree(retried, creds.user.classCode)
        }
    }

    suspend fun fetchSpadaCourses(): List<CourseSummary> {
        val creds = ensureSeeded()
        val initial = runCatching { spadaScraper.fetchCourses() }.getOrDefault(emptyList())
        if (initial.isNotEmpty()) return initial
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return spadaScraper.fetchCourses()
    }

    /** Presensi terakhir yang tersimpan (tanpa jaringan). */
    fun cachedPresensi(): PresensiSnapshot? = PresensiSnapshot.decode(sessionStore.getPresensiCache())

    /**
     * Ambil presensi dengan cookie SiAkad tersimpan lalu perbarui cache. Melempar
     * [SiakadLoginRequiredException] bila sesi SiAkad di server sudah berakhir.
     */
    suspend fun fetchPresensi(): PresensiSnapshot {
        val scraper = presensiScraper ?: error("SiakadPresensiScraper tidak tersedia.")
        if (cookieJar.exportHeaderForHost(SIAKAD_HOST).isBlank()) {
            sessionStore.load()?.siakadCookie?.let { cookieJar.seedHostCookie(SIAKAD_HOST, it) }
        }
        val snapshot = PresensiSnapshot(System.currentTimeMillis(), scraper.fetchAll())
        sessionStore.setPresensiCache(snapshot.encode())
        return snapshot
    }

    /**
     * Masuk ulang ke SiAkad saja (password dipakai sekali, tidak disimpan) bila sesi SiAkad
     * di server sudah berakhir, lalu simpan cookie barunya.
     */
    suspend fun reauthenticateSiakad(password: String): SiakadAuthResult {
        val scraper = siakadScraper ?: return SiakadAuthResult.NetworkError("SiakadScraper tidak tersedia.")
        val saved = sessionStore.load() ?: throw SessionExpiredException()
        cookieJar.clearHost(SIAKAD_HOST)
        val result = scraper.authenticate(saved.user.nim, password)
        if (result is SiakadAuthResult.Success) {
            presensiScraper?.reset()
            val cookie = cookieJar.exportHeaderForHost(SIAKAD_HOST)
            sessionStore.load()?.let { sessionStore.save(it.copy(siakadCookie = cookie)) }
        }
        return result
    }

    private suspend fun prefetchPresensi() {
        if (presensiScraper == null) return
        try {
            withTimeoutOrNull(PRESENSI_PREFETCH_TIMEOUT_MS) {
                val snapshot = PresensiSnapshot(System.currentTimeMillis(), presensiScraper.fetchAll())
                sessionStore.setPresensiCache(snapshot.encode())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Presensi bisa diambil lagi dari layarnya; login tetap lanjut.
        }
    }

    fun logout() {
        cookieJar.clear()
        sessionStore.clear()
    }

    private fun ensureSeeded(): SessionCredentials {
        val saved = sessionStore.load() ?: throw SessionExpiredException()
        val missingSpada = cookieJar.exportHeaderForHost("slc.polinema.ac.id").isBlank() && saved.spadaCookie.isNotBlank()
        val missingMoodle = cookieJar.exportHeaderForHost("lmsslc.polinema.ac.id").isBlank() && saved.moodleSession.isNotBlank()
        if (missingSpada || missingMoodle) {
            cookieJar.seedCookies(saved.spadaCookie, saved.moodleSession)
        }
        return saved
    }

    companion object {
        private const val SIAKAD_HOST = "siakad.polinema.ac.id"
        private const val PRESENSI_PREFETCH_TIMEOUT_MS = 15_000L

        /** Nama cadangan SiAkad ("MAHASISWA <NIM>") atau kosong: belum ada nama asli. */
        fun isFallbackName(user: UserProfile): Boolean =
            user.name.isBlank() || user.name.trim().startsWith("MAHASISWA ${user.nim}", ignoreCase = true)

        fun isMoodleLoginRequired(res: HttpResponseData): Boolean {
            if (res.finalUrl.contains("/login/index.php", ignoreCase = true)) return true
            if (res.code == 401) return true
            val lower = res.body.lowercase()
            return lower.contains("/login/index.php") &&
                (lower.contains("username") || lower.contains("log in"))
        }
    }
}
