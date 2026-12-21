package id.polinema.lms.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.scraper.SiakadAuthResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LoginUiState(
    val nim: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val loginSuccess: Boolean = false,
)

class LoginViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun updateNim(value: String) {
        _state.value = _state.value.copy(nim = value, errorMessage = null)
    }

    fun updatePassword(value: String) {
        _state.value = _state.value.copy(password = value, errorMessage = null)
    }

    /** Dialog simpan password tidak perlu muncul bila password NIM ini sudah ada di password manager. */
    fun shouldOfferCredentialSave(nim: String): Boolean =
        container.sessionStore.getCredentialSavedNim() != nim.trim()

    fun markCredentialSaved(nim: String) {
        container.sessionStore.setCredentialSavedNim(nim.trim())
    }

    fun submitLogin() {
        val current = _state.value
        if (current.isLoading) return
        if (current.nim.isBlank() || current.password.isEmpty()) {
            _state.value = current.copy(errorMessage = "NIM dan password SiAkad wajib diisi.")
            return
        }

        _state.value = current.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            when (val res = container.sessionCoordinator.login(current.nim, current.password)) {
                is SiakadAuthResult.Success -> {
                    runCatching {
                        val summary = container.taskSyncEngine.syncTasks(verifyLimit = 10)
                        val tasks = container.database.taskDao().getAllOnce()
                        container.deadlineScheduler.rescheduleAll(
                            tasks = tasks,
                            offsetsMinutes = container.sessionStore.getReminderOffsetsMinutes(),
                        )
                    }
                    _state.value = _state.value.copy(
                        password = "",
                        isLoading = false,
                        loginSuccess = true,
                    )
                }
                is SiakadAuthResult.InvalidCredentials -> {
                    _state.value = _state.value.copy(isLoading = false, errorMessage = res.message)
                }
                is SiakadAuthResult.NetworkError -> {
                    _state.value = _state.value.copy(isLoading = false, errorMessage = res.message)
                }
            }
        }
    }
}
