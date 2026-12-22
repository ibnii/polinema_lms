package id.polinema.lms.core.ui.components

import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.viewer.AuthenticatedImageLoader
import id.polinema.lms.core.viewer.HtmlBlock
import id.polinema.lms.core.viewer.HtmlBlockParser
import id.polinema.lms.core.viewer.InlineSpan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val ParsedHtmlCache = LruCache<String, List<HtmlBlock>>(64)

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
    // Parsing Jsoup tidak di main thread; hasilnya diingat supaya menggulir balik tidak berkedip.
    val blocks by produceState(ParsedHtmlCache.get(html).orEmpty(), html) {
        value = ParsedHtmlCache.get(html) ?: withContext(Dispatchers.Default) { HtmlBlockParser.parse(html) }.also { ParsedHtmlCache.put(html, it) }
    }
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
                        Row(Modifier.padding(start = 18.dp * block.levels[i])) {
                            Text(
                                text = block.markers[i],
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
        bitmap = try {
            loader.load(block.url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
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

/** Tabel HTML dengan scroll horizontal. Lebar kolom mengikuti isi terpanjangnya, sama di semua baris. */
@Composable
fun DataGrid(rows: List<List<String>>, hasHeader: Boolean, modifier: Modifier = Modifier) {
    val colors = PolinemaTheme.colors
    val columns = rows.maxOfOrNull { it.size } ?: return
    Box(modifier = modifier.horizontalScroll(rememberScrollState())) {
        Layout(
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, colors.hairline, RoundedCornerShape(6.dp)),
            content = {
                rows.forEachIndexed { r, row ->
                    repeat(columns) { c -> GridCell(row.getOrElse(c) { "" }, header = hasHeader && r == 0) }
                }
            },
        ) { cells, _ ->
            val widths = IntArray(columns) { c ->
                rows.indices.maxOf { r -> cells[r * columns + c].maxIntrinsicWidth(Constraints.Infinity) }
                    .coerceIn(MIN_CELL_WIDTH.roundToPx(), MAX_CELL_WIDTH.roundToPx())
            }
            val heights = IntArray(rows.size) { r -> (0 until columns).maxOf { c -> cells[r * columns + c].minIntrinsicHeight(widths[c]) } }
            val placed = cells.mapIndexed { i, cell -> cell.measure(Constraints.fixed(widths[i % columns], heights[i / columns])) }
            layout(widths.sum(), heights.sum()) {
                var y = 0
                for (r in rows.indices) {
                    var x = 0
                    for (c in 0 until columns) {
                        placed[r * columns + c].place(x, y)
                        x += widths[c]
                    }
                    y += heights[r]
                }
            }
        }
    }
}

private val MIN_CELL_WIDTH = 56.dp
private val MAX_CELL_WIDTH = 220.dp

@Composable
private fun GridCell(text: String, header: Boolean) {
    val colors = PolinemaTheme.colors
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
        color = colors.textPrimary,
        modifier = Modifier
            .background(if (header) colors.surfaceSubtle else colors.surfaceCard)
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
