package id.polinema.lms.core.ui.theme

import android.content.Context
import id.polinema.lms.core.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pilihan tema di SharedPreferences biasa: bukan rahasia, dan dibaca sebelum gambar pertama sehingga
 * tidak boleh menunggu Keystore.
 *
 * @param savedByOldVersion tema dari penyimpanan terenkripsi versi lama; dibaca sekali saja.
 * @param isFreshInstall pemasangan baru mengikuti tema sistem, pengguna lama tetap pada pilihannya.
 */
class ThemeStore(
    context: Context,
    savedByOldVersion: () -> ThemeMode,
    isFreshInstall: () -> Boolean = { isFreshInstall(context) },
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _mode = MutableStateFlow(
        prefs.getString(KEY_MODE, null)?.let { raw -> ThemeMode.entries.firstOrNull { it.name == raw } }
            ?: (if (isFreshInstall()) ThemeMode.SYSTEM else savedByOldVersion()).also(::write),
    )
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    fun set(mode: ThemeMode) {
        write(mode)
        _mode.value = mode
    }

    private fun write(mode: ThemeMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
    }

    companion object {
        private const val PREFS = "polinema_ui"
        private const val KEY_MODE = "theme_mode"

        private fun isFreshInstall(context: Context): Boolean = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.firstInstallTime == info.lastUpdateTime
        }.getOrDefault(false)
    }
}
