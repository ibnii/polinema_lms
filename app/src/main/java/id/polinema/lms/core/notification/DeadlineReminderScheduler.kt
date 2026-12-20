package id.polinema.lms.core.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import java.util.concurrent.TimeUnit

data class PlannedReminder(
    val cmid: String,
    /** Jarak pengingat sebelum deadline, dalam menit (60 = H-1 jam, 30 = H-30 menit). */
    val offsetMinutes: Int,
    val triggerAtMs: Long,
    val delayMs: Long,
) {
    val thresholdHours: Int get() = offsetMinutes / 60
    private val suffix: String get() = if (offsetMinutes % 60 == 0) "${thresholdHours}h" else "${offsetMinutes}m"
    val uniqueWorkName: String get() = "deadline_${cmid}_$suffix"
    val logKey: String get() = "due_${cmid}_$suffix"

    /** Pengingat menit-menit terakhir yang layak memakai alarm presisi. */
    val isLastCall: Boolean get() = offsetMinutes <= 60
}

/**
 * Penjadwal pengingat deadline dua lapis:
 * 1. WorkManager untuk semua ambang (aman tanpa izin khusus; bisa tertunda di Doze).
 * 2. Alarm presisi (`setExactAndAllowWhileIdle`) untuk H-1 jam & H-30 menit bila izin
 *    `SCHEDULE_EXACT_ALARM` tersedia. Notifikasi ganda dicegah [DeadlineNotifier] lewat log.
 */
class DeadlineReminderScheduler(
    private val context: Context,
    private val exactAlarms: ExactAlarmScheduler = ExactAlarmScheduler(context),
) {

    fun rescheduleAll(tasks: List<TaskEntity>, thresholdsHours: Set<Int>, nowMs: Long = System.currentTimeMillis()) {
        val wm = WorkManager.getInstance(context)
        cancelAll()

        val exactAllowed = exactAlarms.canScheduleExact()
        val planned = computeReminders(tasks, thresholdsHours, nowMs, includeFinalCall = exactAllowed)
        for (item in planned) {
            if (exactAllowed && item.isLastCall) exactAlarms.schedule(item)
            // H-30 menit hanya berarti bila presisi; lewati di WorkManager.
            if (item.offsetMinutes < 60) continue

            val input = Data.Builder()
                .putString(DeadlineAlarmWorker.KEY_CMID, item.cmid)
                .putInt(DeadlineAlarmWorker.KEY_MINUTES_LEFT, item.offsetMinutes)
                .putString(DeadlineAlarmWorker.KEY_LOG_KEY, item.logKey)
                .build()

            val request = OneTimeWorkRequestBuilder<DeadlineAlarmWorker>()
                .setInitialDelay(item.delayMs, TimeUnit.MILLISECONDS)
                .setInputData(input)
                .addTag(TAG_DEADLINE)
                .addTag("task_${item.cmid}")
                .build()

            wm.enqueueUniqueWork(item.uniqueWorkName, ExistingWorkPolicy.REPLACE, request)
        }
    }

    fun cancelForTask(cmid: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag("task_$cmid")
        exactAlarms.cancelForTask(cmid)
    }

    fun cancelAll() {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG_DEADLINE)
        exactAlarms.cancelAll()
    }

    companion object {
        const val TAG_DEADLINE = "polinema_deadline_reminders"
        const val FINAL_CALL_MINUTES = 30

        fun computeReminders(
            tasks: List<TaskEntity>,
            thresholdsHours: Set<Int>,
            nowMs: Long = System.currentTimeMillis(),
            includeFinalCall: Boolean = false,
        ): List<PlannedReminder> {
            val offsets = thresholdsHours.filter { it > 0 }.map { it * 60 }.toMutableSet()
            if (includeFinalCall) offsets += FINAL_CALL_MINUTES
            val out = mutableListOf<PlannedReminder>()
            for (task in tasks) {
                if (task.isWrongClass || task.status == TaskStatus.SUBMITTED) continue
                val deadlineMs = task.deadlineEpochMs ?: continue
                if (deadlineMs <= nowMs) continue

                for (minutes in offsets.sortedDescending()) {
                    val triggerAt = deadlineMs - minutes.toLong() * 60_000L
                    val delay = triggerAt - nowMs
                    if (delay > 0L) {
                        out += PlannedReminder(
                            cmid = task.cmid,
                            offsetMinutes = minutes,
                            triggerAtMs = triggerAt,
                            delayMs = delay,
                        )
                    }
                }
            }
            return out
        }
    }
}

class DeadlineAlarmWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val cmid = inputData.getString(KEY_CMID) ?: return Result.success()
        val legacyHours = inputData.getInt(KEY_HOURS_LEFT, 1)
        val minutesLeft = inputData.getInt(KEY_MINUTES_LEFT, legacyHours * 60)
        val logKey = inputData.getString(KEY_LOG_KEY) ?: "due_${cmid}_${minutesLeft / 60}h"
        DeadlineNotifier.deliver(applicationContext, cmid, minutesLeft, logKey)
        return Result.success()
    }

    companion object {
        const val KEY_CMID = "cmid"
        /** Kunci lama (versi sebelum alarm presisi), tetap dibaca untuk pekerjaan yang sudah antre. */
        const val KEY_HOURS_LEFT = "hours_left"
        const val KEY_MINUTES_LEFT = "minutes_left"
        const val KEY_LOG_KEY = "log_key"
    }
}
