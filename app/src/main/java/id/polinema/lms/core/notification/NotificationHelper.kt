package id.polinema.lms.core.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import id.polinema.lms.R
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.ReminderRules
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.scraper.SpadaScraper
import id.polinema.lms.core.update.ReleaseInfo

class NotificationHelper(private val context: Context) {

    fun ensureChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val newTasksChannel = NotificationChannel(
            CHANNEL_NEW_TASKS,
            "Tugas Baru",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Pemberitahuan otomatis saat ada tugas baru di SPADA Polinema"
        }
        val deadlineChannel = NotificationChannel(
            CHANNEL_DEADLINE_ALERTS,
            "Pengingat Deadline",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Pengingat lokal sebelum batas waktu pengumpulan tugas"
        }
        val updateChannel = NotificationChannel(
            CHANNEL_APP_UPDATES,
            "Pembaruan Aplikasi",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Pemberitahuan saat versi baru PolinemaLMS tersedia untuk diunduh"
        }
        manager.createNotificationChannel(newTasksChannel)
        manager.createNotificationChannel(deadlineChannel)
        manager.createNotificationChannel(updateChannel)
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /** @return true bila semuanya tampil. */
    fun notifyNewTasks(tasks: List<TaskEntity>): Boolean {
        if (tasks.isEmpty() || !hasNotificationPermission()) return false
        ensureChannels()

        if (tasks.size > 3) {
            val first = tasks.first()
            val notif = NotificationCompat.Builder(context, CHANNEL_NEW_TASKS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("${tasks.size} Tugas Baru di PolinemaLMS")
                .setContentText("${first.courseTitle}: ${first.title} dan ${tasks.size - 1} lainnya")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(buildDeepLinkIntent(first.cmid))
                .build()
            return post(9001, notif)
        }

        return tasks.map { task ->
            val clockText = task.deadlineEpochMs?.let { DateUtils.formatDeadlineDayAndClock(it) } ?: task.deadlineRaw
            val notif = NotificationCompat.Builder(context, CHANNEL_NEW_TASKS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Tugas Baru · ${task.courseTitle}")
                .setContentText("${task.title} ($clockText)")
                .setStyle(NotificationCompat.BigTextStyle().bigText("${task.title}\nBatas: $clockText"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(buildDeepLinkIntent(task.cmid))
                .build()
            post("new_${task.cmid}".hashCode(), notif)
        }.all { it }
    }

    /** Satu notifikasi per tugas: pengingat berikutnya menggantikan yang lama. */
    fun notifyDeadline(task: TaskEntity, nowMs: Long = System.currentTimeMillis()): Boolean {
        val deadline = task.deadlineEpochMs ?: return false
        if (!hasNotificationPermission()) return false
        ensureChannels()
        val clock = DateUtils.formatDeadlineDayAndClock(deadline, nowMs)
        // Dibulatkan ke atas: pengingat 24 jam yang tampil tepat waktu tetap tertulis "24 jam".
        val minutesLeft = ((deadline - nowMs + 59_999L) / 60_000L).toInt()
        val status = if (task.status == TaskStatus.DRAFT) "Draft, belum dikirim final" else "Belum dikumpulkan"
        val notif = NotificationCompat.Builder(context, CHANNEL_DEADLINE_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${ReminderRules.durationLabel(minutesLeft)} menuju deadline · ${task.courseTitle}")
            .setContentText("${task.title} ($clock)")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${task.title}\n$status. Tutup $clock"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(buildDeepLinkIntent(task.cmid))
            .addAction(0, "Buka di Moodle", openInMoodleIntent(task))
            .apply { if (DeadlineSnooze.isUseful(deadline, nowMs)) addAction(0, "Ingatkan 1 jam lagi", snoozeIntent(task.cmid)) }
            .build()
        return post(deadlineNotificationId(task.cmid), notif)
    }

    fun cancelDeadline(cmid: String) {
        NotificationManagerCompat.from(context).cancel(deadlineNotificationId(cmid))
    }

    /** Sinkron latar gagal lebih dari sehari: tugas baru mungkin belum terlihat. */
    fun notifySyncProblem(reason: String): Boolean {
        if (!hasNotificationPermission()) return false
        ensureChannels()
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()
        val body = "$reason Buka aplikasi untuk menyegarkan. Tugas baru mungkin belum terlihat."
        val notif = NotificationCompat.Builder(context, CHANNEL_NEW_TASKS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Tugas belum tersinkron lebih dari sehari")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    SYNC_PROBLEM_NOTIFICATION_ID,
                    open.setPackage(context.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        return post(SYNC_PROBLEM_NOTIFICATION_ID, notif)
    }

    fun notifyUpdateAvailable(release: ReleaseInfo) {
        if (!hasNotificationPermission()) return
        ensureChannels()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(UPDATE_DEEP_LINK)).apply {
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_APP_UPDATES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Pembaruan tersedia: v${release.versionName}")
            .setContentText("Ketuk untuk mengunduh dan memasang versi terbaru PolinemaLMS.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        post(UPDATE_NOTIFICATION_ID, notif)
    }

    /** @return true bila notifikasi benar-benar diserahkan ke sistem. */
    private fun post(id: Int, notification: Notification): Boolean {
        if (!hasNotificationPermission()) return false
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (_: SecurityException) {
            // Izin dicabut di antara pengecekan dan pengiriman.
            false
        }
    }

    private fun openInMoodleIntent(task: TaskEntity): PendingIntent = PendingIntent.getActivity(
        context,
        "moodle_${task.cmid}".hashCode(),
        Intent(Intent.ACTION_VIEW, Uri.parse(SpadaScraper.gatewayUrl(task.url))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun snoozeIntent(cmid: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        "snooze_$cmid".hashCode(),
        Intent(context, DeadlineAlarmReceiver::class.java)
            .setAction(DeadlineAlarmReceiver.ACTION_SNOOZE)
            .putExtra(DeadlineAlarmReceiver.EXTRA_CMID, cmid),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun buildDeepLinkIntent(cmid: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("polinema://assign/$cmid")).apply {
            setPackage(context.packageName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            cmid.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_NEW_TASKS = "channel_new_tasks"
        const val CHANNEL_DEADLINE_ALERTS = "channel_deadline_alerts"
        const val CHANNEL_APP_UPDATES = "channel_app_updates"
        const val UPDATE_DEEP_LINK = "polinema://update"
        private const val UPDATE_NOTIFICATION_ID = 9100
        private const val SYNC_PROBLEM_NOTIFICATION_ID = 9200

        private fun deadlineNotificationId(cmid: String) = "due_$cmid".hashCode()
    }
}
