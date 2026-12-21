package id.polinema.lms

import android.content.Context
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.network.IntermediateAwareTrustManager
import id.polinema.lms.core.network.PersistentCookieJar
import id.polinema.lms.core.network.PolinemaHttpClient
import id.polinema.lms.core.network.SessionCoordinator
import id.polinema.lms.core.notification.DeadlineReminderScheduler
import id.polinema.lms.core.notification.NotificationHelper
import id.polinema.lms.core.scraper.MoodleAssignScraper
import id.polinema.lms.core.scraper.MoodleAssignStatusScraper
import id.polinema.lms.core.scraper.MoodleChatScraper
import id.polinema.lms.core.scraper.MoodleCourseScraper
import id.polinema.lms.core.scraper.MoodleGradesScraper
import id.polinema.lms.core.scraper.MoodleSubmitScraper
import id.polinema.lms.core.scraper.SiakadPresensiScraper
import id.polinema.lms.core.scraper.SiakadScraper
import id.polinema.lms.core.scraper.SpadaScraper
import id.polinema.lms.core.security.SecureSessionStore
import id.polinema.lms.core.security.SessionStore
import id.polinema.lms.core.viewer.AuthenticatedImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppContainer(private val appContext: Context) {
    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val sessionStore: SessionStore by lazy { SecureSessionStore(appContext) }
    /** Cache isi layar milik akun yang sedang masuk; buat baru untuk tiap ViewModel. */
    fun newPageCache(): PageCache = PageCache(database.pageCacheDao()) { sessionStore.load()?.user?.nim }

    val cookieJar: PersistentCookieJar by lazy { PersistentCookieJar() }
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

    val siakadScraper: SiakadScraper by lazy { SiakadScraper(httpClient) }
    val spadaScraper: SpadaScraper by lazy { SpadaScraper(httpClient) }
    val siakadPresensiScraper: SiakadPresensiScraper by lazy {
        SiakadPresensiScraper(
            client = httpClient,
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

    val moodleCourseScraper: MoodleCourseScraper by lazy { MoodleCourseScraper(sessionCoordinator) }
    val moodleAssignStatusScraper: MoodleAssignStatusScraper by lazy { MoodleAssignStatusScraper(sessionCoordinator) }
    val moodleAssignScraper: MoodleAssignScraper by lazy { MoodleAssignScraper(sessionCoordinator) }
    val moodleSubmitScraper: MoodleSubmitScraper by lazy { MoodleSubmitScraper(sessionCoordinator) }
    val moodleGradesScraper: MoodleGradesScraper by lazy { MoodleGradesScraper(sessionCoordinator) }
    val moodleChatScraper: MoodleChatScraper by lazy { MoodleChatScraper(sessionCoordinator) }

    val imageLoader: AuthenticatedImageLoader by lazy {
        AuthenticatedImageLoader(sessionCoordinator, appContext.cacheDir)
    }

    val deadlineScheduler: DeadlineReminderScheduler by lazy { DeadlineReminderScheduler(appContext) }
    val notificationHelper: NotificationHelper by lazy { NotificationHelper(appContext) }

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
}
