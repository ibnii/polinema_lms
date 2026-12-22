package id.polinema.lms.core.viewer

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** Potongan teks inline dengan gaya sederhana. */
data class InlineSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
)

/** Model blok hasil parsing HTML Moodle (sudah disanitasi) untuk dirender native di Compose. */
sealed interface HtmlBlock {
    data class Paragraph(val spans: List<InlineSpan>) : HtmlBlock
    data class Heading(val level: Int, val spans: List<InlineSpan>) : HtmlBlock

    /** Daftar bertingkat yang diratakan: [levels] dan [markers] sejajar dengan [items]. */
    data class ListBlock(
        val ordered: Boolean,
        val items: List<List<InlineSpan>>,
        val levels: List<Int>,
        val markers: List<String>,
    ) : HtmlBlock

    data class Table(val rows: List<List<String>>, val hasHeader: Boolean) : HtmlBlock
    data class Code(val text: String) : HtmlBlock
    data class Image(val url: String, val alt: String) : HtmlBlock
    data class Quote(val spans: List<InlineSpan>) : HtmlBlock
}

object HtmlBlockParser {
    private const val MAX_TABLE_ROWS = 200
    private const val MAX_TABLE_COLS = 20

    fun parse(html: String): List<HtmlBlock> {
        if (html.isBlank()) return emptyList()
        val body = Jsoup.parseBodyFragment(html).body()
        val out = mutableListOf<HtmlBlock>()
        val pending = mutableListOf<InlineSpan>()
        walkBlocks(body, out, pending)
        flush(pending, out)
        return out
    }

    private fun flush(pending: MutableList<InlineSpan>, out: MutableList<HtmlBlock>) {
        val spans = normalizeSpans(pending)
        if (spans.isNotEmpty()) out += HtmlBlock.Paragraph(spans)
        pending.clear()
    }

    private fun walkBlocks(parent: Element, out: MutableList<HtmlBlock>, pending: MutableList<InlineSpan>) {
        for (node in parent.childNodes()) {
            if (node !is Element) {
                collectInline(node, pending, Style())
                continue
            }
            when (val tag = node.tagName()) {
                "p", "div", "section", "article" -> {
                    flush(pending, out)
                    if (node.children().any { it.tagName() in BLOCK_TAGS && !(it.tagName() == "img" && isThemeIcon(it.attr("src"))) }) {
                        walkBlocks(node, out, pending)
                        flush(pending, out)
                    } else {
                        val spans = inlineOf(node)
                        if (spans.isNotEmpty()) out += HtmlBlock.Paragraph(spans)
                    }
                }
                "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    flush(pending, out)
                    val spans = inlineOf(node)
                    if (spans.isNotEmpty()) out += HtmlBlock.Heading(tag.substring(1).toInt(), spans)
                }
                "ul", "ol" -> {
                    flush(pending, out)
                    ListCollector(tag == "ol", out).apply { collect(node, level = 0) }.flush()
                }
                "pre" -> {
                    flush(pending, out)
                    val text = node.wholeText().trimEnd().trimStart('\n')
                    if (text.isNotBlank()) out += HtmlBlock.Code(text)
                }
                "blockquote" -> {
                    flush(pending, out)
                    val spans = inlineOf(node)
                    if (spans.isNotEmpty()) out += HtmlBlock.Quote(spans)
                }
                "table" -> {
                    flush(pending, out)
                    parseTable(node)?.let { out += it }
                    contentImages(node).forEach { out += it }
                }
                "img" -> {
                    val src = node.attr("abs:src").ifBlank { node.attr("src") }
                    if (src.isNotBlank() && !isThemeIcon(src)) {
                        flush(pending, out)
                        out += HtmlBlock.Image(src, node.attr("alt"))
                    }
                }
                "br" -> pending += InlineSpan("\n")
                else -> {
                    // Gambar di dalam elemen inline (mis. <a><img></a>) dipisah jadi blok sendiri.
                    if (node.select("img").any { !isThemeIcon(it.attr("src")) } && tag != "a") {
                        walkBlocks(node, out, pending)
                    } else {
                        collectInline(node, pending, Style())
                    }
                }
            }
        }
    }

    /** Gambar di sel tabel atau butir daftar tidak bisa disisipkan di antara teks, jadi tampil setelahnya. */
    private fun contentImages(el: Element): List<HtmlBlock.Image> = el.select("img").mapNotNull { img ->
        val src = img.attr("abs:src").ifBlank { img.attr("src") }
        if (src.isBlank() || isThemeIcon(src)) null else HtmlBlock.Image(src, img.attr("alt"))
    }

    private class ListCollector(private val ordered: Boolean, private val out: MutableList<HtmlBlock>) {
        private val items = mutableListOf<List<InlineSpan>>()
        private val levels = mutableListOf<Int>()
        private val markers = mutableListOf<String>()

        fun collect(list: Element, level: Int) {
            var number = list.attr("start").toIntOrNull() ?: 1
            for (child in list.children()) {
                if (child.tagName() == "ul" || child.tagName() == "ol") {
                    collect(child, level + 1) // HTML editor lama menaruh sub-daftar di luar <li>
                    continue
                }
                if (child.tagName() != "li") continue
                val nested = child.children().filter { it.tagName() == "ul" || it.tagName() == "ol" }
                val own = child.clone().apply { select("> ul, > ol").remove() }
                val images = contentImages(own)
                own.select("img").filter { !isThemeIcon(it.attr("src")) }.forEach { it.remove() }
                val spans = inlineOf(own)
                if (spans.isNotEmpty()) {
                    items += spans
                    levels += level
                    markers += if (list.tagName() == "ol") "$number." else "•"
                }
                if (images.isNotEmpty()) {
                    flush()
                    out += images
                }
                number++
                nested.forEach { collect(it, level + 1) }
            }
        }

        fun flush() {
            if (items.isNotEmpty()) out += HtmlBlock.ListBlock(ordered, items.toList(), levels.toList(), markers.toList())
            items.clear()
            levels.clear()
            markers.clear()
        }
    }

    private fun parseTable(table: Element): HtmlBlock.Table? {
        val rows = table.select("tr").take(MAX_TABLE_ROWS).map { tr ->
            tr.select("th, td").take(MAX_TABLE_COLS).map { it.text().replace(Regex("""\s+"""), " ").trim() }
        }.filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return null
        val width = rows.maxOf { it.size }
        val padded = rows.map { it + List(width - it.size) { "" } }
        val hasHeader = table.selectFirst("tr")?.selectFirst("th") != null
        return HtmlBlock.Table(padded, hasHeader)
    }

    private data class Style(val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val link: String? = null)

    private fun inlineOf(el: Element): List<InlineSpan> {
        val spans = mutableListOf<InlineSpan>()
        el.childNodes().forEach { collectInline(it, spans, Style()) }
        return normalizeSpans(spans)
    }

    private fun collectInline(node: Node, out: MutableList<InlineSpan>, style: Style) {
        when (node) {
            is TextNode -> {
                val text = node.wholeText.replace(Regex("""\s+"""), " ")
                if (text.isNotEmpty()) out += InlineSpan(text, style.bold, style.italic, style.code, style.link)
            }
            is Element -> {
                val next = when (node.tagName()) {
                    "strong", "b" -> style.copy(bold = true)
                    "em", "i", "cite" -> style.copy(italic = true)
                    "code", "kbd", "samp" -> style.copy(code = true)
                    "a" -> style.copy(link = node.attr("abs:href").ifBlank { node.attr("href") }.takeIf { it.startsWith("http") })
                    else -> style
                }
                when (node.tagName()) {
                    "br" -> out += InlineSpan("\n")
                    "li", "p", "div" -> {
                        node.childNodes().forEach { collectInline(it, out, next) }
                        out += InlineSpan("\n")
                    }
                    "img" -> if (!isThemeIcon(node.attr("src"))) {
                        node.attr("alt").takeIf { it.isNotBlank() }?.let { out += InlineSpan("[$it]", italic = true) }
                    }
                    else -> node.childNodes().forEach { collectInline(it, out, next) }
                }
            }
        }
    }

    /** Gabungkan span bergaya sama, rapikan spasi di tepi baris. */
    private fun normalizeSpans(spans: List<InlineSpan>): List<InlineSpan> {
        val merged = mutableListOf<InlineSpan>()
        for (s in spans) {
            val last = merged.lastOrNull()
            if (last != null && last.copy(text = "") == s.copy(text = "")) {
                merged[merged.lastIndex] = last.copy(text = last.text + s.text)
            } else {
                merged += s
            }
        }
        if (merged.isEmpty()) return merged
        merged[0] = merged[0].copy(text = merged[0].text.trimStart(' ', '\n'))
        merged[merged.lastIndex] = merged.last().copy(text = merged.last().text.trimEnd(' ', '\n'))
        return merged.filter { it.text.isNotEmpty() }
            .map { it.copy(text = it.text.replace(Regex(""" *\n *"""), "\n")) }
            .takeIf { list -> list.any { it.text.isNotBlank() } }
            .orEmpty()
    }

    /** Ikon tipe berkas / tema Moodle (`theme/image.php`, `/pix/`) bukan konten, abaikan. */
    private fun isThemeIcon(src: String): Boolean =
        src.contains("theme/image.php") || src.contains("/pix/") || src.contains("/theme/")

    private val BLOCK_TAGS = setOf("p", "div", "ul", "ol", "pre", "table", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "img", "section", "article")
}
