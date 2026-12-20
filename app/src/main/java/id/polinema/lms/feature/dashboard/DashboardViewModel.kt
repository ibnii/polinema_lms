package id.polinema.lms.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.TaskStatus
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

data class DashboardMetrics(
    val currentWeek: Int,
    val dueTodayOrOverdueCount: Int,
    val newTaskCount: Int,
    val activeTasks: List<TaskEntity>,
    val completedTasks: List<TaskEntity>,
    val initialSeedAtMs: Long?,
)

object DashboardMetricsCalculator {
    private const val NEW_WINDOW_MS = 24L * 60L * 60L * 1000L

    fun isNewlyDetected(task: TaskEntity, initialSeedAtMs: Long?, nowMs: Long): Boolean {
        if (initialSeedAtMs == null || task.firstSeenAt <= initialSeedAtMs) return false
        return (nowMs - task.firstSeenAt) in 0L..NEW_WINDOW_MS
    }

    fun compute(
        tasks: List<TaskEntity>,
        manualWeek: Int?,
        initialSeedAtMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): DashboardMetrics {
        val valid = tasks.filter { !it.isWrongClass }
        val active = valid.filter { it.status != TaskStatus.SUBMITTED }
        val completed = valid.filter { it.status == TaskStatus.SUBMITTED }
        val dueTodayOrOverdue = active.count { DateUtils.isDueTodayOrOverdue(it.deadlineEpochMs, nowMs) }
        val recentNew = active.count { isNewlyDetected(it, initialSeedAtMs, nowMs) }
        val week = manualWeek?.coerceIn(1, 16)
            ?: DateUtils.inferCurrentWeek(valid.map { it.meetingTitle })

        return DashboardMetrics(
            currentWeek = week,
            dueTodayOrOverdueCount = dueTodayOrOverdue,
            newTaskCount = recentNew,
            activeTasks = active.take(8),
            completedTasks = completed.take(4),
            initialSeedAtMs = initialSeedAtMs,
        )
    }
}

data class DashboardUiState(
    val classCode: String = "",
    val studentName: String = "",
    val lastSyncLabel: String = "Belum disinkronkan",
    val currentWeek: Int = 1,
    val dueTodayOrOverdueCount: Int = 0,
    val newTaskCount: Int = 0,
    val initialSeedAtMs: Long? = null,
    val activeTasks: List<TaskEntity> = emptyList(),
    val completedTasks: List<TaskEntity> = emptyList(),
    val pinnedCourses: List<CourseEntity> = emptyList(),
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

class DashboardViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val refreshing = MutableStateFlow(false)
    private val errorMsg = MutableStateFlow<String?>(null)

    private val syncMetaFlow = combine(
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_AT),
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_MANUAL_WEEK),
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_INITIAL_SEED_AT),
    ) { lastSync, manualWeek, seedAt -> Triple(lastSync, manualWeek, seedAt) }

    val state: StateFlow<DashboardUiState> = combine(
        container.database.taskDao().observeTasks(),
        container.database.courseDao().observeCourses(),
        syncMetaFlow,
        refreshing,
        errorMsg,
    ) { tasks, courses, meta, isSyncing, err ->
        val user = container.sessionStore.load()?.user
        val now = System.currentTimeMillis()
        val seedAtMs = meta.third?.toLongOrNull()
        val metrics = DashboardMetricsCalculator.compute(
            tasks = tasks,
            manualWeek = meta.second?.toIntOrNull(),
            initialSeedAtMs = seedAtMs,
            nowMs = now,
        )
        val lastSyncMs = meta.first?.toLongOrNull()

        DashboardUiState(
            classCode = user?.classCode ?: "Polinema",
            studentName = user?.name ?: "",
            lastSyncLabel = DateUtils.formatRelativeSyncTime(lastSyncMs, now),
            currentWeek = metrics.currentWeek,
            dueTodayOrOverdueCount = metrics.dueTodayOrOverdueCount,
            newTaskCount = metrics.newTaskCount,
            initialSeedAtMs = seedAtMs,
            activeTasks = metrics.activeTasks,
            completedTasks = metrics.completedTasks,
            pinnedCourses = courses.filter { it.isPinned },
            isRefreshing = isSyncing,
            errorMessage = err,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    init {
        refreshIfStale()
    }

    private fun refreshIfStale() {
        viewModelScope.launch {
            val last = container.database.syncMetaDao().getValue(TaskSyncEngine.KEY_LAST_SYNC_AT)?.toLongOrNull() ?: 0L
            if (System.currentTimeMillis() - last > 5 * 60_000L) {
                refreshNow()
            }
        }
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
                errorMsg.value = err.message ?: "Gagal menyinkronkan data LMS."
            } finally {
                if (refreshJob === coroutineContext[Job]) refreshing.value = false
            }
        }
        refreshJob = job
        job.start()
    }
}
