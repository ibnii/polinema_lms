package id.polinema.lms.feature.courses

import id.polinema.lms.core.network.DownloadPaths
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.MeetingEntity
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.model.ActivityType
import id.polinema.lms.core.model.CourseActivity
import id.polinema.lms.core.model.CourseMeeting
import id.polinema.lms.core.model.FolderModuleData
import id.polinema.lms.core.model.PageModuleData
import id.polinema.lms.core.viewer.FileViewerKind
import id.polinema.lms.core.viewer.ViewerTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

object CourseMeetingMapper {
    private val json = Json { ignoreUnknownKeys = true }

    fun fromEntities(entities: List<MeetingEntity>): List<CourseMeeting> {
        return entities.map { entity ->
            val activities = runCatching {
                json.decodeFromString<List<CourseActivity>>(entity.activitiesJson)
            }.getOrDefault(emptyList())
            CourseMeeting(
                id = entity.id.substringAfter('_', entity.id),
                index = entity.index,
                title = entity.title,
                topic = entity.topic,
                summaryHtml = entity.summaryHtml,
                activities = activities,
            )
        }
    }
}

data class CoursesUiState(
    val tiles: List<CourseTile> = emptyList(),
    val lastSyncLabel: String = "",
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val hasLoaded: Boolean = false,
)

data class CourseDetailUiState(
    val courseId: String? = null,
    val courseTitle: String = "Mata Kuliah",
    val meetings: List<CourseMeeting> = emptyList(),
    val expandedIds: Set<String> = emptySet(),
    val tasksOnly: Boolean = false,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val pagePreview: PageModuleData? = null,
    val folderPreview: FolderModuleData? = null,
    val statusMessage: String? = null,
    val viewerTarget: ViewerTarget? = null,
) {
    /** Disaring sebelum masuk daftar, supaya pertemuan tanpa tugas tidak menyisakan jarak kosong. */
    val visibleMeetings: List<CourseMeeting>
        get() = if (tasksOnly) meetings.filter { m -> m.activities.any { it.type == ActivityType.ASSIGN } } else meetings

    /** Filter "Tugas saja" aktif, tetapi tidak satu pun pertemuan berisi tugas. */
    val showNoTasks: Boolean
        get() = meetings.isNotEmpty() && visibleMeetings.isEmpty()

    /** Pertemuan terakhir dibuka saat isi pertama kali tampil; setelah itu pilihan pengguna dipertahankan. */
    fun withMeetings(title: String, items: List<CourseMeeting>): CourseDetailUiState = copy(
        courseTitle = title,
        meetings = items,
        expandedIds = if (meetings.isEmpty()) setOfNotNull(items.lastOrNull()?.id) else expandedIds,
    )
}

class CoursesViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val listError = MutableStateFlow<String?>(null)

    /** Tiap menit, agar "Tugas besok" berganti jadi "Tugas hari ini" tanpa menunggu sinkron. */
    private val minuteTicks = flow {
        while (true) {
            emit(Unit)
            delay(60_000L)
        }
    }

    val listState: StateFlow<CoursesUiState> = combine(
        container.database.courseDao().observeCourses(),
        container.database.taskDao().observeTasks(),
        combine(
            container.database.syncMetaDao().observeValue(HiddenTasks.KEY),
            container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_AT),
            minuteTicks,
        ) { hidden, lastSync, _ -> HiddenTasks.parse(hidden) to lastSync?.toLongOrNull() },
        refreshing,
        listError,
    ) { courses, tasks, (hidden, lastSyncMs), isSyncing, err ->
        val now = System.currentTimeMillis()
        CoursesUiState(
            tiles = CourseTileBuilder.build(courses, tasks, hidden, now),
            lastSyncLabel = DateUtils.formatRelativeSyncTime(lastSyncMs, now)
                .let { if (lastSyncMs == null) it else "Sinkron ${it.lowercase()}" },
            isRefreshing = isSyncing,
            errorMessage = err,
            hasLoaded = true,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CoursesUiState())

    private val _detailState = MutableStateFlow(CourseDetailUiState())
    val detailState: StateFlow<CourseDetailUiState> = _detailState.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }

    fun refreshCourses() {
        if (refreshing.value) return
        refreshing.value = true
        listError.value = null
        viewModelScope.launch {
            try {
                container.taskSyncEngine.syncTasks(
                    verifyLimit = 6,
                    forceVerify = true,
                    onTasksReady = { refreshing.value = false },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                listError.value = err.message ?: "Gagal menyegarkan mata kuliah."
            } finally {
                refreshing.value = false
            }
        }
    }

    private var detailJob: Job? = null
    private var detailLoadedAtMs = 0L

    /**
     * Buka matkul [courseId]. Kembali ke matkul yang sama (dari tugas atau penampil berkas) tidak
     * memuat ulang selama datanya masih baru, dan pertemuan yang dibuka tetap terbuka.
     */
    fun loadCourseDetail(courseId: String) {
        val current = _detailState.value
        val sameCourse = current.courseId == courseId
        if (sameCourse && detailJob?.isActive == true) return
        val isFresh = System.currentTimeMillis() - detailLoadedAtMs <= PageCache.FRESH_MS
        if (sameCourse && current.meetings.isNotEmpty() && current.errorMessage == null && isFresh) return

        // Respons matkul sebelumnya tidak boleh menimpa matkul yang sekarang dibuka.
        detailJob?.cancel()
        _detailState.value = if (sameCourse) {
            current.copy(isLoading = true, errorMessage = null)
        } else {
            CourseDetailUiState(courseId = courseId, isLoading = true)
        }
        detailJob = viewModelScope.launch {
            if (_detailState.value.meetings.isEmpty()) showCachedDetail(courseId)
            try {
                val detail = container.moodleCourseScraper.fetchCourseDetail(courseId)
                _detailState.update { it.withMeetings(detail.title, detail.meetings).copy(isLoading = false) }
                detailLoadedAtMs = System.currentTimeMillis()
                saveMeetings(courseId, detail.meetings)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                _detailState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (it.meetings.isNotEmpty()) {
                            "Menampilkan cache offline (${err.message ?: "gagal terhubung"})."
                        } else {
                            err.message ?: "Gagal memuat pertemuan mata kuliah."
                        },
                    )
                }
            }
        }
    }

    private suspend fun showCachedDetail(courseId: String) {
        val course = container.database.courseDao().getAllOnce().firstOrNull { it.id == courseId }
        val entities = container.database.meetingDao().observeMeetingsForCourse(courseId).first()
        val meetings = withContext(Dispatchers.Default) { CourseMeetingMapper.fromEntities(entities) }
        _detailState.update { it.withMeetings(course?.title ?: it.courseTitle, meetings) }
    }

    private suspend fun saveMeetings(courseId: String, meetings: List<CourseMeeting>) {
        val now = System.currentTimeMillis()
        val entities = withContext(Dispatchers.Default) {
            meetings.map { m ->
                MeetingEntity(
                    id = "${courseId}_${m.id}",
                    courseId = courseId,
                    index = m.index,
                    title = m.title,
                    topic = m.topic,
                    summaryHtml = m.summaryHtml,
                    activitiesJson = json.encodeToString(m.activities),
                    updatedAt = now,
                )
            }
        }
        container.database.meetingDao().replaceCourseMeetings(courseId, entities)
    }

    fun toggleMeeting(meetingId: String) {
        val current = _detailState.value.expandedIds
        val next = if (current.contains(meetingId)) current - meetingId else current + meetingId
        _detailState.value = _detailState.value.copy(expandedIds = next)
    }

    fun expandOrCollapseAll() {
        val allIds = _detailState.value.meetings.map { it.id }.toSet()
        val next = if (_detailState.value.expandedIds.size == allIds.size) emptySet() else allIds
        _detailState.value = _detailState.value.copy(expandedIds = next)
    }

    fun toggleTasksOnly() {
        _detailState.value = _detailState.value.copy(tasksOnly = !_detailState.value.tasksOnly)
    }

    fun openPage(cmid: String) {
        viewModelScope.launch {
            _detailState.value = _detailState.value.copy(statusMessage = "Memuat halaman...")
            runCatching { container.moodleCourseScraper.fetchPageModule(cmid) }
                .onSuccess { _detailState.value = _detailState.value.copy(pagePreview = it, statusMessage = null) }
                .onFailure { _detailState.value = _detailState.value.copy(statusMessage = it.message) }
        }
    }

    fun openFolder(cmid: String) {
        viewModelScope.launch {
            _detailState.value = _detailState.value.copy(statusMessage = "Memuat berkas folder...")
            runCatching { container.moodleCourseScraper.fetchFolderModule(cmid) }
                .onSuccess { _detailState.value = _detailState.value.copy(folderPreview = it, statusMessage = null) }
                .onFailure { _detailState.value = _detailState.value.copy(statusMessage = it.message) }
        }
    }

    fun dismissPreview() {
        _detailState.value = _detailState.value.copy(pagePreview = null, folderPreview = null, statusMessage = null)
    }

    fun downloadAndOpenFile(context: Context, fileName: String, url: String) {
        viewModelScope.launch {
            _detailState.value = _detailState.value.copy(statusMessage = "Mengunduh $fileName...")
            val target = DownloadPaths.targetFor(context.cacheDir, url, fileName, "materi.bin")
            val safeName = target.name
            val res = container.sessionCoordinator.downloadAuthenticatedFile(url, target)
            res.onSuccess { file ->
                _detailState.value = _detailState.value.copy(statusMessage = null)
                if (FileViewerKind.of(fileName) != FileViewerKind.OTHER) {
                    // PDF / xlsx / gambar dipratinjau langsung di aplikasi.
                    _detailState.value = _detailState.value.copy(viewerTarget = ViewerTarget(file.path, fileName))
                    return@onSuccess
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }.onFailure {
                    _detailState.value = _detailState.value.copy(statusMessage = "Tidak ada aplikasi pembuka untuk $safeName.")
                }
            }.onFailure { err ->
                _detailState.value = _detailState.value.copy(statusMessage = err.message ?: "Gagal mengunduh file.")
            }
        }
    }

    fun consumeViewerTarget() {
        _detailState.value = _detailState.value.copy(viewerTarget = null)
    }

    fun showStatus(msg: String) {
        _detailState.value = _detailState.value.copy(statusMessage = msg)
    }

    fun ssoUrlFor(targetUrl: String): String = container.spadaScraper.resolveGatewaySsoUrl(targetUrl)
}
