package id.polinema.lms.core.network

import java.io.File
import java.io.InputStream

/** Isi berkas unggahan yang dibaca bertahap, supaya berkas besar tidak dimuat utuh ke memori. */
interface UploadSource {
    val size: Long

    /** Dipanggil lagi bila permintaan diulang, jadi selalu mulai dari awal. */
    fun open(): InputStream

    /** Buang salinan sementara setelah tidak dipakai. */
    fun discard() {}
}

data class BytesSource(private val bytes: ByteArray) : UploadSource {
    override val size: Long get() = bytes.size.toLong()
    override fun open(): InputStream = bytes.inputStream()
    override fun equals(other: Any?) = other is BytesSource && bytes.contentEquals(other.bytes)
    override fun hashCode() = bytes.contentHashCode()
}

/** Salinan berkas pilihan di `cache/uploads/`; izin baca `Uri` asli bisa hilang kapan saja. */
data class FileSource(private val file: File) : UploadSource {
    override val size: Long = file.length()
    override fun open(): InputStream = file.inputStream()
    override fun discard() {
        file.delete()
    }

    companion object {
        const val DIR = "uploads"
    }
}
