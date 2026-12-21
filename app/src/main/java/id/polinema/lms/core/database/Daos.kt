package id.polinema.lms.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import id.polinema.lms.core.domain.TaskReconciler
import id.polinema.lms.core.model.TaskStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface CourseDao {
    @Query("SELECT * FROM courses ORDER BY isPinned DESC, title ASC")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses")
    suspend fun getAllOnce(): List<CourseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourses(courses: List<CourseEntity>)

    @Query("UPDATE courses SET isPinned = :pinned WHERE id = :courseId")
    suspend fun setPinned(courseId: String, pinned: Boolean)

    @Query("DELETE FROM courses")
    suspend fun clearAll()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY CASE status WHEN 'PENDING' THEN 0 WHEN 'DRAFT' THEN 1 ELSE 2 END, COALESCE(deadlineEpochMs, 9223372036854775807) ASC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks")
    suspend fun getAllOnce(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE cmid = :cmid LIMIT 1")
    suspend fun getByCmid(cmid: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>)

    /**
     * Gabungkan daftar SPADA dengan cache dalam satu transaksi, sehingga hasil verifikasi yang
     * ditulis bersamaan tidak tertimpa. [isWrongClassFresh] menentukan apakah negative cache
     * kelas paralel sebuah cmid masih berlaku; [isVerificationFresh] apakah hasil cek Moodle
     * sebuah tugas di cache belum perlu diulang.
     *
     * @return cmid yang belum pernah ada di cache.
     */
    @Transaction
    suspend fun mergeFromSpada(
        incoming: List<TaskEntity>,
        isWrongClassFresh: (String) -> Boolean,
        isVerificationFresh: (TaskEntity) -> Boolean = { false },
    ): Set<String> {
        val existingByCmid = getAllOnce().associateBy { it.cmid }
        insertAll(
            incoming.map { task ->
                val prev = existingByCmid[task.cmid]
                TaskReconciler.merge(
                    prev = prev,
                    incoming = task,
                    wrongClassCacheFresh = isWrongClassFresh(task.cmid),
                    verificationFresh = prev != null && isVerificationFresh(prev),
                )
            },
        )
        return incoming.mapNotNullTo(mutableSetOf()) { t -> t.cmid.takeIf { it !in existingByCmid } }
    }

    @Query("UPDATE tasks SET status = :status, submissionInfo = :submissionInfo, isWrongClass = :isWrongClass, verified = :verified, verifiedAt = :verifiedAt WHERE cmid = :cmid")
    suspend fun updateVerification(
        cmid: String,
        status: TaskStatus,
        submissionInfo: String?,
        isWrongClass: Boolean,
        verified: Boolean,
        verifiedAt: Long,
    )

    @Query("DELETE FROM tasks")
    suspend fun clearAll()
}

@Dao
interface MeetingDao {
    @Query("SELECT * FROM meetings WHERE courseId = :courseId ORDER BY `index` ASC")
    fun observeMeetingsForCourse(courseId: String): Flow<List<MeetingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMeetings(meetings: List<MeetingEntity>)

    @Query("DELETE FROM meetings WHERE courseId = :courseId")
    suspend fun deleteForCourse(courseId: String)

    @Transaction
    suspend fun replaceCourseMeetings(courseId: String, meetings: List<MeetingEntity>) {
        deleteForCourse(courseId)
        insertMeetings(meetings)
    }

    @Query("DELETE FROM meetings")
    suspend fun clearAll()
}

@Dao
interface NotificationLogDao {
    @Query("SELECT EXISTS(SELECT 1 FROM notification_logs WHERE `key` = :key)")
    suspend fun hasSent(key: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markSent(log: NotificationLogEntity)

    @Query("DELETE FROM notification_logs WHERE `key` LIKE :prefix || '%'")
    suspend fun deleteByPrefix(prefix: String)

    @Query("DELETE FROM notification_logs")
    suspend fun clearAll()
}

@Dao
interface SyncMetaDao {
    @Query("SELECT value FROM sync_meta WHERE `key` = :key LIMIT 1")
    suspend fun getValue(key: String): String?

    @Query("SELECT value FROM sync_meta WHERE `key` = :key LIMIT 1")
    fun observeValue(key: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(meta: SyncMetaEntity)

    suspend fun putValue(key: String, value: String, updatedAt: Long = System.currentTimeMillis()) {
        put(SyncMetaEntity(key, value, updatedAt))
    }

    @Query("DELETE FROM sync_meta")
    suspend fun clearAll()
}

@Dao
interface PageCacheDao {
    @Query("SELECT json FROM page_cache WHERE `key` = :key LIMIT 1")
    suspend fun getJson(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: PageCacheEntity)

    @Query("DELETE FROM page_cache")
    suspend fun clearAll()
}
