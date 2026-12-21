package id.polinema.lms.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.components.rememberHaptics
import id.polinema.lms.core.ui.theme.PolinemaTheme

/**
 * Penjelasan sebelum lembar "Save password" Google Password Manager (teksnya tidak bisa diubah),
 * supaya pengguna tahu kenapa password perlu disimpan dan siapa yang menyimpannya.
 */
@Composable
fun SavePasswordDialog(
    onContinue: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val haptics = rememberHaptics()

    AlertDialog(
        onDismissRequest = onContinue,
        title = { Text("Simpan password untuk Presensi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Point(
                    Icons.Outlined.EventAvailable,
                    "Simpan password di pop up Google berikutnya agar fitur Presensi bisa memperbarui data dari SiAkad tanpa mengetik password lagi.",
                )
                Point(
                    Icons.Outlined.Lock,
                    "Password disimpan oleh Google Password Manager di akunmu, bukan oleh aplikasi ini.",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                haptics.confirm()
                onContinue()
            }) { Text("Mengerti", color = colors.primaryBlue) }
        },
    )
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    val colors = PolinemaTheme.colors
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
    }
}
