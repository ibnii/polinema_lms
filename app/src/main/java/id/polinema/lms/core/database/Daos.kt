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
    @Query("SELECT * FROM courses WHERE isArchived = 0 ORDER BY title ASC")
    fun observeCourses(): Flow<List<CourseEntity>>

    /** Termasuk yang diarsipkan; untuk tampilan pakai [getActiveOnce]. */
    @Query("SELECT * FROM courses")
    suspend fun getAllOnce(): List<CourseEntity>

    @Query("SELECT * FROM courses WHERE isArchived = 0")
    suspend fun getActiveOnce(): List<CourseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourses(courses: List<CourseEntity>)

    /** Simpan daftar terbaru; matkul yang hilang dihitung lalu diarsipkan (lihat [MissingFromSpada]). */
    @Transaction
    suspend fun mergeFromSpada(incoming: List<CourseEntity>, nowMs: Long) {
        if (incoming.isEmpty()) return
        val present = incoming.mapTo(HashSet()) { it.id }
        val missing = getAllOnce().filter { it.id !in present && !it.isArchived }.map {
            val count = it.missingCount + 1
            val since = if (it.missingCount == 0) nowMs else it.missingSince
            it.copy(missingCount = count, missingSince = since, isArchived = MissingFromSpada.shouldArchive(count, since, nowMs))
        }
        upsertCourses(incoming + missing)
    }

    @Query("DELETE FROM courses")
    suspend fun clearAll()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE isArchived = 0 ORDER BY CASE status WHEN 'PENDING' THEN 0 WHEN 'DRAFT' THEN 1 ELSE 2 END, COALESCE(deadlineEpochMs, 9223372036854775807) ASC")
    fun observeTasks(): Flow<List<TaskEntity>>

    /** Termasuk yang diarsipkan; untuk tampilan dan pengingat pakai [getActiveOnce]. */
    @Query("SELECT * FROM tasks")
    suspend fun getAllOnce(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE isArchived = 0")
    suspend fun getActiveOnce(): List<TaskEntity>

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
     * Tugas yang hilang dari SPADA dihitung lalu diarsipkan (lihat [MissingFromSpada]); respons
     * kosong tidak dihitung.
     *
     * @return cmid yang belum pernah ada di cache.
     */
    @Transaction
    suspend fun mergeFromSpada(
        incoming: List<TaskEntity>,
        isWrongClassFresh: (String) -> Boolean,
        isVerificationFresh: (TaskEntity) -> Boolean = { false },
        nowMs: Long = System.currentTimeMillis(),
    ): Set<String> {
        if (incoming.isEmpty()) return emptySet()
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
        val present = incoming.mapTo(HashSet()) { it.cmid }
        insertAll(
            existingByCmid.values.filter { it.cmid !in present && !it.isArchived }.map {
                val count = it.missingCount + 1
                val since = if (it.missingCount == 0) nowMs else it.missingSince
                it.copy(missingCount = count, missingSince = since, isArchived = MissingFromSpada.shouldArchive(count, since, nowMs))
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

    /** Untuk pengecekan latar: hasil yang ditulis setelah pengecekan ini dimulai (mis. tugas baru dikirim) lebih benar. */
    @Query("UPDATE tasks SET status = :status, submissionInfo = :submissionInfo, isWrongClass = :isWrongClass, verified = 1, verifiedAt = :startedAt WHERE cmid = :cmid AND verifiedAt <= :startedAt")
    suspend fun updateVerificationUnlessNewer(cmid: String, status: TaskStatus, submissionInfo: String?, isWrongClass: Boolean, startedAt: Long)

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

    @Query("SELECT sentAt FROM notification_logs WHERE `key` = :key LIMIT 1")
    suspend fun sentAt(key: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun markSent(log: NotificationLogEntity)

    @Query("DELETE FROM notification_logs WHERE sentAt < :beforeMs")
    suspend fun deleteOlderThan(beforeMs: Long)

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

    @Query("DELETE FROM sync_meta WHERE `key` LIKE :keyPattern AND updatedAt < :beforeMs")
    suspend fun deleteOlderThan(keyPattern: String, beforeMs: Long)

    @Query("DELETE FROM sync_meta")
    suspend fun clearAll()
}

@Dao
interface PageCacheDao {
    @Query("SELECT json FROM page_cache WHERE `key` = :key LIMIT 1")
    suspend fun getJson(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: PageCacheEntity)

    @Query("DELETE FROM page_cache WHERE updatedAt < :beforeMs")
    suspend fun deleteOlderThan(beforeMs: Long)

    @Query("DELETE FROM page_cache WHERE `key` NOT LIKE :keepPattern")
    suspend fun clearExcept(keepPattern: String)

    @Query("DELETE FROM page_cache WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM page_cache")
    suspend fun clearAll()
}
