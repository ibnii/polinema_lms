package id.polinema.lms.core.notification

import android.content.Context
import id.polinema.lms.core.database.NotificationLogEntity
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

    suspend fun deliver(context: Context, cmid: String, minutesLeft: Int, logKey: String) = mutex.withLock {
        val provider = context.applicationContext as? SyncServicesProvider ?: return@withLock
        if (provider.sessionStore().load() == null) return@withLock
        val db = provider.database()
        if (db.notificationLogDao().hasSent(logKey)) return@withLock

        val task = db.taskDao().getByCmid(cmid) ?: return@withLock
        // DRAFT tetap diingatkan (belum final); hanya SUBMITTED & kelas paralel yang dilewati.
        if (task.isWrongClass || task.status == TaskStatus.SUBMITTED) return@withLock
        val deadline = task.deadlineEpochMs
        if (deadline != null && deadline <= System.currentTimeMillis()) return@withLock

        NotificationHelper(context.applicationContext).notifyDeadline(task, minutesLeft)
        db.notificationLogDao().markSent(
            NotificationLogEntity(
                key = logKey,
                cmid = cmid,
                type = "DEADLINE_${minutesLeft}M",
                sentAt = System.currentTimeMillis(),
            ),
        )
    }
}
