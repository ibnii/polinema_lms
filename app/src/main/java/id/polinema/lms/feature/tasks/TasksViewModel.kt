package id.polinema.lms.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.feature.dashboard.DashboardMetricsCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

enum class TaskFilterTab(val label: String) {
    ALL("Semua"),
    NEW("Baru"),
    PENDING("Belum"),
    DRAFT("Draft"),
    TODAY("Hari Ini"),
    SUBMITTED("Selesai"),
}

object TasksFilterEngine {
    fun filter(
        tasks: List<TaskEntity>,
        filter: TaskFilterTab,
        query: String,
        hideWrongClass: Boolean,
        initialSeedAtMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): List<TaskEntity> {
        val q = query.trim().lowercase()
        return tasks.filter { t ->
            if (hideWrongClass && t.isWrongClass) return@filter false
            val matchesFilter = when (filter) {
                TaskFilterTab.ALL -> true
                TaskFilterTab.NEW -> t.status != TaskStatus.SUBMITTED &&
                    DashboardMetricsCalculator.isNewlyDetected(t, initialSeedAtMs, nowMs)
                TaskFilterTab.PENDING -> t.status == TaskStatus.PENDING
                TaskFilterTab.DRAFT -> t.status == TaskStatus.DRAFT
                TaskFilterTab.TODAY -> t.status != TaskStatus.SUBMITTED && DateUtils.isDueTodayOrOverdue(t.deadlineEpochMs, nowMs)
                TaskFilterTab.SUBMITTED -> t.status == TaskStatus.SUBMITTED
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) return@filter true
            t.title.lowercase().contains(q) ||
                t.courseTitle.lowercase().contains(q) ||
                t.meetingTitle.lowercase().contains(q)
        }
    }
}

data class TasksUiState(
    val selectedTab: TaskFilterTab = TaskFilterTab.ALL,
    val query: String = "",
    val hideWrongClass: Boolean = true,
    val hiddenWrongClassCount: Int = 0,
    val verifiedCount: Int = 0,
    val items: List<TaskEntity> = emptyList(),
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

class TasksViewModel(
    private val container: AppContainer,
    initialFilter: String = "ALL",
) : ViewModel() {

    private val selectedTab = MutableStateFlow(
        runCatching { TaskFilterTab.valueOf(initialFilter) }.getOrDefault(TaskFilterTab.ALL),
    )
    private val query = MutableStateFlow("")
    private val hideWrongClass = MutableStateFlow(true)
    private val refreshing = MutableStateFlow(false)
    private val errorMsg = MutableStateFlow<String?>(null)

    private val filterInputs = combine(selectedTab, query, hideWrongClass) { t, q, h -> Triple(t, q, h) }

    val state: StateFlow<TasksUiState> = combine(
        container.database.taskDao().observeTasks(),
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_INITIAL_SEED_AT),
        filterInputs,
        refreshing,
        errorMsg,
    ) { all, seedAtRaw, inputs, isSyncing, err ->
        val tab = inputs.first
        val q = inputs.second
        val hide = inputs.third
        val seedAtMs = seedAtRaw?.toLongOrNull()

        TasksUiState(
            selectedTab = tab,
            query = q,
            hideWrongClass = hide,
            hiddenWrongClassCount = all.count { it.isWrongClass },
            verifiedCount = all.count { it.verified && !it.isWrongClass },
            items = TasksFilterEngine.filter(all, tab, q, hide, initialSeedAtMs = seedAtMs),
            isRefreshing = isSyncing,
            errorMessage = err,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    fun selectTab(tab: TaskFilterTab) {
        selectedTab.value = tab
    }

    fun updateQuery(value: String) {
        query.value = value
    }

    fun toggleHideWrongClass() {
        hideWrongClass.value = !hideWrongClass.value
    }

    private var refreshJob: Job? = null

    /**
     * Refresh ulang membatalkan sync yang masih berjalan (pembatalan kooperatif) lalu memulai yang
     * baru; hasil verifikasi yang sudah tersimpan per tugas tidak hilang. Keluar layar membatalkan
     * otomatis lewat `viewModelScope`.
     */
    fun refreshNow() {
        val previous = refreshJob
        refreshing.value = true
        errorMsg.value = null
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            previous?.cancelAndJoin()
            try {
                val summary = container.taskSyncEngine.syncTasks(verifyLimit = 10)
                if (summary.newTasks.isNotEmpty()) {
                    container.notificationHelper.notifyNewTasks(summary.newTasks)
                }
                val allTasks = container.database.taskDao().getAllOnce()
                container.deadlineScheduler.rescheduleAll(
                    allTasks,
                    container.sessionStore.getReminderThresholds(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                errorMsg.value = err.message ?: "Gagal menyegarkan tugas."
            } finally {
                if (refreshJob === coroutineContext[Job]) refreshing.value = false
            }
        }
        refreshJob = job
        job.start()
    }
}
