package id.polinema.lms.core.database

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PageCacheTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun cacheIsIsolatedPerAccountAndIgnoresLateWrites() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        var nim: String? = "111"
        val first = PageCache(db.pageCacheDao()) { nim }
        first.put("grades", listOf("A"))
        assertEquals(listOf("A"), first.get<List<String>>("grades"))

        nim = "222"
        val second = PageCache(db.pageCacheDao()) { nim }
        assertNull(second.get<List<String>>("grades"))
        first.put("grades", listOf("B")) // respons akun lama datang terlambat
        assertNull(second.get<List<String>>("grades"))
        nim = "111"
        assertEquals(listOf("A"), first.get<List<String>>("grades"))

        db.clearAllTablesSafely()
        assertNull(first.get<List<String>>("grades"))
        db.close()
    }

    @Test
    fun unreadableEntryIsTreatedAsMissing() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        db.pageCacheDao().put(PageCacheEntity("111|grades", "{rusak", 1L))
        assertNull(PageCache(db.pageCacheDao()) { "111" }.get<List<String>>("grades"))
        db.close()
    }

    @Test
    fun upgradeFromVersion1KeepsExistingData() = runBlocking {
        val schema = Json.parseToJsonElement(
            File("schemas/id.polinema.lms.core.database.AppDatabase/1.json").readText(),
        ).jsonObject["database"]!!.jsonObject
        val file = context.getDatabasePath("polinema_lms.db").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            for (entity in schema["entities"]!!.jsonArray) {
                val table = entity.jsonObject["tableName"]!!.jsonPrimitive.content
                old.execSQL(entity.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            }
            schema["setupQueries"]!!.jsonArray.forEach { old.execSQL(it.jsonPrimitive.content) }
            old.execSQL("INSERT INTO sync_meta VALUES ('initial_tasks_seeded', 'true', 1)")
            old.version = 1
        }

        val db = AppDatabase.build(context)
        assertEquals("true", db.syncMetaDao().getValue("initial_tasks_seeded"))
        db.pageCacheDao().put(PageCacheEntity("k", "{}", 1L))
        assertEquals("{}", db.pageCacheDao().getJson("k"))
        db.close()
    }
}
