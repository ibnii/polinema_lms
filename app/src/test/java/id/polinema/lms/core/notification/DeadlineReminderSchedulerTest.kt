package id.polinema.lms.core.notification

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DeadlineReminderSchedulerTest {

    @Test
    fun computesRemindersForPendingAndDraftButSkipsSubmittedAndWrongClass() {
        val now = 1_000_000L
        val deadline = now + (30L * 60 * 60 * 1000) // +30h
        val tasks = listOf(
            entity("1", TaskStatus.PENDING, deadline, isWrongClass = false),
            entity("2", TaskStatus.DRAFT, deadline, isWrongClass = false),
            entity("3", TaskStatus.SUBMITTED, deadline, isWrongClass = false),
            entity("4", TaskStatus.PENDING, deadline, isWrongClass = true),
        )

        val planned = DeadlineReminderScheduler.computeReminders(
            tasks = tasks,
            offsetsMinutes = setOf(1440, 360, 60),
            nowMs = now,
        )

        val cmids = planned.map { it.cmid }.toSet()
        assertEquals(setOf("1", "2"), cmids)
        assertEquals(6, planned.size) // 3 thresholds * 2 active tasks
        assertTrue(planned.all { it.delayMs > 0L })
    }

    @Test
    fun cancelsPreviouslyScheduledThresholdWhenUserUnchecksIt() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            ctx,
            Configuration.Builder().build(),
        )
        val wm = WorkManager.getInstance(ctx)
        val scheduler = DeadlineReminderScheduler(ctx)
        val now = 1_000_000L
        val deadline = now + (30L * 60 * 60 * 1000)
        val tasks = listOf(entity("1", TaskStatus.PENDING, deadline, isWrongClass = false))

        scheduler.rescheduleAll(tasks, setOf(1440, 360), now)
        scheduler.rescheduleAll(tasks, setOf(360), now)

        val allInfos = wm.getWorkInfosByTag(DeadlineReminderScheduler.TAG_DEADLINE).get()
        val activeNames = allInfos.filter { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(1, activeNames.size)
    }

    private fun entity(cmid: String, status: TaskStatus, deadlineMs: Long, isWrongClass: Boolean) = TaskEntity(
        cmid = cmid,
        courseId = "10",
        courseTitle = "Mobile",
        meetingTitle = "M12",
        title = "Jobsheet $cmid",
        deadlineRaw = "besok",
        deadlineEpochMs = deadlineMs,
        status = status,
        submissionInfo = null,
        url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=$cmid",
        isWrongClass = isWrongClass,
        verified = true,
        firstSeenAt = 1L,
        lastSyncedAt = 1L,
    )
}
