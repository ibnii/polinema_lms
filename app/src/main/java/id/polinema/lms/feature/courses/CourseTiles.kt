package id.polinema.lms.feature.courses

import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.feature.tasks.CourseTaskGrouper
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Satu petak di halaman Matkul: mata kuliah plus satu baris keadaan tugasnya. */
data class CourseTile(
    val course: CourseEntity,
    val taskHint: String,
    /** Tenggat hari ini atau besok. */
    val isUrgent: Boolean,
)

object CourseTileBuilder {
    private val DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag("id-ID"))

    fun build(
        courses: List<CourseEntity>,
        tasks: List<TaskEntity>,
        hiddenCmids: Set<String>,
        nowMs: Long,
    ): List<CourseTile> {
        val own = tasks.filterNot { it.isWrongClass }
        return courses.map { course ->
            // Id dari SPADA kadang kosong, jadi nama yang sudah dirapikan ikut dicocokkan.
            val mine = own.filter { it.courseId == course.id || it.courseTitle == course.title }
                .map { it.copy(courseTitle = course.title) }
            val group = CourseTaskGrouper.group(mine, hiddenCmids, nowMs).singleOrNull()
            val deadline = group?.next?.deadlineEpochMs
            val dueDate = deadline?.let { DateUtils.currentTimeWib(it).toLocalDate() }
            val today = DateUtils.currentTimeWib(nowMs).toLocalDate()
            val (hint, urgent) = when {
                group == null || group.remainingCount == 0 -> "Tidak ada tugas" to false
                dueDate == today -> "Tugas hari ini" to true
                dueDate == today.plusDays(1) -> "Tugas besok" to true
                group.overdueCount > 0 -> "${group.overdueCount} tugas terlewat" to false
                dueDate != null -> "Tugas ${dueDate.format(DATE)}" to false
                else -> "${group.remainingCount} tugas" to false
            }
            CourseTile(course, hint, urgent)
        }
    }
}
