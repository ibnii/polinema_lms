package id.polinema.lms.core.domain

import id.polinema.lms.core.database.CourseDao
import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.database.NotificationLogDao
import id.polinema.lms.core.database.NotificationLogEntity
import id.polinema.lms.core.database.SyncMetaDao
import id.polinema.lms.core.database.TaskDao
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.CourseSummary
import id.polinema.lms.core.model.TaskItem
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.scraper.VerifiedTaskStatus
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SyncSummary(
    val totalTasks: Int,
    val newTasks: List<TaskEntity>,
    val verifiedCount: Int,
    val syncedAtMs: Long,
    val failedVerificationCount: Int = 0,
)

/** Pengecekan status ke Moodle yang berjalan setelah daftar tugas tampil. */
data class VerificationProgress(val isRunning: Boolean = false, val failedCount: Int = 0)

class TaskSyncEngine(
    private val taskDao: TaskDao,
    private val courseDao: CourseDao,
    private val notificationLogDao: NotificationLogDao,
    private val syncMetaDao: SyncMetaDao,
    private val fetchTasks: suspend () -> Pair<List<TaskItem>, String?>,
    private val fetchCourses: suspend () -> List<CourseSummary>,
    private val verifyTask: suspend (cmid: String, userClass: String?) -> VerifiedTaskStatus,
    private val limiter: AdaptiveConcurrencyLimiter = AdaptiveConcurrencyLimiter(),
    private val retryBackoffMs: Long = 750L,
) {
    private val _verification = MutableStateFlow(VerificationProgress())
    val verification: StateFlow<VerificationProgress> = _verification.asStateFlow()

    /** Satu pengambilan daftar pada satu waktu: refresh UI dan worker periodik tidak saling menimpa cache. */
    private val listMutex = Mutex()

    /** Terpisah dari [listMutex] supaya refresh baru tidak menunggu verifikasi lama yang masih berjalan. */
    private val verifyMutex = Mutex()

    /**
     * @param verifyLimit jumlah maksimum tugas PENDING/DRAFT yang dicek ke Moodle (prioritas:
     *   lihat [verificationOrder]). Verifikasi berjalan paralel-batch lewat [limiter].
     * @param forceVerify cek ulang ke Moodle walau hasil sebelumnya masih berlaku. Dipakai saat
     *   pengguna menyegarkan sendiri, mis. setelah mengumpulkan tugas lewat web.
     * @param onTasksReady dipanggil begitu daftar tugas tersimpan di cache, sebelum verifikasi Moodle:
     *   layar bisa menghentikan indikator loading, hasil verifikasi menyusul per tugas lewat Room.
     *
     * @param deliverNewTasks beri tahu tugas baru. Hanya bila mengembalikan true tugas itu dicatat
     *   "sudah diberitahukan"; kalau tidak (izin mati, proses mati) dicoba lagi di sinkron berikutnya.
     *
     * Pembatalan kooperatif: bila coroutine pemanggil dibatalkan (pindah layar / refresh ulang),
     * request yang belum mulai dibatalkan, sedangkan hasil yang sudah tersimpan per tugas tetap utuh.
     */
    suspend fun syncTasks(
        verifyLimit: Int = 10,
        nowMs: Long = System.currentTimeMillis(),
        forceVerify: Boolean = false,
        onTasksReady: suspend () -> Unit = {},
        deliverNewTasks: suspend (List<TaskEntity>) -> Boolean = { true },
    ): SyncSummary {
        val detectedClass = listMutex.withLock { syncLists(nowMs, forceVerify) }
        onTasksReady()
        return verifyMutex.withLock { verifyAndDetectNew(verifyLimit, detectedClass, nowMs, forceVerify, deliverNewTasks) }
    }

    /** Matkul dan tugas diambil bersamaan; kegagalan salah satunya tidak membuang hasil yang lain. */
    private suspend fun syncLists(nowMs: Long, forceVerify: Boolean): String? = coroutineScope {
        val courses = launch { syncCourseList(nowMs) }
        try {
            syncTaskList(nowMs, forceVerify)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            courses.join()
            throw e
        }
    }

    private suspend fun syncCourseList(nowMs: Long) {
        val courses = try {
            fetchCourses()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return // daftar matkul lama tetap dipakai
        }
        if (courses.isNotEmpty()) {
            courseDao.mergeFromSpada(
                nowMs = nowMs,
                incoming = courses.map { c ->
                    CourseEntity(
                        id = c.id,
                        title = c.title,
                        rawTitle = c.rawTitle,
                        classCode = c.classCode,
                        colorToken = c.colorToken,
                        updatedAt = nowMs,
                    )
                },
            )
        }
    }

    /** @return kelas mahasiswa yang terdeteksi. */
    private suspend fun syncTaskList(nowMs: Long, forceVerify: Boolean): String? {
        val (rawTasks, detectedClass) = fetchTasks()
        val incomingEntities = rawTasks
            .filter { it.cmid.isNotBlank() }
            .map { t ->
                TaskEntity(
                    cmid = t.cmid,
                    courseId = t.courseId,
                    courseTitle = t.course,
                    meetingTitle = t.meeting,
                    title = t.title,
                    deadlineRaw = t.deadlineRaw,
                    deadlineEpochMs = t.deadlineEpochMs,
                    status = t.status,
                    submissionInfo = t.submissionInfo,
                    url = t.url,
                    isWrongClass = t.isWrongClass,
                    verified = t.verified,
                    firstSeenAt = nowMs, // tugas lama: dipertahankan TaskReconciler.merge
                    lastSyncedAt = nowMs,
                    spadaStatus = t.status,
                )
            }

        val wrongClassFresh = incomingEntities.map { it.cmid }.filterTo(HashSet()) { cmid ->
            val cachedAt = syncMetaDao.getValue(TaskReconciler.wrongClassCacheKey(cmid))?.toLongOrNull()
            TaskReconciler.isWrongClassCacheFresh(cachedAt, nowMs)
        }
        taskDao.mergeFromSpada(
            nowMs = nowMs,
            incoming = incomingEntities,
            isWrongClassFresh = { it in wrongClassFresh },
            isVerificationFresh = { !forceVerify && TaskReconciler.isVerificationFresh(it, nowMs) },
        )

        syncMetaDao.putValue(KEY_LAST_SYNC_AT, nowMs.toString(), nowMs)
        syncMetaDao.putValue(KEY_LAST_SYNC_STATUS, "OK", nowMs)
        detectedClass?.let { syncMetaDao.putValue(KEY_DETECTED_CLASS, it, nowMs) }
        return detectedClass
    }

    private suspend fun verifyAndDetectNew(
        verifyLimit: Int,
        detectedClass: String?,
        nowMs: Long,
        forceVerify: Boolean,
        deliverNewTasks: suspend (List<TaskEntity>) -> Boolean,
    ): SyncSummary {
        val seedAt = if (syncMetaDao.getValue(KEY_INITIAL_SEEDED) == "true") {
            syncMetaDao.getValue(KEY_INITIAL_SEED_AT)?.toLongOrNull() ?: nowMs
        } else {
            null
        }

        // Tugas baru dulu, supaya tugas kelas paralel tersaring sebelum sempat diberitahukan.
        val active = taskDao.getActiveOnce()
        val unreported = unreportedNewTasks(active, seedAt, nowMs).mapTo(HashSet()) { it.cmid }
        val verifyCandidates = active
            .filter {
                !it.isWrongClass && if (it.status == TaskStatus.SUBMITTED) {
                    TaskReconciler.needsSubmittedRecheck(it, nowMs, forceVerify)
                } else {
                    !it.verified
                }
            }
            .sortedWith(verificationOrder(unreported, nowMs))
            .take(verifyLimit.coerceAtLeast(0))

        var verifiedCount = 0
        var failed = emptyList<TaskEntity>()
        _verification.value = VerificationProgress(isRunning = verifyCandidates.isNotEmpty())
        try {
            val firstPass = verifyBatch(verifyCandidates, detectedClass, nowMs)
            verifiedCount = firstPass.verified
            failed = firstPass.failed
            if (failed.isNotEmpty()) {
                // Retry parsial: hanya tugas yang gagal, setelah jeda singkat; limiter sudah menurunkan konkurensi.
                delay(retryBackoffMs)
                val retry = verifyBatch(failed, detectedClass, nowMs)
                verifiedCount += retry.verified
                failed = retry.failed
            }
        } finally {
            _verification.value = VerificationProgress(failedCount = failed.size)
        }

        val allLatest = taskDao.getActiveOnce()
        val newTasks = if (seedAt == null) {
            syncMetaDao.putValue(KEY_INITIAL_SEEDED, "true", nowMs)
            syncMetaDao.putValue(KEY_INITIAL_SEED_AT, nowMs.toString(), nowMs)
            emptyList()
        } else {
            val (submitted, waiting) = unreportedNewTasks(allLatest, seedAt, nowMs).partition { it.status == TaskStatus.SUBMITTED }
            markReported(submitted, "NEW_TASK_SUBMITTED", nowMs)
            waiting
        }
        if (newTasks.isNotEmpty() && deliverNewTasks(newTasks)) markReported(newTasks, "NEW_TASK", nowMs)

        return SyncSummary(
            totalTasks = allLatest.size,
            newTasks = newTasks,
            verifiedCount = verifiedCount,
            syncedAtMs = nowMs,
            failedVerificationCount = failed.size,
        )
    }

    /** Dihitung dari database, bukan memori, supaya tugas baru tidak hilang bila proses mati di tengah sinkron. */
    private suspend fun unreportedNewTasks(tasks: List<TaskEntity>, seedAtMs: Long?, nowMs: Long): List<TaskEntity> {
        if (seedAtMs == null) return emptyList()
        return tasks.filter {
            !it.isWrongClass && it.firstSeenAt > seedAtMs && nowMs - it.firstSeenAt <= NEW_TASK_WINDOW_MS &&
                !notificationLogDao.hasSent(newTaskLogKey(it.cmid))
        }
    }

    private suspend fun markReported(tasks: List<TaskEntity>, type: String, nowMs: Long) {
        for (task in tasks) {
            notificationLogDao.markSent(NotificationLogEntity(newTaskLogKey(task.cmid), task.cmid, type, nowMs))
        }
    }

    private fun newTaskLogKey(cmid: String) = "new_$cmid"

    /**
     * Tugas baru → belum lewat (tenggat terdekat) → tanpa batas waktu → cek ulang yang sudah
     * terkumpul → terlewat (yang terbaru dulu), supaya tumpukan tugas lama tidak menghabiskan jatah tugas yang mendesak.
     */
    private fun verificationOrder(newCmids: Set<String>, nowMs: Long): Comparator<TaskEntity> = compareBy(
        { if (it.cmid in newCmids) 0 else 1 },
        { task ->
            val deadline = task.deadlineEpochMs
            when {
                task.status == TaskStatus.SUBMITTED -> 2
                deadline == null -> 1
                deadline > nowMs -> 0
                else -> 3
            }
        },
        { task -> task.deadlineEpochMs?.let { if (it > nowMs) it - nowMs else nowMs - it } ?: 0L },
    )

    private data class BatchResult(val verified: Int, val failed: List<TaskEntity>)

    private suspend fun verifyBatch(
        candidates: List<TaskEntity>,
        detectedClass: String?,
        nowMs: Long,
    ): BatchResult = coroutineScope {
        // Antrean limiter FIFO: urutan async = urutan prioritas.
        val outcomes = candidates.map { candidate ->
            async {
                val verified = try {
                    limiter.withPermit { verifyTask(candidate.cmid, detectedClass) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (isThrottleSignal(e)) limiter.onThrottled()
                    return@async candidate to false
                }
                limiter.onSuccess()
                taskDao.updateVerificationUnlessNewer(
                    cmid = candidate.cmid,
                    status = verified.status,
                    submissionInfo = verified.submissionInfo ?: candidate.submissionInfo,
                    isWrongClass = verified.isWrongClass,
                    startedAt = nowMs,
                )
                if (verified.isWrongClass) {
                    syncMetaDao.putValue(TaskReconciler.wrongClassCacheKey(candidate.cmid), nowMs.toString(), nowMs)
                }
                candidate to true
            }
        }.awaitAll()
        BatchResult(
            verified = outcomes.count { it.second },
            failed = outcomes.filterNot { it.second }.map { it.first },
        )
    }

    private fun isThrottleSignal(e: Throwable): Boolean =
        e is IOException || e.cause is IOException

    companion object {
        /** Tugas yang pertama terlihat lebih lama dari ini tidak lagi layak disebut baru. */
        private const val NEW_TASK_WINDOW_MS = 3L * 24 * 60 * 60 * 1000

        const val KEY_INITIAL_SEEDED = "initial_tasks_seeded"
        const val KEY_INITIAL_SEED_AT = "initial_seed_at"
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        const val KEY_LAST_SYNC_STATUS = "last_sync_status"
        const val KEY_DETECTED_CLASS = "detected_class"
    }
}
