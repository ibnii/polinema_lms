package id.polinema.lms.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.notification.NewTaskWorker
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
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val reminderHours: Set<Int> = setOf(24, 6, 1),
    val manualWeek: Int? = null,
    val lastSyncLabel: String = "Belum disinkronkan",
    val confirmLogoutVisible: Boolean = false,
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
                reminderHours = container.sessionStore.getReminderThresholds(),
                manualWeek = manualWeek,
                lastSyncLabel = DateUtils.formatRelativeSyncTime(lastSyncMs),
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        container.sessionStore.setThemeMode(mode)
        onThemeUpdated(mode)
        _state.value = _state.value.copy(themeMode = mode)
    }

    fun toggleReminderHour(hour: Int) {
        val current = _state.value.reminderHours
        val next = if (current.contains(hour)) current - hour else current + hour
        container.sessionStore.setReminderThresholds(next)
        _state.value = _state.value.copy(reminderHours = next)
        viewModelScope.launch {
            val tasks = container.database.taskDao().getAllOnce()
            container.deadlineScheduler.rescheduleAll(tasks, next)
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
