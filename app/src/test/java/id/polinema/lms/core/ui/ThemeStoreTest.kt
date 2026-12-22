package id.polinema.lms.core.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.ui.theme.ThemeStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ThemeStoreTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun freshInstallFollowsTheSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeStore(app, { error("tidak perlu dibaca") }, { true }).mode.value)
    }

    @Test
    fun existingUserKeepsTheirThemeAndTheOldStoreIsReadOnce() {
        assertEquals(ThemeMode.LIGHT, ThemeStore(app, { ThemeMode.LIGHT }, { false }).mode.value)
        val store = ThemeStore(app, { error("sudah dipindahkan") }, { false })
        assertEquals(ThemeMode.LIGHT, store.mode.value)
        store.set(ThemeMode.GITHUB_DARK)
        assertEquals(ThemeMode.GITHUB_DARK, store.mode.value)
        assertEquals(ThemeMode.GITHUB_DARK, ThemeStore(app, { ThemeMode.LIGHT }, { false }).mode.value)
    }
}
