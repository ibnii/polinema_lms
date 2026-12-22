package id.polinema.lms.core.notification

import android.app.AlarmManager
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ExactAlarmAndBackoffTest {

    private lateinit var ctx: Context
    private lateinit var alarms: AlarmManager

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(ctx, Configuration.Builder().build())
        alarms = ctx.getSystemService(AlarmManager::class.java)
    }

    private fun task(cmid: String, status: TaskStatus, deadline: Long) = TaskEntity(
        cmid = cmid, courseId = "1", courseTitle = "MK", meetingTitle = "P", title = "T$cmid",
        deadlineRaw = "-", deadlineEpochMs = deadline, status = status, submissionInfo = null,
        url = "u", isWrongClass = false, verified = true, firstSeenAt = 1L, lastSyncedAt = 1L,
    )

    @Test
    fun plansOnlyTheUserChosenOffsets() {
        val now = 0L
        val deadline = 10L * 60 * 60_000
        val planned = DeadlineReminderScheduler.computeReminders(listOf(task("1", TaskStatus.DRAFT, deadline)), setOf(360, 60, 30), now)
        assertEquals(listOf(360, 60, 30), planned.map { it.offsetMinutes })
        assertEquals(listOf("due_1_6h", "due_1_1h", "due_1_30m"), planned.map { it.logKey.substringBeforeLast("_") })
        // Tidak ada pengingat tambahan otomatis di luar pilihan pengguna.
        val onlyHour = DeadlineReminderScheduler.computeReminders(listOf(task("1", TaskStatus.PENDING, deadline)), setOf(60), now)
        assertEquals(listOf(60), onlyHour.map { it.offsetMinutes })
    }

    @Test
    fun schedulesExactAlarmsForLastCallsWhenPermittedAndKeepsWorkManagerFallback() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val now = System.currentTimeMillis()
        val deadline = now + 10L * 60 * 60_000
        val scheduler = DeadlineReminderScheduler(ctx)
        // DRAFT tetap mendapat pengingat (kontrak visual Draft vs Final).
        scheduler.rescheduleAll(listOf(task("7", TaskStatus.DRAFT, deadline)), setOf(360, 60, 30), now)

        val scheduled = shadowOf(alarms).scheduledAlarms
        assertEquals(2, scheduled.size) // H-1 jam & H-30 menit
        assertEquals(setOf(deadline - 60 * 60_000L, deadline - 30 * 60_000L), scheduled.map { it.triggerAtTime }.toSet())
        assertTrue(scheduled.all { it.isAllowWhileIdle })

        val work = WorkManager.getInstance(ctx).getWorkInfosByTag(DeadlineReminderScheduler.TAG_DEADLINE).get()
            .filter { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(3, work.size) // semua pengingat tetap punya cadangan WorkManager

        scheduler.cancelForTask("7")
        assertTrue(shadowOf(alarms).scheduledAlarms.isEmpty())
    }

    @Test
    fun fallsBackToWorkManagerOnlyWhenExactAlarmDenied() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val now = System.currentTimeMillis()
        DeadlineReminderScheduler(ctx).rescheduleAll(listOf(task("8", TaskStatus.PENDING, now + 5L * 60 * 60_000)), setOf(60), now)
        assertTrue(shadowOf(alarms).scheduledAlarms.isEmpty())
        val work = WorkManager.getInstance(ctx).getWorkInfosByTag(DeadlineReminderScheduler.TAG_DEADLINE).get()
        assertEquals(1, work.count { it.state == WorkInfo.State.ENQUEUED })
    }

    @Test
    fun submittedTaskGetsNoReminders() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val now = System.currentTimeMillis()
        DeadlineReminderScheduler(ctx).rescheduleAll(listOf(task("9", TaskStatus.SUBMITTED, now + 5L * 60 * 60_000)), setOf(60), now)
        assertTrue(shadowOf(alarms).scheduledAlarms.isEmpty())
    }

    @Test
    fun backoffCoolsDownAfterRepeatedCampusTimeouts() {
        assertEquals(0L, SyncBackoffPolicy.cooldownMs(2))
        assertEquals(15 * 60_000L, SyncBackoffPolicy.cooldownMs(3))
        assertEquals(30 * 60_000L, SyncBackoffPolicy.cooldownMs(4))
        assertEquals(120 * 60_000L, SyncBackoffPolicy.cooldownMs(20))
        assertFalse(SyncBackoffPolicy.shouldSkip(2, 0L, 1L))
        assertTrue(SyncBackoffPolicy.shouldSkip(3, 0L, 10 * 60_000L))
        assertFalse(SyncBackoffPolicy.shouldSkip(3, 0L, 16 * 60_000L))
        assertFalse(SyncBackoffPolicy.shouldSkip(5, null, 0L))
    }

    @Test
    fun recognisesAggressiveOems() {
        assertEquals("MIUI / HyperOS", OemBatteryGuide.forDevice("Xiaomi", "Redmi")?.vendorName)
        assertEquals("Samsung One UI", OemBatteryGuide.forDevice("samsung", "samsung")?.vendorName)
        assertTrue(OemBatteryGuide.forDevice("OPPO", "realme")!!.vendorName.contains("ColorOS"))
        assertNull(OemBatteryGuide.forDevice("Google", "google"))
    }
}
