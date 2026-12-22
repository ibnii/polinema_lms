package id.polinema.lms.feature.presensi

import androidx.lifecycle.viewModelScope
import id.polinema.lms.AppContainer
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.scraper.SemesterPresensi
import id.polinema.lms.core.scraper.SiakadAuthResult
import id.polinema.lms.core.scraper.SiakadLoginRequiredException
import id.polinema.lms.feature.navigation.SessionViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PresensiUiState(
    val isLoading: Boolean = false,
    val semesters: List<SemesterPresensi>? = null,
    /** Waktu data di layar diambil dari SiAkad (cache atau baru). */
    val fetchedAtMs: Long? = null,
    /** Sesi SiAkad di server berakhir; data yang tampil (bila ada) berasal dari cache. */
    val sessionExpired: Boolean = false,
    /** Layar perlu meminta password tersimpan ke Credential Manager lalu memanggil [PresensiViewModel.onCredentialResult]. */
    val credentialRequestPending: Boolean = false,
    /** Form password ditampilkan (cadangan bila Credential Manager tidak memberi password). */
    val showPasswordPrompt: Boolean = false,
    val isAuthenticating: Boolean = false,
    val authError: String? = null,
    /** Password dari form diterima SiAkad; layar menawarkan simpan ke Credential Manager lalu memanggil [PresensiViewModel.onSaveOffered]. */
    val formAuthSucceeded: Boolean = false,
    val errorMessage: String? = null,
    val nim: String = "",
)

class PresensiViewModel(
    private val container: AppContainer,
) : SessionViewModel(container) {

    private val coordinator get() = container.sessionCoordinator

    private val _state = MutableStateFlow(
        PresensiUiState(nim = container.sessionStore.load()?.user?.nim.orEmpty()),
    )
    val state: StateFlow<PresensiUiState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private var refreshedThisSession = false

    /** Credential Manager cukup dicoba sekali per layar, supaya tidak berulang bila pengguna menolak. */
    private var credentialTried = false

    /** Tampilkan cache segera, lalu perbarui sekali dari SiAkad di latar. */
    fun loadIfNeeded() {
        if (refreshedThisSession || _state.value.isLoading) return
        refreshedThisSession = true
        load()
    }

    fun load() {
        loadJob?.cancel()
        _state.value = _state.value.copy(isLoading = true, errorMessage = null)
        loadJob = viewModelScope.launch {
            if (_state.value.semesters == null) showCached()
            try {
                val snapshot = withContext(Dispatchers.Default) { coordinator.fetchPresensi() }
                _state.value = _state.value.copy(
                    isLoading = false,
                    semesters = snapshot.semesters,
                    fetchedAtMs = snapshot.fetchedAtMs,
                    sessionExpired = false,
                    showPasswordPrompt = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: SiakadLoginRequiredException) {
                _state.value = if (!credentialTried) {
                    // Coba login ulang diam-diam dengan password dari password manager.
                    _state.value.copy(sessionExpired = true, credentialRequestPending = true)
                } else {
                    _state.value.copy(
                        isLoading = false,
                        sessionExpired = true,
                        showPasswordPrompt = _state.value.semesters == null,
                    )
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    errorMessage = UserErrors.message(e, "Gagal memuat presensi dari SiAkad."),
                )
            }
        }
    }

    private suspend fun showCached() {
        val cached = withContext(Dispatchers.Default) { coordinator.cachedPresensi() } ?: return
        _state.value = _state.value.copy(semesters = cached.semesters, fetchedAtMs = cached.fetchedAtMs)
    }

    /** Hasil permintaan ke Credential Manager: password tersimpan, atau null bila tidak ada/ditolak. */
    fun onCredentialResult(password: String?) {
        if (!_state.value.credentialRequestPending) return
        credentialTried = true
        _state.value = _state.value.copy(credentialRequestPending = false)
        if (password == null) {
            _state.value = _state.value.copy(isLoading = false, showPasswordPrompt = _state.value.semesters == null)
            return
        }
        viewModelScope.launch {
            when (val result = reauthenticate(password)) {
                is SiakadAuthResult.Success -> {
                    markCredentialSaved()
                    load()
                }
                is SiakadAuthResult.InvalidCredentials -> {
                    // Password di password manager sudah usang: tawarkan simpan lagi setelah form.
                    container.sessionStore.setCredentialSavedNim(null)
                    _state.value = _state.value.copy(
                        isLoading = false,
                        showPasswordPrompt = true,
                        authError = "Password tersimpan ditolak SiAkad (mungkin sudah diganti). Masukkan password terbaru.",
                    )
                }
                is SiakadAuthResult.NetworkError -> _state.value = _state.value.copy(
                    isLoading = false,
                    errorMessage = result.message,
                )
            }
        }
    }

    /** Tombol "Perbarui" saat sesi berakhir: coba lagi lewat Credential Manager, lalu form bila perlu. */
    fun renew() {
        credentialTried = false
        load()
    }

    fun openPasswordPrompt() {
        _state.value = _state.value.copy(showPasswordPrompt = true, authError = null)
    }

    fun closePasswordPrompt() {
        if (_state.value.semesters != null) _state.value = _state.value.copy(showPasswordPrompt = false, authError = null)
    }

    /** Password dari form: hanya diteruskan ke SiAkad sekali, aplikasi tidak menyimpannya. */
    fun signIn(password: String) {
        if (password.isEmpty() || _state.value.isAuthenticating) return
        _state.value = _state.value.copy(isAuthenticating = true, authError = null)
        viewModelScope.launch {
            when (val result = reauthenticate(password)) {
                is SiakadAuthResult.Success ->
                    _state.value = _state.value.copy(isAuthenticating = false, formAuthSucceeded = true, sessionExpired = false)
                is SiakadAuthResult.InvalidCredentials ->
                    _state.value = _state.value.copy(isAuthenticating = false, authError = result.message)
                is SiakadAuthResult.NetworkError ->
                    _state.value = _state.value.copy(isAuthenticating = false, authError = result.message)
            }
        }
    }

    /** Dialog simpan password tidak perlu muncul bila password NIM ini sudah ada di password manager. */
    fun shouldOfferCredentialSave(): Boolean = container.sessionStore.getCredentialSavedNim() != _state.value.nim

    fun markCredentialSaved() {
        container.sessionStore.setCredentialSavedNim(_state.value.nim)
    }

    /** Dipanggil setelah layar menawarkan simpan password ke Credential Manager. */
    fun onSaveOffered() {
        if (!_state.value.formAuthSucceeded) return
        _state.value = _state.value.copy(formAuthSucceeded = false, showPasswordPrompt = false)
        load()
    }

    private suspend fun reauthenticate(password: String): SiakadAuthResult = try {
        coordinator.reauthenticateSiakad(password)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SiakadAuthResult.NetworkError(UserErrors.message(e, "Gagal masuk ke SiAkad."))
    }
}
