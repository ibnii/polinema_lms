package id.polinema.lms.core.notification

import android.content.Context

/** Seberapa sering cek tugas baru di latar belakang (dipilih pengguna di Pengaturan). */
object SyncInterval {

    /** Batas bawah WorkManager untuk kerja periodik adalah 15 menit. */
    const val DEFAULT_MINUTES = 15

    /** Pilihan yang ditawarkan, dalam menit. */
    val OPTIONS = listOf(15, 30, 60, 120, 180, 360, 720)

    private const val PREFS = "polinema_sync_settings"
    private const val KEY_MINUTES = "new_task_interval_minutes"

    fun get(context: Context): Int = normalize(prefs(context).getInt(KEY_MINUTES, DEFAULT_MINUTES))

    fun set(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_MINUTES, normalize(minutes)).apply()
    }

    fun normalize(minutes: Int): Int = if (minutes in OPTIONS) minutes else DEFAULT_MINUTES

    /** "15 menit", "1 jam", "12 jam". */
    fun label(minutes: Int): String =
        if (minutes >= 60 && minutes % 60 == 0) "${minutes / 60} jam" else "$minutes menit"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
