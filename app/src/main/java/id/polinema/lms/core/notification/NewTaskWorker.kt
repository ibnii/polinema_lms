package id.polinema.lms.core.notification

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.util.concurrent.TimeUnit

class NewTaskWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val provider = applicationContext as? SyncServicesProvider ?: return Result.success()
        val sessionStore = provider.sessionStore()
        if (sessionStore.load() == null) return Result.success()

        val meta = provider.database().syncMetaDao()
        val failures = meta.getValue(SyncBackoffPolicy.KEY_FAIL_COUNT)?.toIntOrNull() ?: 0
        val lastFailAt = meta.getValue(SyncBackoffPolicy.KEY_LAST_FAIL_AT)?.toLongOrNull()
        val now = System.currentTimeMillis()
        if (SyncBackoffPolicy.shouldSkip(failures, lastFailAt, now)) return Result.success()

        return try {
            val summary = provider.taskSyncEngine().syncTasks(verifyLimit = 6)
            if (summary.newTasks.isNotEmpty()) {
                NotificationHelper(applicationContext).notifyNewTasks(summary.newTasks)
            }
            val allTasks = provider.database().taskDao().getAllOnce()
            provider.deadlineScheduler().rescheduleAll(allTasks, sessionStore.getReminderOffsetsMinutes())
            if (failures > 0) meta.putValue(SyncBackoffPolicy.KEY_FAIL_COUNT, "0", now)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isNetworkFailure(e)) {
                // Server kampus timeout/down: catat dan biarkan jadwal periodik berikutnya + cooldown
                // yang menentukan, bukan retry cepat yang menguras baterai.
                meta.putValue(SyncBackoffPolicy.KEY_FAIL_COUNT, (failures + 1).toString(), now)
                meta.putValue(SyncBackoffPolicy.KEY_LAST_FAIL_AT, now.toString(), now)
                Result.success()
            } else if (runAttemptCount < MAX_ATTEMPTS) {
                Result.retry()
            } else {
                Result.success()
            }
        }
    }

    private fun isNetworkFailure(e: Throwable): Boolean =
        generateSequence(e) { it.cause }.take(5).any { it is IOException }

    companion object {
        private const val UNIQUE_WORK_NAME = "polinema_new_task_sync"
        private const val MAX_ATTEMPTS = 3

        /**
         * Jadwalkan cek tugas baru sesuai [SyncInterval]. UPDATE (bukan KEEP) agar interval baru
         * dari Pengaturan langsung berlaku tanpa mengulang hitungan dari nol.
         */
        fun schedulePeriodic(context: Context) {
            val intervalMinutes = SyncInterval.get(context).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<NewTaskWorker>(intervalMinutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req,
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
