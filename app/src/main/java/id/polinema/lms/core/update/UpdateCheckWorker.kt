package id.polinema.lms.core.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import id.polinema.lms.core.notification.NotificationHelper
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Cek rilis baru tiap ±6 jam (terpisah dari sinkron tugas, jalan walau belum login) dan beri
 * notifikasi sekali per versi. Build debug dilewati karena tidak bisa ditimpa APK rilis.
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val updater = AppUpdater(applicationContext)
        if (updater.isDebugBuild) return Result.success()
        return try {
            val release = updater.checkForUpdate()
            if (release != null && updater.markNotified(release.tag)) {
                NotificationHelper(applicationContext).notifyUpdateAvailable(release)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline / batas API GitHub: coba lagi di jadwal berikutnya tanpa retry cepat.
            Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "polinema_app_update_check"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
