package id.polinema.lms.feature.grades

import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.database.PageCache
import id.polinema.lms.core.model.CourseGradeReport
import id.polinema.lms.core.model.OverviewGradeRow
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.feature.navigation.SessionViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GradesUiState(
    val isOverviewLoading: Boolean = true,
    val isReportLoading: Boolean = false,
    val overview: List<OverviewGradeRow> = emptyList(),
    val activeOnly: Boolean = true,
    /** Matkul yang rinciannya sedang dibuka, walau datanya belum datang atau gagal dimuat. */
    val openCourseId: String? = null,
    val selectedCourseReport: CourseGradeReport? = null,
    val errorMessage: String? = null,
) {
    val isLoading: Boolean get() = isOverviewLoading || isReportLoading
}

class GradesViewModel(
    private val container: AppContainer,
) : SessionViewModel(container) {

    private val _state = MutableStateFlow(GradesUiState())
    val state: StateFlow<GradesUiState> = _state.asStateFlow()

    private val pageCache = container.newPageCache()
    private var overviewJob: Job? = null
    private var reportJob: Job? = null
    private var overviewLoadedAtMs = 0L

    /** Tampilkan nilai tersimpan dulu, lalu perbarui dari Moodle bila sudah tidak baru. */
    fun loadOverview(force: Boolean = false) {
        if (overviewJob?.isActive == true) return
        if (!force && System.currentTimeMillis() - overviewLoadedAtMs <= PageCache.FRESH_MS) return
        _state.update { it.copy(isOverviewLoading = true, errorMessage = null) }
        overviewJob = viewModelScope.launch {
            try {
                if (_state.value.overview.isEmpty()) {
                    pageCache.get<List<OverviewGradeRow>>(PageCache.GRADES_OVERVIEW)
                        ?.let { rows -> _state.update { it.copy(overview = rows) } }
                }
                val activeIds = container.database.courseDao().getActiveOnce().map { it.id }.toSet()
                val rows = container.moodleGradesScraper.fetchOverviewGrades(activeIds)
                _state.update { it.copy(isOverviewLoading = false, overview = rows) }
                overviewLoadedAtMs = System.currentTimeMillis()
                pageCache.put(PageCache.GRADES_OVERVIEW, rows)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                val reason = UserErrors.message(err, "Gagal memuat ringkasan nilai.")
                _state.update {
                    it.copy(
                        isOverviewLoading = false,
                        errorMessage = if (it.overview.isEmpty()) reason else "Menampilkan nilai tersimpan ($reason).",
                    )
                }
            }
        }
    }

    fun toggleActiveOnly() {
        _state.update { it.copy(activeOnly = !it.activeOnly) }
    }

    /** Tarik untuk menyegarkan, dan tombol "Coba lagi". */
    fun refresh() {
        val courseId = _state.value.openCourseId
        if (courseId != null) openCourseReport(courseId) else loadOverview(force = true)
    }

    fun openCourseReport(courseId: String) {
        reportJob?.cancel()
        _state.update {
            it.copy(
                isReportLoading = true,
                errorMessage = null,
                openCourseId = courseId,
                selectedCourseReport = it.selectedCourseReport?.takeIf { report -> report.courseId == courseId },
            )
        }
        reportJob = viewModelScope.launch {
            try {
                if (_state.value.selectedCourseReport == null) pageCache.get<CourseGradeReport>(PageCache.courseGrades(courseId))
                    ?.let { cached -> _state.update { it.copy(selectedCourseReport = cached) } }
                val report = container.moodleGradesScraper.fetchCourseGrades(courseId)
                _state.update { it.copy(isReportLoading = false, selectedCourseReport = report) }
                pageCache.put(PageCache.courseGrades(courseId), report)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Exception) {
                val reason = UserErrors.message(err, "Gagal memuat detail nilai.")
                _state.update {
                    it.copy(
                        isReportLoading = false,
                        errorMessage = if (it.selectedCourseReport == null) reason else "Menampilkan nilai tersimpan ($reason).",
                    )
                }
            }
        }
    }

    fun closeCourseReport() {
        // Tanpa ini, respons yang datang terlambat membuka lagi laporan yang sudah ditutup.
        reportJob?.cancel()
        _state.update { it.copy(openCourseId = null, selectedCourseReport = null, isReportLoading = false, errorMessage = null) }
    }
}
