package id.polinema.lms.feature.grades

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.model.CourseGradeReport
import id.polinema.lms.core.model.OverviewGradeRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class GradesUiState(
    val isLoading: Boolean = true,
    val overview: List<OverviewGradeRow> = emptyList(),
    val activeOnly: Boolean = true,
    val selectedCourseReport: CourseGradeReport? = null,
    val errorMessage: String? = null,
)

class GradesViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val _state = MutableStateFlow(GradesUiState())
    val state: StateFlow<GradesUiState> = _state.asStateFlow()

    fun loadOverview() {
        _state.value = _state.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            val activeIds = container.database.courseDao().getAllOnce().map { it.id }.toSet()
            runCatching { container.moodleGradesScraper.fetchOverviewGrades(activeIds) }
                .onSuccess { rows ->
                    _state.value = _state.value.copy(isLoading = false, overview = rows)
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Gagal memuat ringkasan nilai.",
                    )
                }
        }
    }

    fun toggleActiveOnly() {
        _state.value = _state.value.copy(activeOnly = !_state.value.activeOnly)
    }

    fun openCourseReport(courseId: String) {
        _state.value = _state.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            runCatching { container.moodleGradesScraper.fetchCourseGrades(courseId) }
                .onSuccess { report ->
                    _state.value = _state.value.copy(isLoading = false, selectedCourseReport = report)
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Gagal memuat detail nilai.",
                    )
                }
        }
    }

    fun closeCourseReport() {
        _state.value = _state.value.copy(selectedCourseReport = null)
    }
}
