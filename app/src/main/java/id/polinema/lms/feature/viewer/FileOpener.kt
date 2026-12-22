package id.polinema.lms.feature.viewer

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.core.viewer.FileViewerKind
import id.polinema.lms.core.viewer.ViewerTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Unduhan yang sedang berjalan. [progress] null bila server tidak menyebut ukuran berkasnya. */
data class DownloadState(val url: String, val name: String, val progress: Float? = null)

/**
 * Unduh materi atau lampiran lalu buka: PDF, `.xlsx`, dan gambar di aplikasi, sisanya di aplikasi lain.
 * Satu unduhan sekaligus; mengetuk berkas lain menggantikan yang sedang berjalan.
 */
class FileOpener(
    private val scope: CoroutineScope,
    private val download: suspend (cacheDir: File, url: String, title: String, onProgress: (Float?) -> Unit) -> Result<File>,
    private val onReady: (ViewerTarget) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val _state = MutableStateFlow<DownloadState?>(null)
    val state: StateFlow<DownloadState?> = _state.asStateFlow()

    private var job: Job? = null

    fun open(context: Context, name: String, url: String, mimeType: String? = null) {
        if (_state.value?.url == url) return
        job?.cancel()
        val appContext = context.applicationContext
        val current = DownloadState(url, name)
        _state.value = current
        job = scope.launch {
            try {
                val result = download(appContext.cacheDir, url, name) { progress ->
                    // Laporan dari unduhan yang sudah digantikan tidak boleh menimpa yang baru.
                    if (_state.value?.url == url) _state.value = current.copy(progress = progress)
                }
                result.onSuccess { file ->
                    if (FileViewerKind.detect(file, file.name, mimeType) != FileViewerKind.OTHER) {
                        onReady(ViewerTarget(file.path, file.name))
                    } else if (!openExternally(appContext, file)) {
                        onError("Tidak ada aplikasi untuk membuka ${file.name}.")
                    }
                }.onFailure { onError(UserErrors.message(it, "Gagal mengunduh berkas.")) }
            } finally {
                if (_state.value?.url == url) _state.value = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

/** @return false bila tidak ada aplikasi yang bisa membuka [file]. */
fun openExternally(context: Context, file: File, chooserTitle: String? = null): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, if (file.extension == "ics") "text/calendar" else context.contentResolver.getType(uri) ?: "*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val intent = if (chooserTitle == null) view else Intent.createChooser(view, chooserTitle)
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** Bilah unduhan dengan tombol batal. Meninggalkan layar ikut membatalkannya, memutar layar tidak. */
@Composable
fun DownloadBar(state: DownloadState?, onCancel: () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        onDispose { if (context.findActivity()?.isChangingConfigurations != true) onCancel() }
    }
    if (state == null) return
    val colors = PolinemaTheme.colors
    Column(Modifier.fillMaxWidth()) {
        val progress = state.progress
        if (progress == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.primaryBlue)
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = colors.primaryBlue)
        }
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Mengunduh ${state.name}" + progress?.let { " · ${(it * 100).toInt()}%" }.orEmpty(),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Batal", color = colors.primaryBlue) }
        }
    }
}

private tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
