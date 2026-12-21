package id.polinema.lms.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import id.polinema.lms.core.model.TaskStatus

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey val id: String,
    val title: String,
    val rawTitle: String,
    val classCode: String?,
    val colorToken: String,
    /** Sisa fitur sematan yang sudah dihapus; kolomnya dibiarkan supaya skema tidak perlu migrasi. */
    val isPinned: Boolean = false,
    val updatedAt: Long,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val cmid: String,
    val courseId: String?,
    val courseTitle: String,
    val meetingTitle: String,
    val title: String,
    val deadlineRaw: String,
    val deadlineEpochMs: Long?,
    val status: TaskStatus,
    val submissionInfo: String?,
    val url: String,
    val isWrongClass: Boolean,
    val verified: Boolean,
    val firstSeenAt: Long,
    val lastSyncedAt: Long,
    /** Terakhir kali statusnya dicek ke Moodle; 0 = belum pernah. */
    @ColumnInfo(defaultValue = "0") val verifiedAt: Long = 0L,
)

@Entity(tableName = "meetings")
data class MeetingEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val index: Int,
    val title: String,
    val topic: String?,
    val summaryHtml: String,
    val activitiesJson: String,
    val updatedAt: Long,
)

@Entity(tableName = "notification_logs")
data class NotificationLogEntity(
    @PrimaryKey val key: String,
    val cmid: String,
    val type: String,
    val sentAt: Long,
)

/** Isi layar terakhir (JSON) per akun; lihat [PageCache]. */
@Entity(tableName = "page_cache")
data class PageCacheEntity(
    @PrimaryKey val key: String,
    val json: String,
    val updatedAt: Long,
)

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
    val updatedAt: Long,
)
