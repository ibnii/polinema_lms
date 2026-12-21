package id.polinema.lms.feature.courses

import id.polinema.lms.core.database.CourseEntity
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CourseTilesTest {
    // Selasa 1 Desember 2026, 19:42 WIB
    private val now = at(1, 19, 42)

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        java.time.ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, DateUtils.currentTimeWib(0L).zone).toInstant().toEpochMilli()

    @Test
    fun hintFollowsNearestDeadline() {
        assertEquals("Tugas hari ini" to true, hint(task("a", at(1, 23, 59)), task("b", at(4, 10))))
        assertEquals("Tugas besok" to true, hint(task("a", at(2, 0, 30))))
        assertEquals("Tugas Jum 4 Des" to false, hint(task("a", at(4, 10))))
        assertEquals("1 tugas" to false, hint(task("a", null)))
    }

    @Test
    fun overdueShowsUnlessSomethingIsDueSooner() {
        val late = task("late", at(1, 8))
        assertEquals("1 tugas terlewat" to false, hint(late, task("a", at(4, 10))))
        assertEquals("Tugas hari ini" to true, hint(late, task("a", at(1, 23))))
    }

    @Test
    fun ignoresSubmittedHiddenOtherClassAndOtherCourses() {
        assertEquals(
            "Tidak ada tugas" to false,
            hint(
                task("done", at(4, 10), TaskStatus.SUBMITTED),
                task("hidden", at(1, 8)),
                task("wrong", at(1, 23)).copy(isWrongClass = true),
                task("other", at(1, 23)).copy(courseId = "99", courseTitle = "Basis Data"),
            ),
        )
        assertEquals("Tidak ada tugas" to false, hint())
    }

    @Test
    fun matchesByTitleWhenSpadaGivesNoCourseId() {
        assertEquals("Tugas hari ini" to true, hint(task("a", at(1, 23)).copy(courseId = null)))
    }

    private fun hint(vararg tasks: TaskEntity): Pair<String, Boolean> {
        val course = CourseEntity("10", "Pemrograman Mobile", "Pemrograman Mobile", null, "blue", updatedAt = 1L)
        return CourseTileBuilder.build(listOf(course), tasks.toList(), setOf("hidden"), now).single().let { it.taskHint to it.isUrgent }
    }

    private fun task(id: String, deadline: Long?, status: TaskStatus = TaskStatus.PENDING) = TaskEntity(
        cmid = id, courseId = "10", courseTitle = "Pemrograman Mobile", meetingTitle = "", title = id,
        deadlineRaw = "", deadlineEpochMs = deadline, status = status, submissionInfo = null, url = "",
        isWrongClass = false, verified = false, firstSeenAt = 0L, lastSyncedAt = 0L,
    )
}
