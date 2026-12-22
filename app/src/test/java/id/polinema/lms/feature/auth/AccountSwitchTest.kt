package id.polinema.lms.feature.auth

import android.app.Application
import id.polinema.lms.FakeCampus
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sesi hilang tanpa logout (mis. kunci Keystore rusak), lalu seseorang masuk lagi. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AccountSwitchTest {
    private lateinit var campus: FakeCampus

    @Before
    fun setUp() {
        campus = FakeCampus()
        campus.respond = { method, path, _ ->
            when {
                method == "POST" && path == "/login" -> MockResponse().setBody("""{"output":"ok"}""")
                path == "/beranda" -> MockResponse().setBody("<table><tr><th>Nama Lengkap</th><td>Siti</td></tr></table>")
                else -> MockResponse().setBody("ok")
            }
        }
        runBlocking {
            campus.container.prepareSession() // akun "1" sedang masuk
            campus.container.database.taskDao().insertAll(
                listOf(TaskEntity("4", "1", "MK", "P", "T", "-", null, TaskStatus.SUBMITTED, null, "u", false, true, 1L, 1L)),
            )
        }
        campus.store.clear()
    }

    @After
    fun tearDown() = campus.close()

    private fun logInAs(nim: String): Int {
        val vm = LoginViewModel(campus.container)
        vm.updateNim(nim)
        vm.updatePassword("x")
        vm.submitLogin()
        campus.await("masuk") { vm.state.value.loginSuccess }
        return runBlocking { campus.container.database.taskDao().getAllOnce().size }
    }

    @Test
    fun anotherAccountDoesNotInheritTheData() = assertEquals(0, logInAs("2"))

    @Test
    fun theSameAccountKeepsItsData() = assertEquals(1, logInAs("1"))
}
