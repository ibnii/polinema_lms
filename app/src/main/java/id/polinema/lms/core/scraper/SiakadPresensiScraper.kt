package id.polinema.lms.core.scraper

import id.polinema.lms.core.network.HasUserMessage
import id.polinema.lms.core.network.HttpResponseData
import id.polinema.lms.core.network.PolinemaHttpClient
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Satu baris tabel "Data Absensi Alpha, Ijin, dan Sakit Mahasiswa" SiAkad. */
@Serializable
data class PresensiRecord(
    val courseName: String,
    val meeting: String,
    val date: String,
    val alpha: String,
    val ijin: String,
    val sakit: String,
)

@Serializable
data class PresensiSemesterOption(val value: String, val label: String)

/** Tabel presensi satu semester (respon AJAX `load_DataPresensiPerSemester`). */
@Serializable
data class PresensiReport(
    val records: List<PresensiRecord>,
    /** Baris "Jumlah": alpha, ijin, sakit. */
    val totalAlpha: String?,
    val totalIjin: String?,
    val totalSakit: String?,
    /** Baris "Total AIS". */
    val totalAis: String?,
    /** Tabel presensi ditemukan (bisa kosong bila tidak ada absen). */
    val hasTable: Boolean,
)

@Serializable
data class SemesterPresensi(
    val semester: PresensiSemesterOption,
    val report: PresensiReport,
    /** Gagal diambil kali ini; [report] berasal dari pengambilan sebelumnya. */
    val isFromCache: Boolean = false,
) {
    val isUnavailable: Boolean get() = !report.hasTable

    companion object {
        fun unavailable(semester: PresensiSemesterOption) =
            SemesterPresensi(semester, PresensiReport(emptyList(), null, null, null, null, hasTable = false))
    }
}

/** Hasil presensi terakhir beserta waktu pengambilannya (disimpan terenkripsi di SessionStore). */
@Serializable
data class PresensiSnapshot(val fetchedAtMs: Long, val semesters: List<SemesterPresensi>) {
    fun encode(): String = codec.encodeToString(this)

    companion object {
        /** Semester yang gagal diambil memakai data tersimpannya, bila ada. */
        fun mergeWithCache(fresh: List<SemesterPresensi>, cached: List<SemesterPresensi>): List<SemesterPresensi> {
            val old = cached.associateBy { it.semester.value }
            return fresh.map { entry ->
                if (!entry.isUnavailable) return@map entry
                old[entry.semester.value]?.takeUnless { it.isUnavailable }?.copy(isFromCache = true) ?: entry
            }
        }

        private val codec = Json { ignoreUnknownKeys = true }

        fun decode(raw: String?): PresensiSnapshot? =
            raw?.let { runCatching { codec.decodeFromString<PresensiSnapshot>(it) }.getOrNull() }
    }
}

/** Halaman `mahasiswa/presensi`: dropdown semester dan endpoint AJAX tombol Filter. */
data class PresensiPage(
    val semesters: List<PresensiSemesterOption>,
    val selectName: String,
    val ajaxUrl: String,
)

/** Sesi SiAkad (cookie hanya di memori) sudah tidak ada/berakhir: butuh password lagi. */
class SiakadLoginRequiredException : Exception("Sesi SiAkad berakhir. Masukkan password SiAkad untuk melihat presensi."), HasUserMessage

/**
 * Mengambil rekap presensi dari SiAkad (menu Akademik → Presensi). Halaman presensi awalnya kosong;
 * tombol Filter memanggil AJAX `POST mahasiswa/presensi/load_DataPresensiPerSemester/` dengan
 * `idThnSem`, jadi endpoint itu dipanggil sekali per semester di dropdown.
 */
class SiakadPresensiScraper(
    private val client: PolinemaHttpClient,
    private val baseUrl: String = SiakadScraper.SIAKAD_BASE_URL,
    /** URL halaman presensi yang tersimpan dari pengambilan sebelumnya (hemat satu request `/beranda`). */
    private val loadPageUrl: () -> String? = { null },
    private val savePageUrl: (String?) -> Unit = {},
    /** Berapa semester yang diambil bersamaan; dijaga kecil supaya SiAkad tidak terbebani. */
    private val parallelism: Int = DEFAULT_PARALLELISM,
) {
    @Volatile
    private var cachedPageUrl: String? = null

    private fun forgetPageUrl() {
        cachedPageUrl = null
        savePageUrl(null)
    }

    suspend fun fetchAll(): List<SemesterPresensi> = withContext(Dispatchers.Default) {
        val pageUrl = cachedPageUrl
            ?: loadPageUrl()?.takeIf { it.isSameSiakadOrigin() }?.also { cachedPageUrl = it }
            ?: resolvePresensiUrl().also {
                cachedPageUrl = it
                savePageUrl(it)
            }
        val pageRes = client.get(pageUrl, headers = mapOf("Referer" to "$baseUrl/beranda"))
        ensureLoggedIn(pageRes)
        val page = parsePresensiPage(pageRes.body, baseUrl)
        if (page.semesters.isEmpty()) {
            forgetPageUrl()
            throw IllegalStateException("Daftar semester presensi tidak ditemukan di SiAkad. Coba muat ulang.")
        }
        // Endpoint AJAX dipanggil sekali per semester: jalankan bersamaan (dibatasi [parallelism]),
        // urutan hasil tetap mengikuti dropdown sebelum diurutkan.
        val permits = Semaphore(parallelism.coerceAtLeast(1))
        var firstError: Exception? = null
        val results = coroutineScope {
            page.semesters.map { option ->
                async {
                    try {
                        permits.withPermit { fetchSemester(page, pageRes, option) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SiakadLoginRequiredException) {
                        throw e
                    } catch (e: Exception) {
                        // Satu semester gagal tidak membuang semester lain.
                        firstError = e
                        SemesterPresensi.unavailable(option)
                    }
                }
            }.awaitAll()
        }
        if (results.all { it.isUnavailable }) firstError?.let { throw it }
        sortNewestFirst(results)
    }

    private suspend fun fetchSemester(
        page: PresensiPage,
        pageRes: HttpResponseData,
        option: PresensiSemesterOption,
    ): SemesterPresensi {
        val res = client.postForm(
            url = page.ajaxUrl,
            fields = listOf(page.selectName to option.value),
            headers = mapOf(
                "Referer" to pageRes.finalUrl,
                "Origin" to baseUrl,
                "X-Requested-With" to "XMLHttpRequest",
                "Accept" to "text/html, */*; q=0.01",
            ),
        )
        // Error server sering berupa halaman pendek yang mirip stub tanpa sesi: jangan minta password karenanya.
        if (!res.isSuccessful && res.code != 401 && res.code != 403) error("SiAkad membalas HTTP ${res.code} saat memuat presensi.")
        ensureLoggedIn(res)
        return SemesterPresensi(option, parsePresensiTable(res.body))
    }

    private suspend fun resolvePresensiUrl(): String {
        val res = client.get("$baseUrl/beranda")
        ensureLoggedIn(res)
        return findPresensiLink(res.body, res.finalUrl) ?: "$baseUrl/mahasiswa/presensi/index/gm/akademik"
    }

    private fun ensureLoggedIn(res: HttpResponseData) {
        if (isLoginPage(res)) {
            forgetPageUrl()
            throw SiakadLoginRequiredException()
        }
        if (!res.isSuccessful) {
            // URL tersimpan bisa jadi sudah tidak berlaku: cari ulang dari beranda di percobaan berikutnya.
            forgetPageUrl()
            throw IllegalStateException("SiAkad membalas HTTP ${res.code} saat memuat presensi.")
        }
    }

    fun reset() {
        forgetPageUrl()
    }

    /** URL tersimpan hanya dipakai bila masih di host SiAkad yang sama (cookie sesi tidak bocor). */
    private fun String.isSameSiakadOrigin(): Boolean {
        val saved = toHttpUrlOrNull() ?: return false
        val base = baseUrl.toHttpUrlOrNull() ?: return false
        return saved.scheme == base.scheme && saved.host == base.host && saved.port == base.port
    }

    companion object {
        const val DEFAULT_PARALLELISM = 3
        private val WS = Regex("""\s+""")
        private val YEAR_PAIR = Regex("""(\d{4})\s*/\s*\d{4}""")
        private val AJAX_PATH = Regex("""["']([^"']*load_DataPresensiPerSemester[^"']*)["']""")

        private fun Element.clean(): String = text().replace('\u00A0', ' ').replace(WS, " ").trim()

        fun isLoginPage(res: HttpResponseData): Boolean {
            val path = res.finalUrl.toHttpUrlOrNull()?.encodedPath.orEmpty()
            if (path.contains("login", ignoreCase = true)) return true
            val doc = Jsoup.parse(res.body)
            if (doc.selectFirst("input[name=password]") != null) return true
            // Tanpa sesi, SiAkad membalas stub kecil (redirect JS) tanpa menu, tabel, maupun form.
            // Respon AJAX tabel presensi selalu memuat <table>, jadi tidak ikut terdeteksi.
            return res.body.length < 2_000 && doc.select("a[href], table, select, form").isEmpty()
        }

        fun findPresensiLink(html: String, pageUrl: String): String? {
            val doc = Jsoup.parse(html, pageUrl)
            val links = doc.select("a[href]")
            val match = links.firstOrNull { it.clean().equals("Presensi", ignoreCase = true) }
                ?: links.firstOrNull {
                    val t = it.clean().lowercase(Locale.ROOT)
                    t.contains("presensi") && !t.contains("dosen")
                }
            val href = match?.absUrl("href")?.takeIf { it.isNotBlank() } ?: return null
            val host = href.toHttpUrlOrNull()?.host ?: return null
            val pageHost = pageUrl.toHttpUrlOrNull()?.host
            return href.takeIf { host.equals("siakad.polinema.ac.id", ignoreCase = true) || host == pageHost }
        }

        /** [baseUrl] = `base_url` SiAkad, dipakai untuk menyusun URL AJAX seperti skrip halaman. */
        fun parsePresensiPage(html: String, baseUrl: String): PresensiPage {
            val doc = Jsoup.parse(html)
            val select = doc.selectFirst("select#idThnSem")
                ?: doc.select("select").firstOrNull { s -> s.select("option").any { YEAR_PAIR.containsMatchIn(it.clean()) } }
            val options = select?.select("option").orEmpty()
                .map { o -> PresensiSemesterOption(o.attr("value").trim(), o.clean()) }
                .filter { it.value.isNotBlank() && it.label.isNotBlank() }
            val selectName = select?.attr("name")?.ifBlank { select.id() }?.ifBlank { null } ?: "idThnSem"

            val root = baseUrl.trimEnd('/')
            val ajaxPath = doc.select("script").asSequence()
                .mapNotNull { AJAX_PATH.find(it.data())?.groupValues?.get(1) }
                .firstOrNull { it.contains("presensi", ignoreCase = true) }
                ?: "mahasiswa/presensi/load_DataPresensiPerSemester/"
            val ajaxUrl = when {
                ajaxPath.startsWith("http") -> ajaxPath
                else -> "$root/${ajaxPath.trimStart('/')}"
            }
            return PresensiPage(options, selectName, ajaxUrl)
        }

        fun parsePresensiTable(html: String): PresensiReport {
            val doc = Jsoup.parse(html)
            val table = doc.select("table").firstOrNull { t ->
                val head = t.select("th").joinToString(" ") { it.clean().lowercase(Locale.ROOT) }
                head.contains("mata kuliah") && (head.contains("alpha") || head.contains("sakit"))
            }
            val records = mutableListOf<PresensiRecord>()
            var totalAlpha: String? = null
            var totalIjin: String? = null
            var totalSakit: String? = null
            var totalAis: String? = null

            if (table != null) {
                val headerCells = table.select("tr").firstOrNull { tr -> tr.select("th").isNotEmpty() }
                    ?.select("th, td")?.map { it.clean().lowercase(Locale.ROOT) }.orEmpty()
                fun idx(vararg keys: String, fallback: Int): Int =
                    headerCells.indexOfFirst { h -> keys.any { h.contains(it) } }.takeIf { it >= 0 } ?: fallback
                val iCourse = idx("mata kuliah", "matakuliah", fallback = 1)
                val iMeeting = idx("pertemuan", "minggu", fallback = 2)
                val iDate = idx("tanggal", fallback = 3)
                val iAlpha = idx("alpha", "alpa", fallback = 4)
                val iIjin = idx("ijin", "izin", fallback = 5)
                val iSakit = idx("sakit", fallback = 6)

                for (tr in table.select("tr")) {
                    val cells = tr.select("td").map { it.clean() }
                    if (cells.isEmpty()) continue
                    val label = cells.firstOrNull { it.isNotBlank() }?.lowercase(Locale.ROOT).orEmpty()
                    fun after(prefix: String) = cells.dropWhile { !it.lowercase(Locale.ROOT).startsWith(prefix) }.drop(1)
                    when {
                        label.startsWith("jumlah") -> {
                            val nums = after("jumlah")
                            totalAlpha = nums.getOrNull(0)
                            totalIjin = nums.getOrNull(1)
                            totalSakit = nums.getOrNull(2)
                        }
                        label.startsWith("total") -> totalAis = after("total").firstOrNull { it.isNotBlank() }
                        cells.size > maxOf(iCourse, iSakit) && cells[iCourse].isNotBlank() -> records += PresensiRecord(
                            courseName = cells[iCourse],
                            meeting = cells.getOrElse(iMeeting) { "" },
                            date = cells.getOrElse(iDate) { "" },
                            alpha = cells.getOrElse(iAlpha) { "" },
                            ijin = cells.getOrElse(iIjin) { "" },
                            sakit = cells.getOrElse(iSakit) { "" },
                        )
                    }
                }
            }
            return PresensiReport(records, totalAlpha, totalIjin, totalSakit, totalAis, hasTable = table != null)
        }

        /** "2026/2027 Ganjil" di atas "2025/2026 Genap" di atas "2025/2026 Ganjil". */
        fun sortNewestFirst(list: List<SemesterPresensi>): List<SemesterPresensi> {
            fun key(label: String): Int {
                val year = YEAR_PAIR.find(label)?.groupValues?.get(1)?.toIntOrNull() ?: return -1
                return year * 2 + if (label.contains("genap", ignoreCase = true)) 1 else 0
            }
            return list.withIndex()
                .sortedWith(compareByDescending<IndexedValue<SemesterPresensi>> { key(it.value.semester.label) }.thenBy { it.index })
                .map { it.value }
        }
    }
}

/**
 * Nilai presensi SiAkad berformat "jam:menit" (mis. "4:0"). Dijumlahkan dalam menit lalu
 * ditulis kembali dengan format yang sama.
 */
object PresensiDuration {
    fun toMinutes(value: String?): Int {
        if (value.isNullOrBlank()) return 0
        val parts = value.trim().split(':')
        val hours = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
        val minutes = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        return hours * 60 + minutes
    }

    fun format(totalMinutes: Int): String = "${totalMinutes / 60}:${totalMinutes % 60}"

    fun sum(values: List<String?>): String = format(values.sumOf { toMinutes(it) })
}
