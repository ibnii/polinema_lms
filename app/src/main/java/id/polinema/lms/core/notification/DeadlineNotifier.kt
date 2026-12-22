package id.polinema.lms.core.notification

import android.content.Context
import id.polinema.lms.core.database.NotificationLogEntity
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.model.TaskStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pengiriman notifikasi deadline yang dipakai bersama oleh [DeadlineAlarmWorker] (WorkManager)
 * dan [DeadlineAlarmReceiver] (alarm presisi). Mutex + log notifikasi menjamin satu ambang
 * hanya diberitahukan sekali walau keduanya terpicu hampir bersamaan.
 */
object DeadlineNotifier {
    private val mutex = Mutex()

    /**
     * @param offsetMinutes jarak pengingat yang terpicu; isi pesannya memakai sisa waktu sebenarnya.
     * @return true bila notifikasi benar-benar tampil (dan baru saat itu dicatat terkirim).
     */
    suspend fun deliver(
        context: Context,
        cmid: String,
        offsetMinutes: Int,
        logKey: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = mutex.withLock {
        val provider = context.applicationContext as? SyncServicesProvider ?: return@withLock false
        if (provider.sessionStore().load() == null) return@withLock false
        val db = provider.database()
        if (db.notificationLogDao().hasSent(logKey)) return@withLock false

        val task = db.taskDao().getByCmid(cmid) ?: return@withLock false
        // DRAFT tetap diingatkan (belum final); hanya SUBMITTED & kelas paralel yang dilewati.
        if (task.isWrongClass || task.isArchived || task.status == TaskStatus.SUBMITTED) return@withLock false
        if (cmid in HiddenTasks.parse(db.syncMetaDao().getValue(HiddenTasks.KEY))) return@withLock false
        val deadline = task.deadlineEpochMs ?: return@withLock false
        if (deadline <= nowMs) return@withLock false
        // Deadline sudah diundur sejak alarm ini dipasang: alarm penggantinya yang akan memberi tahu.
        if (deadline - nowMs > offsetMinutes * 60_000L + EARLY_TOLERANCE_MS) return@withLock false

        if (!NotificationHelper(context.applicationContext).notifyDeadline(task, nowMs)) return@withLock false
        db.notificationLogDao().markSent(
            NotificationLogEntity(key = logKey, cmid = cmid, type = "DEADLINE_${offsetMinutes}M", sentAt = nowMs),
        )
        true
    }

    private const val EARLY_TOLERANCE_MS = 5 * 60_000L
}
