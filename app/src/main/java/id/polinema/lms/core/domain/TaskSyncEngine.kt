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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

data class SyncSummary(
    val totalTasks: Int,
    val newTasks: List<TaskEntity>,
    val verifiedCount: Int,
    val syncedAtMs: Long,
    val failedVerificationCount: Int = 0,
)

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
    /** Satu sync pada satu waktu: refresh UI, worker periodik, dan login tidak saling menimpa cache. */
    private val syncMutex = Mutex()

    /**
     * @param verifyLimit jumlah maksimum tugas PENDING/DRAFT yang dicek ke Moodle (prioritas: tugas
     *   baru dulu, lalu deadline terdekat). Verifikasi berjalan paralel-batch lewat [limiter].
     *
     * Pembatalan kooperatif: bila coroutine pemanggil dibatalkan (pindah layar / refresh ulang),
     * request yang belum mulai dibatalkan, sedangkan hasil yang sudah tersimpan per tugas tetap utuh.
     */
    suspend fun syncTasks(
        verifyLimit: Int = 10,
        nowMs: Long = System.currentTimeMillis(),
    ): SyncSummary = syncMutex.withLock { syncTasksLocked(verifyLimit, nowMs) }

    private suspend fun syncTasksLocked(verifyLimit: Int, nowMs: Long): SyncSummary {
        val isSeeded = syncMetaDao.getValue(KEY_INITIAL_SEEDED) == "true"
        val existingByCmid = taskDao.getAllOnce().associateBy { it.cmid }

        val courses = runCatching { fetchCourses() }.getOrDefault(emptyList())
        if (courses.isNotEmpty()) {
            val pinnedIds = courseDao.getAllOnce().filter { it.isPinned }.map { it.id }.toSet()
            courseDao.upsertCourses(
                courses.map { c ->
                    CourseEntity(
                        id = c.id,
                        title = c.title,
                        rawTitle = c.rawTitle,
                        classCode = c.classCode,
                        colorToken = c.colorToken,
                        isPinned = pinnedIds.contains(c.id),
                        updatedAt = nowMs,
                    )
                },
            )
        }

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
                    firstSeenAt = existingByCmid[t.cmid]?.firstSeenAt ?: nowMs,
                    lastSyncedAt = nowMs,
                )
            }

        val merged = incomingEntities.map { incoming ->
            val cachedAt = syncMetaDao.getValue(TaskReconciler.wrongClassCacheKey(incoming.cmid))?.toLongOrNull()
            TaskReconciler.merge(
                prev = existingByCmid[incoming.cmid],
                incoming = incoming,
                wrongClassCacheFresh = TaskReconciler.isWrongClassCacheFresh(cachedAt, nowMs),
            )
        }
        taskDao.insertAll(merged)

        // Prioritize newly discovered cmids first so parallel-class tasks are verified before notifying
        val verifyCandidates = taskDao.getAllOnce()
            .filter { !it.isWrongClass && it.status != TaskStatus.SUBMITTED && !it.verified }
            .sortedWith(
                compareBy<TaskEntity>(
                    { if (existingByCmid.containsKey(it.cmid)) 1 else 0 },
                    { it.deadlineEpochMs ?: Long.MAX_VALUE },
                ),
            )
            .take(verifyLimit.coerceAtLeast(0))

        val firstPass = verifyBatch(verifyCandidates, detectedClass, nowMs)
        var verifiedCount = firstPass.verified
        var failed = firstPass.failed
        if (failed.isNotEmpty()) {
            // Retry parsial: hanya tugas yang gagal, setelah jeda singkat; limiter sudah menurunkan konkurensi.
            delay(retryBackoffMs)
            val retry = verifyBatch(failed, detectedClass, nowMs)
            verifiedCount += retry.verified
            failed = retry.failed
        }

        val allLatest = taskDao.getAllOnce()
        val newlyDetected = mutableListOf<TaskEntity>()

        if (!isSeeded) {
            syncMetaDao.putValue(KEY_INITIAL_SEEDED, "true", nowMs)
            syncMetaDao.putValue(KEY_INITIAL_SEED_AT, nowMs.toString(), nowMs)
        } else {
            for (task in allLatest) {
                if (existingByCmid.containsKey(task.cmid)) continue
                if (task.isWrongClass || task.status == TaskStatus.SUBMITTED) continue
                val logKey = "new_${task.cmid}"
                if (!notificationLogDao.hasSent(logKey)) {
                    newlyDetected += task
                    notificationLogDao.markSent(
                        NotificationLogEntity(
                            key = logKey,
                            cmid = task.cmid,
                            type = "NEW_TASK",
                            sentAt = nowMs,
                        ),
                    )
                }
            }
        }

        syncMetaDao.putValue(KEY_LAST_SYNC_AT, nowMs.toString(), nowMs)
        syncMetaDao.putValue(KEY_LAST_SYNC_STATUS, "OK", nowMs)
        detectedClass?.let { syncMetaDao.putValue(KEY_DETECTED_CLASS, it, nowMs) }

        return SyncSummary(
            totalTasks = allLatest.size,
            newTasks = newlyDetected,
            verifiedCount = verifiedCount,
            syncedAtMs = nowMs,
            failedVerificationCount = failed.size,
        )
    }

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
                taskDao.updateVerification(
                    cmid = candidate.cmid,
                    status = verified.status,
                    submissionInfo = verified.submissionInfo ?: candidate.submissionInfo,
                    isWrongClass = verified.isWrongClass,
                    verified = true,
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
        const val KEY_INITIAL_SEEDED = "initial_tasks_seeded"
        const val KEY_INITIAL_SEED_AT = "initial_seed_at"
        const val KEY_LAST_SYNC_AT = "last_sync_at"
        const val KEY_LAST_SYNC_STATUS = "last_sync_status"
        const val KEY_DETECTED_CLASS = "detected_class"
        const val KEY_MANUAL_WEEK = "manual_current_week"
    }
}
