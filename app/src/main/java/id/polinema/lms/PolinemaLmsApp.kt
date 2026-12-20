package id.polinema.lms

import android.app.Application
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.notification.DeadlineReminderScheduler
import id.polinema.lms.core.notification.NewTaskWorker
import id.polinema.lms.core.notification.SyncServicesProvider
import id.polinema.lms.core.security.SessionStore
import id.polinema.lms.core.update.UpdateCheckWorker

class PolinemaLmsApp : Application(), SyncServicesProvider {

    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.notificationHelper.ensureChannels()
        UpdateCheckWorker.schedulePeriodic(this)
        if (container.sessionStore.load() != null) {
            NewTaskWorker.schedulePeriodic(this)
        }
    }

    override fun taskSyncEngine(): TaskSyncEngine = container.taskSyncEngine

    override fun sessionStore(): SessionStore = container.sessionStore

    override fun database(): AppDatabase = container.database

    override fun deadlineScheduler(): DeadlineReminderScheduler = container.deadlineScheduler
}
