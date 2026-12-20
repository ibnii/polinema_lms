package id.polinema.lms.feature.dashboard

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardViewModelTest {

    @Test
    fun urgentTodayKpiIncludesOverdueUnsubmittedTasksAndCountsRecentNewTasks() {
        val now = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 16:00")!!
        val tasks = listOf(
            task("1", TaskStatus.PENDING, deadlineMs = now - 3_600_000L, firstSeenAt = now - 10_000L), // overdue
            task("2", TaskStatus.DRAFT, deadlineMs = now + 3_600_000L, firstSeenAt = now - 10_000L), // due today
            task("3", TaskStatus.SUBMITTED, deadlineMs = now - 3_600_000L, firstSeenAt = now - 10_000L), // submitted ignored
            task("4", TaskStatus.PENDING, deadlineMs = now + 5L * 86_400_000L, firstSeenAt = now - 10_000L, isWrongClass = true),
        )

        val metrics = DashboardMetricsCalculator.compute(
            tasks = tasks,
            manualWeek = null,
            initialSeedAtMs = now - 20_000L,
            nowMs = now,
        )

        assertEquals(2, metrics.dueTodayOrOverdueCount)
        assertEquals(2, metrics.activeTasks.size)
        assertEquals(2, metrics.newTaskCount)
    }

    @Test
    fun hiddenOverdueTasksStayVisibleButAreNotCounted() {
        val now = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 16:00")!!
        val tasks = listOf(
            task("1", TaskStatus.PENDING, deadlineMs = now - 3_600_000L, firstSeenAt = now - 10_000L),
            task("2", TaskStatus.PENDING, deadlineMs = now - 7_200_000L, firstSeenAt = now - 10_000L),
        )

        val metrics = DashboardMetricsCalculator.compute(
            tasks = tasks,
            manualWeek = null,
            nowMs = now,
            hiddenCmids = setOf("2"),
        )

        assertEquals(listOf("1"), metrics.overdue.map { it.cmid })
        assertEquals(listOf("2"), metrics.hiddenOverdue.map { it.cmid })
        assertEquals(1, metrics.dueTodayOrOverdueCount)
    }

    @Test
    fun seededTasksFromInitialLoginAreNotCountedAsNewTasks() {
        val seedTime = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 15:00")!!
        val now = seedTime + 60_000L
        val tasks = listOf(
            task("1", TaskStatus.PENDING, deadlineMs = now + 7_200_000L, firstSeenAt = seedTime),
            task("2", TaskStatus.PENDING, deadlineMs = now + 7_200_000L, firstSeenAt = seedTime + 30_000L),
        )

        val metrics = DashboardMetricsCalculator.compute(
            tasks = tasks,
            manualWeek = null,
            initialSeedAtMs = seedTime,
            nowMs = now,
        )
        assertEquals(1, metrics.newTaskCount)
    }

    private fun task(
        cmid: String,
        status: TaskStatus,
        deadlineMs: Long,
        firstSeenAt: Long,
        isWrongClass: Boolean = false,
    ) = TaskEntity(
        cmid = cmid,
        courseId = "10",
        courseTitle = "Mobile",
        meetingTitle = "Pertemuan 12",
        title = "Tugas $cmid",
        deadlineRaw = "20 Desember 2026 23:59",
        deadlineEpochMs = deadlineMs,
        status = status,
        submissionInfo = null,
        url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=$cmid",
        isWrongClass = isWrongClass,
        verified = true,
        firstSeenAt = firstSeenAt,
        lastSyncedAt = firstSeenAt,
    )
}
