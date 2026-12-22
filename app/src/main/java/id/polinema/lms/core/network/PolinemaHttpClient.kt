package id.polinema.lms.core.network

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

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
    val source: UploadSource,
)

/** Server membalas halaman, bukan berkas (mis. halaman perantara `mod/resource`). */
class HtmlInsteadOfFileException(val html: String, val finalUrl: String) :
    Exception("Moodle menampilkan halaman, bukan berkas. Buka lewat Moodle di browser."), HasUserMessage

class PolinemaHttpClient(
    val cookieJar: CampusCookieJar = CampusCookieJar(),
    followRedirects: Boolean = true,
    trustManager: X509TrustManager? = null,
    retryInterceptor: Interceptor? = TransientRetryInterceptor(),
    dns: Dns = Dns.SYSTEM,
    private val pageCallTimeoutMs: Long = PAGE_CALL_TIMEOUT_SECONDS * 1_000L,
) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        // Bawaan 5 per host bisa habis dipakai verifikasi latar (maks. 6) sehingga halaman pengguna antre.
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAX_REQUESTS_PER_HOST })
        .cookieJar(cookieJar)
        .dns(dns)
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

    /**
     * Untuk membuka halaman (GET): batas tunggu lebih pendek, dan [PAGE_CALL_TIMEOUT_SECONDS]
     * membatasi seluruh percobaan (redirect + retry) supaya layar tidak menunggu tanpa akhir.
     * Unggah, kirim form, dan unduh berkas tetap memakai [client].
     */
    private val pageClient: OkHttpClient = client.newBuilder()
        .connectTimeout(PAGE_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(PAGE_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(pageCallTimeoutMs, TimeUnit.MILLISECONDS)
        .build()

    private val noRedirectClient: OkHttpClient = pageClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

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
        val activeClient = if (followRedirects) pageClient else noRedirectClient
        // callTimeout OkHttp tidak bisa memutus pencarian DNS yang macet, jadi dibatasi juga di sini.
        // Dispatchers.Default: batasnya selalu waktu nyata.
        return withContext(Dispatchers.Default) {
            withTimeoutOrNull(pageCallTimeoutMs + TIMEOUT_GRACE_MS) {
                activeClient.newCall(builder.build()).awaitData()
            }
        } ?: throw SocketTimeoutException("Server kampus tidak merespons. Periksa koneksi internet lalu coba lagi.")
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
                ProgressRequestBody(file.source, mediaType, onProgress ?: { _, _ -> }),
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

    /**
     * @param reuseCached tanya server dengan ETag tersimpan: bila isinya sama (304), atau server tidak
     *   terjangkau, [targetFile] yang sudah ada dipakai lagi tanpa mengunduh ulang.
     * @param nameFor nama akhir berkas menurut respons; null = tetap [targetFile].
     * @param onProgress bagian yang sudah diunduh (0..1), atau null bila server tidak menyebut ukurannya.
     */
    suspend fun downloadToFile(
        url: String,
        targetFile: File,
        maxBytes: Long = MAX_DOWNLOAD_BYTES,
        reuseCached: Boolean = false,
        nameFor: ((finalUrl: String, disposition: String?, contentType: String?) -> String)? = null,
        onProgress: (Float?) -> Unit = {},
    ): Result<File> = try {
        Result.success(downloadOrThrow(url, targetFile, maxBytes, reuseCached, nameFor, onProgress))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun downloadOrThrow(
        url: String,
        targetFile: File,
        maxBytes: Long,
        reuseCached: Boolean,
        nameFor: ((String, String?, String?) -> String)?,
        onProgress: (Float?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        targetFile.parentFile?.mkdirs()
        val etagFile = File(targetFile.path + DownloadPaths.ETAG_SUFFIX)
        val hasCached = reuseCached && targetFile.length() > 0L
        val cachedEtag = if (hasCached && etagFile.exists()) etagFile.readText().ifBlank { null } else null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .apply { if (cachedEtag != null) header("If-None-Match", cachedEtag) }
            .build()
        // Tulis ke berkas sementara dulu: unduhan yang terputus tidak meninggalkan berkas
        // setengah jadi yang nanti dianggap cache valid.
        val partial = File(targetFile.path + DownloadPaths.PARTIAL_SUFFIX)
        val call = client.newCall(request)
        // Pembacaan OkHttp memblokir thread: putuskan sambungannya begitu coroutine dibatalkan.
        val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            val response = try {
                call.execute()
            } catch (e: IOException) {
                ensureActive()
                if (hasCached) return@withContext reused(targetFile)
                throw e
            }
            response.use { res ->
                if (cachedEtag != null && res.code == 304) return@withContext reused(targetFile)
                // Moodle membandingkan hash isinya persis, tanpa awalan "W/" dari proxy.
                val newEtag = res.header("ETag")?.removePrefix("W/")
                // Server kampus sering membalas 200 (bukan 304) walau isinya sama: cukup baca header-nya.
                if (cachedEtag != null && res.isSuccessful && newEtag == cachedEtag) return@withContext reused(targetFile)
                val finalUrl = res.request.url.toString()
                if (finalUrl.contains("/login/index.php", ignoreCase = true) || res.code == 401) throw SessionExpiredException()
                if (res.code == 404) error("Berkas ini tidak ada lagi di Moodle.")
                if (!res.isSuccessful) error("Gagal mengunduh berkas (HTTP ${res.code}).")
                val body = res.body ?: error("Respons unduhan kosong.")
                val contentType = res.header("Content-Type")
                val disposition = res.header("Content-Disposition")
                if (contentType.orEmpty().contains("text/html", ignoreCase = true) && disposition == null) {
                    val html = body.source().apply { request(MAX_HTML_BYTES) }.buffer.snapshot().utf8()
                    if (html.contains("/login/index.php", ignoreCase = true) && !html.contains("/login/logout.php")) {
                        throw SessionExpiredException()
                    }
                    throw HtmlInsteadOfFileException(html, finalUrl)
                }
                val total = body.contentLength()
                if (total > maxBytes) error(tooLargeMessage(maxBytes))
                partial.outputStream().use { out ->
                    body.byteStream().use { input -> copyWithProgress(input, out, total, maxBytes, onProgress) }
                }
                val finalFile = nameFor?.invoke(finalUrl, disposition, contentType)
                    ?.let { File(targetFile.parentFile, DownloadPaths.safeFileName(it, targetFile.name)) } ?: targetFile
                etagFile.delete()
                targetFile.delete()
                finalFile.delete()
                if (!partial.renameTo(finalFile)) error("Gagal menyimpan berkas unduhan.")
                if (newEtag != null) File(finalFile.path + DownloadPaths.ETAG_SUFFIX).writeText(newEtag)
                finalFile
            }
        } catch (e: IOException) {
            // Sambungan yang diputus pembatalan muncul sebagai IOException biasa.
            ensureActive()
            throw e
        } finally {
            canceller.cancel()
            partial.delete()
        }
    }

    /** Tandai baru dipakai, supaya pembersih cache membuang yang lama lebih dulu. */
    private fun reused(file: File): File = file.also { it.setLastModified(System.currentTimeMillis()) }

    private fun copyWithProgress(input: InputStream, out: OutputStream, total: Long, maxBytes: Long, onProgress: (Float?) -> Unit) {
        val buffer = ByteArray(64 * 1024)
        var done = 0L
        var lastPercent = -1
        onProgress(if (total > 0) 0f else null)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            done += read
            if (done > maxBytes) error(tooLargeMessage(maxBytes))
            out.write(buffer, 0, read)
            val percent = if (total > 0) (done * 100 / total).toInt() else lastPercent
            if (percent != lastPercent) {
                lastPercent = percent
                onProgress(done.toFloat() / total)
            }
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

        private const val MAX_HTML_BYTES = 2L * 1024 * 1024
        private const val MAX_REQUESTS_PER_HOST = 10
        private const val PAGE_CONNECT_TIMEOUT_SECONDS = 10L
        private const val PAGE_READ_TIMEOUT_SECONDS = 15L

        /** Waktu tunggu terlama untuk satu halaman, termasuk redirect dan retry. */
        const val PAGE_CALL_TIMEOUT_SECONDS = 35L
        private const val TIMEOUT_GRACE_MS = 500L

        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }
}
