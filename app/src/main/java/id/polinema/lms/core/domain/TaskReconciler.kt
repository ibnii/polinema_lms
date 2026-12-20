package id.polinema.lms.core.domain

import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus

/**
 * Menggabungkan data tugas dari SPADA (`?get_tree_ugas=1`) dengan cache hasil verifikasi Moodle.
 *
 * Aturan (Moodle `mod/assign/view.php` dianggap sumber kebenaran, SPADA sering tertinggal):
 * 1. SPADA bilang SUBMITTED → dipercaya (terverifikasi).
 * 2. Cache Moodle SUBMITTED, SPADA masih PENDING/DRAFT → tetap SUBMITTED (SPADA belum terupdate).
 * 3. Cache Moodle DRAFT, SPADA masih PENDING → tetap DRAFT, tapi `verified=false` agar dicek ulang
 *    (draft bisa berubah jadi final kapan saja).
 * 4. Cache Moodle "kelas paralel" (`You belong to...`) → tetap disembunyikan selama negative cache
 *    masih segar, sehingga tidak berkedip muncul lalu hilang dan tidak memakan kuota verifikasi.
 */
object TaskReconciler {

    const val WRONG_CLASS_CACHE_TTL_MS: Long = 24L * 60 * 60 * 1000

    fun merge(
        prev: TaskEntity?,
        incoming: TaskEntity,
        wrongClassCacheFresh: Boolean = true,
    ): TaskEntity {
        if (prev == null) return incoming
        val base = incoming.copy(firstSeenAt = prev.firstSeenAt)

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

        if (prev.verified && prev.status == TaskStatus.DRAFT && incoming.status == TaskStatus.PENDING) {
            return base.copy(
                status = TaskStatus.DRAFT,
                submissionInfo = prev.submissionInfo ?: incoming.submissionInfo,
                verified = false,
            )
        }

        return base
    }

    fun isWrongClassCacheFresh(cachedAtMs: Long?, nowMs: Long): Boolean =
        cachedAtMs != null && nowMs - cachedAtMs in 0 until WRONG_CLASS_CACHE_TTL_MS

    fun wrongClassCacheKey(cmid: String): String = "wrong_class_at_$cmid"
}
