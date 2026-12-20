package id.polinema.lms.feature.settings

import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.ReminderRule
import id.polinema.lms.core.model.ReminderRules
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.notification.NewTaskWorker
import id.polinema.lms.core.update.AppUpdater
import id.polinema.lms.core.security.LocalFileWiper
import id.polinema.lms.core.security.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsController(
    private val sessionStore: SessionStore,
    private val database: AppDatabase,
    private val cancelBackgroundWork: () -> Unit,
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
    val manualWeek: Int? = null,
    val lastSyncLabel: String = "Belum disinkronkan",
    val confirmLogoutVisible: Boolean = false,
    val appVersion: String = "",
)

class SettingsViewModel(
    private val container: AppContainer,
    private val appContext: android.content.Context,
    private val onThemeUpdated: (ThemeMode) -> Unit,
) : ViewModel() {

    private val controller = SettingsController(
        sessionStore = container.sessionStore,
        database = container.database,
        cancelBackgroundWork = {
            NewTaskWorker.cancelPeriodic(appContext)
            container.deadlineScheduler.cancelAll()
            container.cookieJar.clear()
            container.moodleChatScraper.clearCache()
            container.imageLoader.clearMemory()
            LocalFileWiper.wipeAccountFiles(appContext.cacheDir)
            NotificationManagerCompat.from(appContext).cancelAll()
        },
    )

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            val lastSyncMs = container.database.syncMetaDao().getValue(TaskSyncEngine.KEY_LAST_SYNC_AT)?.toLongOrNull()
            val manualWeek = container.database.syncMetaDao().getValue(TaskSyncEngine.KEY_MANUAL_WEEK)?.toIntOrNull()
            _state.value = SettingsUiState(
                user = container.sessionStore.load()?.user,
                themeMode = container.sessionStore.getThemeMode(),
                reminderRules = container.sessionStore.getReminderRules(),
                manualWeek = manualWeek,
                lastSyncLabel = DateUtils.formatRelativeSyncTime(lastSyncMs),
                appVersion = AppUpdater(appContext).installedVersion,
            )
            healStudentName()
        }
    }

    private suspend fun healStudentName() {
        try {
            container.sessionCoordinator.healProfileNameIfNeeded()?.let { healed ->
                _state.value = _state.value.copy(user = healed)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline/sesi bermasalah: tetap tampilkan nama yang tersimpan.
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        container.sessionStore.setThemeMode(mode)
        onThemeUpdated(mode)
        _state.value = _state.value.copy(themeMode = mode)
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
        val next = ReminderRules.normalize(rules)
        container.sessionStore.setReminderRules(next)
        _state.value = _state.value.copy(reminderRules = next)
        viewModelScope.launch {
            val tasks = container.database.taskDao().getAllOnce()
            container.deadlineScheduler.rescheduleAll(tasks, ReminderRules.enabledOffsets(next))
        }
    }

    fun setManualWeek(week: Int?) {
        _state.value = _state.value.copy(manualWeek = week)
        viewModelScope.launch {
            container.database.syncMetaDao().putValue(
                TaskSyncEngine.KEY_MANUAL_WEEK,
                week?.toString().orEmpty(),
            )
        }
    }

    fun requestLogoutDialog(show: Boolean) {
        _state.value = _state.value.copy(confirmLogoutVisible = show)
    }

    fun confirmLogout(onLoggedOut: () -> Unit) {
        viewModelScope.launch {
            controller.confirmLogout()
            _state.value = _state.value.copy(confirmLogoutVisible = false)
            onLoggedOut()
        }
    }
}
