package id.polinema.lms.core.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/** Cookie sesi kampus, hanya di memori. Yang menyimpannya ke HP adalah `SecureSessionStore`. */
class CampusCookieJar(
    private val allowedHosts: Set<String> = DEFAULT_ALLOWED_HOSTS,
) : CookieJar {

    private data class StoredCookie(
        val name: String,
        val value: String,
        val host: String,
        val domainWide: Boolean,
    )

    private val entries = ConcurrentHashMap<String, StoredCookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val host = url.host.lowercase()
        if (!isHostAllowed(host)) return

        for (cookie in cookies) {
            val key = "${cookie.domain.lowercase()}|${cookie.name}"
            val isExpired = cookie.persistent && cookie.expiresAt <= System.currentTimeMillis()
            if (isExpired || cookie.value.isEmpty() || cookie.value.equals("deleted", ignoreCase = true)) {
                entries.remove(key)
                continue
            }
            val domainWide = cookie.domain.equals("polinema.ac.id", ignoreCase = true)
            entries[key] = StoredCookie(
                name = cookie.name,
                value = cookie.value,
                host = cookie.domain.lowercase(),
                domainWide = domainWide,
            )
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val host = url.host.lowercase()
        if (!isHostAllowed(host)) return emptyList()

        val result = LinkedHashMap<String, Cookie>()
        for (item in entries.values) {
            val matches = if (item.domainWide) {
                host == item.host || host.endsWith(".${item.host}")
            } else {
                host == item.host
            }
            if (matches) {
                result[item.name] = Cookie.Builder()
                    .name(item.name)
                    .value(item.value)
                    .domain(host)
                    .path("/")
                    .build()
            }
        }
        return result.values.toList()
    }

    fun seedHostCookie(host: String, headerValue: String) {
        val normalizedHost = host.lowercase()
        if (!isHostAllowed(normalizedHost) || headerValue.isBlank()) return
        for (segment in headerValue.split(";")) {
            val trimmed = segment.trim()
            val idx = trimmed.indexOf('=')
            if (idx <= 0) continue
            val name = trimmed.substring(0, idx).trim()
            val value = trimmed.substring(idx + 1).trim()
            if (name.isNotBlank() && value.isNotBlank()) {
                entries["$normalizedHost|$name"] = StoredCookie(name, value, normalizedHost, domainWide = false)
            }
        }
    }

    fun seedCookies(spadaCookie: String, moodleSession: String) {
        seedHostCookie("slc.polinema.ac.id", spadaCookie)
        seedHostCookie("lmsslc.polinema.ac.id", moodleSession)
    }

    fun exportHeaderForHost(host: String, names: Set<String>? = null): String {
        val normalizedHost = host.lowercase()
        val pairs = entries.values
            .filter { item ->
                val hostMatch = item.host == normalizedHost ||
                    (item.domainWide && (normalizedHost == item.host || normalizedHost.endsWith(".${item.host}")))
                hostMatch && (names == null || names.contains(item.name))
            }
            .associate { it.name to it.value }
        return pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun clearHost(host: String) {
        val normalized = host.lowercase()
        entries.keys.removeIf { key ->
            val cookieHost = key.substringBefore('|')
            cookieHost == normalized
        }
    }

    /**
     * Hapus setiap cookie yang akan dikirim ke [host]: cookie host-only milik host tsb **dan**
     * cookie domain-wide (`Domain=polinema.ac.id`, mis. dari login SiAkad). [clearHost] saja tidak
     * cukup karena cookie domain-wide disimpan dengan kunci `polinema.ac.id`.
     */
    fun clearCookiesVisibleTo(host: String) {
        val normalized = host.lowercase()
        entries.entries.removeIf { (_, item) ->
            item.host == normalized ||
                (item.domainWide && (normalized == item.host || normalized.endsWith(".${item.host}")))
        }
    }

    fun clear() {
        entries.clear()
    }

    fun isAllowedHost(host: String): Boolean = isHostAllowed(host.lowercase())

    private fun isHostAllowed(host: String): Boolean {
        return allowedHosts.any { allowed ->
            val a = allowed.lowercase()
            host == a || host.endsWith(".$a")
        }
    }

    companion object {
        val DEFAULT_ALLOWED_HOSTS = setOf(
            "siakad.polinema.ac.id",
            "slc.polinema.ac.id",
            "lmsslc.polinema.ac.id",
        )
    }
}
