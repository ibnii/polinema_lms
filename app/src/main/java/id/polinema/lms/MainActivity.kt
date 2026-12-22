package id.polinema.lms

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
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
        // Setelah layar diputar intent-nya masih sama: jangan buka lagi tugas yang sudah ditutup.
        if (savedInstanceState == null) openLink(intent) else deepLinkAssignCmid = savedInstanceState.getString(STATE_PENDING_CMID)

        val app = application as PolinemaLmsApp
        val container = app.container

        setContent {
            val themeMode by container.themeStore.mode.collectAsState()
            val sessionReady by container.sessionReady.collectAsState()
            PolinemaLmsTheme(themeMode = themeMode) {
                // Latar jendela sudah berwarna sama, jadi jeda baca Keystore tidak terlihat berkedip.
                if (sessionReady) PolinemaNavHost(
                    container = container,
                    appContext = applicationContext,
                    deepLinkAssignCmid = deepLinkAssignCmid,
                    onDeepLinkConsumed = { deepLinkAssignCmid = null },
                    openUpdate = deepLinkUpdate,
                    onUpdateLinkConsumed = { deepLinkUpdate = false },
                )
            }
        }
    }

    /** Tautan yang belum sempat dibuka (mis. masih di layar masuk) bertahan saat layar diputar. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING_CMID, deepLinkAssignCmid)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    private fun openLink(intent: Intent?) {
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

    private companion object {
        const val STATE_PENDING_CMID = "pending_assign_cmid"
    }
}
