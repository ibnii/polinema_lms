package id.polinema.lms.core.notification

import android.Manifest
import id.polinema.lms.core.model.ReminderRules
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
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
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

    fun notifyNewTasks(tasks: List<TaskEntity>) {
        if (tasks.isEmpty() || !hasNotificationPermission()) return
        ensureChannels()
        val manager = NotificationManagerCompat.from(context)

        if (tasks.size > 3) {
            val first = tasks.first()
            val notif = NotificationCompat.Builder(context, CHANNEL_NEW_TASKS)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("${tasks.size} Tugas Baru di PolinemaLMS")
                .setContentText("${first.courseTitle}: ${first.title} dan ${tasks.size - 1} lainnya")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(buildDeepLinkIntent(first.cmid))
                .build()
            manager.notify(9001, notif)
            return
        }

        for (task in tasks) {
            val clockText = task.deadlineEpochMs?.let { DateUtils.formatDeadlineDayAndClock(it) } ?: task.deadlineRaw
            val notif = NotificationCompat.Builder(context, CHANNEL_NEW_TASKS)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Tugas Baru · ${task.courseTitle}")
                .setContentText("${task.title} ($clockText)")
                .setStyle(NotificationCompat.BigTextStyle().bigText("${task.title}\nBatas: $clockText"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(buildDeepLinkIntent(task.cmid))
                .build()
            manager.notify(("new_${task.cmid}").hashCode(), notif)
        }
    }

    fun notifyDeadline(task: TaskEntity, minutesLeft: Int) {
        if (!hasNotificationPermission()) return
        ensureChannels()
        val countdown = DateUtils.formatCountdownLabel(task.deadlineEpochMs)
        val label = "${ReminderRules.durationLabel(minutesLeft)} menuju deadline"
        val notif = NotificationCompat.Builder(context, CHANNEL_DEADLINE_ALERTS)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("$label · ${task.courseTitle}")
            .setContentText("${task.title} (${countdown.clockLabel})")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "${task.title}\nStatus: ${task.status.name} · Batas ${countdown.clockLabel}",
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(buildDeepLinkIntent(task.cmid))
            .build()
        NotificationManagerCompat.from(context).notify(("due_${task.cmid}_${minutesLeft}m").hashCode(), notif)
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
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Pembaruan tersedia: v${release.versionName}")
            .setContentText("Ketuk untuk mengunduh dan memasang versi terbaru PolinemaLMS.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, notif)
    }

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
    }
}
