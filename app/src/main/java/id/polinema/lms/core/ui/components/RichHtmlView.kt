package id.polinema.lms.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.viewer.AuthenticatedImageLoader
import id.polinema.lms.core.viewer.HtmlBlock
import id.polinema.lms.core.viewer.HtmlBlockParser
import id.polinema.lms.core.viewer.InlineSpan

/**
 * Render HTML Moodle (instruksi tugas, `mod/page`, umpan balik) secara native: judul, daftar,
 * tabel dengan scroll horizontal, blok kode jobsheet monospace, kutipan, dan gambar inline
 * terautentikasi. Tautan diteruskan ke [onOpenLink].
 */
@Composable
fun RichHtmlView(
    html: String,
    modifier: Modifier = Modifier,
    imageLoader: AuthenticatedImageLoader? = null,
    onOpenLink: (String) -> Unit = {},
) {
    val blocks = remember(html) { HtmlBlockParser.parse(html) }
    val colors = PolinemaTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (block in blocks) {
            when (block) {
                is HtmlBlock.Paragraph -> Text(
                    text = annotated(block.spans, colors.primaryBlue, onOpenLink),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                )
                is HtmlBlock.Heading -> Text(
                    text = annotated(block.spans, colors.primaryBlue, onOpenLink),
                    style = when (block.level) {
                        1, 2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                )
                is HtmlBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEachIndexed { i, item ->
                        Row {
                            Text(
                                text = if (block.ordered) "${i + 1}." else "•",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.width(24.dp),
                            )
                            Text(
                                text = annotated(item, colors.primaryBlue, onOpenLink),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                            )
                        }
                    }
                }
                is HtmlBlock.Code -> Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.surfaceSubtle,
                    border = BorderStroke(1.dp, colors.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = block.text,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        softWrap = false,
                        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp),
                    )
                }
                is HtmlBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(colors.primaryBlue))
                    Text(
                        text = annotated(block.spans, colors.primaryBlue, onOpenLink),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                is HtmlBlock.Table -> DataGrid(
                    rows = block.rows,
                    hasHeader = block.hasHeader,
                    modifier = Modifier.fillMaxWidth(),
                )
                is HtmlBlock.Image -> InlineImage(block, imageLoader, onOpenLink)
            }
        }
    }
}

@Composable
private fun InlineImage(block: HtmlBlock.Image, loader: AuthenticatedImageLoader?, onOpenLink: (String) -> Unit) {
    val colors = PolinemaTheme.colors
    var bitmap by remember(block.url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(block.url) { mutableStateOf(false) }
    LaunchedEffect(block.url, loader) {
        if (loader == null || !loader.isAllowed(block.url)) {
            failed = true
            return@LaunchedEffect
        }
        bitmap = runCatching { loader.load(block.url) }.getOrNull()
        failed = bitmap == null
    }
    val bmp = bitmap
    when {
        bmp != null -> Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = block.alt.ifBlank { null },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
        )
        failed -> Text(
            text = buildAnnotatedString {
                withLink(LinkAnnotation.Clickable("img") { onOpenLink(block.url) }) {
                    append("[Gambar: ${block.alt.ifBlank { "buka di browser" }}]")
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.primaryBlue,
        )
        else -> Box(
            Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceSubtle),
        )
    }
}

/** Tabel/grid dengan scroll horizontal, dipakai untuk tabel HTML dan pratinjau spreadsheet. */
@Composable
fun DataGrid(
    rows: List<List<String>>,
    hasHeader: Boolean,
    modifier: Modifier = Modifier,
    columnLabels: List<String>? = null,
    rowLabels: Boolean = false,
) {
    val colors = PolinemaTheme.colors
    val scroll = rememberScrollState()
    Box(modifier = modifier.horizontalScroll(scroll).border(1.dp, colors.hairline, RoundedCornerShape(6.dp))) {
        Column {
            if (columnLabels != null) {
                Row(Modifier.background(colors.surfaceSubtle)) {
                    if (rowLabels) GridCell("", header = true)
                    columnLabels.forEach { GridCell(it, header = true) }
                }
            }
            rows.forEachIndexed { r, row ->
                val header = hasHeader && r == 0
                Row(Modifier.background(if (header) colors.surfaceSubtle else colors.surfaceCard)) {
                    if (rowLabels) GridCell("${r + 1}", header = true)
                    row.forEach { GridCell(it, header = header) }
                }
            }
        }
    }
}

@Composable
private fun GridCell(text: String, header: Boolean) {
    val colors = PolinemaTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        color = colors.textPrimary,
        maxLines = 4,
        modifier = Modifier
            .widthIn(min = 56.dp, max = 220.dp)
            .border(0.5.dp, colors.hairline)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

private fun annotated(spans: List<InlineSpan>, linkColor: androidx.compose.ui.graphics.Color, onOpenLink: (String) -> Unit): AnnotatedString =
    buildAnnotatedString {
        for (s in spans) {
            val style = SpanStyle(
                fontWeight = if (s.bold) FontWeight.SemiBold else null,
                fontStyle = if (s.italic) FontStyle.Italic else null,
                fontFamily = if (s.code) FontFamily.Monospace else null,
            )
            val link = s.link
            if (link != null) {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = link,
                        styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                    ) { onOpenLink(link) },
                ) { withStyle(style) { append(s.text) } }
            } else {
                withStyle(style) { append(s.text) }
            }
        }
    }
