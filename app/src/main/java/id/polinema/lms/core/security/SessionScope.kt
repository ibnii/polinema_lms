package id.polinema.lms.core.security

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import java.util.concurrent.ConcurrentHashMap

/**
 * Semua pekerjaan milik akun yang sedang masuk. Saat logout semuanya dibatalkan dan ditunggu selesai
 * sebelum database dikosongkan, supaya respons yang terlambat tidak menulis data akun lama.
 */
class SessionScope {
    private val parent = SupervisorJob()
    private val tracked: MutableSet<Job> = ConcurrentHashMap.newKeySet()

    /** Dipakai sebagai `viewModelScope`. */
    fun newViewModelScope(): CoroutineScope = CoroutineScope(SupervisorJob(parent) + Dispatchers.Main.immediate)

    /** Ikutkan pekerjaan yang dimulai di luar ViewModel, mis. dari WorkManager. */
    suspend fun <T> track(block: suspend () -> T): T {
        val job = currentCoroutineContext().job
        val added = tracked.add(job)
        try {
            return block()
        } finally {
            if (added) tracked.remove(job)
        }
    }

    /** Jangan dipanggil dari pekerjaan yang dilacak di sini: ia akan menunggu dirinya sendiri. */
    suspend fun cancelAndJoinAll() {
        val jobs = parent.children.toList() + tracked
        jobs.forEach { it.cancel() }
        jobs.joinAll()
    }
}
