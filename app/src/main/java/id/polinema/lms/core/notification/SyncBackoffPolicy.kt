package id.polinema.lms.core.notification

/**
 * Back-off cerdas untuk sync background saat server kampus sering timeout.
 *
 * Kegagalan jaringan pertama & kedua masih dicoba di jadwal berikutnya (±15 menit). Mulai kegagalan
 * ketiga beruntun, sync dilewati tanpa menyentuh jaringan selama 15m → 30m → 60m → 120m (maks),
 * sehingga radio seluler tidak terus dibangunkan untuk server yang sedang down.
 */
object SyncBackoffPolicy {
    const val KEY_FAIL_COUNT = "bg_sync_fail_count"
    const val KEY_LAST_FAIL_AT = "bg_sync_last_fail_at"

    private const val FREE_FAILURES = 2
    private const val BASE_COOLDOWN_MS = 15L * 60_000
    private const val MAX_COOLDOWN_MS = 120L * 60_000

    fun cooldownMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= FREE_FAILURES) return 0L
        val exp = (consecutiveFailures - FREE_FAILURES - 1).coerceAtMost(10)
        return (BASE_COOLDOWN_MS shl exp).coerceAtMost(MAX_COOLDOWN_MS)
    }

    fun shouldSkip(consecutiveFailures: Int, lastFailureAtMs: Long?, nowMs: Long): Boolean {
        val last = lastFailureAtMs ?: return false
        val cooldown = cooldownMs(consecutiveFailures)
        return cooldown > 0 && nowMs - last in 0 until cooldown
    }
}
