package id.polinema.lms.feature.tasks

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TasksViewModelTest {

    private val now = 1_797_782_400_000L
    private val hour = 3_600_000L

    @Test
    fun splitsCourseIntoPendingOverdueAndSubmitted() {
        val group = CourseTaskGrouper.group(
            listOf(
                task("later", deadline = now + 48 * hour),
                task("noDeadline", deadline = null),
                task("draft", TaskStatus.DRAFT, deadline = now + hour),
                task("lateOld", deadline = now - 48 * hour),
                task("lateDraft", TaskStatus.DRAFT, deadline = now - hour),
                task("doneOld", TaskStatus.SUBMITTED, deadline = now - 72 * hour),
                task("doneNew", TaskStatus.SUBMITTED, deadline = now - 24 * hour),
            ),
            hiddenCmids = emptySet(),
            nowMs = now,
        ).single()

        assertEquals(listOf("draft", "later", "noDeadline"), group.pending.map { it.cmid })
        assertEquals(listOf("lateDraft", "lateOld"), group.overdue.map { it.cmid })
        assertEquals(listOf("doneNew", "doneOld"), group.submitted.map { it.cmid })
        assertEquals(7, group.total)
        assertEquals("draft", group.next?.cmid)
    }

    @Test
    fun ordersCoursesByNearestDeadlineThenNoDeadlineThenOverdueThenDone() {
        val groups = CourseTaskGrouper.group(
            listOf(
                task("1", TaskStatus.SUBMITTED, course = "Aljabar"),
                task("2", course = "Basis Data", deadline = now - hour),
                task("3", course = "Cloud", deadline = null),
                task("4", course = "Desain", deadline = now + 5 * hour),
                task("5", course = "Etika", deadline = now + hour),
            ),
            hiddenCmids = emptySet(),
            nowMs = now,
        )
        assertEquals(listOf("Etika", "Desain", "Cloud", "Basis Data", "Aljabar"), groups.map { it.courseTitle })
    }

    @Test
    fun hiddenTasksSinkAndDoNotCountAsRemaining() {
        val group = CourseTaskGrouper.group(
            listOf(
                task("hidden", deadline = now + hour),
                task("visible", deadline = now + 5 * hour),
                task("lateHidden", deadline = now - hour),
                task("late", deadline = now - 5 * hour),
            ),
            hiddenCmids = setOf("hidden", "lateHidden"),
            nowMs = now,
        ).single()

        assertEquals(listOf("visible", "hidden"), group.pending.map { it.cmid })
        assertEquals(listOf("late", "lateHidden"), group.overdue.map { it.cmid })
        assertEquals("visible", group.next?.cmid)
        assertEquals(1, group.overdueCount)
        assertEquals(2, group.remainingCount)
    }

    @Test
    fun searchMatchesTitleCourseCodeAndMeeting() {
        val tasks = listOf(
            task("1", course = "Desain dan Pemrograman Web", meeting = "Pertemuan ke 1"),
            task("2", course = "Basis Data", meeting = "Pertemuan ke 11"),
        )
        assertEquals(listOf("1"), TaskSearch.search(tasks, " dpw ").map { it.cmid })
        assertEquals(listOf("2"), TaskSearch.search(tasks, "basis").map { it.cmid })
        assertEquals(listOf("1", "2"), TaskSearch.search(tasks, "laporan").map { it.cmid })
        assertTrue(TaskSearch.search(tasks, "kimia").isEmpty())
    }

    @Test
    fun searchByWeekNumberIsExact() {
        val tasks = listOf(
            task("1", meeting = "Pertemuan ke 1"),
            task("8", meeting = "Meeting 8 UTS"),
            task("11", meeting = "M11"),
        )
        assertEquals(listOf("1"), TaskSearch.search(tasks, "minggu 1").map { it.cmid })
        assertEquals(listOf("11"), TaskSearch.search(tasks, "Minggu 11").map { it.cmid })
        assertEquals(listOf("8"), TaskSearch.search(tasks, "pertemuan 8").map { it.cmid })
    }

    private fun task(
        cmid: String,
        status: TaskStatus = TaskStatus.PENDING,
        deadline: Long? = now + hour,
        course: String = "Basis Data",
        meeting: String = "M12",
    ) = TaskEntity(
        cmid = cmid,
        courseId = null,
        courseTitle = course,
        meetingTitle = meeting,
        title = "Laporan $cmid",
        deadlineRaw = "",
        deadlineEpochMs = deadline,
        status = status,
        submissionInfo = null,
        url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=$cmid",
        isWrongClass = false,
        verified = true,
        firstSeenAt = 1L,
        lastSyncedAt = 1L,
    )
}
