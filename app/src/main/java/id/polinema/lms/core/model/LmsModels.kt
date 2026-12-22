package id.polinema.lms.core.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val nim: String,
    val email: String,
    val name: String,
    val prodi: String,
    val classCode: String? = null,
)

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    /** Gelap netral-dingin mengikuti palet GitHub Dark (Primer). */
    GITHUB_DARK,
}

@Serializable
enum class TaskStatus {
    PENDING,
    DRAFT,
    SUBMITTED,
}

enum class UrgencyLevel {
    OVERDUE,
    CRITICAL,
    WARNING,
    NORMAL,
    NONE,
}

@Serializable
data class CourseSummary(
    val id: String,
    val title: String,
    val rawTitle: String,
    val classCode: String?,
    val url: String,
    val colorToken: String,
)

@Serializable
enum class ActivityType {
    ASSIGN,
    RESOURCE,
    URL,
    FOLDER,
    PAGE,
    QUIZ,
    FORUM,
    OTHER,
}

@Serializable
data class CourseActivity(
    val id: String,
    val cmid: String?,
    val title: String,
    val type: ActivityType,
    val url: String,
    val descriptionHtml: String? = null,
    val isRestricted: Boolean = false,
    val restrictionText: String? = null,
) {
    /** Teks dosen di antara materi (`mod/label`), tanpa tautan. */
    val isLabel: Boolean get() = type == ActivityType.OTHER && url.isBlank() && !isRestricted
}

/** HTML Moodle sering hanya berisi `<p>&nbsp;</p>`: jangan sisakan ruang kosong untuknya. */
fun hasVisibleContent(html: String): Boolean =
    html.contains("<img", ignoreCase = true) ||
        html.replace(Regex("<[^>]*>"), "").replace("&nbsp;", " ").any { !it.isWhitespace() }

@Serializable
data class CourseMeeting(
    val id: String,
    val index: Int,
    val title: String,
    val topic: String? = null,
    val competencies: List<String> = emptyList(),
    val summaryHtml: String = "",
    val activities: List<CourseActivity> = emptyList(),
) {
    val hasVisibleSummary: Boolean get() = hasVisibleContent(summaryHtml)
}

@Serializable
data class CourseDetail(
    val id: String,
    val title: String,
    val shortCode: String,
    val url: String,
    val meetings: List<CourseMeeting>,
)

@Serializable
data class TaskItem(
    val id: String,
    val cmid: String,
    val courseId: String?,
    val course: String,
    val meeting: String,
    val title: String,
    val deadlineRaw: String,
    val deadlineEpochMs: Long?,
    val status: TaskStatus,
    val submissionInfo: String?,
    val url: String,
    val isWrongClass: Boolean,
    val verified: Boolean,
)

@Serializable
data class AssignmentFile(
    val name: String,
    val url: String,
    val sizeBytes: Long? = null,
    val mimeType: String? = null,
)

@Serializable
data class AssignmentEditConfig(
    val canEdit: Boolean,
    val allowOnlineText: Boolean,
    val allowFileUpload: Boolean,
    val maxBytes: Long,
    val maxFiles: Int,
    val existingOnlineTextHtml: String,
    val existingFiles: List<AssignmentFile>,
)

@Serializable
data class AssignmentComment(
    val author: String,
    val time: String,
    val content: String,
)

@Serializable
data class AssignmentDetail(
    val cmid: String,
    val courseId: String?,
    val courseTitle: String,
    val title: String,
    val instructionsHtml: String,
    val attachments: List<AssignmentFile>,
    val status: TaskStatus,
    val submissionStatusLabel: String,
    val gradingStatusLabel: String,
    val dueDateRaw: String?,
    val dueEpochMs: Long? = null,
    val timeRemaining: String?,
    val lastModified: String?,
    val submittedOnlineTextHtml: String?,
    val submittedFiles: List<AssignmentFile>,
    val gradeValue: String?,
    val feedbackHtml: String?,
    val comments: List<AssignmentComment>,
    val isGroupAssignment: Boolean,
    val needsFinalConfirm: Boolean,
    val submissionStatement: String?,
    val editConfig: AssignmentEditConfig,
    val moodleUrl: String,
    /** Nama kelompok untuk pengumpulan tim (team submission), bila terdeteksi. */
    val teamName: String? = null,
    /** Anggota yang masih harus menekan kirim (mode "semua anggota wajib submit"). */
    val teamMembersPendingSubmit: List<String> = emptyList(),
    /** Kelompok sudah punya draft/final (bisa dibuat anggota lain); menyimpan akan menimpanya. */
    val hasExistingTeamSubmission: Boolean = false,
    /** Setelah ini Moodle tidak menerima pengumpulan sama sekali, termasuk yang terlambat. */
    val cutoffEpochMs: Long? = null,
    /** Pengumpulan baru dibuka mulai waktu ini. */
    val opensEpochMs: Long? = null,
)

@Serializable
data class GradeItem(
    val id: String,
    val title: String,
    val url: String?,
    val cmid: String?,
    val weight: String,
    val grade: String,
    val range: String,
    val percentage: String,
    val feedbackHtml: String,
    val contribution: String,
    val isTotal: Boolean,
)

@Serializable
data class CourseGradeReport(
    val courseId: String,
    val courseTitle: String,
    val totalGrade: String,
    val totalRange: String,
    val totalPercentage: String,
    val items: List<GradeItem>,
)

@Serializable
data class OverviewGradeRow(
    val courseId: String,
    val courseTitle: String,
    val grade: String,
    val isActiveSemester: Boolean,
)

@Serializable
data class FolderModuleData(
    val cmid: String,
    val title: String,
    val files: List<AssignmentFile>,
)

@Serializable
data class PageModuleData(
    val cmid: String,
    val title: String,
    val contentHtml: String,
    val lastModified: String?,
)

@Serializable
data class ChatMember(
    val id: Long,
    val fullname: String,
    val isOnline: Boolean,
)

@Serializable
data class ChatMessage(
    val id: Long,
    val userIdFrom: Long,
    val textHtml: String,
    val textPlain: String,
    val timeCreated: Long,
    /** Nama pengirim; hanya ditampilkan di percakapan grup. */
    val senderName: String? = null,
)

@Serializable
enum class ChatConversationType {
    PRIVATE,
    GROUP,
    SELF,
}

@Serializable
data class ChatConversation(
    val id: Long,
    val name: String,
    val subname: String? = null,
    val type: ChatConversationType,
    val unreadCount: Int,
    val isMuted: Boolean,
    val members: List<ChatMember>,
    val lastMessage: ChatMessage? = null,
)
