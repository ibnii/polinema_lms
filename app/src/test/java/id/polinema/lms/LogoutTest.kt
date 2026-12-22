package id.polinema.lms

import android.app.Application
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.network.FileSource
import id.polinema.lms.feature.dashboard.DashboardViewModel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Poin 2, 61, 109: respons yang terlambat tidak boleh menulis data akun lama setelah logout. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LogoutTest {

    private lateinit var campus: FakeCampus

    @Before
    fun setUp() {
        campus = FakeCampus()
    }

    @After
    fun tearDown() = campus.close()

    @Test
    fun logoutDuringSyncLeavesNothingBehind() {
        val release = CountDownLatch(1)
        campus.respond = { _, path, _ ->
            when {
                "get_tree_ugas" in path -> {
                    release.await(5, TimeUnit.SECONDS)
                    MockResponse().setBody("""[{"id":"1","title":"MK","children":[{"title":"P1","children":[{"title":"<span idmodule='5' title='T' duedate='25 Desember 2030 23:59'></span>"}]}]}]""")
                }
                else -> MockResponse().setBody("<html></html>")
            }
        }
        val dao = campus.container.database.taskDao()
        runBlocking { dao.insertAll(listOf(TaskEntity("4", "1", "MK", "P", "T", "-", null, TaskStatus.PENDING, null, "u", false, true, 1L, 1L))) }
        val upload = File(File(campus.app.cacheDir, FileSource.DIR).apply { mkdirs() }, "x").apply { writeText("x") }
        DashboardViewModel(campus.container).refreshIfStale()
        campus.await("sinkron berjalan") { campus.requests.any { "get_tree_ugas" in it } }

        campus.container.logout()
        assertTrue(campus.container.isLoggingOut.value)
        campus.container.logout() // ketukan kedua tidak memulai apa pun
        campus.await("logout selesai") { campus.container.sessionGeneration.value == 1 }
        release.countDown()
        campus.settle()

        assertNull(campus.store.load())
        assertEquals(emptyList<TaskEntity>(), runBlocking { dao.getAllOnce() })
        assertNull(runBlocking { campus.container.database.syncMetaDao().getValue("last_sync_at") })
        assertFalse(upload.exists())
        assertFalse(campus.container.isLoggingOut.value)
        assertEquals(1, campus.container.sessionGeneration.value)
    }
}
