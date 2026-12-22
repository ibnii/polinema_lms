package id.polinema.lms

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.database.CacheJanitor
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.network.IntermediateAwareTrustManager
import id.polinema.lms.core.network.CampusCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import id.polinema.lms.core.network.SessionCoordinator
import id.polinema.lms.core.notification.DeadlineReminderScheduler
import id.polinema.lms.core.notification.NewTaskWorker
import id.polinema.lms.core.notification.NotificationHelper
import id.polinema.lms.core.notification.TaskSyncRunner
import id.polinema.lms.core.scraper.MoodleAssignScraper
import id.polinema.lms.core.scraper.MoodleAssignStatusScraper
import id.polinema.lms.core.scraper.MoodleChatScraper
import id.polinema.lms.core.scraper.MoodleCourseScraper
import id.polinema.lms.core.scraper.MoodleGradesScraper
import id.polinema.lms.core.scraper.MoodleSubmitScraper
import id.polinema.lms.core.scraper.SiakadPresensiScraper
import id.polinema.lms.core.scraper.SiakadScraper
import id.polinema.lms.core.scraper.SpadaScraper
import id.polinema.lms.core.security.LocalFileWiper
import id.polinema.lms.core.security.SecureSessionStore
import id.polinema.lms.core.security.SessionScope
import id.polinema.lms.core.security.SessionStore
import id.polinema.lms.core.ui.theme.ThemeStore
import id.polinema.lms.core.viewer.AuthenticatedImageLoader
import id.polinema.lms.feature.settings.SettingsController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Alamat server kampus; test mengarahkannya ke MockWebServer. */
data class Endpoints(
    val siakad: String = SiakadScraper.SIAKAD_BASE_URL,
    val spada: String = SpadaScraper.SPADA_BASE_URL,
    val moodle: String = SpadaScraper.MOODLE_BASE_URL,
    val allowedHosts: Set<String> = CampusCookieJar.DEFAULT_ALLOWED_HOSTS,
)

class AppContainer(
    private val appContext: Context,
    internal val endpoints: Endpoints = Endpoints(),
    openDatabase: () -> AppDatabase = { AppDatabase.build(appContext) },
    openSessionStore: () -> SessionStore = { SecureSessionStore(appContext) },
) {
    val database: AppDatabase by lazy(openDatabase)
    val sessionStore: SessionStore by lazy(openSessionStore)
    val themeStore: ThemeStore by lazy { ThemeStore(appContext, savedByOldVersion = { sessionStore.getThemeMode() }) }

    val cacheJanitor: CacheJanitor by lazy { CacheJanitor(appContext.cacheDir, database) }

    /** Pekerjaan milik akun yang sedang masuk, dibatalkan saat logout. */
    val sessionScope = SessionScope()

    /** Hidup selama proses; hanya untuk logout, yang harus selesai walau layarnya sudah hilang. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Naik setiap login dan logout. Layar membuat ulang semua ViewModel saat nilainya berubah. */
    private val _sessionGeneration = MutableStateFlow(0)
    val sessionGeneration: StateFlow<Int> = _sessionGeneration.asStateFlow()

    /** true setelah sesi tersimpan selesai dibaca (Keystore lambat, jadi tidak di main thread). */
    private val _sessionReady = MutableStateFlow(false)
    val sessionReady: StateFlow<Boolean> = _sessionReady.asStateFlow()

    suspend fun prepareSession(): Boolean = withContext(Dispatchers.Default) {
        val nim = sessionStore.load()?.user?.nim
        if (nim != null && database.syncMetaDao().getValue(KEY_DATA_OWNER) == null) database.syncMetaDao().putValue(KEY_DATA_OWNER, nim)
        _sessionReady.value = true
        nim != null
    }

    /**
     * Dipanggil setelah login berhasil. Sesi bisa hilang tanpa logout (mis. kunci Keystore rusak),
     * jadi data akun sebelumnya dihapus di sini bila pemiliknya berbeda atau tidak diketahui.
     */
    suspend fun claimLocalData(nim: String) = withContext(Dispatchers.IO) {
        if (database.syncMetaDao().getValue(KEY_DATA_OWNER) != nim) {
            database.clearAllTablesSafely()
            LocalFileWiper.wipeAccountFiles(appContext.cacheDir)
        }
        database.syncMetaDao().putValue(KEY_DATA_OWNER, nim)
    }

    fun onLoggedIn() {
        _sessionGeneration.update { it + 1 }
    }

    private val _isLoggingOut = MutableStateFlow(false)
    val isLoggingOut: StateFlow<Boolean> = _isLoggingOut.asStateFlow()

    /** Hentikan semua pekerjaan akun ini, tunggu selesai, baru hapus datanya. */
    fun logout() {
        if (!_isLoggingOut.compareAndSet(false, true)) return
        appScope.launch {
            try {
                SettingsController(sessionStore, database, ::stopSessionWork).confirmLogout()
            } finally {
                _isLoggingOut.value = false
                _sessionGeneration.update { it + 1 }
            }
        }
    }

    private suspend fun stopSessionWork() {
        NewTaskWorker.cancelPeriodic(appContext)
        sessionScope.cancelAndJoinAll()
        withContext(Dispatchers.IO) {
            deadlineScheduler.cancelEverything()
            cookieJar.clear()
            moodleChatScraper.clearCache()
            imageLoader.clearMemory()
            LocalFileWiper.wipeAccountFiles(appContext.cacheDir)
            NotificationManagerCompat.from(appContext).cancelAll()
        }
    }

    /** Cache isi layar milik akun yang sedang masuk; buat baru untuk tiap ViewModel. */
    fun newPageCache(): PageCache = PageCache(database.pageCacheDao()) { sessionStore.load()?.user?.nim }

    val cookieJar: CampusCookieJar by lazy { CampusCookieJar(endpoints.allowedHosts) }
    val httpClient: PolinemaHttpClient by lazy {
        PolinemaHttpClient(cookieJar, trustManager = buildTrustManager())
    }

    /** TLS selalu aktif: trust manager sistem + fallback intermediate CA kampus yang dibundel. */
    private fun buildTrustManager() = runCatching {
        val intermediates = IntermediateAwareTrustManager.parsePem(
            appContext.resources.openRawResource(R.raw.polinema_intermediates),
        )
        IntermediateAwareTrustManager(IntermediateAwareTrustManager.systemDefault(), intermediates)
    }.getOrNull()

    val siakadScraper: SiakadScraper by lazy { SiakadScraper(httpClient, endpoints.siakad) }
    val spadaScraper: SpadaScraper by lazy { SpadaScraper(httpClient, endpoints.spada, endpoints.moodle) }
    val siakadPresensiScraper: SiakadPresensiScraper by lazy {
        SiakadPresensiScraper(
            client = httpClient,
            baseUrl = endpoints.siakad,
            loadPageUrl = sessionStore::getPresensiPageUrl,
            savePageUrl = sessionStore::setPresensiPageUrl,
        )
    }

    val sessionCoordinator: SessionCoordinator by lazy {
        SessionCoordinator(
            sessionStore = sessionStore,
            httpClient = httpClient,
            cookieJar = cookieJar,
            siakadScraper = siakadScraper,
            spadaScraper = spadaScraper,
            presensiScraper = siakadPresensiScraper,
        )
    }

    val moodleCourseScraper: MoodleCourseScraper by lazy { MoodleCourseScraper(sessionCoordinator, endpoints.moodle) }
    val moodleAssignStatusScraper: MoodleAssignStatusScraper by lazy { MoodleAssignStatusScraper(sessionCoordinator, endpoints.moodle) }
    val moodleAssignScraper: MoodleAssignScraper by lazy { MoodleAssignScraper(sessionCoordinator, endpoints.moodle) }
    val moodleSubmitScraper: MoodleSubmitScraper by lazy { MoodleSubmitScraper(sessionCoordinator, endpoints.moodle) }
    val moodleGradesScraper: MoodleGradesScraper by lazy { MoodleGradesScraper(sessionCoordinator, endpoints.moodle) }
    val moodleChatScraper: MoodleChatScraper by lazy { MoodleChatScraper(sessionCoordinator, endpoints.moodle) }

    val imageLoader: AuthenticatedImageLoader by lazy {
        AuthenticatedImageLoader(sessionCoordinator, appContext.cacheDir)
    }

    val deadlineScheduler: DeadlineReminderScheduler by lazy { DeadlineReminderScheduler(appContext) }
    val notificationHelper: NotificationHelper by lazy { NotificationHelper(appContext) }

    /** Satu-satunya pintu sinkron: ambil data, beri tahu tugas baru, lalu pasang pengingat. */
    val taskSyncRunner: TaskSyncRunner by lazy {
        TaskSyncRunner(
            engine = taskSyncEngine,
            database = database,
            sessionStore = sessionStore,
            scheduler = deadlineScheduler,
            notifications = notificationHelper,
            sessionScope = sessionScope,
        )
    }

    val taskSyncEngine: TaskSyncEngine by lazy {
        TaskSyncEngine(
            taskDao = database.taskDao(),
            courseDao = database.courseDao(),
            notificationLogDao = database.notificationLogDao(),
            syncMetaDao = database.syncMetaDao(),
            // Default: pemakaian pertama ikut menyiapkan klien jaringan (TLS), jangan di main thread.
            fetchTasks = {
                withContext(Dispatchers.Default) {
                    val res = sessionCoordinator.fetchTaskTree()
                    res.tasks to res.detectedClass
                }
            },
            fetchCourses = {
                withContext(Dispatchers.Default) { sessionCoordinator.fetchSpadaCourses() }
            },
            verifyTask = { cmid, userClass ->
                sessionCoordinator.priority.background { moodleAssignStatusScraper.verifyTaskStatus(cmid, userClass) }
            },
        )
    }

    private companion object {
        const val KEY_DATA_OWNER = "data_owner_nim"
    }
}
