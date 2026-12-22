package id.polinema.lms.core.database

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/**
 * Cache isi layar (detail tugas, nilai, chat) supaya langsung tampil selagi versi terbaru diambil.
 *
 * Satu instance terikat ke satu akun: pemilik ditetapkan saat pertama dipakai dan menjadi bagian
 * kunci. Respons yang datang setelah logout atau ganti akun tidak ikut tersimpan.
 */
class PageCache(
    private val dao: PageCacheDao,
    private val currentOwner: () -> String?,
) {
    private val owner: String? by lazy(currentOwner)

    suspend inline fun <reified T> get(key: String): T? = get(key, serializer<T>())

    suspend inline fun <reified T> put(key: String, value: T) = put(key, value, serializer<T>())

    suspend fun <T> get(key: String, serializer: KSerializer<T>): T? = withContext(Dispatchers.Default) {
        val nim = owner ?: return@withContext null
        val raw = dao.getJson(rowKey(nim, key)) ?: return@withContext null
        // Format lama/rusak dianggap tidak ada; akan ditimpa respons berikutnya.
        runCatching { json.decodeFromString(serializer, raw) }.getOrNull()
    }

    suspend fun <T> put(key: String, value: T, serializer: KSerializer<T>) = withContext(Dispatchers.Default) {
        val nim = owner
        if (nim == null || nim != currentOwner()) return@withContext
        dao.put(PageCacheEntity(rowKey(nim, key), json.encodeToString(serializer, value), System.currentTimeMillis()))
    }

    suspend fun remove(key: String) {
        owner?.let { dao.delete(rowKey(it, key)) }
    }

    private fun rowKey(nim: String, key: String) = "$nim|$key"

    companion object {
        const val GRADES_OVERVIEW = "grades"
        const val CONVERSATIONS = "conversations"

        /** Data yang dimuat kurang dari ini dianggap masih baru: kembali ke layar tidak memuat ulang. */
        const val FRESH_MS = 2 * 60_000L

        fun assignment(cmid: String) = "assignment_$cmid"
        /** Isian teks yang belum dikirim; bertahan bila aplikasi dimatikan sistem. */
        fun unsavedText(cmid: String) = "unsaved_text_$cmid"
        fun courseGrades(courseId: String) = "grades_$courseId"
        fun thread(convId: Long) = "thread_$convId"

        private val json = Json { ignoreUnknownKeys = true }
    }
}
