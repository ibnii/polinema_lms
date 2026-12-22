package id.polinema.lms.feature.courses

import android.content.Context
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.MeetingEntity
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.domain.HiddenTasks
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.domain.minuteTicks
import id.polinema.lms.core.model.ActivityType
import id.polinema.lms.core.model.CourseActivity
import id.polinema.lms.core.model.CourseMeeting
import id.polinema.lms.core.model.FolderModuleData
import id.polinema.lms.core.model.PageModuleData
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.notification.RefreshController
import id.polinema.lms.core.viewer.ViewerTarget
import id.polinema.lms.feature.navigation.SessionViewModel
import id.polinema.lms.feature.viewer.FileOpener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    /** Halaman atau folder sedang dimuat. */
    val busyLabel: String? = null,
    /** Pesan gagal membuka materi; tetap tampil sampai ditutup atau dicoba lagi. */
    val notice: String? = null,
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
) : SessionViewModel(container) {
    private val sync = RefreshController(viewModelScope, { container.taskSyncRunner }, "Gagal menyegarkan mata kuliah.")

    val listState: StateFlow<CoursesUiState> = combine(
        container.database.courseDao().observeCourses(),
        container.database.taskDao().observeTasks(),
        combine(
            container.database.syncMetaDao().observeValue(HiddenTasks.KEY),
            container.database.syncMetaDao().observeValue(TaskSyncEngine.KEY_LAST_SYNC_AT),
            minuteTicks(),
        ) { hidden, lastSync, _ -> HiddenTasks.parse(hidden) to lastSync?.toLongOrNull() },
        sync.refreshing,
        sync.error,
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

    fun refreshCourses() = sync.refresh(verifyLimit = 6)

    private var detailJob: Job? = null
    private var detailLoadedAtMs = 0L

    /**
     * Buka matkul [courseId]. Kembali ke matkul yang sama (dari tugas atau penampil berkas) tidak
     * memuat ulang selama datanya masih baru, dan pertemuan yang dibuka tetap terbuka.
     */
    fun loadCourseDetail(courseId: String, force: Boolean = false) {
        val current = _detailState.value
        val sameCourse = current.courseId == courseId
        if (sameCourse && detailJob?.isActive == true) return
        val isFresh = System.currentTimeMillis() - detailLoadedAtMs <= PageCache.FRESH_MS
        if (!force && sameCourse && current.meetings.isNotEmpty() && current.errorMessage == null && isFresh) return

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
                            "Menampilkan cache offline (${UserErrors.message(err, "gagal terhubung")})."
                        } else {
                            UserErrors.message(err, "Gagal memuat pertemuan mata kuliah.")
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
        _detailState.update { it.copy(expandedIds = next) }
    }

    fun expandOrCollapseAll() {
        val allIds = _detailState.value.meetings.map { it.id }.toSet()
        val next = if (_detailState.value.expandedIds.size == allIds.size) emptySet() else allIds
        _detailState.update { it.copy(expandedIds = next) }
    }

    fun toggleTasksOnly() {
        _detailState.update { it.copy(tasksOnly = !_detailState.value.tasksOnly) }
    }

    private var previewJob: Job? = null

    fun openPage(cmid: String) = loadPreview("Memuat halaman…") {
        val page = container.moodleCourseScraper.fetchPageModule(cmid)
        _detailState.update { it.copy(pagePreview = page) }
    }

    fun openFolder(cmid: String) = loadPreview("Memuat isi folder…") {
        val folder = container.moodleCourseScraper.fetchFolderModule(cmid)
        _detailState.update { it.copy(folderPreview = folder) }
    }

    private fun loadPreview(label: String, load: suspend () -> Unit) {
        previewJob?.cancel()
        _detailState.update { it.copy(busyLabel = label, notice = null) }
        previewJob = viewModelScope.launch {
            try {
                load()
                _detailState.update { it.copy(busyLabel = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _detailState.update { it.copy(busyLabel = null, notice = UserErrors.message(e, "Gagal memuat isi materi.")) }
            }
        }
    }

    fun dismissPreview() {
        _detailState.update { it.copy(pagePreview = null, folderPreview = null) }
    }

    val files = FileOpener(
        scope = viewModelScope,
        // Koordinator baru dibuat saat pertama dipakai, bukan di konstruktor.
        download = { dir, url, title, onProgress -> container.sessionCoordinator.downloadMaterial(dir, url, title, onProgress) },
        onReady = { target -> _detailState.update { it.copy(viewerTarget = target) } },
        onError = ::showNotice,
    )

    fun openFile(context: Context, name: String, url: String) {
        dismissNotice()
        files.open(context, name, url)
    }

    fun consumeViewerTarget() {
        _detailState.update { it.copy(viewerTarget = null) }
    }

    fun showNotice(message: String) {
        _detailState.update { it.copy(notice = message) }
    }

    fun dismissNotice() {
        _detailState.update { it.copy(notice = null) }
    }

    fun ssoUrlFor(targetUrl: String): String = container.spadaScraper.resolveGatewaySsoUrl(targetUrl)
}
