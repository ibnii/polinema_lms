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
    /** Cookie sesi SiAkad (bukan password), dipakai untuk mengambil presensi tanpa login ulang. */
    val siakadCookie: String = "",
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

    /** Cache presensi SiAkad terakhir (JSON), ikut terhapus saat [clear]/logout. */
    fun getPresensiCache(): String?
    fun setPresensiCache(json: String?)

    /** URL halaman presensi SiAkad yang sudah ditemukan, ikut terhapus saat [clear]/logout. */
    fun getPresensiPageUrl(): String? = null
    fun setPresensiPageUrl(url: String?) {}

    /**
     * NIM yang passwordnya sudah disimpan ke password manager lewat Credential Manager (bukan
     * passwordnya). Sengaja TIDAK ikut dihapus [clear]/logout, supaya dialog simpan tidak muncul lagi.
     */
    fun getCredentialSavedNim(): String?
    fun setCredentialSavedNim(nim: String?)
}

class InMemorySessionStore : SessionStore {
    private var creds: SessionCredentials? = null
    private var reminderRules: List<ReminderRule> = ReminderRules.DEFAULT
    private var theme: ThemeMode = ThemeMode.LIGHT
    private var presensi: String? = null
    private var presensiPageUrl: String? = null

    override fun save(creds: SessionCredentials) {
        this.creds = creds
    }

    override fun load(): SessionCredentials? = creds

    override fun clear() {
        creds = null
        presensi = null
        presensiPageUrl = null
    }

    override fun getPresensiCache(): String? = presensi

    override fun getPresensiPageUrl(): String? = presensiPageUrl

    override fun setPresensiPageUrl(url: String?) {
        presensiPageUrl = url
    }

    private var credentialSavedNim: String? = null

    override fun getCredentialSavedNim(): String? = credentialSavedNim

    override fun setCredentialSavedNim(nim: String?) {
        credentialSavedNim = nim
    }

    override fun setPresensiCache(json: String?) {
        presensi = json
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

/**
 * Sesi & preferensi di SharedPreferences biasa, setiap nilai dienkripsi [ValueCipher]
 * (AES-GCM, kunci Android Keystore). Data lama dari `EncryptedSharedPreferences` dipindahkan sekali
 * lalu file lamanya dihapus; bila gagal dibaca, pengguna cukup login ulang.
 */
class SecureSessionStore internal constructor(
    private val prefs: SharedPreferences,
    private val cipher: ValueCipher,
    private val legacyReader: (() -> Map<String, String>?)? = null,
    private val deleteLegacy: () -> Unit = {},
) : SessionStore {

    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE),
        cipher = KeystoreCipher(),
        legacyReader = { readLegacy(context.applicationContext) },
        deleteLegacy = { context.applicationContext.deleteSharedPreferences(LEGACY_PREFS_FILE) },
    )

    @Volatile
    private var migrated = false

    private fun migrateIfNeeded() {
        if (migrated) return
        synchronized(this) {
            if (migrated) return
            if (!prefs.getBoolean(KEY_MIGRATED, false)) {
                val legacy = legacyReader?.let { runCatching(it).getOrNull() }
                val editor = prefs.edit()
                legacy?.forEach { (key, value) ->
                    if (key in MIGRATED_KEYS) editor.putString(key, cipher.encrypt(value, key))
                }
                editor.putBoolean(KEY_MIGRATED, true).commit()
                runCatching(deleteLegacy)
            }
            migrated = true
        }
    }

    private fun read(key: String): String? {
        migrateIfNeeded()
        val raw = prefs.getString(key, null) ?: return null
        return cipher.decrypt(raw, key)
    }

    private fun write(key: String, value: String?) {
        migrateIfNeeded()
        // Bila Keystore tetap menolak, sesi hanya hidup di memori; jangan hentikan aplikasi.
        val sealed = value?.let { runCatching { cipher.encrypt(it, key) }.getOrNull() }
        val editor = prefs.edit()
        if (sealed == null) editor.remove(key) else editor.putString(key, sealed)
        editor.apply()
    }

    /** Hasil dekripsi terakhir: Keystore lambat, sedangkan [load] dipanggil di hampir setiap permintaan. */
    @Volatile
    private var cachedCreds: SessionCredentials? = null

    @Synchronized
    override fun save(creds: SessionCredentials) {
        write(KEY_CREDS, SessionCodec.encode(creds))
        cachedCreds = creds
    }

    override fun load(): SessionCredentials? = cachedCreds ?: synchronized(this) {
        cachedCreds ?: read(KEY_CREDS)?.let(SessionCodec::decode)?.also { cachedCreds = it }
    }

    @Synchronized
    override fun clear() {
        cachedCreds = null
        write(KEY_CREDS, null)
        write(KEY_PRESENSI, null)
        write(KEY_PRESENSI_PAGE_URL, null)
    }

    override fun getPresensiCache(): String? = read(KEY_PRESENSI)

    override fun getPresensiPageUrl(): String? = read(KEY_PRESENSI_PAGE_URL)

    override fun setPresensiPageUrl(url: String?) {
        write(KEY_PRESENSI_PAGE_URL, url)
    }

    override fun getCredentialSavedNim(): String? = read(KEY_CREDENTIAL_SAVED_NIM)

    override fun setCredentialSavedNim(nim: String?) {
        write(KEY_CREDENTIAL_SAVED_NIM, nim)
    }

    override fun setPresensiCache(json: String?) {
        write(KEY_PRESENSI, json)
    }

    override fun getReminderRules(): List<ReminderRule> {
        read(KEY_REMINDER_RULES)?.let { raw ->
            return if (raw.isBlank()) emptyList() else ReminderRules.decode(raw)
        }
        // Format lama: daftar jam yang dicentang ("24,6,1"). Belum pernah diatur → bawaan (24 jam).
        val legacy = read(KEY_REMINDER_HOURS) ?: return ReminderRules.DEFAULT
        val hours = legacy.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        return ReminderRules.fromLegacyHours(hours)
    }

    override fun setReminderRules(rules: List<ReminderRule>) {
        write(KEY_REMINDER_RULES, ReminderRules.encode(ReminderRules.normalize(rules)))
        write(KEY_REMINDER_HOURS, null)
    }

    override fun getThemeMode(): ThemeMode {
        val raw = read(KEY_THEME) ?: return ThemeMode.LIGHT
        return runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.LIGHT)
    }

    override fun setThemeMode(mode: ThemeMode) {
        write(KEY_THEME, mode.name)
    }

    companion object {
        private const val PREFS_FILE = "polinema_session_v2"
        private const val LEGACY_PREFS_FILE = "polinema_secure_session"
        private const val KEY_MIGRATED = "migrated_from_legacy"
        internal const val KEY_CREDS = "session_creds"
        internal const val KEY_REMINDER_HOURS = "reminder_hours"
        internal const val KEY_REMINDER_RULES = "reminder_rules"
        internal const val KEY_THEME = "theme_mode"
        internal const val KEY_PRESENSI = "presensi_cache"
        internal const val KEY_PRESENSI_PAGE_URL = "presensi_page_url"
        internal const val KEY_CREDENTIAL_SAVED_NIM = "credential_saved_nim"
        private val MIGRATED_KEYS = setOf(KEY_CREDS, KEY_REMINDER_HOURS, KEY_REMINDER_RULES, KEY_THEME)

        /**
         * Baca sekali isi `EncryptedSharedPreferences` versi lama (androidx.security-crypto, deprecated).
         * Satu-satunya pemakaian pustaka itu; boleh dihapus setelah semua pengguna sudah migrasi.
         */
        @Suppress("DEPRECATION")
        private fun readLegacy(context: Context): Map<String, String>? {
            val plain = context.getSharedPreferences(LEGACY_PREFS_FILE, Context.MODE_PRIVATE)
            if (plain.all.isEmpty()) return null
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val legacy = EncryptedSharedPreferences.create(
                context,
                LEGACY_PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            return MIGRATED_KEYS.mapNotNull { key -> legacy.getString(key, null)?.let { key to it } }.toMap()
        }
    }
}
