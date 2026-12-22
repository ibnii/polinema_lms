package id.polinema.lms.core.domain

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus

/**
 * Menggabungkan data tugas dari SPADA (`?get_tree_ugas=1`) dengan cache hasil verifikasi Moodle.
 *
 * Aturan (Moodle `mod/assign/view.php` dianggap sumber kebenaran, SPADA sering tertinggal):
 * 1. SPADA bilang SUBMITTED → dipercaya (terverifikasi), kecuali SPADA sudah mengatakannya sebelum
 *    Moodle memberi tahu bahwa tugasnya dikembalikan (draft / minta revisi).
 * 2. Cache Moodle SUBMITTED, SPADA masih PENDING/DRAFT → tetap SUBMITTED (SPADA belum terupdate).
 * 3. Cache Moodle DRAFT, SPADA masih PENDING → tetap DRAFT, tapi `verified=false` agar dicek ulang
 *    (draft bisa berubah jadi final kapan saja).
 *    Aturan 3 hanya berlaku bila hasil cek Moodle sudah lewat masa berlakunya
 *    ([isVerificationFresh]); sebelum itu status tetap dianggap terverifikasi.
 * 4. Cache Moodle "kelas paralel" (`You belong to...`) → tetap disembunyikan selama negative cache
 *    masih segar, sehingga tidak berkedip muncul lalu hilang dan tidak memakan kuota verifikasi.
 */
object TaskReconciler {

    const val SUBMITTED_RECHECK_MS: Long = 24L * 60 * 60 * 1000

    const val WRONG_CLASS_CACHE_TTL_MS: Long = 24L * 60 * 60 * 1000

    /** Masa berlaku hasil cek Moodle untuk tugas yang belum dikumpulkan. */
    const val VERIFICATION_TTL_MS: Long = 30L * 60 * 1000

    /** Lebih singkat bila deadline kurang dari [NEAR_DEADLINE_MS] lagi, agar pengingat tidak salah. */
    const val NEAR_DEADLINE_VERIFICATION_TTL_MS: Long = 10L * 60 * 1000
    private const val NEAR_DEADLINE_MS: Long = 24L * 60 * 60 * 1000

    /** Tugas yang sudah lama terlewat jarang berubah: cukup dicek sekali sehari. */
    const val LONG_OVERDUE_VERIFICATION_TTL_MS: Long = 24L * 60 * 60 * 1000
    private const val LONG_OVERDUE_MS: Long = 7L * 24 * 60 * 60 * 1000

    fun merge(
        prev: TaskEntity?,
        incoming: TaskEntity,
        wrongClassCacheFresh: Boolean = true,
        verificationFresh: Boolean = false,
    ): TaskEntity {
        if (prev == null) return incoming
        val base = incoming.copy(firstSeenAt = prev.firstSeenAt, verifiedAt = prev.verifiedAt)

        val reopenedInMoodle = incoming.status == TaskStatus.SUBMITTED &&
            prev.spadaStatus == TaskStatus.SUBMITTED && prev.status != TaskStatus.SUBMITTED
        if (reopenedInMoodle) {
            return base.copy(
                status = prev.status,
                submissionInfo = prev.submissionInfo ?: incoming.submissionInfo,
                verified = verificationFresh && prev.verified,
                isWrongClass = false,
            )
        }

        if (incoming.status == TaskStatus.SUBMITTED) {
            return base.copy(verified = true, isWrongClass = false)
        }

        if (prev.status == TaskStatus.SUBMITTED) {
            return base.copy(
                status = TaskStatus.SUBMITTED,
                submissionInfo = prev.submissionInfo ?: incoming.submissionInfo,
                verified = true,
                isWrongClass = false,
            )
        }

        if (prev.verified && prev.isWrongClass && wrongClassCacheFresh) {
            return base.copy(isWrongClass = true, verified = true)
        }

        // SPADA melaporkan draft yang belum kita ketahui, atau deadline digeser: selalu cek ulang.
        val stillVerified = verificationFresh && prev.verified && !prev.isWrongClass &&
            prev.deadlineEpochMs == incoming.deadlineEpochMs

        if (prev.verified && prev.status == TaskStatus.DRAFT && incoming.status == TaskStatus.PENDING) {
            return base.copy(
                status = TaskStatus.DRAFT,
                submissionInfo = prev.submissionInfo ?: incoming.submissionInfo,
                verified = stillVerified,
            )
        }

        if (stillVerified && prev.status == incoming.status) {
            return base.copy(
                submissionInfo = prev.submissionInfo ?: incoming.submissionInfo,
                verified = true,
                isWrongClass = false,
            )
        }

        return base
    }

    fun isVerificationFresh(task: TaskEntity, nowMs: Long): Boolean {
        val untilDeadline = task.deadlineEpochMs?.minus(nowMs)
        val ttl = when {
            untilDeadline == null -> VERIFICATION_TTL_MS
            untilDeadline in 0..NEAR_DEADLINE_MS -> NEAR_DEADLINE_VERIFICATION_TTL_MS
            untilDeadline < -LONG_OVERDUE_MS -> LONG_OVERDUE_VERIFICATION_TTL_MS
            else -> VERIFICATION_TTL_MS
        }
        return task.verifiedAt > 0 && nowMs - task.verifiedAt in 0 until ttl
    }

    /** Tugas terkumpul bisa dikembalikan dosen: cek ulang tiap hari selama deadline belum lewat. */
    fun needsSubmittedRecheck(task: TaskEntity, nowMs: Long, force: Boolean): Boolean =
        task.status == TaskStatus.SUBMITTED && (task.deadlineEpochMs ?: 0L) > nowMs &&
            (force || nowMs - task.verifiedAt >= SUBMITTED_RECHECK_MS)

    fun isWrongClassCacheFresh(cachedAtMs: Long?, nowMs: Long): Boolean =
        cachedAtMs != null && nowMs - cachedAtMs in 0 until WRONG_CLASS_CACHE_TTL_MS

    fun wrongClassCacheKey(cmid: String): String = "wrong_class_at_$cmid"
}
