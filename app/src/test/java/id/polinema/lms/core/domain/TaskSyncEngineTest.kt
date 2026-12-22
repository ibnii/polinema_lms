package id.polinema.lms.core.domain

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.model.CourseSummary
import id.polinema.lms.core.model.TaskItem
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.scraper.VerifiedTaskStatus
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
                if (cmid == "101") VerifiedTaskStatus(TaskStatus.PENDING, null, false)
                else VerifiedTaskStatus(TaskStatus.PENDING, null, true)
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
                    "103" -> VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = true)
                    else -> VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = false)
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
                if (cmid == "102") VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = true)
                else VerifiedTaskStatus(TaskStatus.DRAFT, "draft.pdf", isWrongClass = false)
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
                    VerifiedTaskStatus(TaskStatus.SUBMITTED, "ok.pdf", false)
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
                VerifiedTaskStatus(TaskStatus.PENDING, null, isWrongClass = true)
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
                VerifiedTaskStatus(TaskStatus.SUBMITTED, null, false)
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
            VerifiedTaskStatus(TaskStatus.SUBMITTED, null, false)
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
            VerifiedTaskStatus(TaskStatus.PENDING, null, false)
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
            VerifiedTaskStatus(TaskStatus.PENDING, null, false)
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
                listOf(CourseSummary(id = "9", title = "Basis Data", rawTitle = "Basis Data", classCode = null, url = "", colorToken = "blue"))
            },
            verifyTask = { _, _ -> error("tidak dipanggil") },
        )
        val result = kotlinx.coroutines.withTimeout(5_000) { runCatching { engine.syncTasks(nowMs = 1_000L) } }
        assertTrue(result.exceptionOrNull() is java.io.IOException)
        assertEquals(listOf("9"), db.courseDao().getAllOnce().map { it.id })
    }

    private fun engineWith(
        tasks: () -> List<TaskItem>,
        verify: suspend (String) -> VerifiedTaskStatus,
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
        submissionInfo = null,
        url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=$cmid",
        isWrongClass = isWrongClass,
        verified = false,
    )

    /** Poin 90: tugas mendesak didahulukan di atas tumpukan tugas lama yang terlewat. */
    @Test
    fun urgentTaskIsVerifiedBeforeOldOverdueOnes() = runTest {
        val now = 1_798_000_000_000L
        val hour = 3_600_000L
        val day = 24 * hour
        val overdue = (1..12).map { sampleTask("80$it", TaskStatus.PENDING, false).copy(deadlineEpochMs = now - it * day) }
        val urgent = sampleTask("900", TaskStatus.PENDING, false).copy(deadlineEpochMs = now + hour)
        val verified = java.util.Collections.synchronizedList(mutableListOf<String>())
        val engine = engineWith({ overdue + urgent }) {
            verified += it
            VerifiedTaskStatus(TaskStatus.PENDING, null, false)
        }
        engine.syncTasks(verifyLimit = 0, nowMs = now - 1)
        engine.syncTasks(verifyLimit = 3, nowMs = now, forceVerify = true)
        assertEquals(listOf("900", "801", "802"), verified.toList())
    }

    @Test
    fun longOverdueTasksAreCheckedOncePerDay() = runTest {
        val now = 1_798_000_000_000L
        val hour = 3_600_000L
        var calls = 0
        val engine = engineWith({ listOf(sampleTask("950", TaskStatus.PENDING, false).copy(deadlineEpochMs = now - 10 * 24 * hour)) }) {
            calls++
            VerifiedTaskStatus(TaskStatus.PENDING, null, false)
        }
        engine.syncTasks(nowMs = now)
        engine.syncTasks(nowMs = now + 2 * hour)
        assertEquals(1, calls)
        engine.syncTasks(nowMs = now + 25 * hour)
        assertEquals(2, calls)
    }

    private val day = 24 * 3_600_000L
    private val base = 1_798_000_000_000L

    /** Poin 7: hilang dari 3 sinkron sukses dan minimal 24 jam → diarsipkan, muncul lagi → kembali. */
    @Test
    fun withdrawnTaskIsArchivedOnlyAfterThreeSyncsAndADay() = runTest {
        val keep = sampleTask("1", TaskStatus.PENDING, false)
        val gone = sampleTask("2", TaskStatus.PENDING, false)
        var remote = listOf(keep, gone)
        val engine = engineWith({ remote }) { VerifiedTaskStatus(TaskStatus.PENDING, null, false) }
        suspend fun active() = db.taskDao().getActiveOnce().map { it.cmid }.sorted()
        engine.syncTasks(nowMs = base)
        remote = listOf(keep)
        engine.syncTasks(nowMs = base + 1_000)
        engine.syncTasks(nowMs = base + 2_000)
        engine.syncTasks(nowMs = base + 3_000) // sudah 3 kali, tetapi belum 24 jam
        assertEquals(listOf("1", "2"), active())
        engine.syncTasks(nowMs = base + day + 1_000)
        assertEquals(listOf("1"), active())
        remote = listOf(keep, gone)
        val back = engine.syncTasks(nowMs = base + day + 2_000)
        assertEquals(listOf("1", "2"), active())
        assertTrue(back.newTasks.isEmpty())
    }

    @Test
    fun emptyOrInterruptedAbsenceDoesNotArchive() = runTest {
        val a = sampleTask("1", TaskStatus.PENDING, false)
        val b = sampleTask("2", TaskStatus.PENDING, false)
        var remote = listOf(a, b)
        val engine = engineWith({ remote }) { VerifiedTaskStatus(TaskStatus.PENDING, null, false) }
        engine.syncTasks(nowMs = base)
        remote = emptyList()
        (1..4).forEach { engine.syncTasks(nowMs = base + it * day) }
        assertEquals(2, db.taskDao().getActiveOnce().size)
        remote = listOf(a)
        engine.syncTasks(nowMs = base + 5 * day)
        engine.syncTasks(nowMs = base + 6 * day)
        remote = listOf(a, b) // muncul lagi: hitungan mulai dari nol
        engine.syncTasks(nowMs = base + 7 * day)
        remote = listOf(a)
        engine.syncTasks(nowMs = base + 8 * day)
        assertEquals(2, db.taskDao().getActiveOnce().size)
    }

    @Test
    fun coursesMissingFromSpadaAreArchivedToo() = runTest {
        fun course(id: String) = CourseSummary(id, "MK $id", "MK $id", null, "", "blue")
        var remote = listOf(course("1"), course("2"))
        val engine = TaskSyncEngine(
            db.taskDao(), db.courseDao(), db.notificationLogDao(), db.syncMetaDao(),
            fetchTasks = { emptyList<TaskItem>() to null }, fetchCourses = { remote }, verifyTask = { _, _ -> error("-") },
        )
        engine.syncTasks(nowMs = base)
        remote = listOf(course("1"))
        (0..2).forEach { engine.syncTasks(nowMs = base + it * day + 1_000) }
        assertEquals(listOf("1"), db.courseDao().getActiveOnce().map { it.id })
    }

    /** Poin 8 */
    @Test
    fun submittedTaskIsRecheckedDailyUntilItsDeadline() = runTest {
        var moodle = TaskStatus.SUBMITTED
        var calls = 0
        val remote = sampleTask("1", TaskStatus.SUBMITTED, false).copy(deadlineEpochMs = base + 5 * day)
        val engine = engineWith({ listOf(remote) }) {
            calls++
            VerifiedTaskStatus(moodle, null, false)
        }
        engine.syncTasks(nowMs = base)
        assertEquals(1, calls)
        engine.syncTasks(nowMs = base + day / 2)
        assertEquals(1, calls)

        moodle = TaskStatus.DRAFT // dosen mengembalikan ke draft, SPADA masih menulis terkumpul
        engine.syncTasks(nowMs = base + day)
        assertEquals(TaskStatus.DRAFT, db.taskDao().getByCmid("1")?.status)
        engine.syncTasks(nowMs = base + day + 1_000)
        assertEquals(TaskStatus.DRAFT, db.taskDao().getByCmid("1")?.status)

        moodle = TaskStatus.SUBMITTED
        engine.syncTasks(nowMs = base + day + 2_000, forceVerify = true)
        assertEquals(TaskStatus.SUBMITTED, db.taskDao().getByCmid("1")?.status)

        calls = 0
        engine.syncTasks(nowMs = base + 6 * day) // deadline lewat: tidak perlu dicek lagi
        assertEquals(0, calls)
    }

    /** Poin 10: aplikasi mati setelah tugas tersimpan tetapi sebelum diberitahukan. */
    @Test
    fun newTaskSurvivesProcessDeathBeforeNotification() = runTest {
        var remote = listOf(sampleTask("1", TaskStatus.PENDING, false))
        val verify: suspend (String) -> VerifiedTaskStatus =
            { VerifiedTaskStatus(TaskStatus.PENDING, null, false) }
        engineWith({ remote }, verify).syncTasks(nowMs = base)
        remote = remote + sampleTask("2", TaskStatus.PENDING, false)
        runCatching { engineWith({ remote }, verify).syncTasks(nowMs = base + 1_000, onTasksReady = { error("proses mati") }) }
        assertEquals(listOf("2"), engineWith({ remote }, verify).syncTasks(nowMs = base + 2_000).newTasks.map { it.cmid })
    }

    /** Poin 95 */
    @Test
    fun reportsVerificationProgressAndFailures() = runTest {
        val engine = engineWith({ listOf(sampleTask("1", TaskStatus.PENDING, false), sampleTask("2", TaskStatus.PENDING, false)) }) {
            assertTrue(running())
            if (it == "2") error("gagal")
            VerifiedTaskStatus(TaskStatus.PENDING, null, false)
        }
        running = { engine.verification.value.isRunning }
        engine.syncTasks(nowMs = base)
        assertEquals(VerificationProgress(isRunning = false, failedCount = 1), engine.verification.value)
    }

    private var running: () -> Boolean = { false }

    /** Pengecekan latar yang sudah berjalan tidak boleh menimpa hasil kirim yang lebih baru. */
    @Test
    fun olderCheckDoesNotOverwriteANewerSubmission() = runTest {
        val engine = engineWith({ listOf(sampleTask("1", TaskStatus.PENDING, false)) }) {
            db.taskDao().updateVerification("1", TaskStatus.SUBMITTED, "a.pdf", isWrongClass = false, verified = true, verifiedAt = base + 5_000)
            VerifiedTaskStatus(TaskStatus.DRAFT, null, false)
        }
        engine.syncTasks(nowMs = base)
        assertEquals(TaskStatus.SUBMITTED, db.taskDao().getByCmid("1")?.status)
    }
}
