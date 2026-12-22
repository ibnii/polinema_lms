package id.polinema.lms.core.notification

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** "Ingatkan 1 jam lagi" dari notifikasi. Terpisah dari pengingat berkala, jadi sinkron tidak membatalkannya. */
object DeadlineSnooze {
    const val TAG = "polinema_deadline_snooze"
    const val DELAY_MS = 60L * 60_000

    fun isUseful(deadlineMs: Long, nowMs: Long): Boolean = deadlineMs - nowMs > DELAY_MS

    fun schedule(context: Context, cmid: String, deadlineMs: Long, nowMs: Long = System.currentTimeMillis()) {
        if (!isUseful(deadlineMs, nowMs)) return
        val fireAt = nowMs + DELAY_MS
        val input = Data.Builder()
            .putString(DeadlineAlarmWorker.KEY_CMID, cmid)
            .putInt(DeadlineAlarmWorker.KEY_MINUTES_LEFT, ((deadlineMs - fireAt) / 60_000L).toInt() + 1)
            .putString(DeadlineAlarmWorker.KEY_LOG_KEY, "snooze_${cmid}_${fireAt / 1_000}")
            .build()
        val request = OneTimeWorkRequestBuilder<DeadlineAlarmWorker>()
            .setInitialDelay(DELAY_MS, TimeUnit.MILLISECONDS)
            .setInputData(input)
            .addTag(TAG)
            .addTag("task_$cmid")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("snooze_$cmid", ExistingWorkPolicy.REPLACE, request)
    }
}
