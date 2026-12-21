package id.polinema.lms.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.update.ReleaseInfo

/** Pop up saat aplikasi dibuka dan ada rilis yang lebih baru dari versi terpasang. */
@Composable
fun UpdatePromptDialog(
    release: ReleaseInfo,
    installedVersion: String,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()
    val highlights = releaseHighlights(release.notes)

    AlertDialog(
        onDismissRequest = onLater,
        title = { Text("Versi ${release.versionName} tersedia") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    "Kamu memakai versi $installedVersion. Perbarui untuk mendapat perbaikan terbaru.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                )
                if (highlights.isNotBlank()) {
                    Text(
                        highlights,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                haptics.confirm()
                onUpdate()
            }) { Text("Perbarui") }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text("Nanti") }
        },
    )
}

/** Beberapa poin pertama catatan rilis (judul "Yang baru" dibuang). */
internal fun releaseHighlights(notes: String, maxLines: Int = 6): String {
    val lines = notes.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.equals("Yang baru", ignoreCase = true) }
    val shown = lines.take(maxLines)
    val more = lines.size - shown.size
    return (shown + listOfNotNull(if (more > 0) "dan $more perubahan lain" else null)).joinToString("\n")
}
