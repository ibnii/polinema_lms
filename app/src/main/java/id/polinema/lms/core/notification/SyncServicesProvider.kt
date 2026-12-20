package id.polinema.lms.core.notification

import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.domain.TaskSyncEngine
import id.polinema.lms.core.security.SessionStore

interface SyncServicesProvider {
    fun taskSyncEngine(): TaskSyncEngine
    fun sessionStore(): SessionStore
    fun database(): AppDatabase
    fun deadlineScheduler(): DeadlineReminderScheduler
}
