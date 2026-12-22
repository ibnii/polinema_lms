package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.network.PolinemaHttpClient
import id.polinema.lms.core.network.UserErrors
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup

sealed interface SiakadAuthResult {
    data class Success(val profile: UserProfile) : SiakadAuthResult
    data class InvalidCredentials(val message: String) : SiakadAuthResult
    data class NetworkError(val message: String) : SiakadAuthResult
}

class SiakadScraper(
    private val client: PolinemaHttpClient,
    private val baseUrl: String = SIAKAD_BASE_URL,
) {
    suspend fun authenticate(nim: String, password: String): SiakadAuthResult = withContext(Dispatchers.Default) {
        val cleanNim = nim.trim()
        if (cleanNim.isBlank() || password.isEmpty()) {
            return@withContext SiakadAuthResult.InvalidCredentials("NIM dan password SiAkad wajib diisi.")
        }

        val headers = mapOf(
            "Origin" to baseUrl,
            "Referer" to "$baseUrl/",
            "X-Requested-With" to "XMLHttpRequest",
            "Accept" to "application/json, text/javascript, */*; q=0.01",
        )

        try {
            client.get("$baseUrl/")
            val loginRes = client.postForm(
                url = "$baseUrl/login",
                fields = listOf("username" to cleanNim, "password" to password),
                headers = headers,
            )
            if (!loginRes.isSuccessful) {
                return@withContext SiakadAuthResult.NetworkError("Server SiAkad Polinema sedang bermasalah (HTTP ${loginRes.code}).")
            }

            val parsedOut = runCatching {
                val obj = Json.parseToJsonElement(loginRes.body).jsonObject
                obj["output"]?.jsonPrimitive?.content
            }.getOrNull()

            // Bukan jawaban login (mis. halaman pemeliharaan dengan HTTP 200): jangan salahkan password.
            if (parsedOut == null) return@withContext SiakadAuthResult.NetworkError(UNEXPECTED_RESPONSE_MSG)

            if (parsedOut != "ok") {
                val cleanedMsg = if (parsedOut.isNotBlank()) {
                    Jsoup.parse(parsedOut).text().trim().ifBlank { DEFAULT_INVALID_MSG }
                } else {
                    DEFAULT_INVALID_MSG
                }
                return@withContext SiakadAuthResult.InvalidCredentials(cleanedMsg)
            }

            val berandaRes = client.get("$baseUrl/beranda")
            if (!berandaRes.isSuccessful) {
                return@withContext SiakadAuthResult.NetworkError("Gagal memuat profil SiAkad (/beranda).")
            }
            SiakadAuthResult.Success(parseBeranda(berandaRes.body, cleanNim))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SiakadAuthResult.NetworkError(UserErrors.message(e, "Koneksi ke SiAkad gagal. Coba lagi."))
        }
    }

    companion object {
        const val SIAKAD_BASE_URL = "https://siakad.polinema.ac.id"
        private const val UNEXPECTED_RESPONSE_MSG =
            "SiAkad sedang gangguan atau dalam pemeliharaan. Coba lagi beberapa saat lagi."
        private const val DEFAULT_INVALID_MSG = "NIM atau password SiAkad salah."

        fun parseBeranda(html: String, nim: String): UserProfile {
            val doc = Jsoup.parse(html)
            val fields = LinkedHashMap<String, String>()
            for (tr in doc.select("tr")) {
                val cells = tr.select("th, td")
                if (cells.size >= 2) {
                    val key = cells.first()!!.text().replace(Regex("""\s+"""), " ").trim().lowercase(Locale.ROOT)
                    val value = cells.last()!!.text().replace(Regex("""\s+"""), " ").trim()
                        .replace(Regex("""^:\s*"""), "")
                    if (key.isNotBlank() && value.isNotBlank()) {
                        fields[key] = value
                    }
                }
            }

            fun findField(keywords: List<String>): String? {
                for ((k, v) in fields) {
                    if (keywords.any { kw -> k.contains(kw) }) return v
                }
                return null
            }

            var name = findField(listOf("nama lengkap", "nama mahasiswa", "nama"))
                ?: doc.selectFirst(".user-name, .profile-username, .navbar .dropdown-toggle")
                    ?.text()?.replace(Regex("""\s+"""), " ")?.trim()
                ?: "Mahasiswa $nim"

            name = name.replace(Regex("""\s*\(\d+\)\s*$"""), "").trim()
            val prodi = findField(listOf("program studi", "prodi", "jurusan")) ?: "Politeknik Negeri Malang"
            val rawClass = findField(listOf("kelas"))
            val classCode = rawClass?.replace(Regex("""[-–]"""), " ")
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                ?.uppercase(Locale.ROOT)
            val rawEmail = findField(listOf("email"))
            val email = if (rawEmail != null && rawEmail.contains("@")) {
                rawEmail.trim()
            } else {
                "${nim.trim()}@polinema.ac.id"
            }

            return UserProfile(
                nim = nim.trim(),
                email = email,
                name = name.uppercase(Locale.ROOT),
                prodi = prodi,
                classCode = classCode,
            )
        }
    }
}
