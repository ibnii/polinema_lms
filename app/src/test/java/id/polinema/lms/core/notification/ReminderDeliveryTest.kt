package id.polinema.lms.core.notification

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.database.NotificationLogEntity
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.AdaptiveConcurrencyLimiter
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.ReminderRule
import id.polinema.lms.core.model.TaskItem
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.scraper.VerifiedTaskStatus
import id.polinema.lms.core.security.InMemorySessionStore
import id.polinema.lms.core.security.SessionCredentials
import id.polinema.lms.core.security.SessionStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

class FakeSyncApp : Application(), SyncServicesProvider {
    lateinit var db: AppDatabase
    val store = InMemorySessionStore()
    var remote: () -> List<TaskItem> = { emptyList() }
    val runner by lazy {
        TaskSyncRunner(
            engine = TaskSyncEngine(
                taskDao = db.taskDao(),
                courseDao = db.courseDao(),
                notificationLogDao = db.notificationLogDao(),
                syncMetaDao = db.syncMetaDao(),
                fetchTasks = { remote() to "TI 2G" },
                fetchCourses = { emptyList() },
                verifyTask = { _, _ -> VerifiedTaskStatus(TaskStatus.PENDING, null, false) },
                limiter = AdaptiveConcurrencyLimiter(minSpacingMs = 0),
                retryBackoffMs = 0,
            ),
            database = db,
            sessionStore = store,
            scheduler = DeadlineReminderScheduler(this),
            notifications = NotificationHelper(this),
        )
    }

    override fun taskSyncRunner() = runner
    override fun sessionStore(): SessionStore = store
    override fun database() = db
}

/** Alur nyata sinkron → notifikasi → pengingat, dari Room sampai NotificationManager. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = FakeSyncApp::class)
class ReminderDeliveryTest {

    private lateinit var app: FakeSyncApp
    private val now = System.currentTimeMillis()
    private val hour = 3_600_000L

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().build())
        app.db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        app.store.save(SessionCredentials(UserProfile("1", "a@b.c", "A", "TI", "TI 2G"), "S=1", "M=2", 1L))
        app.store.setReminderRules(listOf(ReminderRule(1440, true), ReminderRule(360, true)))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() = app.db.close()

    private fun posted(): List<Notification> =
        shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications

    private fun titles() = posted().map { it.extras.getString(Notification.EXTRA_TITLE).orEmpty() }

    private fun workIds() = WorkManager.getInstance(app).getWorkInfosByTag(DeadlineReminderScheduler.TAG_DEADLINE).get()
        .filter { it.state == WorkInfo.State.ENQUEUED }.map { it.id }.toSet()

    private fun task(cmid: String, deadline: Long?, status: TaskStatus = TaskStatus.PENDING, firstSeen: Long = 1L) = TaskEntity(
        cmid = cmid, courseId = "1", courseTitle = "MK", meetingTitle = "P", title = "T$cmid",
        deadlineRaw = "-", deadlineEpochMs = deadline, status = status, submissionInfo = null,
        url = "u", isWrongClass = false, verified = true, firstSeenAt = firstSeen, lastSyncedAt = 1L,
    )

    private fun save(vararg tasks: TaskEntity) = runBlocking { app.db.taskDao().insertAll(tasks.toList()) }

    private fun key(cmid: String, minutes: Int, deadline: Long) =
        PlannedReminder(cmid, minutes, deadline - minutes * 60_000L, 0L).logKey

    // --- 4a

    @Test
    fun postponedDeadlineGetsItsOwnReminder() = runBlocking {
        val first = now + 23 * hour
        save(task("1", first))
        DeadlineNotifier.deliver(app, "1", 1440, key("1", 1440, first), now)
        assertEquals(1, posted().size)

        val postponed = first + 72 * hour
        save(task("1", postponed))
        shadowOf(app.getSystemService(NotificationManager::class.java)).also { app.getSystemService(NotificationManager::class.java).cancelAll() }
        DeadlineNotifier.deliver(app, "1", 1440, key("1", 1440, postponed), postponed - 24 * hour)
        assertEquals(1, posted().size)
    }

    // --- 4b

    @Test
    fun missedReminderIsShownOnceWithTheRealTimeLeft() = runBlocking {
        // HP mati saat pengingat 24 jam dan 6 jam seharusnya tampil; sisa 5 jam.
        save(task("1", now + 5 * hour))
        app.runner.rescheduleReminders(nowMs = now)
        assertEquals(listOf("5 jam menuju deadline · MK"), titles())
        app.getSystemService(NotificationManager::class.java).cancelAll()
        app.runner.rescheduleReminders(nowMs = now + 60_000)
        assertTrue(posted().isEmpty())
    }

    @Test
    fun reminderSentByThePreviousAppVersionIsNotRepeated() = runBlocking {
        val deadline = now + 5 * hour
        save(task("1", deadline))
        for ((suffix, at) in listOf("24h" to deadline - 24 * hour, "6h" to deadline - 6 * hour)) {
            app.db.notificationLogDao().markSent(NotificationLogEntity("due_1_$suffix", "1", "DEADLINE", at + 1_000))
        }
        app.runner.rescheduleReminders(nowMs = now)
        assertTrue(titles().toString(), posted().isEmpty())
    }

    @Test
    fun taskFirstSeenAfterTheReminderTimeIsNotTreatedAsMissed() = runBlocking {
        save(task("1", now + 5 * hour, firstSeen = now - 60_000))
        app.runner.rescheduleReminders(nowMs = now)
        assertTrue(posted().isEmpty())
    }

    @Test
    fun changingSettingsDoesNotFireOldReminders() = runBlocking {
        save(task("1", now + 5 * hour))
        app.runner.rescheduleReminders(skipMissed = { true }, nowMs = now)
        app.runner.rescheduleReminders(nowMs = now)
        assertTrue(posted().isEmpty())
    }

    // --- 4c

    @Test
    fun reminderIsNotLoggedWhenNotificationsAreBlocked() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val deadline = now + 6 * hour
        save(task("1", deadline))
        val logKey = key("1", 360, deadline)
        DeadlineNotifier.deliver(app, "1", 360, logKey, now)
        assertFalse(app.db.notificationLogDao().hasSent(logKey))
    }

    // --- 4d

    @Test
    fun lateReminderSaysHowMuchTimeIsReallyLeft() = runBlocking {
        val deadline = now + 3 * hour + 20 * 60_000
        save(task("1", deadline, TaskStatus.DRAFT))
        DeadlineNotifier.deliver(app, "1", 1440, key("1", 1440, deadline), now)
        assertEquals(listOf("3 jam 20 menit menuju deadline · MK"), titles())
        assertTrue(posted().single().extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("Draft, belum dikirim final"))
    }

    // --- 12

    @Test
    fun hiddenTasksAreNotRemindedUntilShownAgain() = runBlocking {
        val deadline = now + 40 * hour
        save(task("1", deadline))
        HiddenTasks.setHidden(app.db.syncMetaDao(), "1", true)
        app.runner.rescheduleReminders(nowMs = now)
        assertTrue(workIds().isEmpty())
        DeadlineNotifier.deliver(app, "1", 1440, key("1", 1440, deadline), deadline - 24 * hour)
        assertTrue(posted().isEmpty())

        HiddenTasks.setHidden(app.db.syncMetaDao(), "1", false)
        app.runner.rescheduleReminders(nowMs = now)
        assertEquals(2, workIds().size)
    }

    // --- 39

    @Test
    fun unchangedRemindersKeepTheirScheduledWork() = runBlocking {
        save(task("1", now + 40 * hour), task("2", now + 50 * hour))
        app.runner.rescheduleReminders(nowMs = now)
        val before = workIds()
        assertEquals(4, before.size)
        app.runner.rescheduleReminders(nowMs = now + 60_000)
        assertEquals(before, workIds())

        save(task("2", now + 60 * hour))
        app.runner.rescheduleReminders(nowMs = now + 120_000)
        assertEquals(4, workIds().size)
        assertEquals(2, workIds().intersect(before).size)
    }

    // --- 9, 10

    private fun item(cmid: String) = TaskItem(
        id = "mod_$cmid", cmid = cmid, courseId = "1", course = "MK", meeting = "P", title = "T$cmid",
        deadlineRaw = "-", deadlineEpochMs = now + 100 * hour, status = TaskStatus.PENDING,
        submissionInfo = null, url = "u", isWrongClass = false, verified = false,
    )

    @Test
    fun syncNotifiesNewTasksAndSchedulesTheirReminders() = runBlocking {
        app.remote = { listOf(item("1")) }
        app.runner.sync(verifyLimit = 5, nowMs = now)
        assertTrue(posted().isEmpty())
        app.remote = { listOf(item("1"), item("2")) }
        app.runner.sync(verifyLimit = 5, nowMs = now + 1_000)
        assertEquals(listOf("Tugas Baru · MK"), titles())
        assertEquals(4, workIds().size)
        assertTrue(app.db.notificationLogDao().hasSent("new_2"))
    }

    @Test
    fun newTaskIsReportedLaterWhenItsNotificationCouldNotBeShown() = runBlocking {
        app.remote = { listOf(item("1")) }
        app.runner.sync(verifyLimit = 5, nowMs = now)
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.remote = { listOf(item("1"), item("2")) }
        app.runner.sync(verifyLimit = 5, nowMs = now + 1_000)
        assertFalse(app.db.notificationLogDao().hasSent("new_2"))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.runner.sync(verifyLimit = 5, nowMs = now + 2_000)
        assertEquals(listOf("Tugas Baru · MK"), titles())
    }

    // --- 11, 61 (NewTaskWorker)

    private fun runWorker(attempt: Int = 0) = runBlocking {
        TestListenableWorkerBuilder<NewTaskWorker>(app).setRunAttemptCount(attempt).build().doWork()
    }

    @Test
    fun failedBackgroundSyncIsRecordedAndClearedBySuccess() = runBlocking {
        app.remote = { throw IOException("connection reset") }
        assertEquals(ListenableWorker.Result.success(), runWorker())
        val problem = SyncHealth.read(app.db.syncMetaDao())
        assertNotNull(problem)
        assertFalse(problem!!.message.contains("connection reset"))
        assertTrue(posted().isEmpty())

        app.remote = { listOf(item("1")) }
        runWorker()
        assertNull(SyncHealth.read(app.db.syncMetaDao()))
    }

    @Test
    fun syncFailingForMoreThanADayIsNotifiedOnce() = runBlocking {
        app.remote = { error("Struktur berubah") }
        app.db.syncMetaDao().putValue(SyncHealth.KEY_FAILING_SINCE, (now - 25 * hour).toString())
        runWorker(attempt = 5)
        runWorker(attempt = 5)
        assertEquals(listOf("Tugas belum tersinkron lebih dari sehari"), titles())
    }

    @Test
    fun workerDoesNothingAfterLogout() = runBlocking {
        app.store.clear()
        app.remote = { error("tidak boleh dipanggil") }
        assertEquals(ListenableWorker.Result.success(), runWorker())
        assertNull(SyncHealth.read(app.db.syncMetaDao()))
    }

    // --- 61 (RescheduleReceiver)

    @Test
    fun rebootReinstallsRemindersAndShowsTheMissedOne() {
        save(task("1", now + 5 * hour), task("2", now + 40 * hour))
        app.registerReceiver(RescheduleReceiver(), android.content.IntentFilter(android.content.Intent.ACTION_BOOT_COMPLETED), android.content.Context.RECEIVER_EXPORTED)
        app.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED))
        val until = System.nanoTime() + 30_000_000_000L
        // Catatan pengingat 24 jam ditulis paling akhir. Menutup database sebelum itu membuat receiver
        // gagal di latar, dan error-nya menimpa test lain (UncaughtExceptionsBeforeTest).
        fun receiverDone() = runBlocking { app.db.notificationLogDao().hasSent(key("1", 1440, now + 5 * hour)) }
        while ((workIds().size < 2 || posted().isEmpty() || !receiverDone()) && System.nanoTime() < until) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(receiverDone())
        assertEquals(2, workIds().size)
        assertEquals(1, posted().size)
    }

    // --- 79

    @Test
    fun deadlineNotificationOffersMoodleAndSnooze() = runBlocking {
        val deadline = now + 5 * hour
        save(task("1", deadline))
        NotificationHelper(app).notifyDeadline(app.db.taskDao().getByCmid("1")!!, now)
        assertEquals(listOf("Buka di Moodle", "Ingatkan 1 jam lagi"), posted().single().actions.map { it.title.toString() })

        DeadlineSnooze.schedule(app, "1", deadline, now)
        val snoozed = WorkManager.getInstance(app).getWorkInfosByTag(DeadlineSnooze.TAG).get()
        assertEquals(1, snoozed.count { it.state == WorkInfo.State.ENQUEUED })
        // Sinkron berikutnya tidak boleh membatalkan permintaan pengguna.
        app.runner.rescheduleReminders(skipMissed = { true }, nowMs = now)
        assertEquals(1, WorkManager.getInstance(app).getWorkInfosByTag(DeadlineSnooze.TAG).get().count { it.state == WorkInfo.State.ENQUEUED })

        // Kurang dari satu jam: menunda satu jam berarti terlambat.
        save(task("2", now + 40 * 60_000))
        app.getSystemService(NotificationManager::class.java).cancelAll()
        NotificationHelper(app).notifyDeadline(app.db.taskDao().getByCmid("2")!!, now)
        assertEquals(listOf("Buka di Moodle"), posted().single().actions.map { it.title.toString() })
    }

    /** Temuan tinjauan: menyembunyikan tugas A tidak boleh membuang pengingat B yang tertunda. */
    @Test
    fun skippingOneTaskStillDeliversTheOthersMissedReminder() = runBlocking {
        save(task("1", now + 5 * hour), task("2", now + 5 * hour))
        app.runner.rescheduleReminders(skipMissed = { it.cmid == "1" }, nowMs = now)
        assertEquals(1, posted().size)
        assertTrue(posted().single().extras.getCharSequence(Notification.EXTRA_TEXT).toString().startsWith("T2"))
    }
}
