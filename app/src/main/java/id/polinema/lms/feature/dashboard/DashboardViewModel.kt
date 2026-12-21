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
import id.polinema.lms.core.ui.components.DayMark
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
import java.time.LocalDate

data class DashboardMetrics(
    /** `null` bila kalender akademik tahun ajaran ini belum tersedia. */
    val currentWeek: Int?,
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
    /** Semua tugas bertenggat (termasuk yang sudah terkumpul) per tanggal WIB, urut jam. */
    val tasksByDate: Map<LocalDate, List<TaskEntity>> = emptyMap(),
)

/** Titik kalender untuk satu tugas: hijau bila terkumpul, merah bila terlewat. */
fun dayMarkOf(task: TaskEntity, nowMs: Long): DayMark = when {
    task.status == TaskStatus.SUBMITTED -> DayMark.SUBMITTED
    (task.deadlineEpochMs ?: Long.MAX_VALUE) <= nowMs -> DayMark.OVERDUE
    else -> DayMark.PENDING
}

object DashboardMetricsCalculator {
    private const val NEW_WINDOW_MS = 24L * 60L * 60L * 1000L

    fun semesterLabel(position: AcademicCalendar.Position?): String {
        if (position == null) return AcademicCalendar.UNAVAILABLE_LABEL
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
        val week = position?.week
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
            tasksByDate = valid
                .filter { it.deadlineEpochMs != null }
                .sortedBy { it.deadlineEpochMs }
                .groupBy { DateUtils.currentTimeWib(it.deadlineEpochMs!!).toLocalDate() },
        )
    }
}

data class DashboardUiState(
    val studentName: String = "",
    val lastSyncLabel: String = "Belum disinkronkan",
    val initialSeedAtMs: Long? = null,
    val submittedCount: Int = 0,
    val tasksByDate: Map<LocalDate, List<TaskEntity>> = emptyMap(),
    /** Tugas mendatang urut tenggat; yang tanpa batas waktu di akhir. */
    val upcoming: List<TaskEntity> = emptyList(),
    val overdue: List<TaskEntity> = emptyList(),
    val hiddenOverdue: List<TaskEntity> = emptyList(),
    val pinnedCourses: List<CourseEntity> = emptyList(),
    /** Kalender dilipat jadi satu minggu (pilihan pengguna, diingat). */
    val calendarCollapsed: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val hasLoaded: Boolean = false,
)

private data class MetaSnapshot(
    val lastSync: String?,
    val seedAt: String?,
    val hidden: Set<String>,
    val calendarCollapsed: Boolean,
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
        container.database.syncMetaDao().observeValue(KEY_CALENDAR_COLLAPSED),
    ) { lastSync, seedAt, hidden, collapsed -> MetaSnapshot(lastSync, seedAt, HiddenTasks.parse(hidden), collapsed == "1") }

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
            studentName = user?.name.orEmpty(),
            lastSyncLabel = DateUtils.formatRelativeSyncTime(lastSyncMs, now),
            initialSeedAtMs = seedAtMs,
            submittedCount = metrics.completedTasks.size,
            tasksByDate = metrics.tasksByDate,
            upcoming = listOfNotNull(metrics.nextUp) + metrics.upcoming,
            overdue = metrics.overdue,
            hiddenOverdue = metrics.hiddenOverdue,
            pinnedCourses = courses.filter { it.isPinned },
            calendarCollapsed = meta.calendarCollapsed,
            isRefreshing = isSyncing,
            errorMessage = err,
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

    fun setCalendarCollapsed(collapsed: Boolean) {
        viewModelScope.launch {
            container.database.syncMetaDao().putValue(KEY_CALENDAR_COLLAPSED, if (collapsed) "1" else "0")
        }
    }

    fun moodleUrlFor(task: TaskEntity): String = container.spadaScraper.resolveGatewaySsoUrl(task.url)

    fun dismissError() {
        errorMsg.value = null
    }

    private companion object {
        const val KEY_CALENDAR_COLLAPSED = "dashboard_calendar_collapsed"
    }
}
