package id.polinema.lms.core.database

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import id.polinema.lms.core.model.TaskStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppDatabaseTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun upsertPreservesFirstSeenAtAndUpdatesVerification() = runTest {
        val initial = TaskEntity(
            cmid = "101",
            courseId = "10",
            courseTitle = "Pemrograman Mobile",
            meetingTitle = "Pertemuan 12",
            title = "Jobsheet 12",
            deadlineRaw = "20 Desember 2026 23:59",
            deadlineEpochMs = 1_797_785_940_000L,
            status = TaskStatus.PENDING,
            submissionInfo = null,
            url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=101",
            isWrongClass = false,
            verified = false,
            firstSeenAt = 5_000L,
            lastSyncedAt = 5_000L,
        )
        db.taskDao().mergeFromSpada(listOf(initial), isWrongClassFresh = { true })

        val reSynced = initial.copy(firstSeenAt = 9_999L, lastSyncedAt = 10_000L)
        db.taskDao().mergeFromSpada(listOf(reSynced), isWrongClassFresh = { true })
        db.taskDao().updateVerification("101", TaskStatus.DRAFT, "draft.pdf", isWrongClass = false, verified = true, verifiedAt = 7_000L)

        val stored = db.taskDao().getAllOnce().single()
        assertEquals(5_000L, stored.firstSeenAt)
        assertEquals(TaskStatus.DRAFT, stored.status)
        assertEquals("draft.pdf", stored.submissionInfo)
        assertTrue(stored.verified)
    }

    @Test
    fun ordersCoursesByTitleAndTracksSentNotificationKeys() = runTest {
        db.courseDao().upsertCourses(
            listOf(
                CourseEntity("10", "Mobile", "Mobile", "TI 2G", "blue", updatedAt = 1L, isPinned = true),
                CourseEntity("11", "Basis Data", "Basis Data", "TI 2G", "blue", updatedAt = 1L),
            ),
        )
        assertEquals(listOf("Basis Data", "Mobile"), db.courseDao().observeCourses().first().map { it.title })

        assertFalse(db.notificationLogDao().hasSent("new_101"))
        db.notificationLogDao().markSent(NotificationLogEntity("new_101", "101", "NEW_TASK", 100L))
        assertTrue(db.notificationLogDao().hasSent("new_101"))
    }

    /** Poin 63: buka database buatan tiap versi lama, jalankan migrasinya, dan pastikan isinya utuh. */
    @Test
    fun everyOldSchemaMigratesToTheCurrentVersion() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schemaDir = java.io.File("schemas/${AppDatabase::class.java.name}")
        val versions = schemaDir.listFiles().orEmpty().mapNotNull { it.nameWithoutExtension.toIntOrNull() }.sorted()
        assertEquals((1..versions.last()).toList(), versions)
        for (version in versions.dropLast(1)) {
            val name = "migrasi_$version.db"
            val schema = org.json.JSONObject(java.io.File(schemaDir, "$version.json").readText()).getJSONObject("database")
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
                old.execSQL(
                    "INSERT INTO tasks (cmid, courseTitle, meetingTitle, title, deadlineRaw, status, url, isWrongClass, verified, firstSeenAt, lastSyncedAt) " +
                        "VALUES ('7', 'MK', 'P1', 'Tugas lama', '-', 'DRAFT', 'u', 0, 1, 5, 6)",
                )
                old.version = version
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name).allowMainThreadQueries().build()
            val task = migrated.taskDao().getActiveOnce().single()
            assertEquals("versi $version", "Tugas lama", task.title)
            assertEquals(TaskStatus.DRAFT, task.status)
            assertEquals(5L, task.firstSeenAt)
            assertFalse(task.isArchived)
            migrated.close()
        }
    }
}
