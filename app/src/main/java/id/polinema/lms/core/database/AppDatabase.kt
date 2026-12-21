package id.polinema.lms.core.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import id.polinema.lms.core.model.TaskStatus

class LmsTypeConverters {
    @TypeConverter
    fun fromTaskStatus(status: TaskStatus): String = status.name

    @TypeConverter
    fun toTaskStatus(raw: String): TaskStatus = runCatching { TaskStatus.valueOf(raw) }.getOrDefault(TaskStatus.PENDING)
}

@Database(
    entities = [
        CourseEntity::class,
        TaskEntity::class,
        MeetingEntity::class,
        NotificationLogEntity::class,
        SyncMetaEntity::class,
        PageCacheEntity::class,
    ],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
    exportSchema = true,
)
@TypeConverters(LmsTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun courseDao(): CourseDao
    abstract fun taskDao(): TaskDao
    abstract fun meetingDao(): MeetingDao
    abstract fun notificationLogDao(): NotificationLogDao
    abstract fun syncMetaDao(): SyncMetaDao
    abstract fun pageCacheDao(): PageCacheDao

    suspend fun clearAllTablesSafely() {
        courseDao().clearAll()
        taskDao().clearAll()
        meetingDao().clearAll()
        notificationLogDao().clearAll()
        syncMetaDao().clearAll()
        pageCacheDao().clearAll()
    }

    companion object {
        fun build(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "polinema_lms.db",
            ).build()
        }
    }
}
