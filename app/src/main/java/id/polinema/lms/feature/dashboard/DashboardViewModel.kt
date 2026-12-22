package id.polinema.lms.feature.dashboard

import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.AcademicCalendar
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.domain.minuteTicks
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.notification.RefreshController
import id.polinema.lms.core.notification.SyncHealth
import id.polinema.lms.core.notification.SyncProblem
import id.polinema.lms.core.ui.components.DayMark
import id.polinema.lms.feature.navigation.SessionViewModel
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** Semua tugas terkumpul, tidak dipotong seperti [completedTasks]. */
    val submittedCount: Int = 0,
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
            submittedCount = completed.size,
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
    /** Kalender dilipat jadi satu minggu (pilihan pengguna, diingat). */
    val calendarCollapsed: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    /** Sinkron (termasuk yang di latar) sedang gagal; lihat [SyncHealth]. */
    val syncProblem: SyncProblem? = null,
    val hasLoaded: Boolean = false,
)

private data class MetaSnapshot(
    val lastSync: String?,
    val seedAt: String?,
    val hidden: Set<String>,
    val calendarCollapsed: Boolean,
    val syncProblem: SyncProblem? = null,
)

class DashboardViewModel(
    private val container: AppContainer,
) : SessionViewModel(container) {

    private val sync = RefreshController(viewModelScope, { container.taskSyncRunner }, "Gagal menyinkronkan data LMS.")
    private val studentName = MutableStateFlow(container.sessionStore.load()?.user?.name.orEmpty())

    private val syncProblemFlow = combine(
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_STATUS),
        container.database.syncMetaDao().observeValue(SyncHealth.KEY_FAILING_SINCE),
        SyncHealth::parse,
    )

    private val syncMetaFlow = combine(
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_AT),
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_INITIAL_SEED_AT),
        container.database.syncMetaDao().observeValue(HiddenTasks.KEY),
        container.database.syncMetaDao().observeValue(KEY_CALENDAR_COLLAPSED),
    ) { lastSync, seedAt, hidden, collapsed -> MetaSnapshot(lastSync, seedAt, HiddenTasks.parse(hidden), collapsed == "1") }
        // Tiap menit, agar tugas yang baru lewat tenggat pindah ke Terlewat tanpa menunggu sinkron.
        .combine(minuteTicks()) { meta, _ -> meta }
        .combine(syncProblemFlow) { meta, problem -> meta.copy(syncProblem = problem) }

    val state: StateFlow<DashboardUiState> = combine(
        container.database.taskDao().observeTasks(),
        syncMetaFlow,
        sync.refreshing,
        sync.error,
    ) { tasks, meta, isSyncing, err ->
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
            submittedCount = metrics.submittedCount,
            tasksByDate = metrics.tasksByDate,
            upcoming = listOfNotNull(metrics.nextUp) + metrics.upcoming,
            overdue = metrics.overdue,
            hiddenOverdue = metrics.hiddenOverdue,
            calendarCollapsed = meta.calendarCollapsed,
            isRefreshing = isSyncing,
            errorMessage = err,
            syncProblem = meta.syncProblem,
            hasLoaded = true,
        )
    }.combine(studentName) { s, name -> if (name.isBlank()) s else s.copy(studentName = name) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    init {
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

    /** Dipanggil tiap kali Beranda kembali terlihat, termasuk saat aplikasi dibuka lagi. */
    fun refreshIfStale() {
        if (sync.isRunning) return
        viewModelScope.launch {
            val last = container.database.syncMetaDao().getValue(TaskSyncEngine.KEY_LAST_SYNC_AT)?.toLongOrNull() ?: 0L
            if (System.currentTimeMillis() - last > 5 * 60_000L) {
                sync.refresh(forceVerify = false)
            }
        }
    }

    fun refreshNow() = sync.refresh()

    fun setHidden(cmid: String, hidden: Boolean) {
        viewModelScope.launch {
            HiddenTasks.setHidden(container.database.syncMetaDao(), cmid, hidden)
            // Ditampilkan lagi = diingatkan lagi, tetapi pengingat yang sudah lewat tidak ikut berbunyi.
            container.taskSyncRunner.rescheduleReminders(skipMissed = { it.cmid == cmid })
        }
    }

    fun setCalendarCollapsed(collapsed: Boolean) {
        viewModelScope.launch {
            container.database.syncMetaDao().putValue(KEY_CALENDAR_COLLAPSED, if (collapsed) "1" else "0")
        }
    }

    fun moodleUrlFor(task: TaskEntity): String = container.spadaScraper.resolveGatewaySsoUrl(task.url)

    fun dismissError() = sync.dismissError()

    private companion object {
        const val KEY_CALENDAR_COLLAPSED = "dashboard_calendar_collapsed"
    }
}
