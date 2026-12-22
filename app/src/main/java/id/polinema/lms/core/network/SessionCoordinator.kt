package id.polinema.lms.core.network

import id.polinema.lms.core.model.CourseSummary
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.scraper.MoodleCourseScraper
import id.polinema.lms.core.scraper.PresensiSnapshot
import id.polinema.lms.core.scraper.SiakadAuthResult
import id.polinema.lms.core.scraper.SiakadLoginRequiredException
import id.polinema.lms.core.scraper.SiakadPresensiScraper
import id.polinema.lms.core.scraper.SiakadScraper
import id.polinema.lms.core.scraper.SpadaScraper
import id.polinema.lms.core.scraper.TaskTreeResult
import id.polinema.lms.core.security.SessionCredentials
import id.polinema.lms.core.security.SessionStore
import java.io.File
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.ProtocolException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class SessionExpiredException : Exception("Sesi mahasiswa tidak ditemukan. Silakan masuk ulang."), HasUserMessage

/** Moodle tetap meminta login setelah sesi SPADA diperbarui. */
class MoodleLoginRequiredException : Exception("Moodle meminta login ulang. Coba lagi sebentar lagi."), HasUserMessage

class SessionCoordinator(
    private val sessionStore: SessionStore,
    private val httpClient: PolinemaHttpClient,
    private val cookieJar: CampusCookieJar,
    private val siakadScraper: SiakadScraper?,
    private val spadaScraper: SpadaScraper,
    private val presensiScraper: SiakadPresensiScraper? = null,
) {
    private val refreshMutex = Mutex()

    /** Dipakai verifikasi latar supaya mengalah pada halaman yang sedang dibuka pengguna. */
    val priority = RequestPriority()

    /** Daftar SPADA yang sedang diambil; handshake menunggu supaya cookie balasannya tidak tertimpa. */
    private val spadaInFlight = MutableStateFlow(0)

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

        // Simpan cookie SiAkad sebelum handshake SPADA membersihkan cookie domain-wide
        // `.polinema.ac.id`. Presensi tidak diambil di sini (memperlambat login); layar Presensi
        // mengambilnya sendiri dengan cookie tersimpan ini saat dibuka.
        val siakadCookie = cookieJar.exportHeaderForHost(SIAKAD_HOST)

        // Sesi SPADA/Moodle disambungkan oleh permintaan pertama (lihat [ensureSession]), jadi Beranda
        // bisa langsung dibuka tanpa menunggu handshake-nya.
        sessionStore.save(
            SessionCredentials(
                user = result.profile,
                spadaCookie = "",
                moodleSession = "",
                lastAuthEpochMs = NOT_CONNECTED,
                siakadCookie = siakadCookie,
            ),
        )
        cookieJar.seedHostCookie(SIAKAD_HOST, siakadCookie)
        return result
    }

    suspend fun refreshSpadaAndMoodle(authTimestampBefore: Long? = null): SessionCredentials = refreshMutex.withLock {
        val current = sessionStore.load() ?: throw SessionExpiredException()
        if (authTimestampBefore != null && current.lastAuthEpochMs > authTimestampBefore) {
            return@withLock current
        }
        withTimeoutOrNull(SPADA_DRAIN_TIMEOUT_MS) { spadaInFlight.first { it == 0 } }
        val established = spadaScraper.establishSpadaAndMoodleSession(current.user)
        val healedUser = if (isFallbackName(current.user) && !established.moodleUserName.isNullOrBlank()) {
            current.user.copy(name = established.moodleUserName)
        } else {
            current.user
        }
        updateSession { latest ->
            // Pengguna berganti akun selagi handshake berjalan: jangan timpa sesi akun baru.
            if (latest.user.nim != current.user.nim) throw SessionExpiredException()
            latest.copy(
                user = healedUser,
                spadaCookie = established.spadaCookie.ifBlank { latest.spadaCookie },
                moodleSession = established.moodleSession.ifBlank { latest.moodleSession },
                lastAuthEpochMs = System.currentTimeMillis(),
            )
        } ?: throw SessionExpiredException()
    }

    /**
     * Baca-ubah-simpan sesi secara utuh: scraper berjalan di beberapa thread, jadi pembaruan cookie
     * SPADA dan SiAkad tidak boleh saling menimpa. Null bila pengguna sudah logout.
     */
    @Synchronized
    private fun updateSession(transform: (SessionCredentials) -> SessionCredentials): SessionCredentials? =
        sessionStore.load()?.let(transform)?.also(sessionStore::save)

    /**
     * Sama seperti `/api/auth/me` di web: bila nama tersimpan masih cadangan ("MAHASISWA <NIM>"),
     * ambil nama asli dari menu pengguna Moodle lalu simpan. Mengembalikan profil terbaru.
     */
    suspend fun healProfileNameIfNeeded(): UserProfile? {
        val saved = sessionStore.load() ?: return null
        if (!isFallbackName(saved.user)) return saved.user
        val html = fetchMoodleHtml(spadaScraper.moodleBaseUrl)
        val name = withContext(Dispatchers.Default) { SpadaScraper.extractMoodleUserName(html) } ?: return saved.user
        return updateSession { it.copy(user = it.user.copy(name = name)) }?.user
    }

    suspend fun fetchMoodleResponse(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData = priority.foreground {
        val creds = ensureSession()
        val first = try {
            httpClient.get(url, headers = headers)
        } catch (e: ProtocolException) {
            // Redirect berantai SPADA ↔ Moodle yang berputar ("Too many follow-up requests")
            // hampir selalu berarti sesi basi: perbarui sesi sekali lalu coba lagi.
            null
        }
        if (first != null && !needsLogin(first)) return@foreground first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        httpClient.get(url, headers = headers).also { second ->
            // Halaman biasa yang kebetulan memuat tautan login tetap punya tautan keluar.
            if (needsLogin(second) && !second.body.contains("/login/logout.php")) throw MoodleLoginRequiredException()
        }
    }

    suspend fun fetchMoodleHtml(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): String = fetchMoodleResponse(url, headers).body

    suspend fun postMoodleForm(
        url: String,
        fields: List<Pair<String, String>>,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData = priority.foreground {
        val creds = ensureSession()
        val first = httpClient.postForm(url, fields, headers)
        if (!needsLogin(first)) return@foreground first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        httpClient.postForm(url, fields, headers)
    }

    suspend fun postMoodleMultipart(
        url: String,
        fields: Map<String, String>,
        files: List<MultipartFilePart>,
        headers: Map<String, String> = emptyMap(),
        onProgress: ((sentBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): HttpResponseData = priority.foreground {
        val creds = ensureSession()
        val first = httpClient.postMultipart(url, fields, files, headers, onProgress)
        if (!needsLogin(first)) return@foreground first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        httpClient.postMultipart(url, fields, files, headers, onProgress)
    }

    suspend fun postMoodleJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData = priority.foreground {
        val creds = ensureSession()
        val first = httpClient.postJson(url, jsonBody, headers)
        if (!needsLogin(first)) return@foreground first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        httpClient.postJson(url, jsonBody, headers)
    }

    /** Unduh berkas, atau pakai salinan di cache bila isinya masih sama (juga saat offline). */
    suspend fun downloadAuthenticatedFile(
        url: String,
        targetFile: File,
        nameFor: ((finalUrl: String, disposition: String?, contentType: String?) -> String)? = null,
        onProgress: (Float?) -> Unit = {},
    ): Result<File> {
        // Revisi materi ada di URL-nya: isi URL yang sama tidak pernah berubah.
        if (DownloadPaths.isImmutable(url) && targetFile.length() > 0L) {
            targetFile.setLastModified(System.currentTimeMillis())
            return Result.success(targetFile)
        }
        val creds = ensureSession()
        val first = httpClient.downloadToFile(url, targetFile, reuseCached = true, nameFor = nameFor, onProgress = onProgress)
        if (first.isSuccess || first.exceptionOrNull() !is SessionExpiredException) return first
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return httpClient.downloadToFile(url, targetFile, reuseCached = true, nameFor = nameFor, onProgress = onProgress)
    }

    private val downloadLocks = ConcurrentHashMap<String, Mutex>()

    /**
     * Unduh materi atau lampiran ke `cache/downloads/` dengan nama yang diberikan server. Halaman
     * perantara `mod/resource` diikuti sekali ke berkasnya. Permintaan kedua untuk [url] yang sama
     * menunggu yang pertama, lalu memakai hasilnya.
     */
    suspend fun downloadMaterial(
        cacheDir: File,
        url: String,
        title: String,
        onProgress: (Float?) -> Unit = {},
    ): Result<File> = downloadLocks.getOrPut(url) { Mutex() }.withLock {
        val target = DownloadPaths.cachedFor(cacheDir, url) ?: DownloadPaths.targetFor(cacheDir, url, title, "materi.bin")
        val nameFor = { finalUrl: String, disposition: String?, type: String? ->
            DownloadPaths.resolveName(title, disposition, finalUrl, type)
        }
        val first = downloadAuthenticatedFile(url, target, nameFor, onProgress)
        val page = first.exceptionOrNull() as? HtmlInsteadOfFileException ?: return@withLock first
        val fileUrl = withContext(Dispatchers.Default) { MoodleCourseScraper.findResourceFile(page.html, page.finalUrl) }
            ?: return@withLock first
        // Dicari dari URL berkasnya, bukan halamannya: revisi baru punya URL baru.
        val fileTarget = DownloadPaths.cachedFor(cacheDir, fileUrl) ?: DownloadPaths.targetFor(cacheDir, fileUrl, title, "materi.bin")
        downloadAuthenticatedFile(fileUrl, fileTarget, nameFor, onProgress)
    }

    suspend fun fetchTaskTree(): TaskTreeResult = withContext(Dispatchers.Default) {
        val creds = ensureSession()
        val raw = orIfSessionSuspect("") { trackSpada { spadaScraper.fetchTaskTreeRaw() } }
        runCatching { SpadaScraper.parseTaskTree(raw, creds.user.classCode) }.getOrElse {
            refreshSpadaAndMoodle(creds.lastAuthEpochMs)
            val retried = spadaScraper.fetchTaskTreeRaw()
            SpadaScraper.parseTaskTree(retried, creds.user.classCode)
        }
    }

    suspend fun fetchSpadaCourses(): List<CourseSummary> {
        val creds = ensureSession()
        val initial = orIfSessionSuspect(emptyList()) { trackSpada { spadaScraper.fetchCourses() } }
        if (initial.isNotEmpty()) return initial
        refreshSpadaAndMoodle(creds.lastAuthEpochMs)
        return spadaScraper.fetchCourses()
    }

    /**
     * Jalankan [block]; kegagalan yang mungkin akibat sesi basi menjadi [fallback] (pemanggil lalu
     * memperbarui sesi). Server tak terjangkau/timeout dilempar langsung: login ulang tidak akan
     * menolong dan hanya melipatgandakan waktu tunggu.
     */
    private suspend fun <T> orIfSessionSuspect(fallback: T, block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: InterruptedIOException) {
        throw e
    } catch (e: ConnectException) {
        throw e
    } catch (e: UnknownHostException) {
        throw e
    } catch (_: Exception) {
        fallback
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
        val snapshot = PresensiSnapshot(
            System.currentTimeMillis(),
            PresensiSnapshot.mergeWithCache(scraper.fetchAll(), cachedPresensi()?.semesters.orEmpty()),
        )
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
            updateSession { it.copy(siakadCookie = cookie) }
        }
        return result
    }

    fun logout() {
        cookieJar.clear()
        sessionStore.clear()
    }

    private suspend fun needsLogin(res: HttpResponseData): Boolean =
        withContext(Dispatchers.Default) { isMoodleLoginRequired(res) }

    /** Sesi siap pakai; setelah login baru, sambungkan SPADA/Moodle dulu (sekali untuk semua pemanggil). */
    private suspend fun ensureSession(): SessionCredentials {
        val saved = ensureSeeded()
        return if (saved.lastAuthEpochMs == NOT_CONNECTED) refreshSpadaAndMoodle(NOT_CONNECTED) else saved
    }

    private suspend fun <T> trackSpada(block: suspend () -> T): T {
        spadaInFlight.update { it + 1 }
        try {
            return block()
        } finally {
            spadaInFlight.update { it - 1 }
        }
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

        /** Nilai `lastAuthEpochMs` saat SiAkad sudah masuk tetapi SPADA/Moodle belum disambungkan. */
        private const val NOT_CONNECTED = 0L
        private const val SPADA_DRAIN_TIMEOUT_MS = 10_000L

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
