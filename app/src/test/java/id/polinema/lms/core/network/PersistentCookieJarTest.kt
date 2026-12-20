package id.polinema.lms.core.network

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentCookieJarTest {

    @Test
    fun clearCookiesVisibleToRemovesDomainWideCookiesLeakedFromSiakad() {
        val jar = PersistentCookieJar()
        val siakadUrl = "https://siakad.polinema.ac.id/beranda".toHttpUrl()
        val slcUrl = "https://slc.polinema.ac.id/spada/".toHttpUrl()
        jar.saveFromResponse(
            siakadUrl,
            listOf(
                Cookie.parse(siakadUrl, "siakad_sess=s1; path=/")!!,
                Cookie.parse(siakadUrl, "SESSIONSIAK=leak; domain=.polinema.ac.id; path=/")!!,
            ),
        )
        jar.seedHostCookie("slc.polinema.ac.id", "POLIMASPADA=stale")
        assertEquals(setOf("SESSIONSIAK", "POLIMASPADA"), jar.loadForRequest(slcUrl).map { it.name }.toSet())

        jar.clearCookiesVisibleTo("slc.polinema.ac.id")

        assertTrue(jar.loadForRequest(slcUrl).isEmpty())
        // Cookie host-only SiAkad tidak ikut terhapus.
        assertEquals(listOf("siakad_sess"), jar.loadForRequest(siakadUrl).map { it.name })
    }
}
