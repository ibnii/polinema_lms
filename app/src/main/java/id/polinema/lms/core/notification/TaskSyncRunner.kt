package id.polinema.lms.core.notification

import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.database.NotificationLogEntity
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.SyncSummary
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.security.SessionScope
import id.polinema.lms.core.security.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Sinkron, beri tahu tugas baru, lalu pasang pengingat. Dipakai semua layar dan worker latar, supaya
 * tidak ada jalur yang lupa salah satunya.
 */
class TaskSyncRunner(
    private val engine: TaskSyncEngine,
    private val database: AppDatabase,
    private val sessionStore: SessionStore,
    private val scheduler: DeadlineReminderScheduler,
    private val notifications: NotificationHelper,
    private val sessionScope: SessionScope = SessionScope(),
) {
    private val reminderMutex = Mutex()

    val verification get() = engine.verification

    /** Parameter sama dengan [TaskSyncEngine.syncTasks]. Kegagalan dicatat di [SyncHealth] lalu dilempar lagi. */
    suspend fun sync(
        verifyLimit: Int,
        forceVerify: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        onTasksReady: suspend () -> Unit = {},
    ): SyncSummary = sessionScope.track { syncTracked(verifyLimit, forceVerify, nowMs, onTasksReady) }

    private suspend fun syncTracked(
        verifyLimit: Int,
        forceVerify: Boolean,
        nowMs: Long,
        onTasksReady: suspend () -> Unit,
    ): SyncSummary {
        val summary = try {
            engine.syncTasks(verifyLimit, nowMs, forceVerify, onTasksReady, notifications::notifyNewTasks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (sessionStore.load() != null) {
                SyncHealth.recordFailure(database.syncMetaDao(), UserErrors.message(e, SYNC_FAILED), nowMs)
            }
            throw e
        }
        SyncHealth.recordSuccess(database.syncMetaDao(), nowMs)
        rescheduleReminders()
        return summary
    }

    /**
     * Samakan pengingat yang terpasang dengan daftar tugas. Pengingat yang waktunya sudah lewat tetapi
     * belum sempat tampil (Doze, HP mati, izin mati) ditampilkan sekarang, satu per tugas.
     *
     * @param skipMissed pengingat terlewat yang dianggap selesai tanpa berbunyi, karena baru saja
     *   dipengaruhi tindakan pengguna (mis. pengingat yang baru ditambahkan). Yang lain tetap tampil.
     * @param force pasang ulang semuanya (alarm hilang setelah reboot, jam HP berubah).
     */
    suspend fun rescheduleReminders(
        skipMissed: (PlannedReminder) -> Boolean = { false },
        force: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.Default) {
        reminderMutex.withLock {
            val hidden = HiddenTasks.parse(database.syncMetaDao().getValue(HiddenTasks.KEY))
            val tasks = database.taskDao().getActiveOnce().filter { it.cmid !in hidden }
            val offsets = sessionStore.getReminderOffsetsMinutes()
            scheduler.rescheduleAll(tasks, offsets, nowMs, force)

            val missed = DeadlineReminderScheduler.computeMissed(tasks, offsets, nowMs)
                .filterNot { wasSent(it) }
            val (skipped, due) = missed.partition(skipMissed)
            skipped.forEach { markHandled(it, "DEADLINE_SKIPPED", nowMs) }
            for ((cmid, reminders) in due.groupBy { it.cmid }) {
                val nearest = reminders.minBy { it.offsetMinutes }
                val shown = DeadlineNotifier.deliver(scheduler.context, cmid, nearest.offsetMinutes, nearest.logKey, nowMs)
                if (shown) (reminders - nearest).forEach { markHandled(it, "DEADLINE_MERGED", nowMs) }
            }
        }
    }

    private suspend fun wasSent(reminder: PlannedReminder): Boolean {
        val log = database.notificationLogDao()
        if (log.hasSent(reminder.logKey)) return true
        // Kunci versi lama tidak memuat deadline: hanya berlaku bila terkirimnya setelah waktu pengingat ini.
        val legacySentAt = log.sentAt(reminder.legacyLogKey) ?: return false
        return legacySentAt >= reminder.triggerAtMs - LEGACY_TOLERANCE_MS
    }

    private suspend fun markHandled(reminder: PlannedReminder, type: String, nowMs: Long) {
        database.notificationLogDao().markSent(NotificationLogEntity(reminder.logKey, reminder.cmid, type, nowMs))
    }

    private companion object {
        const val SYNC_FAILED = "Gagal menyinkronkan data LMS."
        const val LEGACY_TOLERANCE_MS = 60_000L
    }
}
