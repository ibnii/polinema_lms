package id.polinema.lms.core.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.theme.PolinemaTheme

/** Pesan sinkronisasi gagal dengan tombol coba lagi. */
@Composable
fun SyncErrorCard(message: String, onRetry: () -> Unit) {
    val colors = PolinemaTheme.colors
    WarmCard(modifier = Modifier.fillMaxWidth(), color = colors.dangerBg, contentPadding = Dp4(16.dp, 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.dangerFg,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            TextButton(onClick = onRetry, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text("Coba lagi", style = MaterialTheme.typography.labelLarge, color = colors.dangerFg)
            }
        }
    }
}
