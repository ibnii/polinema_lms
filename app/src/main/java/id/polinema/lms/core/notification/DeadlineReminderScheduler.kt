package id.polinema.lms.core.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import java.util.concurrent.TimeUnit

data class PlannedReminder(
    val cmid: String,
    /** Jarak pengingat sebelum deadline, dalam menit (1440 = H-24 jam, 30 = H-30 menit). */
    val offsetMinutes: Int,
    val triggerAtMs: Long,
    val delayMs: Long,
) {
    val thresholdHours: Int get() = offsetMinutes / 60
    private val suffix: String get() = if (offsetMinutes % 60 == 0) "${thresholdHours}h" else "${offsetMinutes}m"
    val uniqueWorkName: String get() = "deadline_${cmid}_$suffix"

    /** Memuat waktu deadline: bila dosen mengundurnya, pengingat untuk deadline baru tetap tampil. */
    val logKey: String get() = "${legacyLogKey}_${(triggerAtMs + offsetMinutes * 60_000L) / 1_000}"

    /** Kunci catatan sebelum versi ini. */
    val legacyLogKey: String get() = "due_${cmid}_$suffix"

    /** Penanda di WorkManager: pekerjaan dengan penanda yang sama tidak perlu dibuat ulang. */
    val workTag: String get() = "at_${uniqueWorkName}_$triggerAtMs"

    /** Pengingat menit-menit terakhir yang layak memakai alarm presisi. */
    val isLastCall: Boolean get() = offsetMinutes <= 60
}

/**
 * Penjadwal pengingat deadline dua lapis, memakai jarak pengingat yang diatur pengguna:
 * 1. WorkManager untuk semua pengingat (aman tanpa izin khusus; bisa tertunda di Doze).
 * 2. Alarm presisi (`setExactAndAllowWhileIdle`) untuk pengingat ≤ 1 jam sebelum deadline bila izin
 *    `SCHEDULE_EXACT_ALARM` tersedia. Notifikasi ganda dicegah [DeadlineNotifier] lewat log.
 */
class DeadlineReminderScheduler(
    internal val context: Context,
    private val exactAlarms: ExactAlarmScheduler = ExactAlarmScheduler(context),
) {

    /**
     * Samakan pengingat yang terpasang dengan [tasks]; yang tidak berubah dibiarkan. Membaca
     * WorkManager secara sinkron, jadi jangan dipanggil dari main thread.
     */
    fun rescheduleAll(
        tasks: List<TaskEntity>,
        offsetsMinutes: Set<Int>,
        nowMs: Long = System.currentTimeMillis(),
        force: Boolean = false,
    ) {
        val wm = WorkManager.getInstance(context)
        // Urutan batal lalu pasang dijamin di sini, tidak bergantung pada antrean WorkManager.
        if (force) cancelAll().result.get()

        val planned = computeReminders(tasks, offsetsMinutes, nowMs)
        exactAlarms.replaceWith(planned.filter { it.isLastCall })

        val wanted = planned.mapTo(HashSet()) { it.workTag }
        val installed = HashSet<String>()
        val pending = mutableListOf<Operation>()
        if (!force) {
            for (info in wm.getWorkInfosByTag(TAG_DEADLINE).get()) {
                if (info.state.isFinished) continue
                val tag = info.tags.firstOrNull { it in wanted }
                if (tag == null) pending += wm.cancelWorkById(info.id) else installed += tag
            }
            pending.forEach { it.result.get() }
            pending.clear()
        }
        for (item in planned) {
            if (item.workTag in installed) continue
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
                .addTag(item.workTag)
                .build()

            pending += wm.enqueueUniqueWork(item.uniqueWorkName, ExistingWorkPolicy.REPLACE, request)
        }
        // Setelah reboot, sistem boleh mematikan proses begitu receiver selesai: pastikan sudah tersimpan.
        pending.forEach { it.result.get() }
    }

    fun cancelForTask(cmid: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag("task_$cmid")
        exactAlarms.cancelForTask(cmid)
        NotificationHelper(context).cancelDeadline(cmid)
    }

    /** Untuk logout: termasuk yang ditunda pengguna. */
    fun cancelEverything() {
        cancelAll()
        WorkManager.getInstance(context).cancelAllWorkByTag(DeadlineSnooze.TAG)
    }

    /** @return operasi pembatalan WorkManager; tunggu hasilnya sebelum memasang pengingat baru. */
    fun cancelAll(): Operation {
        exactAlarms.cancelAll()
        return WorkManager.getInstance(context).cancelAllWorkByTag(TAG_DEADLINE)
    }

    companion object {
        const val TAG_DEADLINE = "polinema_deadline_reminders"

        fun computeReminders(
            tasks: List<TaskEntity>,
            offsetsMinutes: Set<Int>,
            nowMs: Long = System.currentTimeMillis(),
        ): List<PlannedReminder> = allReminders(tasks, offsetsMinutes, nowMs).filter { it.delayMs > 0L }

        /**
         * Pengingat yang waktunya sudah lewat sementara deadline-nya belum. Tugas yang baru terlihat
         * setelah waktu pengingatnya tidak termasuk: itu tidak pernah terlewat.
         */
        fun computeMissed(tasks: List<TaskEntity>, offsetsMinutes: Set<Int>, nowMs: Long): List<PlannedReminder> {
            val firstSeen = tasks.associate { it.cmid to it.firstSeenAt }
            return allReminders(tasks, offsetsMinutes, nowMs)
                .filter { it.delayMs <= 0L && it.triggerAtMs > (firstSeen[it.cmid] ?: 0L) }
        }

        private fun allReminders(tasks: List<TaskEntity>, offsetsMinutes: Set<Int>, nowMs: Long): List<PlannedReminder> {
            val offsets = offsetsMinutes.filter { it > 0 }
            val out = mutableListOf<PlannedReminder>()
            for (task in tasks) {
                if (task.isWrongClass || task.status == TaskStatus.SUBMITTED) continue
                val deadlineMs = task.deadlineEpochMs ?: continue
                if (deadlineMs <= nowMs) continue

                for (minutes in offsets.sortedDescending()) {
                    val triggerAt = deadlineMs - minutes.toLong() * 60_000L
                    out += PlannedReminder(
                        cmid = task.cmid,
                        offsetMinutes = minutes,
                        triggerAtMs = triggerAt,
                        delayMs = triggerAt - nowMs,
                    )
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
