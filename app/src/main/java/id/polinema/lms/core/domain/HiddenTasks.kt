package id.polinema.lms.core.domain

import id.polinema.lms.core.database.SyncMetaDao

/**
 * Tugas yang disembunyikan pengguna lewat gestur geser (mis. tugas lama yang sudah terlewat).
 * Disimpan sebagai daftar cmid di `sync_meta` sehingga tidak butuh migrasi skema Room.
 */
object HiddenTasks {
    const val KEY = "hidden_task_cmids"

    fun parse(raw: String?): Set<String> =
        raw?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()

    fun serialize(cmids: Set<String>): String = cmids.sorted().joinToString(",")

    suspend fun setHidden(dao: SyncMetaDao, cmid: String, hidden: Boolean) {
        val current = parse(dao.getValue(KEY))
        val next = if (hidden) current + cmid else current - cmid
        dao.putValue(KEY, serialize(next))
    }
}
