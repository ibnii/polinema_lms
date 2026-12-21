package id.polinema.lms.feature.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.TaskSyncEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class TasksUiState(
    val courses: List<CourseTasks> = emptyList(),
    val query: String = "",
    /** Hasil pencarian di semua mata kuliah; hanya diisi saat [query] tidak kosong. */
    val results: List<TaskEntity> = emptyList(),
    val totalCount: Int = 0,
    /** Belum terkumpul dan tidak disembunyikan, termasuk yang terlewat. */
    val remainingCount: Int = 0,
    val otherClassTasks: List<TaskEntity> = emptyList(),
    val showOtherClass: Boolean = false,
    /** cmid tugas yang disembunyikan pengguna; tetap ditampilkan tetapi diredupkan. */
    val hiddenCmids: Set<String> = emptySet(),
    val initialSeedAtMs: Long? = null,
    val lastSyncLabel: String = "",
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val hasLoaded: Boolean = false,
)

private data class MetaSnapshot(val seedAtMs: Long?, val hidden: Set<String>, val lastSyncMs: Long?)

class TasksViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val query = MutableStateFlow("")

    /** Isi kolom cari tanpa menunggu hasil filter, supaya ketikan tidak tertinggal. */
    val queryText: StateFlow<String> = query.asStateFlow()
    private val showOtherClass = MutableStateFlow(false)
    private val refreshing = MutableStateFlow(false)
    private val errorMsg = MutableStateFlow<String?>(null)

    /** Tiap menit, agar tugas yang baru lewat tenggat pindah ke Terlewat tanpa menunggu sinkron. */
    private val minuteTicks = flow {
        while (true) {
            emit(Unit)
            delay(60_000L)
        }
    }

    private val metaInputs = combine(
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_INITIAL_SEED_AT),
        container.database.syncMetaDao().observeValue(HiddenTasks.KEY),
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_AT),
        minuteTicks,
    ) { seed, hidden, lastSync, _ -> MetaSnapshot(seed?.toLongOrNull(), HiddenTasks.parse(hidden), lastSync?.toLongOrNull()) }

    val state: StateFlow<TasksUiState> = combine(
        container.database.taskDao().observeTasks(),
        metaInputs,
        combine(query, showOtherClass, ::Pair),
        refreshing,
        errorMsg,
    ) { all, meta, (q, showOther), isSyncing, err ->
        val now = System.currentTimeMillis()
        val (otherClass, own) = all.partition { it.isWrongClass }
        val courses = CourseTaskGrouper.group(own, meta.hidden, now)
        // Urutan hasil cari mengikuti urutan kartu: per MK, yang belum beres dulu.
        val searchable = courses.flatMap { it.pending + it.overdue + it.submitted } + if (showOther) otherClass else emptyList()
        TasksUiState(
            courses = courses,
            query = q,
            results = if (q.isBlank()) emptyList() else TaskSearch.search(searchable, q),
            totalCount = own.size,
            remainingCount = courses.sumOf { it.remainingCount },
            otherClassTasks = otherClass,
            showOtherClass = showOther,
            hiddenCmids = meta.hidden,
            initialSeedAtMs = meta.seedAtMs,
            lastSyncLabel = DateUtils.formatRelativeSyncTime(meta.lastSyncMs, now)
                .let { if (meta.lastSyncMs == null) it else "Sinkron ${it.lowercase()}" },
            isRefreshing = isSyncing,
            errorMessage = err,
            hasLoaded = true,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TasksUiState())

    /**
     * Kartu yang terbuka. Disimpan di sini, bukan `rememberSaveable`: pager membuang status tab yang
     * tidak terlihat saat layar lain dibuka. `null` = belum ditentukan.
     */
    private val _openCourses = MutableStateFlow<Set<String>?>(null)
    val openCourses: StateFlow<Set<String>?> = _openCourses.asStateFlow()

    /** Kartu yang daftar tugas terkumpulnya terbuka. */
    private val _openSubmitted = MutableStateFlow<Set<String>>(emptySet())
    val openSubmitted: StateFlow<Set<String>> = _openSubmitted.asStateFlow()

    /** Buka kartu tenggat terdekat sekali saja, supaya kartu tidak buka-tutup sendiri saat urutannya berubah. */
    fun openInitialCourse(title: String) {
        _openCourses.compareAndSet(null, setOf(title))
    }

    fun toggleCourse(title: String) = _openCourses.update { it.orEmpty().toggled(title) }

    fun toggleSubmitted(title: String) = _openSubmitted.update { it.toggled(title) }

    private fun Set<String>.toggled(item: String): Set<String> = if (item in this) this - item else this + item

    fun updateQuery(value: String) {
        query.value = value
    }

    fun setHidden(cmid: String, hidden: Boolean) {
        viewModelScope.launch { HiddenTasks.setHidden(container.database.syncMetaDao(), cmid, hidden) }
    }

    fun moodleUrlFor(task: TaskEntity): String = container.spadaScraper.resolveGatewaySsoUrl(task.url)

    fun toggleOtherClass() {
        showOtherClass.value = !showOtherClass.value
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
