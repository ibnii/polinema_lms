package id.polinema.lms.core.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Menerima alarm presisi dan menampilkan notifikasi deadline (tidak di-export). */
class DeadlineAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val cmid = intent.getStringExtra(EXTRA_CMID) ?: return
        when (intent.action) {
            ACTION_SNOOZE -> runInBackground { snooze(context, cmid) }
            ACTION_DEADLINE -> deliver(context, intent, cmid)
        }
    }

    private suspend fun snooze(context: Context, cmid: String) {
        NotificationHelper(context).cancelDeadline(cmid)
        val provider = context.applicationContext as? SyncServicesProvider ?: return
        val deadline = provider.database().taskDao().getByCmid(cmid)?.deadlineEpochMs ?: return
        DeadlineSnooze.schedule(context.applicationContext, cmid, deadline)
    }

    private fun deliver(context: Context, intent: Intent, cmid: String) {
        val minutesLeft = intent.getIntExtra(EXTRA_MINUTES_LEFT, 60)
        val logKey = intent.getStringExtra(EXTRA_LOG_KEY) ?: "due_${cmid}_${minutesLeft}m"
        runInBackground { DeadlineNotifier.deliver(context, cmid, minutesLeft, logKey) }
    }

    private fun runInBackground(work: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Batas waktu broadcast ±10 detik; sisakan ruang aman.
                withTimeoutOrNull(8_000) { work() }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DEADLINE = "id.polinema.lms.action.DEADLINE_ALARM"
        const val ACTION_SNOOZE = "id.polinema.lms.action.DEADLINE_SNOOZE"
        const val EXTRA_CMID = "cmid"
        const val EXTRA_MINUTES_LEFT = "minutes_left"
        const val EXTRA_LOG_KEY = "log_key"
    }
}
