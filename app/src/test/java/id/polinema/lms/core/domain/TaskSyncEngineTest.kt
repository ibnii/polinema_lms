package id.polinema.lms.core.domain

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.model.TaskItem
import id.polinema.lms.core.model.TaskStatus
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TaskSyncEngineTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun initialSyncSeedsDatabaseWithoutEmittingNewTaskNotifications() = runTest {
        val t1 = sampleTask("101", TaskStatus.PENDING, isWrongClass = false)
        val t2 = sampleTask("102", TaskStatus.PENDING, isWrongClass = true)
        val engine = TaskSyncEngine(
            taskDao = db.taskDao(),
            courseDao = db.courseDao(),
            notificationLogDao = db.notificationLogDao(),
            syncMetaDao = db.syncMetaDao(),
            fetchTasks = { listOf(t1, t2) to "TI 2G" },
            fetchCourses = { emptyList() },
            verifyTask = { cmid, _ ->
                if (cmid == "101") id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, false)
                else id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, true)
            },
        )

        val summary = engine.syncTasks(nowMs = 10_000L)
        assertEquals(2, summary.totalTasks)
        assertTrue(summary.newTasks.isEmpty())
        assertEquals("true", db.syncMetaDao().getValue(TaskSyncEngine.KEY_INITIAL_SEEDED))
    }

    @Test
    fun subsequentSyncDetectsOnlyNewValidClassTasksOnce() = runTest {
        val t1 = sampleTask("101", TaskStatus.PENDING, isWrongClass = false)
        var remote = listOf(t1)
        val engine = TaskSyncEngine(
            taskDao = db.taskDao(),
            courseDao = db.courseDao(),
            notificationLogDao = db.notificationLogDao(),
            syncMetaDao = db.syncMetaDao(),
            fetchTasks = { remote to "TI 2G" },
            fetchCourses = { emptyList() },
            verifyTask = { cmid, _ ->
                when (cmid) {
                    "103" -> id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = true)
                    else -> id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = false)
                }
            },
        )

        engine.syncTasks(nowMs = 1_000L)

        // Add one valid new task (102) and one parallel-class task (103) caught by Moodle verify
        remote = listOf(
            t1,
            sampleTask("102", TaskStatus.PENDING, isWrongClass = false),
            sampleTask("103", TaskStatus.PENDING, isWrongClass = false),
        )
        val second = engine.syncTasks(nowMs = 2_000L)
        assertEquals(listOf("102"), second.newTasks.map { it.cmid })

        // Third sync does not re-emit 102
        val third = engine.syncTasks(nowMs = 3_000L)
        assertTrue(third.newTasks.isEmpty())
    }

    @Test
    fun prioritizesNewlyDiscoveredTasksOverOlderUnverifiedTasksAndPreservesDraft() = runTest {
        val tOld = sampleTask("101", TaskStatus.DRAFT, isWrongClass = false)
            .copy(deadlineEpochMs = 1_798_000_000_000L) // earlier deadline
        var remote = listOf(tOld)
        val engine = TaskSyncEngine(
            taskDao = db.taskDao(),
            courseDao = db.courseDao(),
            notificationLogDao = db.notificationLogDao(),
            syncMetaDao = db.syncMetaDao(),
            fetchTasks = { remote to "TI 2G" },
            fetchCourses = { emptyList() },
            verifyTask = { cmid, _ ->
                if (cmid == "102") id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = true)
                else id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.DRAFT, "draft.pdf", isWrongClass = false)
            },
        )

        engine.syncTasks(verifyLimit = 0, nowMs = 1_000L) // seed without verifying 101

        val tNewWrongClass = sampleTask("102", TaskStatus.PENDING, isWrongClass = false)
            .copy(deadlineEpochMs = 1_799_000_000_000L) // later deadline than 101
        remote = listOf(tOld, tNewWrongClass)

        val second = engine.syncTasks(verifyLimit = 1, nowMs = 2_000L)
        // With cap=1, newly discovered 102 must be verified first and filtered out as wrong class!
        assertTrue(second.newTasks.isEmpty())
        assertEquals(TaskStatus.DRAFT, db.taskDao().getByCmid("101")?.status)
    }

    @Test
    fun verifiesInParallelWithinLimitAndRetriesOnlyFailedTasks() = runTest {
        val remote = (1..8).map { sampleTask("${200 + it}", TaskStatus.PENDING, isWrongClass = false) }
        val active = java.util.concurrent.atomic.AtomicInteger(0)
        var peak = 0
        val attempts = java.util.concurrent.ConcurrentHashMap<String, Int>()
        val engine = TaskSyncEngine(
            taskDao = db.taskDao(),
            courseDao = db.courseDao(),
            notificationLogDao = db.notificationLogDao(),
            syncMetaDao = db.syncMetaDao(),
            fetchTasks = { remote to "TI 2G" },
            fetchCourses = { emptyList() },
            verifyTask = { cmid, _ ->
                val n = attempts.merge(cmid, 1, Int::plus)!!
                val now = active.incrementAndGet()
                synchronized(this) { peak = maxOf(peak, now) }
                try {
                    kotlinx.coroutines.delay(50)
                    if (cmid == "203" && n == 1) throw java.net.SocketTimeoutException("timeout")
                    id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.SUBMITTED, "ok.pdf", false)
                } finally {
                    active.decrementAndGet()
                }
            },
            limiter = AdaptiveConcurrencyLimiter(initialPermits = 3, maxPermits = 3, minSpacingMs = 0),
            retryBackoffMs = 0,
        )

        val summary = engine.syncTasks(verifyLimit = 8, nowMs = 1_000L)

        assertEquals(8, summary.verifiedCount)
        assertEquals(0, summary.failedVerificationCount)
        assertTrue("peak=$peak", peak in 2..3)
        assertEquals(2, attempts["203"])
        assertEquals(1, attempts["204"])
        assertTrue(db.taskDao().getAllOnce().all { it.status == TaskStatus.SUBMITTED && it.verified })
    }

    @Test
    fun negativeCacheStopsReverifyingParallelClassTask() = runTest {
        var calls = 0
        val engine = TaskSyncEngine(
            taskDao = db.taskDao(),
            courseDao = db.courseDao(),
            notificationLogDao = db.notificationLogDao(),
            syncMetaDao = db.syncMetaDao(),
            fetchTasks = { listOf(sampleTask("301", TaskStatus.PENDING, isWrongClass = false)) to "TI 2G" },
            fetchCourses = { emptyList() },
            verifyTask = { _, _ ->
                calls++
                id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = true)
            },
        )
        engine.syncTasks(nowMs = 1_000L)
        engine.syncTasks(nowMs = 2_000L)
        assertEquals(1, calls)
        assertTrue(db.taskDao().getByCmid("301")!!.isWrongClass)

        // Setelah TTL habis, dicek ulang ke Moodle.
        engine.syncTasks(nowMs = 1_000L + TaskReconciler.WRONG_CLASS_CACHE_TTL_MS + 1)
        assertEquals(2, calls)
    }

    @Test
    fun cancellationPropagatesAndKeepsAlreadyVerifiedResults() = kotlinx.coroutines.runBlocking {
        val remote = (1..4).map { sampleTask("${400 + it}", TaskStatus.PENDING, isWrongClass = false) }
        val blocked = java.util.concurrent.atomic.AtomicInteger(0)
        val engine = TaskSyncEngine(
            taskDao = db.taskDao(),
            courseDao = db.courseDao(),
            notificationLogDao = db.notificationLogDao(),
            syncMetaDao = db.syncMetaDao(),
            fetchTasks = { remote to "TI 2G" },
            fetchCourses = { emptyList() },
            verifyTask = { cmid, _ ->
                if (cmid != "401") {
                    blocked.incrementAndGet()
                    kotlinx.coroutines.awaitCancellation()
                }
                id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.SUBMITTED, null, false)
            },
            limiter = AdaptiveConcurrencyLimiter(initialPermits = 4, minSpacingMs = 0),
        )
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { engine.syncTasks(nowMs = 1_000L) }
        kotlinx.coroutines.withTimeout(5_000) {
            while (blocked.get() < 3 || db.taskDao().getByCmid("401")?.verified != true) {
                kotlinx.coroutines.delay(10)
            }
        }
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(TaskStatus.SUBMITTED, db.taskDao().getByCmid("401")?.status)
        assertEquals(TaskStatus.PENDING, db.taskDao().getByCmid("402")?.status)
    }

    @Test
    fun tasksAreReadyBeforeVerificationAndNewRefreshDoesNotWaitForIt() = kotlinx.coroutines.runBlocking {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val engine = engineWith({ listOf(sampleTask("501", TaskStatus.PENDING, isWrongClass = false)) }) {
            gate.await()
            id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.SUBMITTED, null, false)
        }
        val firstReady = kotlinx.coroutines.CompletableDeferred<Unit>()
        val secondReady = kotlinx.coroutines.CompletableDeferred<Unit>()
        kotlinx.coroutines.withTimeout(5_000) {
            val first = launch { engine.syncTasks(nowMs = 1_000L, onTasksReady = { firstReady.complete(Unit) }) }
            firstReady.await()
            assertEquals(TaskStatus.PENDING, db.taskDao().getByCmid("501")?.status)
            assertEquals("1000", db.syncMetaDao().getValue(TaskSyncEngine.KEY_LAST_SYNC_AT))

            val second = launch { engine.syncTasks(nowMs = 2_000L, onTasksReady = { secondReady.complete(Unit) }) }
            secondReady.await()

            gate.complete(Unit)
            first.join()
            second.join()
        }
        assertEquals(TaskStatus.SUBMITTED, db.taskDao().getByCmid("501")?.status)
    }

    @Test
    fun newTaskIsStillReportedWhenItsVerificationWasCancelled() = kotlinx.coroutines.runBlocking {
        var remote = listOf(sampleTask("601", TaskStatus.PENDING, isWrongClass = false))
        var block = false
        val engine = engineWith({ remote }) {
            if (block) kotlinx.coroutines.awaitCancellation()
            id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, false)
        }
        engine.syncTasks(nowMs = 1_000L)
        remote = remote + sampleTask("602", TaskStatus.PENDING, isWrongClass = false)
        block = true
        val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
        val job = launch { engine.syncTasks(nowMs = 2_000L, onTasksReady = { ready.complete(Unit) }) }
        ready.await()
        job.cancel()
        job.join()
        block = false
        assertEquals(listOf("602"), engine.syncTasks(nowMs = 3_000L).newTasks.map { it.cmid })
        assertTrue(engine.syncTasks(nowMs = 4_000L).newTasks.isEmpty())
    }

    @Test
    fun skipsRecentlyVerifiedTasksUnlessForced() = runTest {
        var calls = 0
        val engine = engineWith({ listOf(sampleTask("701", TaskStatus.PENDING, isWrongClass = false)) }) {
            calls++
            id.polinema.lms.core.scraper.VerifiedTaskStatus(TaskStatus.PENDING, null, false)
        }
        engine.syncTasks(nowMs = 1_000L)
        engine.syncTasks(nowMs = 2_000L)
        assertEquals(1, calls)
        assertTrue(db.taskDao().getByCmid("701")!!.verified)
        engine.syncTasks(nowMs = 3_000L, forceVerify = true)
        assertEquals(2, calls)
        engine.syncTasks(nowMs = 3_000L + TaskReconciler.VERIFICATION_TTL_MS)
        assertEquals(3, calls)
    }

    @Test
    fun coursesAndTasksAreFetchedTogetherAndCoursesSurviveTaskFailure() = kotlinx.coroutines.runBlocking {
        val tasksStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val engine = TaskSyncEngine(
            taskDao = db.taskDao(),
            courseDao = db.courseDao(),
            notificationLogDao = db.notificationLogDao(),
            syncMetaDao = db.syncMetaDao(),
            fetchTasks = { tasksStarted.complete(Unit); throw java.io.IOException("putus") },
            // Hanya selesai bila pengambilan tugas sudah dimulai (tidak berurutan).
            fetchCourses = {
                tasksStarted.await()
                listOf(id.polinema.lms.core.model.CourseSummary(id = "9", title = "Basis Data", rawTitle = "Basis Data", classCode = null, url = "", colorToken = "blue"))
            },
            verifyTask = { _, _ -> error("tidak dipanggil") },
        )
        val result = kotlinx.coroutines.withTimeout(5_000) { runCatching { engine.syncTasks(nowMs = 1_000L) } }
        assertTrue(result.exceptionOrNull() is java.io.IOException)
        assertEquals(listOf("9"), db.courseDao().getAllOnce().map { it.id })
    }

    private fun engineWith(
        tasks: () -> List<TaskItem>,
        verify: suspend (String) -> id.polinema.lms.core.scraper.VerifiedTaskStatus,
    ) = TaskSyncEngine(
        taskDao = db.taskDao(),
        courseDao = db.courseDao(),
        notificationLogDao = db.notificationLogDao(),
        syncMetaDao = db.syncMetaDao(),
        fetchTasks = { tasks() to "TI 2G" },
        fetchCourses = { emptyList() },
        verifyTask = { cmid, _ -> verify(cmid) },
        limiter = AdaptiveConcurrencyLimiter(minSpacingMs = 0),
        retryBackoffMs = 0,
    )

    private fun sampleTask(cmid: String, status: TaskStatus, isWrongClass: Boolean) = TaskItem(
        id = "mod_$cmid",
        cmid = cmid,
        courseId = "10",
        course = "Pemrograman Mobile",
        meeting = "Pertemuan 12",
        title = "Tugas $cmid",
        deadlineRaw = "25 Desember 2026 23:59",
        deadlineEpochMs = 1_798_217_940_000L,
        status = status,
        initialStatus = status,
        submissionInfo = null,
        url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=$cmid",
        isWrongClass = isWrongClass,
        verified = false,
    )
}
