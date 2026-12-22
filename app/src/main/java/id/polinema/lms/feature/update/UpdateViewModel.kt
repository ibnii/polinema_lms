package id.polinema.lms.feature.update

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.update.AppUpdater
import id.polinema.lms.core.update.ReleaseInfo
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UpdatePhase {
    data object Checking : UpdatePhase
    data object UpToDate : UpdatePhase
    data class Available(val release: ReleaseInfo) : UpdatePhase
    data class Downloading(val release: ReleaseInfo, val progress: Float?) : UpdatePhase
    data class Ready(val release: ReleaseInfo, val apk: File) : UpdatePhase
    data class Failed(val message: String, val release: ReleaseInfo?) : UpdatePhase
}

data class UpdateUiState(
    val installedVersion: String = "",
    val isDebugBuild: Boolean = false,
    val phase: UpdatePhase = UpdatePhase.Checking,
    /** Menunggu pengguna mengizinkan "Instal aplikasi tidak dikenal" lalu kembali ke app. */
    val awaitingInstallPermission: Boolean = false,
)

class UpdateViewModel(appContext: Context) : ViewModel() {

    private val updater = AppUpdater(appContext)

    private val _state = MutableStateFlow(
        UpdateUiState(installedVersion = updater.installedVersion, isDebugBuild = updater.isDebugBuild),
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    /** Intent yang perlu dijalankan layar (pengaturan izin / installer); dikosongkan setelah dipakai. */
    private val _launch = MutableStateFlow<Intent?>(null)
    val launch: StateFlow<Intent?> = _launch.asStateFlow()

    private var job: Job? = null

    init {
        check()
    }

    fun check() {
        job?.cancel()
        _state.value = _state.value.copy(phase = UpdatePhase.Checking, awaitingInstallPermission = false)
        job = viewModelScope.launch {
            _state.value = _state.value.copy(
                phase = try {
                    updater.checkForUpdate()?.let { UpdatePhase.Available(it) } ?: UpdatePhase.UpToDate
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    UpdatePhase.Failed("Tidak bisa memeriksa pembaruan. Pastikan internet aktif lalu coba lagi.", null)
                },
            )
        }
    }

    /** Unduh (bila belum) lalu buka installer; minta izin pemasangan dulu bila belum diberikan. */
    fun downloadAndInstall() {
        val phase = _state.value.phase
        val release = when (phase) {
            is UpdatePhase.Available -> phase.release
            is UpdatePhase.Failed -> phase.release ?: return
            is UpdatePhase.Ready -> {
                install(phase.apk)
                return
            }
            else -> return
        }
        if (!updater.canInstallPackages()) {
            _state.value = _state.value.copy(awaitingInstallPermission = true)
            _launch.value = updater.installPermissionIntent()
            return
        }
        job?.cancel()
        _state.value = _state.value.copy(phase = UpdatePhase.Downloading(release, null))
        job = viewModelScope.launch {
            try {
                val apk = updater.download(release) { done, total ->
                    val progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
                    _state.value = _state.value.copy(phase = UpdatePhase.Downloading(release, progress))
                }
                _state.value = _state.value.copy(phase = UpdatePhase.Ready(release, apk))
                install(apk)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    phase = UpdatePhase.Failed(UserErrors.message(e, "Gagal mengunduh pembaruan.", server = "GitHub"), release),
                )
            }
        }
    }

    /** Dipanggil saat layar kembali aktif: lanjutkan bila izin pemasangan baru saja diberikan. */
    fun onResumed() {
        if (_state.value.awaitingInstallPermission && updater.canInstallPackages()) {
            _state.value = _state.value.copy(awaitingInstallPermission = false)
            downloadAndInstall()
        }
    }

    fun consumeLaunch() {
        _launch.value = null
    }

    private fun install(apk: File) {
        _launch.value = updater.installIntent(apk)
    }
}
