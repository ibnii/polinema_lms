package id.polinema.lms.feature.tasks

import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.IcsExport
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.domain.minuteTicks
import id.polinema.lms.core.network.DownloadPaths
import id.polinema.lms.core.notification.RefreshController
import id.polinema.lms.feature.navigation.SessionViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    /** Status tiap tugas sedang dicek ke Moodle di latar; daftarnya sudah bisa dipakai. */
    val isVerifying: Boolean = false,
    /** Tugas yang statusnya gagal dicek ke Moodle pada sinkron terakhir. */
    val failedVerificationCount: Int = 0,
    val hasLoaded: Boolean = false,
)

private data class MetaSnapshot(val seedAtMs: Long?, val hidden: Set<String>, val lastSyncMs: Long?)

class TasksViewModel(
    private val container: AppContainer,
) : SessionViewModel(container) {

    private val query = MutableStateFlow("")

    /** Isi kolom cari tanpa menunggu hasil filter, supaya ketikan tidak tertinggal. */
    val queryText: StateFlow<String> = query.asStateFlow()
    private val showOtherClass = MutableStateFlow(false)
    private val sync = RefreshController(viewModelScope, { container.taskSyncRunner }, "Gagal menyegarkan tugas.")

    private val metaInputs = combine(
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_INITIAL_SEED_AT),
        container.database.syncMetaDao().observeValue(HiddenTasks.KEY),
        container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_AT),
        minuteTicks(),
    ) { seed, hidden, lastSync, _ -> MetaSnapshot(seed?.toLongOrNull(), HiddenTasks.parse(hidden), lastSync?.toLongOrNull()) }

    val state: StateFlow<TasksUiState> = combine(
        container.database.taskDao().observeTasks(),
        metaInputs,
        combine(query, showOtherClass, ::Pair),
        combine(sync.refreshing, container.taskSyncRunner.verification, ::Pair),
        sync.error,
    ) { all, meta, (q, showOther), (isSyncing, verification), err ->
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
            isVerifying = verification.isRunning,
            failedVerificationCount = verification.failedCount,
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
        viewModelScope.launch {
            HiddenTasks.setHidden(container.database.syncMetaDao(), cmid, hidden)
            // Ditampilkan lagi = diingatkan lagi, tetapi pengingat yang sudah lewat tidak ikut berbunyi.
            container.taskSyncRunner.rescheduleReminders(skipMissed = { it.cmid == cmid })
        }
    }

    /** @return berkas `.ics` berisi tenggat mendatang, atau null bila tidak ada yang bisa diekspor. */
    suspend fun exportCalendar(cacheDir: File): File? = withContext(Dispatchers.IO) {
        val hidden = HiddenTasks.parse(container.database.syncMetaDao().getValue(HiddenTasks.KEY))
        val tasks = container.database.taskDao().getActiveOnce().filter { it.cmid !in hidden }
        val ics = IcsExport.build(tasks, System.currentTimeMillis()) ?: return@withContext null
        File(File(cacheDir, "${DownloadPaths.DIR}/kalender").apply { mkdirs() }, "tenggat-tugas.ics").apply { writeText(ics) }
    }

    fun moodleUrlFor(task: TaskEntity): String = container.spadaScraper.resolveGatewaySsoUrl(task.url)

    fun toggleOtherClass() {
        showOtherClass.value = !showOtherClass.value
    }

    fun refreshNow() = sync.refresh()
}
