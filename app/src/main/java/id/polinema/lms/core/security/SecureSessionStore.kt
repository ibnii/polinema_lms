package id.polinema.lms.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import id.polinema.lms.core.model.ReminderRule
import id.polinema.lms.core.model.ReminderRules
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
    fun getReminderRules(): List<ReminderRule>
    fun setReminderRules(rules: List<ReminderRule>)
    /** Jarak (menit sebelum deadline) dari pengingat yang dicentang. */
    fun getReminderOffsetsMinutes(): Set<Int> = ReminderRules.enabledOffsets(getReminderRules())
    fun getThemeMode(): ThemeMode
    fun setThemeMode(mode: ThemeMode)
}

class InMemorySessionStore : SessionStore {
    private var creds: SessionCredentials? = null
    private var reminderRules: List<ReminderRule> = ReminderRules.DEFAULT
    private var theme: ThemeMode = ThemeMode.LIGHT

    override fun save(creds: SessionCredentials) {
        this.creds = creds
    }

    override fun load(): SessionCredentials? = creds

    override fun clear() {
        creds = null
    }

    override fun getReminderRules(): List<ReminderRule> = reminderRules

    override fun setReminderRules(rules: List<ReminderRule>) {
        reminderRules = ReminderRules.normalize(rules)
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

    override fun getReminderRules(): List<ReminderRule> {
        prefs.getString(KEY_REMINDER_RULES, null)?.let { raw ->
            return if (raw.isBlank()) emptyList() else ReminderRules.decode(raw)
        }
        // Format lama: daftar jam yang dicentang ("24,6,1"). Belum pernah diatur → bawaan (24 jam).
        val legacy = prefs.getString(KEY_REMINDER_HOURS, null) ?: return ReminderRules.DEFAULT
        val hours = legacy.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        return ReminderRules.fromLegacyHours(hours)
    }

    override fun setReminderRules(rules: List<ReminderRule>) {
        prefs.edit()
            .putString(KEY_REMINDER_RULES, ReminderRules.encode(ReminderRules.normalize(rules)))
            .remove(KEY_REMINDER_HOURS)
            .apply()
    }

    override fun getThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME, null) ?: return ThemeMode.LIGHT
        return runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.LIGHT)
    }

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    companion object {
        private const val PREFS_FILE = "polinema_secure_session"
        private const val KEY_CREDS = "session_creds"
        private const val KEY_REMINDER_HOURS = "reminder_hours"
        private const val KEY_REMINDER_RULES = "reminder_rules"
        private const val KEY_THEME = "theme_mode"
    }
}
