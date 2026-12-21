package id.polinema.lms.feature.tasks

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.domain.TaskWeek
import id.polinema.lms.core.model.TaskStatus

/** Semua tugas satu mata kuliah, untuk satu kartu di halaman Tugas. */
data class CourseTasks(
    /** Nama MK yang sudah dirapikan; juga jadi kunci kartu. */
    val courseTitle: String,
    /** Belum terkumpul dan masih bisa dikejar: tenggat terdekat dulu, tanpa batas paling akhir. */
    val pending: List<TaskEntity>,
    /** Lewat tenggat dan belum terkumpul, terbaru dulu. */
    val overdue: List<TaskEntity>,
    val submitted: List<TaskEntity>,
    /** Tugas terdekat yang tidak disembunyikan. */
    val next: TaskEntity?,
    /** Tugas terlewat yang tidak disembunyikan. */
    val overdueCount: Int,
    /** Belum terkumpul (termasuk terlewat) yang tidak disembunyikan. */
    val remainingCount: Int,
) {
    val total: Int get() = pending.size + overdue.size + submitted.size
}

object CourseTaskGrouper {
    /** Kartu diurutkan dari tenggat terdekat, lalu tanpa batas, hanya terlewat, dan semua terkumpul. */
    fun group(tasks: List<TaskEntity>, hiddenCmids: Set<String>, nowMs: Long): List<CourseTasks> {
        fun isHidden(t: TaskEntity) = t.cmid in hiddenCmids
        return tasks.groupBy { CourseFilter.cleanCourseName(it.courseTitle) }
            .map { (title, all) ->
                val (submitted, open) = all.partition { it.status == TaskStatus.SUBMITTED }
                val (overdue, pending) = open.partition { it.deadlineEpochMs != null && it.deadlineEpochMs <= nowMs }
                CourseTasks(
                    courseTitle = title,
                    pending = pending.sortedWith(compareBy(::isHidden).thenBy { it.deadlineEpochMs ?: Long.MAX_VALUE }),
                    overdue = overdue.sortedWith(compareBy(::isHidden).thenByDescending { it.deadlineEpochMs }),
                    submitted = submitted.sortedByDescending { it.deadlineEpochMs ?: 0L },
                    next = pending.filterNot(::isHidden).minByOrNull { it.deadlineEpochMs ?: Long.MAX_VALUE },
                    overdueCount = overdue.count { !isHidden(it) },
                    remainingCount = open.count { !isHidden(it) },
                )
            }
            .sortedWith(
                compareBy<CourseTasks> {
                    when {
                        it.next != null -> 0
                        it.overdueCount > 0 -> 1
                        else -> 2
                    }
                }.thenBy { it.next?.deadlineEpochMs ?: Long.MAX_VALUE }.thenBy { it.courseTitle },
            )
    }
}

object TaskSearch {
    private val WEEK_QUERY = Regex("""(?:minggu|pertemuan)\s*(?:ke)?[\s-]*(\d{1,2})""")

    /** Judul, nama/kode MK, atau judul pertemuan. "minggu 8" mencari tepat minggu kuliah ke-8. */
    fun search(tasks: List<TaskEntity>, query: String): List<TaskEntity> {
        val q = query.trim().lowercase()
        val week = WEEK_QUERY.matchEntire(q)?.groupValues?.get(1)?.toIntOrNull()
        if (week != null) return tasks.filter { TaskWeek.of(it.meetingTitle, it.deadlineEpochMs) == week }
        return tasks.filter { t ->
            t.title.lowercase().contains(q) ||
                t.courseTitle.lowercase().contains(q) ||
                t.meetingTitle.lowercase().contains(q) ||
                CourseFilter.shortCourseCode(t.courseTitle).lowercase() == q
        }
    }
}
