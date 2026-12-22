package id.polinema.lms.core.notification

import id.polinema.lms.core.database.SyncMetaDao
import id.polinema.lms.core.domain.TaskSyncEngine

/** Sinkron terakhir gagal karena [message]; belum pernah berhasil lagi sejak [failingSinceMs]. */
data class SyncProblem(val message: String, val failingSinceMs: Long) {
    fun isLongRunning(nowMs: Long): Boolean = nowMs - failingSinceMs >= SyncHealth.LONG_FAILURE_MS
}

/** Catatan gagalnya sinkron, supaya kegagalan di latar belakang tidak diam-diam. */
object SyncHealth {
    const val KEY_FAILING_SINCE = "sync_failing_since"
    private const val KEY_NOTIFIED_FOR = "sync_failure_notified_for"
    private const val STATUS_OK = "OK"
    const val LONG_FAILURE_MS = 24L * 60 * 60 * 1000

    fun parse(status: String?, failingSince: String?): SyncProblem? {
        val since = failingSince?.toLongOrNull()?.takeIf { it > 0L } ?: return null
        if (status == null || status == STATUS_OK) return null
        return SyncProblem(status, since)
    }

    suspend fun read(dao: SyncMetaDao): SyncProblem? =
        parse(dao.getValue(TaskSyncEngine.KEY_LAST_SYNC_STATUS), dao.getValue(KEY_FAILING_SINCE))

    suspend fun recordSuccess(dao: SyncMetaDao, nowMs: Long) {
        dao.putValue(TaskSyncEngine.KEY_LAST_SYNC_STATUS, STATUS_OK, nowMs)
        dao.putValue(KEY_FAILING_SINCE, "0", nowMs)
    }

    suspend fun recordFailure(dao: SyncMetaDao, message: String, nowMs: Long) {
        dao.putValue(TaskSyncEngine.KEY_LAST_SYNC_STATUS, message, nowMs)
        val since = dao.getValue(KEY_FAILING_SINCE)?.toLongOrNull() ?: 0L
        if (since <= 0L) dao.putValue(KEY_FAILING_SINCE, nowMs.toString(), nowMs)
    }

    /** Beri tahu sekali per rentetan kegagalan, setelah lebih dari sehari. */
    suspend fun notifyIfStuck(dao: SyncMetaDao, notifications: NotificationHelper, nowMs: Long) {
        val problem = read(dao)?.takeIf { it.isLongRunning(nowMs) } ?: return
        val token = problem.failingSinceMs.toString()
        if (dao.getValue(KEY_NOTIFIED_FOR) == token) return
        if (notifications.notifySyncProblem(problem.message)) dao.putValue(KEY_NOTIFIED_FOR, token, nowMs)
    }
}
