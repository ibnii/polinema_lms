package id.polinema.lms

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import id.polinema.lms.core.ui.theme.PolinemaLmsTheme
import id.polinema.lms.feature.navigation.PolinemaNavHost

class MainActivity : ComponentActivity() {

    private var deepLinkAssignCmid by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkAssignCmid = extractAssignCmid(intent)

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
                    onThemeChanged = { mode -> currentTheme = mode },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLinkAssignCmid = extractAssignCmid(intent)
    }

    private fun extractAssignCmid(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (data.scheme == "polinema" && data.host == "assign") {
            return data.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() }
        }
        return null
    }
}
