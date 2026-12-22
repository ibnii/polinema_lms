package id.polinema.lms.feature.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.network.UserErrors
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.viewer.BitmapDecoder
import id.polinema.lms.core.viewer.FileViewerKind
import id.polinema.lms.core.viewer.WorkbookData
import id.polinema.lms.core.viewer.XlsxReader
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
    data class Failed(val message: String) : Loadable<Nothing>
}

/** Viewer in-app untuk berkas materi/lampiran: PDF, spreadsheet `.xlsx`, dan gambar. */
@Composable
fun FileViewerScreen(
    path: String,
    displayName: String,
    onBack: () -> Unit,
) {
    val colors = PolinemaTheme.colors
    val context = LocalContext.current
    val file = remember(path) { File(path) }
    val kind = remember(path, displayName) { FileViewerKind.detect(file, displayName) }

    Column(modifier = Modifier.fillMaxSize().background(colors.ground)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
            }
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { openExternally(context, file, chooserTitle = "Buka dengan") }) {
                Icon(Icons.Outlined.OpenInNew, contentDescription = "Buka dengan aplikasi lain")
            }
        }

        if (!file.exists()) {
            Message("Berkas tidak ditemukan di cache. Silakan unduh ulang.")
            return@Column
        }
        when (kind) {
            FileViewerKind.PDF -> PdfViewer(file)
            FileViewerKind.SPREADSHEET -> SpreadsheetViewer(file)
            FileViewerKind.IMAGE -> ImageViewer(file)
            FileViewerKind.OTHER -> Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Pratinjau belum tersedia untuk jenis berkas ini.", color = colors.textSecondary)
                OutlinedButton(onClick = { openExternally(context, file, chooserTitle = "Buka dengan") }) { Text("Buka dengan aplikasi lain") }
            }
        }
    }
}

@Composable
internal fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = PolinemaTheme.colors.textSecondary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun LoadingBox() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = PolinemaTheme.colors.primaryBlue)
    }
}

// --------------------------------------------------------------------------------- Spreadsheet

@Composable
private fun SpreadsheetViewer(file: File) {
    val colors = PolinemaTheme.colors
    val state by produceState<Loadable<WorkbookData>>(Loadable.Loading, file) {
        value = withContext(Dispatchers.IO) {
            runCatching { XlsxReader().read(file) }
                .fold({ Loadable.Ready(it) }, { Loadable.Failed(UserErrors.message(it, "Spreadsheet tidak dapat dibaca.")) })
        }
    }
    when (val s = state) {
        Loadable.Loading -> LoadingBox()
        is Loadable.Failed -> Message(s.message)
        is Loadable.Ready -> {
            val sheets = s.value.sheets
            if (sheets.isEmpty()) {
                Message("Spreadsheet kosong.")
                return
            }
            var selected by remember { mutableIntStateOf(0) }
            Column(Modifier.fillMaxSize()) {
                if (sheets.size > 1) {
                    PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp) {
                        sheets.forEachIndexed { i, sheet ->
                            Tab(selected = i == selected, onClick = { selected = i }, text = { Text(sheet.name) })
                        }
                    }
                }
                val sheet = sheets[selected.coerceIn(0, sheets.lastIndex)]
                if (sheet.truncated) {
                    Text(
                        text = "Pratinjau dibatasi 1.000 baris × 50 kolom. Buka dengan aplikasi lain untuk data lengkap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.draftAmberFg,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                if (sheet.rows.isEmpty()) {
                    Message("Sheet \"${sheet.name}\" kosong.")
                } else {
                    SheetGrid(sheet.rows)
                }
            }
        }
    }
}

@Composable
private fun SheetGrid(rows: List<List<String>>) {
    val colors = PolinemaTheme.colors
    val width = rows.maxOf { it.size }
    // Satu ScrollState dibagi semua baris: kolom tetap sejajar saat digeser horizontal.
    val hScroll = rememberScrollState()
    val cellWidth = 120.dp
    val rowHeaderWidth = 48.dp
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.background(colors.surfaceSubtle)) {
                SheetCell("", rowHeaderWidth, header = true)
                Row(Modifier.horizontalScroll(hScroll)) {
                    repeat(width) { SheetCell(XlsxReader.columnLabel(it), cellWidth, header = true) }
                }
            }
        }
        itemsIndexed(rows) { r, row ->
            Row(Modifier.background(colors.surfaceCard)) {
                SheetCell("${r + 1}", rowHeaderWidth, header = true)
                Row(Modifier.horizontalScroll(hScroll)) {
                    for (c in 0 until width) SheetCell(row.getOrElse(c) { "" }, cellWidth, header = false)
                }
            }
        }
    }
}

@Composable
private fun SheetCell(text: String, width: androidx.compose.ui.unit.Dp, header: Boolean) {
    val colors = PolinemaTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        color = if (header) colors.textSecondary else colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .background(if (header) colors.surfaceSubtle else colors.surfaceCard)
            .border(0.5.dp, colors.hairline)
            .padding(horizontal = 6.dp, vertical = 6.dp),
    )
}

// ------------------------------------------------------------------------------------- Image

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 6f

@Composable
private fun ImageViewer(file: File) {
    val colors = PolinemaTheme.colors
    val state by produceState<Loadable<Bitmap>>(Loadable.Loading, file) {
        val decoded = withContext(Dispatchers.IO) { BitmapDecoder.decode(file, maxWidth = 2_048) }
        value = decoded?.let { Loadable.Ready(it) } ?: Loadable.Failed("Gambar tidak bisa dibuka (mungkin rusak).")
    }
    val bmp = when (val current = state) {
        Loadable.Loading -> return LoadingBox()
        is Loadable.Failed -> return Message(current.message)
        is Loadable.Ready -> current.value
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
        offset = if (scale <= 1f) Offset.Zero else offset + panChange
    }
    Box(Modifier.fillMaxSize().transformable(transform), contentAlignment = Alignment.Center) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Gambar ${file.name}",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
        )
    }
}
