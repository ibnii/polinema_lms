package id.polinema.lms.feature.settings

import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.domain.AcademicCalendar
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.ReminderRule
import id.polinema.lms.core.model.ReminderRules
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.notification.NewTaskWorker
import id.polinema.lms.core.notification.SyncHealth
import id.polinema.lms.core.notification.SyncInterval
import id.polinema.lms.core.security.SessionStore
import id.polinema.lms.feature.dashboard.DashboardMetricsCalculator
import id.polinema.lms.feature.navigation.SessionViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsController(
    private val sessionStore: SessionStore,
    private val database: AppDatabase,
    private val cancelBackgroundWork: suspend () -> Unit,
) {
    suspend fun confirmLogout() {
        cancelBackgroundWork()
        sessionStore.clear()
        database.clearAllTablesSafely()
    }
}

data class SettingsUiState(
    val user: UserProfile? = null,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val reminderRules: List<ReminderRule> = ReminderRules.DEFAULT,
    /**
     * Minggu menurut kalender akademik, mis. 16, dan labelnya, mis. "Ganjil 2026/2027 · libur semester".
     * Minggu `null` bila kalender tahun ajaran ini belum tersedia.
     */
    val calendarWeek: Int? = null,
    /** Interval cek tugas baru di latar belakang, dalam menit. */
    val syncIntervalMinutes: Int = SyncInterval.DEFAULT_MINUTES,
    val calendarLabel: String = "",
    val lastSyncLabel: String = "Belum disinkronkan",
    /** Alasan sinkron terakhir gagal, atau null bila sehat. */
    val syncProblem: String? = null,
    /** Ukuran materi, lampiran, dan gambar tersimpan. */
    val cacheBytes: Long = 0L,
    val confirmLogoutVisible: Boolean = false,
    /** Data akun sedang dihapus; tombol dialog tidak bisa ditekan lagi. */
    val isLoggingOut: Boolean = false,
)

class SettingsViewModel(
    private val container: AppContainer,
    private val appContext: android.content.Context,
) : SessionViewModel(container) {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    /** Enkripsi Keystore lambat, jadi ditulis di latar; satu per satu supaya urutannya terjaga. */
    private val settingsWriter = Dispatchers.Default.limitedParallelism(1)

    init {
        reload()
        viewModelScope.launch { container.isLoggingOut.collect { busy -> _state.update { it.copy(isLoggingOut = busy) } } }
    }

    fun reload() {
        viewModelScope.launch {
            val lastSyncMs = container.database.syncMetaDao().getValue(TaskSyncEngine.KEY_LAST_SYNC_AT)?.toLongOrNull()
            val rules = withContext(settingsWriter) { container.sessionStore.getReminderRules() }
            val position = AcademicCalendar.positionAt(DateUtils.currentTimeWib().toLocalDate())
            val problem = SyncHealth.read(container.database.syncMetaDao())?.message
            _state.update {
                it.copy(
                user = container.sessionStore.load()?.user,
                themeMode = container.themeStore.mode.value,
                reminderRules = rules,
                calendarWeek = position?.week,
                syncIntervalMinutes = SyncInterval.get(appContext),
                calendarLabel = DashboardMetricsCalculator.semesterLabel(position),
                lastSyncLabel = DateUtils.formatRelativeSyncTime(lastSyncMs),
                syncProblem = problem,
                )
            }
            _state.update { it.copy(cacheBytes = container.cacheJanitor.sizeBytes()) }
            healStudentName()
        }
    }

    private suspend fun healStudentName() {
        try {
            container.sessionCoordinator.healProfileNameIfNeeded()?.let { healed ->
                _state.update { it.copy(user = healed) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline/sesi bermasalah: tetap tampilkan nama yang tersimpan.
        }
    }

    fun setSyncInterval(minutes: Int) {
        SyncInterval.set(appContext, minutes)
        NewTaskWorker.schedulePeriodic(appContext)
        _state.update { it.copy(syncIntervalMinutes = SyncInterval.normalize(minutes)) }
    }

    fun setThemeMode(mode: ThemeMode) {
        container.themeStore.set(mode)
        _state.update { it.copy(themeMode = mode) }
    }

    fun toggleReminder(offsetMinutes: Int) {
        updateReminders(
            _state.value.reminderRules.map {
                if (it.offsetMinutes == offsetMinutes) it.copy(enabled = !it.enabled) else it
            },
        )
    }

    /** @return alasan penolakan, atau null bila pengingat berhasil ditambahkan (langsung dicentang). */
    fun addReminder(offsetMinutes: Int): String? {
        val current = _state.value.reminderRules
        return when {
            current.size >= ReminderRules.MAX_COUNT -> "Maksimal ${ReminderRules.MAX_COUNT} pengingat"
            offsetMinutes <= 0 -> "Isi waktu lebih dari 0"
            offsetMinutes > ReminderRules.MAX_OFFSET_MINUTES -> "Maksimal 30 hari sebelum deadline"
            current.any { it.offsetMinutes == offsetMinutes } -> "Pengingat ini sudah ada"
            else -> {
                updateReminders(current + ReminderRule(offsetMinutes, enabled = true))
                null
            }
        }
    }

    fun removeReminder(offsetMinutes: Int) {
        updateReminders(_state.value.reminderRules.filterNot { it.offsetMinutes == offsetMinutes })
    }

    private fun updateReminders(rules: List<ReminderRule>) {
        val before = ReminderRules.enabledOffsets(_state.value.reminderRules)
        val next = ReminderRules.normalize(rules)
        _state.update { it.copy(reminderRules = next) }
        viewModelScope.launch {
            withContext(settingsWriter) { container.sessionStore.setReminderRules(next) }
            // Pengingat yang baru dicentang tidak langsung berbunyi untuk tugas yang sudah dekat.
            container.taskSyncRunner.rescheduleReminders(skipMissed = { it.offsetMinutes !in before })
        }
    }

    /** Izin baru diberikan: tampilkan pengingat yang tadi tertahan. */
    fun onNotificationsEnabled() {
        viewModelScope.launch { container.taskSyncRunner.rescheduleReminders() }
    }

    fun clearCache() {
        viewModelScope.launch {
            container.cacheJanitor.clear()
            container.imageLoader.clearMemory()
            _state.update { it.copy(cacheBytes = container.cacheJanitor.sizeBytes()) }
        }
    }

    fun requestLogoutDialog(show: Boolean) {
        _state.update { it.copy(confirmLogoutVisible = show) }
    }

    /** Setelah selesai, [AppContainer.sessionGeneration] berubah dan navigasi pindah ke layar masuk. */
    fun confirmLogout() = container.logout()
}
