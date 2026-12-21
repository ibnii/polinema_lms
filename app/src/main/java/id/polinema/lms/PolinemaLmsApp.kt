package id.polinema.lms

import android.app.Application
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.notification.DeadlineReminderScheduler
import id.polinema.lms.core.notification.NewTaskWorker
import id.polinema.lms.core.notification.SyncServicesProvider
import id.polinema.lms.core.security.SessionStore
import id.polinema.lms.core.update.UpdateCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PolinemaLmsApp : Application(), SyncServicesProvider {

    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.notificationHelper.ensureChannels()
        // Tidak dibutuhkan untuk gambar pertama: kerjakan di latar agar aplikasi cepat terbuka.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            val isLoggedIn = container.sessionStore.load() != null
            UpdateCheckWorker.schedulePeriodic(this@PolinemaLmsApp)
            if (isLoggedIn) {
                NewTaskWorker.schedulePeriodic(this@PolinemaLmsApp)
                container.sessionCoordinator // siapkan klien jaringan (TLS) lebih awal
            }
        }
    }

    override fun taskSyncEngine(): TaskSyncEngine = container.taskSyncEngine

    override fun sessionStore(): SessionStore = container.sessionStore

    override fun database(): AppDatabase = container.database

    override fun deadlineScheduler(): DeadlineReminderScheduler = container.deadlineScheduler
}
