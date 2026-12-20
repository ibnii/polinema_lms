package id.polinema.lms.feature.settings

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.security.InMemorySessionStore
import id.polinema.lms.core.security.SessionCredentials
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SettingsViewModelTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun confirmLogoutClearsSessionStoreAndRoomTables() = runTest {
        val store = InMemorySessionStore().apply {
            save(SessionCredentials(UserProfile("2441", "a@b.c", "A", "TI", "TI 2G"), "S=1", "M=2", 1L))
        }
        db.taskDao().insertAll(
            listOf(
                TaskEntity(
                    "1", "10", "MK", "M1", "T1", "raw", null,
                    TaskStatus.PENDING, null, "url", false, false, 1L, 1L,
                ),
            ),
        )
        var workersCancelled = false
        val controller = SettingsController(
            sessionStore = store,
            database = db,
            cancelBackgroundWork = { workersCancelled = true },
        )

        controller.confirmLogout()

        assertNull(store.load())
        assertTrue(db.taskDao().getAllOnce().isEmpty())
        assertTrue(workersCancelled)
    }
}
