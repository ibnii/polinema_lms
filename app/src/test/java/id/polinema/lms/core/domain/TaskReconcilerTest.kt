package id.polinema.lms.core.domain

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskReconcilerTest {

    private fun entity(
        status: TaskStatus,
        verified: Boolean = false,
        isWrongClass: Boolean = false,
        info: String? = null,
        firstSeen: Long = 1L,
    ) = TaskEntity(
        cmid = "77", courseId = "1", courseTitle = "MK", meetingTitle = "P1", title = "T",
        deadlineRaw = "-", deadlineEpochMs = null, status = status, submissionInfo = info,
        url = "u", isWrongClass = isWrongClass, verified = verified, firstSeenAt = firstSeen, lastSyncedAt = firstSeen,
    )

    @Test
    fun keepsMoodleSubmittedWhenSpadaStillLagging() {
        val prev = entity(TaskStatus.SUBMITTED, verified = true, info = "a.pdf")
        for (spada in listOf(TaskStatus.PENDING, TaskStatus.DRAFT)) {
            val merged = TaskReconciler.merge(prev, entity(spada, firstSeen = 9L))
            assertEquals(TaskStatus.SUBMITTED, merged.status)
            assertEquals("a.pdf", merged.submissionInfo)
            assertTrue(merged.verified)
            assertEquals(1L, merged.firstSeenAt)
        }
    }

    @Test
    fun keepsDraftButSchedulesReverification() {
        val merged = TaskReconciler.merge(entity(TaskStatus.DRAFT, verified = true, info = "d.pdf"), entity(TaskStatus.PENDING))
        assertEquals(TaskStatus.DRAFT, merged.status)
        assertFalse(merged.verified)
    }

    @Test
    fun negativeCacheKeepsParallelClassHiddenUntilExpired() {
        val prev = entity(TaskStatus.PENDING, verified = true, isWrongClass = true)
        assertTrue(TaskReconciler.merge(prev, entity(TaskStatus.PENDING), wrongClassCacheFresh = true).isWrongClass)
        val expired = TaskReconciler.merge(prev, entity(TaskStatus.PENDING), wrongClassCacheFresh = false)
        assertFalse(expired.isWrongClass)
        assertFalse(expired.verified)
    }

    @Test
    fun spadaSubmittedAlwaysWins() {
        val merged = TaskReconciler.merge(entity(TaskStatus.PENDING, verified = true, isWrongClass = true), entity(TaskStatus.SUBMITTED))
        assertEquals(TaskStatus.SUBMITTED, merged.status)
        assertFalse(merged.isWrongClass)
    }

    @Test
    fun cacheFreshnessHonoursTtl() {
        assertTrue(TaskReconciler.isWrongClassCacheFresh(1_000L, 2_000L))
        assertFalse(TaskReconciler.isWrongClassCacheFresh(0L, TaskReconciler.WRONG_CLASS_CACHE_TTL_MS))
        assertFalse(TaskReconciler.isWrongClassCacheFresh(null, 2_000L))
    }
}
