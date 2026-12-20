package id.polinema.lms.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class HttpResponseData(
    val code: Int,
    val finalUrl: String,
    val body: String,
    val locationHeader: String?,
) {
    val isSuccessful: Boolean get() = code in 200..299
}

data class MultipartFilePart(
    val fieldName: String,
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray,
)

class PolinemaHttpClient(
    val cookieJar: PersistentCookieJar = PersistentCookieJar(),
    followRedirects: Boolean = true,
    trustManager: X509TrustManager? = null,
    retryInterceptor: Interceptor? = TransientRetryInterceptor(),
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(followRedirects)
        .followSslRedirects(followRedirects)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .apply {
            retryInterceptor?.let { addInterceptor(it) }
            trustManager?.let { tm ->
                val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(tm), null) }
                sslSocketFactory(ssl.socketFactory, tm)
            }
        }
        .build()

    private val noRedirectClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun getBlocking(
        url: String,
        headers: Map<String, String> = emptyMap(),
        followRedirects: Boolean = true,
    ): HttpResponseData {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
        for ((k, v) in headers) builder.header(k, v)
        val activeClient = if (followRedirects) client else noRedirectClient
        activeClient.newCall(builder.build()).execute().use { res ->
            return HttpResponseData(
                code = res.code,
                finalUrl = res.request.url.toString(),
                body = res.body?.string().orEmpty(),
                locationHeader = res.header("Location"),
            )
        }
    }

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        followRedirects: Boolean = true,
    ): HttpResponseData {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
        for ((k, v) in headers) builder.header(k, v)
        val activeClient = if (followRedirects) client else noRedirectClient
        return activeClient.newCall(builder.build()).awaitData()
    }

    /**
     * Ikuti redirect "lunak" (JS `location.href=` / `location.replace()` / `<meta refresh>`) yang dipakai
     * SPADA ↔ Moodle, paling banyak [maxHops] kali, **hanya** ke host dalam allowlist cookie jar dan
     * hanya untuk halaman stub kecil. Berhenti bila terdeteksi loop.
     */
    suspend fun followSoftRedirects(start: HttpResponseData, maxHops: Int = 3): HttpResponseData {
        var current = start
        val visited = mutableSetOf(current.finalUrl)
        repeat(maxHops) {
            val next = SoftRedirect.extract(current.body, current.finalUrl) ?: return current
            val host = next.toHttpUrlOrNull()?.host ?: return current
            if (!cookieJar.isAllowedHost(host) || !visited.add(next)) return current
            current = get(next)
        }
        return current
    }

    suspend fun postForm(
        url: String,
        fields: List<Pair<String, String>>,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData {
        val formBuilder = FormBody.Builder()
        for ((k, v) in fields) formBuilder.add(k, v)
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .post(formBuilder.build())
        for ((k, v) in headers) reqBuilder.header(k, v)
        return client.newCall(reqBuilder.build()).awaitData()
    }

    suspend fun postMultipart(
        url: String,
        fields: Map<String, String>,
        files: List<MultipartFilePart>,
        headers: Map<String, String> = emptyMap(),
        onProgress: ((sentBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): HttpResponseData {
        val mpBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
        for ((k, v) in fields) mpBuilder.addFormDataPart(k, v)
        for (file in files) {
            val mediaType = file.mimeType.toMediaTypeOrNull() ?: "application/octet-stream".toMediaTypeOrNull()
            mpBuilder.addFormDataPart(
                file.fieldName,
                file.fileName,
                if (onProgress != null) {
                    ProgressRequestBody(file.bytes, mediaType, onProgress)
                } else {
                    file.bytes.toRequestBody(mediaType)
                },
            )
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .post(mpBuilder.build())
        for ((k, v) in headers) reqBuilder.header(k, v)
        return client.newCall(reqBuilder.build()).awaitData()
    }

    suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseData {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
        for ((k, v) in headers) reqBuilder.header(k, v)
        return client.newCall(reqBuilder.build()).awaitData()
    }

    suspend fun downloadToFile(
        url: String,
        targetFile: File,
        maxBytes: Long = MAX_DOWNLOAD_BYTES,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            targetFile.parentFile?.mkdirs()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            // Tulis ke berkas sementara dulu: unduhan yang terputus tidak meninggalkan berkas
            // setengah jadi yang nanti dianggap cache valid.
            val partial = File(targetFile.path + ".part")
            try {
                client.newCall(req).execute().use { res ->
                    if (res.request.url.toString().contains("/login/index.php", ignoreCase = true) || res.code == 401) {
                        throw SessionExpiredException()
                    }
                    if (!res.isSuccessful) error("Gagal mengunduh berkas (HTTP ${res.code})")
                    val contentType = res.header("Content-Type").orEmpty()
                    if (contentType.contains("text/html", ignoreCase = true)) {
                        val html = res.body?.string().orEmpty()
                        if (html.contains("/login/index.php", ignoreCase = true)) {
                            throw SessionExpiredException()
                        }
                        error("Server mengembalikan halaman HTML, bukan berkas.")
                    }
                    val body = res.body ?: error("Respon unduhan kosong")
                    if (body.contentLength() > maxBytes) error(tooLargeMessage(maxBytes))
                    partial.outputStream().use { out ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                total += read
                                if (total > maxBytes) error(tooLargeMessage(maxBytes))
                                out.write(buffer, 0, read)
                            }
                        }
                    }
                }
                targetFile.delete()
                if (!partial.renameTo(targetFile)) error("Gagal menyimpan berkas unduhan.")
            } finally {
                partial.delete()
            }
            targetFile
        }
    }

    private fun tooLargeMessage(maxBytes: Long) =
        "Berkas terlalu besar (lebih dari ${maxBytes / (1024 * 1024)} MB). Buka lewat Moodle di browser."

    private suspend fun Call.awaitData(): HttpResponseData = suspendCancellableCoroutine { cont ->
        // Pembatalan coroutine ikut membatalkan request OkHttp (socket ditutup, retry berhenti).
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val data = try {
                    response.use {
                        HttpResponseData(
                            code = it.code,
                            finalUrl = it.request.url.toString(),
                            body = it.body?.string().orEmpty(),
                            locationHeader = it.header("Location"),
                        )
                    }
                } catch (e: IOException) {
                    if (!cont.isCancelled) cont.resumeWithException(e)
                    return
                }
                cont.resume(data)
            }
        })
    }

    companion object {
        /** Batas satu unduhan agar penyimpanan HP tidak penuh oleh berkas tak terduga. */
        const val MAX_DOWNLOAD_BYTES = 200L * 1024 * 1024

        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }
}
