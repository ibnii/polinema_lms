package id.polinema.lms

import android.app.Application
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import id.polinema.lms.core.database.AppDatabase
import id.polinema.lms.core.model.UserProfile
import id.polinema.lms.core.security.InMemorySessionStore
import id.polinema.lms.core.security.SessionCredentials
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.robolectric.Shadows.shadowOf
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

/** Server kampus tiruan + [AppContainer] asli, untuk menguji ViewModel sampai ke jaringan dan Room. */
class FakeCampus : AutoCloseable {
    val app: Application = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()

    /** "METHOD path body" setiap permintaan, sudah di-decode. */
    val requests = CopyOnWriteArrayList<String>()
    var respond: (method: String, path: String, body: String) -> MockResponse = { _, _, _ -> MockResponse().setResponseCode(404) }

    val store = InMemorySessionStore()
    val container: AppContainer

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = URLDecoder.decode(request.body.readUtf8().replace("%(?![0-9a-fA-F]{2})".toRegex(), "%25"), "UTF-8")
                requests += "${request.method} ${request.path} $body"
                return respond(request.method.orEmpty(), request.path.orEmpty(), body)
            }
        }
        server.start()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().build())
        val base = server.url("/").toString()
        container = AppContainer(
            appContext = app,
            endpoints = Endpoints(base.trimEnd('/'), "${base}spada/", base, setOf(server.hostName, "localhost", "127.0.0.1")),
            openDatabase = { Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build() },
            openSessionStore = { store },
        )
        logIn()
    }

    fun logIn() = store.save(SessionCredentials(UserProfile("1", "a@b.c", "BUDI", "TI", "TI 2G"), "S=1", "M=2", 1L))

    /** Tunggu [condition] sambil menjalankan main looper (viewModelScope memakainya). */
    fun await(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + AWAIT_NANOS
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.nanoTime() < deadline) { "Tidak terjadi: $what. Permintaan: $requests" }
            Thread.sleep(5)
        }
    }

    /** Beri waktu pekerjaan yang terlambat untuk selesai; dipakai saat membuktikan sesuatu TIDAK terjadi. */
    fun settle(millis: Long = 400) {
        val until = System.nanoTime() + millis * 1_000_000
        while (System.nanoTime() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
    }

    /**
     * Hentikan semua pekerjaan ViewModel dan tunggu selesai sebelum database ditutup. Tanpa ini,
     * pekerjaan yang tertinggal gagal di latar dan error-nya menimpa test lain secara acak.
     */
    override fun close() {
        val stopped = CoroutineScope(Dispatchers.Default).launch { container.sessionScope.cancelAndJoinAll() }
        await("pekerjaan sesi berhenti") { stopped.isCompleted }
        server.shutdown()
        container.database.close()
    }

    private companion object {
        /** Longgar karena mesin CI bisa jauh lebih lambat; test yang benar tidak pernah menunggu selama ini. */
        const val AWAIT_NANOS = 30_000_000_000L
    }
}
