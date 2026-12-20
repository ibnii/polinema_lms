package id.polinema.lms.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.model.UserProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class SessionCredentials(
    val user: UserProfile,
    val spadaCookie: String,
    val moodleSession: String,
    val lastAuthEpochMs: Long,
)

object SessionCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(creds: SessionCredentials): String = json.encodeToString(creds)

    fun decode(raw: String): SessionCredentials? = runCatching {
        json.decodeFromString<SessionCredentials>(raw)
    }.getOrNull()
}

interface SessionStore {
    fun save(creds: SessionCredentials)
    fun load(): SessionCredentials?
    fun clear()
    fun getReminderThresholds(): Set<Int>
    fun setReminderThresholds(hours: Set<Int>)
    fun getThemeMode(): ThemeMode
    fun setThemeMode(mode: ThemeMode)
}

class InMemorySessionStore : SessionStore {
    private var creds: SessionCredentials? = null
    private var thresholds: Set<Int> = setOf(24, 6, 1)
    private var theme: ThemeMode = ThemeMode.SYSTEM

    override fun save(creds: SessionCredentials) {
        this.creds = creds
    }

    override fun load(): SessionCredentials? = creds

    override fun clear() {
        creds = null
    }

    override fun getReminderThresholds(): Set<Int> = thresholds

    override fun setReminderThresholds(hours: Set<Int>) {
        thresholds = hours
    }

    override fun getThemeMode(): ThemeMode = theme

    override fun setThemeMode(mode: ThemeMode) {
        theme = mode
    }
}

class SecureSessionStore(context: Context) : SessionStore {
    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    override fun save(creds: SessionCredentials) {
        prefs.edit().putString(KEY_CREDS, SessionCodec.encode(creds)).apply()
    }

    override fun load(): SessionCredentials? {
        val raw = prefs.getString(KEY_CREDS, null) ?: return null
        return SessionCodec.decode(raw)
    }

    override fun clear() {
        prefs.edit().remove(KEY_CREDS).apply()
    }

    override fun getReminderThresholds(): Set<Int> {
        val raw = prefs.getString(KEY_REMINDER_HOURS, null) ?: return setOf(24, 6, 1)
        if (raw.isBlank()) return emptySet()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    }

    override fun setReminderThresholds(hours: Set<Int>) {
        prefs.edit().putString(KEY_REMINDER_HOURS, hours.sortedDescending().joinToString(",")).apply()
    }

    override fun getThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)
        return runCatching { ThemeMode.valueOf(raw ?: ThemeMode.SYSTEM.name) }.getOrDefault(ThemeMode.SYSTEM)
    }

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    companion object {
        private const val PREFS_FILE = "polinema_secure_session"
        private const val KEY_CREDS = "session_creds"
        private const val KEY_REMINDER_HOURS = "reminder_hours"
        private const val KEY_THEME = "theme_mode"
    }
}
