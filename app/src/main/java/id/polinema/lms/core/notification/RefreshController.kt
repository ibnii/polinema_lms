package id.polinema.lms.core.notification

import id.polinema.lms.core.network.UserErrors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** Tombol segarkan di Beranda, Tugas, dan Matkul: indikator, pesan gagal, dan satu sinkron sekaligus. */
class RefreshController(
    private val scope: CoroutineScope,
    private val runner: () -> TaskSyncRunner,
    private val failureMessage: String,
) {
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var current: Job? = null
    val isRunning: Boolean get() = current?.isActive == true

    /**
     * Menyegarkan lagi membatalkan sinkron yang masih berjalan (pembatalan kooperatif) lalu memulai
     * yang baru; hasil verifikasi yang sudah tersimpan per tugas tidak hilang.
     */
    fun refresh(forceVerify: Boolean = true, verifyLimit: Int = 10) {
        val previous = current
        _refreshing.value = true
        _error.value = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext.job
            previous?.cancelAndJoin()
            try {
                runner().sync(
                    verifyLimit = verifyLimit,
                    forceVerify = forceVerify,
                    // Daftar sudah tampil: verifikasi Moodle lanjut di latar tanpa indikator loading.
                    onTasksReady = { if (current === self) _refreshing.value = false },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = UserErrors.message(e, failureMessage)
            } finally {
                if (current === self) _refreshing.value = false
            }
        }
        current = job
        job.start()
    }

    fun dismissError() {
        _error.value = null
    }
}
