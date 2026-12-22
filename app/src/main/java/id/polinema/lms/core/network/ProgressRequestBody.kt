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
    private val source: UploadSource,
    private val mediaType: MediaType?,
    private val onProgress: (sentBytes: Long, totalBytes: Long) -> Unit,
    private val chunkSize: Int = 16 * 1024,
) : RequestBody() {
    override fun contentType(): MediaType? = mediaType
    override fun contentLength(): Long = source.size

    override fun writeTo(sink: BufferedSink) {
        val total = source.size
        val buffer = ByteArray(chunkSize)
        var sent = 0L
        onProgress(0L, total)
        source.open().use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                sink.write(buffer, 0, n)
                sink.flush()
                sent += n
                onProgress(sent, total)
            }
        }
    }
}
