package id.polinema.lms.feature.tasks

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class TasksViewModelTest {

    @Test
    fun filtersDraftSeparatelyFromSubmittedAndRespectsHideWrongClassToggle() {
        val now = 1_797_782_400_000L
        val tasks = listOf(
            entity("1", TaskStatus.PENDING, isWrongClass = false),
            entity("2", TaskStatus.DRAFT, isWrongClass = false),
            entity("3", TaskStatus.SUBMITTED, isWrongClass = false),
            entity("4", TaskStatus.DRAFT, isWrongClass = true),
        )

        val draftsHiddenWrong = TasksFilterEngine.filter(
            tasks = tasks,
            filter = TaskFilterTab.DRAFT,
            query = "",
            hideWrongClass = true,
            nowMs = now,
        )
        assertEquals(listOf("2"), draftsHiddenWrong.map { it.cmid })

        val submitted = TasksFilterEngine.filter(
            tasks = tasks,
            filter = TaskFilterTab.SUBMITTED,
            query = "",
            hideWrongClass = true,
            nowMs = now,
        )
        assertEquals(listOf("3"), submitted.map { it.cmid })
    }

    @Test
    fun weekFilterCombinesWithStatusTab() {
        val now = 1_797_782_400_000L
        val tasks = listOf(
            entity("1", TaskStatus.PENDING, isWrongClass = false, meeting = "Pertemuan ke 8 UTS"),
            entity("2", TaskStatus.SUBMITTED, isWrongClass = false, meeting = "Pertemuan ke 8"),
            entity("3", TaskStatus.PENDING, isWrongClass = false, meeting = "Pertemuan ke 9"),
        )

        val week8 = TasksFilterEngine.filter(tasks, TaskFilterTab.ALL, "", hideWrongClass = true, nowMs = now, week = 8)
        assertEquals(listOf("1", "2"), week8.map { it.cmid })

        val week8Pending = TasksFilterEngine.filter(tasks, TaskFilterTab.PENDING, "", hideWrongClass = true, nowMs = now, week = 8)
        assertEquals(listOf("1"), week8Pending.map { it.cmid })

        val allWeeks = TasksFilterEngine.filter(tasks, TaskFilterTab.PENDING, "", hideWrongClass = true, nowMs = now, week = null)
        assertEquals(listOf("1", "3"), allWeeks.map { it.cmid })
    }

    private fun entity(cmid: String, status: TaskStatus, isWrongClass: Boolean, meeting: String = "M12") = TaskEntity(
        cmid = cmid,
        courseId = "10",
        courseTitle = "Basis Data",
        meetingTitle = meeting,
        title = "Laporan $cmid",
        deadlineRaw = "21 Desember 2026 23:59",
        deadlineEpochMs = 1_797_868_740_000L,
        status = status,
        submissionInfo = null,
        url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=$cmid",
        isWrongClass = isWrongClass,
        verified = true,
        firstSeenAt = 1L,
        lastSyncedAt = 1L,
    )
}
