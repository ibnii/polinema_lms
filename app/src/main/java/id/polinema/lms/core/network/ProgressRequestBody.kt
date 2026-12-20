package id.polinema.lms.core.network

import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink

/**
 * Body berkas unggahan yang ditulis per potongan [chunkSize] dan melaporkan byte terkirim
 * (untuk progress bar per berkas). Bila call dibatalkan, socket ditutup sehingga penulisan
 * potongan berikutnya gagal dengan IOException.
 */
class ProgressRequestBody(
    private val bytes: ByteArray,
    private val mediaType: MediaType?,
    private val onProgress: (sentBytes: Long, totalBytes: Long) -> Unit,
    private val chunkSize: Int = 16 * 1024,
) : RequestBody() {
    override fun contentType(): MediaType? = mediaType
    override fun contentLength(): Long = bytes.size.toLong()

    override fun writeTo(sink: BufferedSink) {
        val total = bytes.size.toLong()
        var offset = 0
        onProgress(0L, total)
        while (offset < bytes.size) {
            val n = minOf(chunkSize, bytes.size - offset)
            sink.write(bytes, offset, n)
            sink.flush()
            offset += n
            onProgress(offset.toLong(), total)
        }
    }
}
