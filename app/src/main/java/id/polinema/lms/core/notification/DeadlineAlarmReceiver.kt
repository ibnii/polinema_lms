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
        if (intent.action != ACTION_DEADLINE) return
        val cmid = intent.getStringExtra(EXTRA_CMID) ?: return
        val minutesLeft = intent.getIntExtra(EXTRA_MINUTES_LEFT, 60)
        val logKey = intent.getStringExtra(EXTRA_LOG_KEY) ?: "due_${cmid}_${minutesLeft}m"
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // Batas waktu broadcast ±10 detik; sisakan ruang aman.
                withTimeoutOrNull(8_000) { DeadlineNotifier.deliver(context, cmid, minutesLeft, logKey) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DEADLINE = "id.polinema.lms.action.DEADLINE_ALARM"
        const val EXTRA_CMID = "cmid"
        const val EXTRA_MINUTES_LEFT = "minutes_left"
        const val EXTRA_LOG_KEY = "log_key"
    }
}
