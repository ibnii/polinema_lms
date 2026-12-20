package id.polinema.lms

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.polinema.lms.core.scraper.MoodleUrlSecurity
import id.polinema.lms.core.ui.theme.PolinemaLmsTheme
import id.polinema.lms.feature.navigation.PolinemaNavHost

class MainActivity : ComponentActivity() {

    private var deepLinkAssignCmid by mutableStateOf<String?>(null)
    private var deepLinkUpdate by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkAssignCmid = extractAssignCmid(intent)
        deepLinkUpdate = isUpdateLink(intent)

        val app = application as PolinemaLmsApp
        val container = app.container
        var currentTheme by mutableStateOf(container.sessionStore.getThemeMode())

        setContent {
            PolinemaLmsTheme(themeMode = currentTheme) {
                PolinemaNavHost(
                    container = container,
                    appContext = applicationContext,
                    deepLinkAssignCmid = deepLinkAssignCmid,
                    onDeepLinkConsumed = { deepLinkAssignCmid = null },
                    openUpdate = deepLinkUpdate,
                    onUpdateLinkConsumed = { deepLinkUpdate = false },
                    onThemeChanged = { mode -> currentTheme = mode },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLinkAssignCmid = extractAssignCmid(intent)
        deepLinkUpdate = isUpdateLink(intent)
    }

    private fun isUpdateLink(intent: Intent?): Boolean =
        intent?.data?.let { it.scheme == "polinema" && it.host == "update" } == true

    private fun extractAssignCmid(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (data.scheme == "polinema" && data.host == "assign") {
            // Deep link bisa dipicu halaman web mana pun: hanya terima cmid numerik.
            return data.pathSegments.firstOrNull()?.takeIf(MoodleUrlSecurity::isValidMoodleId)
        }
        return null
    }
}
