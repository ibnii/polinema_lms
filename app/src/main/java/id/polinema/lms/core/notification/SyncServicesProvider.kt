package id.polinema.lms.core.notification

import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.security.SessionStore

interface SyncServicesProvider {
    fun taskSyncRunner(): TaskSyncRunner
    fun sessionStore(): SessionStore
    fun database(): AppDatabase
}
