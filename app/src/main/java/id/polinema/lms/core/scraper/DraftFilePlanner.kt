package id.polinema.lms.core.scraper

import java.util.Locale

/**
 * Rencana sinkronisasi draft file area Moodle (diff berkas lama vs baru).
 *
 * - Berkas baru yang namanya sama dengan berkas lama (tanpa memedulikan huruf besar/kecil)
 *   diperlakukan sebagai **penggantian**: diunggah dengan nama persis berkas lama dan
 *   `overwrite=1`, tanpa request hapus terpisah dan tanpa menambah hitungan maxFiles.
 * - Berkas baru yang namanya bentrok satu sama lain (umum dari `ContentResolver` Android,
 *   mis. dua "IMG_0001.jpg" dari folder berbeda) diberi akhiran ` (1)`, ` (2)`, ...
 * - Berkas lama yang ditandai hapus tapi juga diganti tidak dihapus dua kali.
 */
data class DraftFilePlan(
    val deletes: List<String>,
    val uploads: List<UploadFileInput>,
    val replacedNames: List<String>,
    val finalFileCount: Int,
)

object DraftFilePlanner {

    fun plan(
        existingNames: List<String>,
        removedNames: Set<String>,
        pending: List<UploadFileInput>,
    ): DraftFilePlan {
        val existingByKey = existingNames.associateBy { key(it) }
        val removedKeys = removedNames.mapTo(HashSet()) { key(it) }
        val taken = existingNames.filterNot { key(it) in removedKeys }.mapTo(HashSet()) { key(it) }

        val uploads = mutableListOf<UploadFileInput>()
        val replaced = mutableListOf<String>()
        val usedPendingKeys = HashSet<String>()
        for (file in pending) {
            val k = key(file.fileName)
            val existing = existingByKey[k]
            if (existing != null && k !in usedPendingKeys) {
                // Penggantian berkas lama (juga bila sebelumnya ditandai hapus).
                replaced += existing
                usedPendingKeys += k
                uploads += file.copy(fileName = existing)
                continue
            }
            val name = uniqueName(file.fileName, taken + usedPendingKeys)
            usedPendingKeys += key(name)
            uploads += file.copy(fileName = name)
        }
        val replacedKeys = replaced.mapTo(HashSet()) { key(it) }
        val deletes = existingNames.filter { key(it) in removedKeys && key(it) !in replacedKeys }
        val keptExisting = existingNames.count { key(it) !in removedKeys || key(it) in replacedKeys }
        val newCount = uploads.count { key(it.fileName) !in replacedKeys }
        return DraftFilePlan(deletes, uploads, replaced, keptExisting + newCount)
    }

    /** "laporan.pdf" → "laporan (1).pdf" bila sudah dipakai. */
    fun uniqueName(name: String, takenKeys: Set<String>): String {
        if (key(name) !in takenKeys) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val stem = name.substring(0, dot)
        val ext = name.substring(dot)
        var i = 1
        while (true) {
            val candidate = "$stem ($i)$ext"
            if (key(candidate) !in takenKeys) return candidate
            i++
        }
    }

    private fun key(name: String) = name.trim().lowercase(Locale.ROOT)
}
