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
    fun freshVerificationIsKeptUnlessSpadaReportsAChange() {
        val pending = entity(TaskStatus.PENDING, verified = true).copy(verifiedAt = 5L)
        val kept = TaskReconciler.merge(pending, entity(TaskStatus.PENDING), verificationFresh = true)
        assertTrue(kept.verified)
        assertEquals(5L, kept.verifiedAt)
        assertFalse(TaskReconciler.merge(pending, entity(TaskStatus.PENDING), verificationFresh = false).verified)
        assertFalse(TaskReconciler.merge(pending, entity(TaskStatus.DRAFT), verificationFresh = true).verified)
        val moved = entity(TaskStatus.PENDING).copy(deadlineEpochMs = 99L)
        assertFalse(TaskReconciler.merge(pending, moved, verificationFresh = true).verified)

        val draft = TaskReconciler.merge(entity(TaskStatus.DRAFT, verified = true), entity(TaskStatus.PENDING), verificationFresh = true)
        assertEquals(TaskStatus.DRAFT, draft.status)
        assertTrue(draft.verified)
    }

    @Test
    fun verificationExpiresSoonerNearDeadline() {
        val minute = 60_000L
        val now = 1_000 * minute
        fun checked(minutesAgo: Long, deadline: Long?) =
            entity(TaskStatus.PENDING, verified = true).copy(verifiedAt = now - minutesAgo * minute, deadlineEpochMs = deadline)
        assertTrue(TaskReconciler.isVerificationFresh(checked(20, null), now))
        assertFalse(TaskReconciler.isVerificationFresh(checked(30, null), now))
        assertTrue(TaskReconciler.isVerificationFresh(checked(9, now + 60 * minute), now))
        assertFalse(TaskReconciler.isVerificationFresh(checked(20, now + 60 * minute), now))
        assertFalse(TaskReconciler.isVerificationFresh(entity(TaskStatus.PENDING, verified = true), 1_000L))
    }

    @Test
    fun cacheFreshnessHonoursTtl() {
        assertTrue(TaskReconciler.isWrongClassCacheFresh(1_000L, 2_000L))
        assertFalse(TaskReconciler.isWrongClassCacheFresh(0L, TaskReconciler.WRONG_CLASS_CACHE_TTL_MS))
        assertFalse(TaskReconciler.isWrongClassCacheFresh(null, 2_000L))
    }
}
