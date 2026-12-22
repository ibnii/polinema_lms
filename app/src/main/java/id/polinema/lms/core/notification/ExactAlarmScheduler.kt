package id.polinema.lms.core.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Alarm presisi opsional untuk pengingat menit-menit terakhir (H-1 jam, H-30 menit) yang di bawah
 * Doze bisa terlambat bila hanya memakai WorkManager.
 *
 * Hanya aktif bila izin `SCHEDULE_EXACT_ALARM` diberikan pengguna (Android 12+) — tidak memakai
 * `USE_EXACT_ALARM` karena dibatasi kebijakan Play untuk aplikasi jam/kalender. Alarm yang terpasang
 * dicatat di SharedPreferences agar bisa dibatalkan & dipasang ulang setelah reboot.
 */
class ExactAlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager? = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun canScheduleExact(): Boolean {
        val am = alarmManager ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    /**
     * Pasang tepat [reminders]: yang tidak ada lagi dibatalkan, yang sudah terpasang dibiarkan. Sekali
     * per proses semuanya dipasang ulang, karena alarm hilang saat aplikasi dihentikan paksa.
     */
    fun replaceWith(reminders: List<PlannedReminder>) {
        val wanted = if (canScheduleExact()) reminders.associateBy { entryOf(it) } else emptyMap()
        val installed = registry().toSet()
        (installed - wanted.keys).forEach { cancel(it) }
        for ((entry, reminder) in wanted) {
            if (entry !in installed || !verifiedThisProcess) schedule(reminder)
        }
        verifiedThisProcess = true
    }

    /** @return true bila alarm presisi terpasang. */
    fun schedule(reminder: PlannedReminder): Boolean {
        val am = alarmManager ?: return false
        if (!canScheduleExact()) return false
        val pi = pendingIntent(reminder.cmid, reminder.offsetMinutes, reminder.logKey, create = true) ?: return false
        return try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAtMs, pi)
            remember(entryOf(reminder))
            true
        } catch (_: SecurityException) {
            // Izin dicabut di antara pengecekan & pemasangan: WorkManager tetap menjadi cadangan.
            false
        }
    }

    fun cancelForTask(cmid: String) {
        registry().filter { it.cmid == cmid }.forEach { cancel(it) }
    }

    fun cancelAll() {
        registry().forEach { cancel(it) }
        prefs.edit().remove(KEY_REGISTRY).apply()
    }

    private fun cancel(entry: Entry) {
        pendingIntent(entry.cmid, entry.offsetMinutes, entry.logKey, create = false)?.let { pi ->
            alarmManager?.cancel(pi)
            pi.cancel()
        }
        prefs.edit().putStringSet(KEY_REGISTRY, rawRegistry() - entry.encode()).apply()
    }

    private fun pendingIntent(cmid: String, offsetMinutes: Int, logKey: String, create: Boolean): PendingIntent? {
        val intent = Intent(context, DeadlineAlarmReceiver::class.java).apply {
            action = DeadlineAlarmReceiver.ACTION_DEADLINE
            putExtra(DeadlineAlarmReceiver.EXTRA_CMID, cmid)
            putExtra(DeadlineAlarmReceiver.EXTRA_MINUTES_LEFT, offsetMinutes)
            putExtra(DeadlineAlarmReceiver.EXTRA_LOG_KEY, logKey)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or
            if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, alarmId(cmid, offsetMinutes), intent, flags)
    }

    /** [logKey] memuat waktu deadline, jadi entri yang sama berarti alarm di waktu yang sama. */
    private data class Entry(val cmid: String, val offsetMinutes: Int, val logKey: String) {
        fun encode() = "$cmid|$offsetMinutes|$logKey"
    }

    private fun entryOf(reminder: PlannedReminder) = Entry(reminder.cmid, reminder.offsetMinutes, reminder.logKey)

    private fun remember(entry: Entry) {
        prefs.edit().putStringSet(KEY_REGISTRY, rawRegistry() + entry.encode()).apply()
    }

    private fun rawRegistry(): Set<String> = prefs.getStringSet(KEY_REGISTRY, emptySet()).orEmpty().toSet()

    private fun registry(): List<Entry> = rawRegistry().mapNotNull { raw ->
        val parts = raw.split('|')
        if (parts.size != 3) null else parts[1].toIntOrNull()?.let { Entry(parts[0], it, parts[2]) }
    }

    companion object {
        private const val PREFS = "polinema_exact_alarms"
        private const val KEY_REGISTRY = "registry"

        @Volatile
        private var verifiedThisProcess = false

        fun alarmId(cmid: String, offsetMinutes: Int): Int = "exact_${cmid}_$offsetMinutes".hashCode()
    }
}
