package id.polinema.lms.feature.dashboard

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.ui.components.DayMark
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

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
            initialSeedAtMs = seedTime,
            nowMs = now,
        )
        assertEquals(1, metrics.newTaskCount)
    }

    @Test
    fun tasksAreGroupedByWibDeadlineDateIncludingSubmittedButNotHiddenOrWrongClass() {
        val now = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 16:00")!!
        val lateNight = DateUtils.parseIndonesianDateEpochMs("22 Desember 2026 23:59")!!
        val morning = DateUtils.parseIndonesianDateEpochMs("22 Desember 2026 00:30")!!
        val tasks = listOf(
            task("late", TaskStatus.PENDING, lateNight, now),
            task("early", TaskStatus.SUBMITTED, morning, now),
            task("overdue", TaskStatus.PENDING, now - 3_600_000L, now),
            task("hidden", TaskStatus.PENDING, now - 7_200_000L, now),
            task("wrong", TaskStatus.PENDING, lateNight, now, isWrongClass = true),
            task("none", TaskStatus.PENDING, lateNight, now).copy(deadlineEpochMs = null),
        )

        val byDate = DashboardMetricsCalculator.compute(tasks, nowMs = now, hiddenCmids = setOf("hidden")).tasksByDate

        assertEquals(setOf(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22)), byDate.keys)
        assertEquals(listOf("early", "late"), byDate[LocalDate.of(2026, 12, 22)]!!.map { it.cmid })
        assertEquals(listOf("overdue"), byDate[LocalDate.of(2026, 12, 20)]!!.map { it.cmid })
    }

    @Test
    fun dayMarkFollowsStatusAndDeadline() {
        val now = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 16:00")!!
        assertEquals(DayMark.SUBMITTED, dayMarkOf(task("1", TaskStatus.SUBMITTED, now - 1_000L, now), now))
        assertEquals(DayMark.OVERDUE, dayMarkOf(task("2", TaskStatus.DRAFT, now - 1_000L, now), now))
        assertEquals(DayMark.PENDING, dayMarkOf(task("3", TaskStatus.DRAFT, now + 1_000L, now), now))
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

    /** Poin 25 */
    @Test
    fun submittedCountIsNotCappedByThePreviewList() {
        val now = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 16:00")!!
        val tasks = (1..7).map { task("$it", TaskStatus.SUBMITTED, now + it * 1_000L, now) }
        assertEquals(7, DashboardMetricsCalculator.compute(tasks, nowMs = now).submittedCount)
    }
}
