package id.polinema.lms.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.AcademicCalendar
import id.polinema.lms.core.domain.TaskWeek
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.feature.dashboard.DashboardMetricsCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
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
        /** Minggu kuliah (lihat [TaskWeek]); `null` = semua minggu. */
        week: Int? = null,
    ): List<TaskEntity> {
        val q = query.trim().lowercase()
        return tasks.filter { t ->
            if (hideWrongClass && t.isWrongClass) return@filter false
            if (week != null && TaskWeek.of(t.meetingTitle, t.deadlineEpochMs) != week) return@filter false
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
    val tabCounts: Map<TaskFilterTab, Int> = emptyMap(),
    /** Semua tugas (tanpa filter status/minggu), untuk subjudul. */
    val totalCount: Int = 0,
    /** Minggu yang dipilih; `null` = semua minggu. */
    val selectedWeek: Int? = null,
    /** Jumlah tugas per minggu yang punya tugas, menurut tab status & pencarian aktif. */
    val weekCounts: Map<Int, Int> = emptyMap(),
    /** Minggu kuliah saat ini, atau `null` di luar minggu kuliah. */
    val currentWeek: Int? = null,
    val hiddenCount: Int = 0,
    /** cmid tugas yang disembunyikan pengguna; tetap ditampilkan tetapi diredupkan. */
    val hiddenCmids: Set<String> = emptySet(),
    val initialSeedAtMs: Long? = null,
    val hasLoaded: Boolean = false,
)

private data class FilterInputs(
    val tab: TaskFilterTab,
    val query: String,
    val hideWrongClass: Boolean,
    val week: Int?,
)

class TasksViewModel(
    private val container: AppContainer,
    initialFilter: String = "ALL",
) : ViewModel() {

    private val selectedTab = MutableStateFlow(
        runCatching { TaskFilterTab.valueOf(initialFilter) }.getOrDefault(TaskFilterTab.ALL),
    )
    private val query = MutableStateFlow("")

    /** Isi kolom cari tanpa menunggu hasil filter, supaya ketikan tidak tertinggal. */
    val queryText: StateFlow<String> = query.asStateFlow()
    private val selectedWeek = MutableStateFlow<Int?>(null)
    private val hideWrongClass = MutableStateFlow(true)
    private val refreshing = MutableStateFlow(false)
    private val errorMsg = MutableStateFlow<String?>(null)

    private val filterInputs = combine(selectedTab, query, hideWrongClass, selectedWeek) { t, q, h, w -> FilterInputs(t, q, h, w) }
    private val metaInputs = combine(
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_INITIAL_SEED_AT),
        container.database.syncMetaDao().observeValue(HiddenTasks.KEY),
    ) { seed, hidden -> seed?.toLongOrNull() to HiddenTasks.parse(hidden) }

    val state: StateFlow<TasksUiState> = combine(
        container.database.taskDao().observeTasks(),
        metaInputs,
        filterInputs,
        refreshing,
        errorMsg,
    ) { all, meta, inputs, isSyncing, err ->
        val (seedAtMs, hiddenSet) = meta
        val visible = all
        val now = System.currentTimeMillis()
        val inTab = TasksFilterEngine.filter(visible, inputs.tab, inputs.query, inputs.hideWrongClass, initialSeedAtMs = seedAtMs, nowMs = now)
        val position = AcademicCalendar.positionAt(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Jakarta")))
        TasksUiState(
            selectedTab = inputs.tab,
            query = inputs.query,
            hideWrongClass = inputs.hideWrongClass,
            hiddenWrongClassCount = all.count { it.isWrongClass },
            verifiedCount = all.count { it.verified && !it.isWrongClass },
            items = if (inputs.week == null) inTab else inTab.filter { TaskWeek.of(it.meetingTitle, it.deadlineEpochMs) == inputs.week },
            isRefreshing = isSyncing,
            errorMessage = err,
            tabCounts = TaskFilterTab.entries.associateWith { tab ->
                TasksFilterEngine.filter(visible, tab, "", inputs.hideWrongClass, initialSeedAtMs = seedAtMs, nowMs = now, week = inputs.week).size
            },
            totalCount = visible.count { !inputs.hideWrongClass || !it.isWrongClass },
            selectedWeek = inputs.week,
            weekCounts = inTab.mapNotNull { TaskWeek.of(it.meetingTitle, it.deadlineEpochMs) }
                .groupingBy { it }.eachCount().toSortedMap(),
            currentWeek = position?.week?.takeIf { position.phase == AcademicCalendar.Phase.LECTURE },
            hiddenCount = all.count { it.cmid in hiddenSet },
            hiddenCmids = hiddenSet,
            initialSeedAtMs = seedAtMs,
            hasLoaded = true,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    fun selectTab(tab: TaskFilterTab) {
        selectedTab.value = tab
    }

    fun selectWeek(week: Int?) {
        selectedWeek.value = week
    }

    fun updateQuery(value: String) {
        query.value = value
    }

    fun setHidden(cmid: String, hidden: Boolean) {
        viewModelScope.launch { HiddenTasks.setHidden(container.database.syncMetaDao(), cmid, hidden) }
    }

    fun moodleUrlFor(task: TaskEntity): String = container.spadaScraper.resolveGatewaySsoUrl(task.url)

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
                val self = coroutineContext[Job]
                val summary = container.taskSyncEngine.syncTasks(
                    verifyLimit = 10,
                    forceVerify = true,
                    // Daftar sudah tampil: verifikasi Moodle lanjut di latar tanpa indikator loading.
                    onTasksReady = { if (refreshJob === self) refreshing.value = false },
                )
                if (summary.newTasks.isNotEmpty()) {
                    container.notificationHelper.notifyNewTasks(summary.newTasks)
                }
                val allTasks = container.database.taskDao().getAllOnce()
                container.deadlineScheduler.rescheduleAll(
                    allTasks,
                    container.sessionStore.getReminderOffsetsMinutes(),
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
