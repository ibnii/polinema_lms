package id.polinema.lms.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.AcademicCalendar
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.TaskStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

data class DashboardMetrics(
    val currentWeek: Int,
    /** Mis. "Ganjil 2026/2027 · libur semester". */
    val semesterLabel: String = "",
    val dueTodayOrOverdueCount: Int,
    val newTaskCount: Int,
    val activeTasks: List<TaskEntity>,
    val completedTasks: List<TaskEntity>,
    val initialSeedAtMs: Long?,
    /** Tugas belum final dengan deadline terdekat yang masih di depan. */
    val nextUp: TaskEntity? = null,
    /** Tugas mendatang setelah [nextUp], urut deadline. */
    val upcoming: List<TaskEntity> = emptyList(),
    /** Tugas belum final yang deadline-nya sudah lewat (tidak termasuk yang disembunyikan). */
    val overdue: List<TaskEntity> = emptyList(),
    /** Tugas terlewat yang disembunyikan pengguna: tetap ditampilkan (redup), tidak ikut dihitung. */
    val hiddenOverdue: List<TaskEntity> = emptyList(),
    val draftCount: Int = 0,
    val waitingCount: Int = 0,
)

object DashboardMetricsCalculator {
    private const val NEW_WINDOW_MS = 24L * 60L * 60L * 1000L

    fun semesterLabel(position: AcademicCalendar.Position): String {
        val status = when (position.phase) {
            AcademicCalendar.Phase.LECTURE -> null
            AcademicCalendar.Phase.BREAK -> "libur"
            AcademicCalendar.Phase.EXAM -> "UAS/remedial"
            AcademicCalendar.Phase.HOLIDAY -> "libur semester"
        }
        return listOfNotNull(position.semester.label, status).joinToString(" · ")
    }

    fun isNewlyDetected(task: TaskEntity, initialSeedAtMs: Long?, nowMs: Long): Boolean {
        if (initialSeedAtMs == null || task.firstSeenAt <= initialSeedAtMs) return false
        return (nowMs - task.firstSeenAt) in 0L..NEW_WINDOW_MS
    }

    fun compute(
        tasks: List<TaskEntity>,
        initialSeedAtMs: Long? = null,
        nowMs: Long = System.currentTimeMillis(),
        hiddenCmids: Set<String> = emptySet(),
    ): DashboardMetrics {
        val valid = tasks.filter { !it.isWrongClass && it.cmid !in hiddenCmids }
        val active = valid.filter { it.status != TaskStatus.SUBMITTED }
        val completed = valid.filter { it.status == TaskStatus.SUBMITTED }
        val dueTodayOrOverdue = active.count { DateUtils.isDueTodayOrOverdue(it.deadlineEpochMs, nowMs) }
        val recentNew = active.count { isNewlyDetected(it, initialSeedAtMs, nowMs) }
        val position = AcademicCalendar.positionAt(DateUtils.currentTimeWib(nowMs).toLocalDate())
        val week = position.week
        val semesterLabel = semesterLabel(position)

        val future = active
            .filter { (it.deadlineEpochMs ?: Long.MAX_VALUE) > nowMs }
            .sortedBy { it.deadlineEpochMs ?: Long.MAX_VALUE }
        val overdue = active
            .filter { (it.deadlineEpochMs ?: Long.MAX_VALUE) <= nowMs }
            .sortedByDescending { it.deadlineEpochMs }
        val hiddenOverdue = tasks
            .filter {
                !it.isWrongClass && it.cmid in hiddenCmids && it.status != TaskStatus.SUBMITTED &&
                    (it.deadlineEpochMs ?: Long.MAX_VALUE) <= nowMs
            }
            .sortedByDescending { it.deadlineEpochMs }

        return DashboardMetrics(
            currentWeek = week,
            semesterLabel = semesterLabel,
            dueTodayOrOverdueCount = dueTodayOrOverdue,
            newTaskCount = recentNew,
            activeTasks = active.take(8),
            completedTasks = completed.take(4),
            initialSeedAtMs = initialSeedAtMs,
            nextUp = future.firstOrNull(),
            upcoming = future.drop(1).take(6),
            overdue = overdue,
            hiddenOverdue = hiddenOverdue,
            draftCount = active.count { it.status == TaskStatus.DRAFT },
            waitingCount = future.size,
        )
    }
}

data class DashboardUiState(
    val classCode: String = "",
    val studentName: String = "",
    val lastSyncLabel: String = "Belum disinkronkan",
    val currentWeek: Int = 1,
    val semesterLabel: String = "",
    val dueTodayOrOverdueCount: Int = 0,
    val newTaskCount: Int = 0,
    val initialSeedAtMs: Long? = null,
    val activeTasks: List<TaskEntity> = emptyList(),
    val completedTasks: List<TaskEntity> = emptyList(),
    val pinnedCourses: List<CourseEntity> = emptyList(),
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val nextUp: TaskEntity? = null,
    val upcoming: List<TaskEntity> = emptyList(),
    val overdue: List<TaskEntity> = emptyList(),
    val hiddenOverdue: List<TaskEntity> = emptyList(),
    val draftCount: Int = 0,
    val waitingCount: Int = 0,
    val hasLoaded: Boolean = false,
)

private data class MetaSnapshot(
    val lastSync: String?,
    val seedAt: String?,
    val hidden: Set<String>,
)

class DashboardViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val refreshing = MutableStateFlow(false)
    private val errorMsg = MutableStateFlow<String?>(null)
    private val studentName = MutableStateFlow(container.sessionStore.load()?.user?.name.orEmpty())

    private val syncMetaFlow = combine(
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_AT),
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_INITIAL_SEED_AT),
        container.database.syncMetaDao().observeValue(HiddenTasks.KEY),
    ) { lastSync, seedAt, hidden -> MetaSnapshot(lastSync, seedAt, HiddenTasks.parse(hidden)) }

    val state: StateFlow<DashboardUiState> = combine(
        container.database.taskDao().observeTasks(),
        container.database.courseDao().observeCourses(),
        syncMetaFlow,
        refreshing,
        errorMsg,
    ) { tasks, courses, meta, isSyncing, err ->
        val user = container.sessionStore.load()?.user
        val now = System.currentTimeMillis()
        val seedAtMs = meta.seedAt?.toLongOrNull()
        val metrics = DashboardMetricsCalculator.compute(
            tasks = tasks,
            initialSeedAtMs = seedAtMs,
            nowMs = now,
            hiddenCmids = meta.hidden,
        )
        val lastSyncMs = meta.lastSync?.toLongOrNull()

        DashboardUiState(
            classCode = user?.classCode ?: "Polinema",
            studentName = user?.name.orEmpty(),
            lastSyncLabel = DateUtils.formatRelativeSyncTime(lastSyncMs, now),
            currentWeek = metrics.currentWeek,
            semesterLabel = metrics.semesterLabel,
            dueTodayOrOverdueCount = metrics.dueTodayOrOverdueCount,
            newTaskCount = metrics.newTaskCount,
            initialSeedAtMs = seedAtMs,
            activeTasks = metrics.activeTasks,
            completedTasks = metrics.completedTasks,
            pinnedCourses = courses.filter { it.isPinned },
            isRefreshing = isSyncing,
            errorMessage = err,
            nextUp = metrics.nextUp,
            upcoming = metrics.upcoming,
            overdue = metrics.overdue,
            hiddenOverdue = metrics.hiddenOverdue,
            draftCount = metrics.draftCount,
            waitingCount = metrics.waitingCount,
            hasLoaded = true,
        )
    }.combine(studentName) { s, name -> if (name.isBlank()) s else s.copy(studentName = name) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    init {
        refreshIfStale()
        healStudentName()
    }

    /** Ganti nama cadangan "MAHASISWA <NIM>" dengan nama asli dari Moodle (gagal = diam saja). */
    private fun healStudentName() {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.Default) { container.sessionCoordinator.healProfileNameIfNeeded() }?.let { studentName.value = it.name }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Offline/sesi bermasalah: coba lagi di kunjungan berikutnya.
            }
        }
    }

    private fun refreshIfStale() {
        viewModelScope.launch {
            val last = container.database.syncMetaDao().getValue(TaskSyncEngine.KEY_LAST_SYNC_AT)?.toLongOrNull() ?: 0L
            if (System.currentTimeMillis() - last > 5 * 60_000L) {
                sync(forceVerify = false)
            }
        }
    }

    private var refreshJob: Job? = null

    /**
     * Refresh ulang membatalkan sync yang masih berjalan (pembatalan kooperatif) lalu memulai yang
     * baru; hasil verifikasi yang sudah tersimpan per tugas tidak hilang. Keluar layar membatalkan
     * otomatis lewat `viewModelScope`.
     */
    fun refreshNow() = sync(forceVerify = true)

    private fun sync(forceVerify: Boolean) {
        val previous = refreshJob
        refreshing.value = true
        errorMsg.value = null
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            previous?.cancelAndJoin()
            try {
                val self = coroutineContext[Job]
                val summary = container.taskSyncEngine.syncTasks(
                    verifyLimit = 10,
                    forceVerify = forceVerify,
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
                errorMsg.value = err.message ?: "Gagal menyinkronkan data LMS."
            } finally {
                if (refreshJob === coroutineContext[Job]) refreshing.value = false
            }
        }
        refreshJob = job
        job.start()
    }

    fun setHidden(cmid: String, hidden: Boolean) {
        viewModelScope.launch { HiddenTasks.setHidden(container.database.syncMetaDao(), cmid, hidden) }
    }

    fun moodleUrlFor(task: TaskEntity): String = container.spadaScraper.resolveGatewaySsoUrl(task.url)

    fun dismissError() {
        errorMsg.value = null
    }
}
