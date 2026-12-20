package id.polinema.lms.core.notification

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Menjadwalkan ulang pengingat setelah HP restart, aplikasi diperbarui, jam/zona waktu berubah,
 * atau izin alarm presisi berubah. Alarm AlarmManager hilang saat reboot; WorkManager tidak.
 */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in HANDLED_ACTIONS) return
        val provider = context.applicationContext as? SyncServicesProvider ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000) {
                    val store = provider.sessionStore()
                    if (store.load() == null) return@withTimeoutOrNull
                    NewTaskWorker.schedulePeriodic(context.applicationContext)
                    val tasks = provider.database().taskDao().getAllOnce()
                    provider.deadlineScheduler().rescheduleAll(tasks, store.getReminderOffsetsMinutes())
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
