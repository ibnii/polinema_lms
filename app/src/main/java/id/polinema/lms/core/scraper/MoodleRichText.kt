package id.polinema.lms.core.scraper

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Konversi dua arah HTML Online Text Moodle ↔ teks bermarkup ringan yang nyaman diedit di HP.
 *
 * Sintaks (subset Markdown):
 * - `**tebal**`, `*miring*`, `[teks](https://tautan)`
 * - baris `- butir` → `<ul>`, baris `1. butir` → `<ol>`
 * - `## Judul` → `<h3>` (h1–h4 dipetakan ke 1–4 tanda `#`)
 * - baris kosong memisahkan paragraf, baris baru tunggal → `<br>`; spasi di awal baris dipertahankan
 * - blok di antara dua baris berisi tiga backtick → `<pre>`, isinya dikirim persis apa adanya
 *
 * Konten yang tak bisa direpresentasikan (tabel, gambar, dll.) dideteksi lewat [hasLossyContent];
 * pemanggil sebaiknya mengirim HTML asli bila teks tidak diubah (lihat [isUnchanged]).
 */
object MoodleRichText {

    private val LOSSY_TAGS = setOf("table", "img", "iframe", "video", "audio", "code", "span", "font", "blockquote")
    private const val FENCE = "```"
    private const val TAB_WIDTH = 4
    private val FENCE_LINE = Regex("""^\s*```\s*[\w+#-]*\s*$""")
    private val SAFE_LINK = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)

    fun hasLossyContent(html: String): Boolean {
        if (html.isBlank()) return false
        return Jsoup.parseBodyFragment(html).body().allElements.any { el ->
            el.tagName() in LOSSY_TAGS && el.parent()?.tagName() != "pre" && !(el.tagName() == "span" && el.attributes().isEmpty)
        }
    }

    fun isUnchanged(originalHtml: String, editedText: String): Boolean =
        normalize(htmlToEditable(originalHtml)) == normalize(editedText)

    private fun normalize(text: String) = trimBlankEdges(text).replace(Regex("""[ \t]+\n"""), "\n")

    /** Buang baris kosong di awal dan akhir, tetapi tidak indentasi baris pertama. */
    private fun trimBlankEdges(text: String) =
        text.replace("\r\n", "\n").replace(Regex("""^(?:[ \t]*\n)+"""), "").trimEnd()

    // ---------------------------------------------------------------- HTML → teks

    fun htmlToEditable(html: String): String {
        if (html.isBlank()) return ""
        val body = Jsoup.parseBodyFragment(html).body()
        // Spasi tak-putus dari indentasi (lihat [editableToHtml]) kembali jadi spasi biasa.
        return blocksToEditable(body).replace('\u00a0', ' ')
    }

    private fun blocksToEditable(body: Element): String {
        val blocks = mutableListOf<String>()
        val inline = StringBuilder()

        fun flushInline() {
            val text = inline.toString().trim('\n', ' ')
            if (text.isNotBlank()) blocks += text
            inline.setLength(0)
        }

        for (node in body.childNodes()) {
            when {
                node is Element && node.tagName() in setOf("p", "div") -> {
                    flushInline()
                    // div bisa berisi blok lain (paste dari Word / editor Atto).
                    if (node.children().any { it.tagName() in BLOCK_TAGS }) {
                        blocks += blocksToEditable(node).takeIf(String::isNotBlank) ?: continue
                    } else {
                        renderInline(node, inline)
                        flushInline()
                    }
                }
                node is Element && node.tagName() == "ul" -> {
                    flushInline()
                    blocks += node.children().filter { it.tagName() == "li" }
                        .joinToString("\n") { "- " + inlineOf(it) }
                }
                node is Element && node.tagName() == "ol" -> {
                    flushInline()
                    blocks += node.children().filter { it.tagName() == "li" }
                        .mapIndexed { i, li -> "${i + 1}. " + inlineOf(li) }
                        .joinToString("\n")
                }
                node is Element && node.tagName() == "pre" -> {
                    flushInline()
                    blocks += "$FENCE\n" + node.wholeText().trimEnd('\n') + "\n$FENCE"
                }
                node is Element && node.tagName().matches(Regex("h[1-6]")) -> {
                    flushInline()
                    val level = node.tagName().substring(1).toInt().coerceAtMost(4)
                    blocks += "#".repeat(level) + " " + inlineOf(node)
                }
                else -> renderInline(node, inline)
            }
        }
        flushInline()
        return blocks.joinToString("\n\n")
    }

    private val BLOCK_TAGS = setOf("p", "div", "ul", "ol", "h1", "h2", "h3", "h4", "h5", "h6", "table", "pre")

    private fun inlineOf(el: Element): String = StringBuilder().also { renderInline(el, it, root = true) }.toString().trim()

    private fun renderInline(node: Node, out: StringBuilder, root: Boolean = false) {
        when (node) {
            is TextNode -> out.append(node.wholeText.replace(Regex("""\s+"""), " "))
            is Element -> {
                val tag = node.tagName()
                if (root) {
                    node.childNodes().forEach { renderInline(it, out) }
                    return
                }
                when (tag) {
                    "br" -> out.append('\n')
                    "strong", "b" -> wrap(node, out, "**")
                    "em", "i" -> wrap(node, out, "*")
                    "a" -> {
                        val href = node.attr("href").trim()
                        val text = inlineOf(node).ifBlank { href }
                        if (SAFE_LINK.matches(href)) out.append("[").append(text).append("](").append(href).append(")") else out.append(text)
                    }
                    "ul", "ol" -> {
                        out.append('\n').append(htmlToEditable(node.outerHtml())).append('\n')
                    }
                    else -> node.childNodes().forEach { renderInline(it, out) }
                }
            }
        }
    }

    private fun wrap(el: Element, out: StringBuilder, marker: String) {
        val text = inlineOf(el)
        if (text.isBlank()) return
        // Spasi di tepi dipindah ke luar penanda agar markup tetap valid.
        val lead = if (text.first().isWhitespace()) " " else ""
        val trail = if (text.last().isWhitespace()) " " else ""
        out.append(lead).append(marker).append(text.trim()).append(marker).append(trail)
    }

    // ---------------------------------------------------------------- teks → HTML

    private val ORDERED_ITEM = Regex("""^\s*\d+[.)]\s+(.*)$""")
    private val UNORDERED_ITEM = Regex("""^\s*[-*•]\s+(.*)$""")
    private val HEADING = Regex("""^(#{1,4})\s+(.*)$""")

    fun editableToHtml(text: String): String {
        val normalized = trimBlankEdges(text)
        if (normalized.isBlank()) return ""
        val out = StringBuilder()
        val pending = mutableListOf<String>()
        val lines = normalized.split('\n')
        var i = 0
        while (i < lines.size) {
            if (!FENCE_LINE.matches(lines[i])) {
                pending += lines[i++]
                continue
            }
            appendParagraphs(pending.joinToString("\n"), out)
            pending.clear()
            // Blok yang lupa ditutup dianggap berlanjut sampai akhir teks.
            val end = (i + 1 until lines.size).firstOrNull { FENCE_LINE.matches(lines[it]) } ?: lines.size
            out.append("<pre>").append(Entities.escape(lines.subList(i + 1, end).joinToString("\n"))).append("</pre>")
            i = end + 1
        }
        appendParagraphs(pending.joinToString("\n"), out)
        return out.toString()
    }

    private fun appendParagraphs(text: String, out: StringBuilder) {
        val normalized = trimBlankEdges(text)
        if (normalized.isBlank()) return
        for (block in normalized.split(Regex("""\n\s*\n+"""))) {
            val lines = block.split('\n').filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            when {
                lines.all { UNORDERED_ITEM.matches(it) } ->
                    out.append("<ul>").append(lines.joinToString("") { "<li>" + inlineToHtml(UNORDERED_ITEM.find(it)!!.groupValues[1]) + "</li>" }).append("</ul>")
                lines.all { ORDERED_ITEM.matches(it) } ->
                    out.append("<ol>").append(lines.joinToString("") { "<li>" + inlineToHtml(ORDERED_ITEM.find(it)!!.groupValues[1]) + "</li>" }).append("</ol>")
                lines.size == 1 && HEADING.matches(lines[0]) -> {
                    val m = HEADING.find(lines[0])!!
                    val level = m.groupValues[1].length
                    out.append("<h$level>").append(inlineToHtml(m.groupValues[2])).append("</h$level>")
                }
                else -> out.append("<p>").append(lines.joinToString("<br>") { indentedLine(it) }).append("</p>")
            }
        }
    }

    private fun indentedLine(line: String): String {
        val indent = line.takeWhile { it == ' ' || it == '\t' }.sumOf { (if (it == '\t') TAB_WIDTH else 1) as Int }
        return "&nbsp;".repeat(indent) + inlineToHtml(line.trim())
    }

    private val LINK = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)""", RegexOption.IGNORE_CASE)

    /**
     * Penanda tebal tidak boleh menempel ke spasi di sisi dalam (`x ** 2 ** 3`), dan di tengah kata
     * hanya berlaku untuk satu kata tanpa angka (`a**2 + b**2` adalah pangkat, bukan huruf tebal).
     */
    private val BOLD = Regex(
        """(?<![\w*])\*\*(?![\s*])(.+?)(?<![\s*])\*\*(?!\*)|\*\*(\p{L}+)\*\*(?!\*)""",
    )
    private val ITALIC = Regex("""(?<![*\w])\*(?![\s*])(.+?)(?<![\s*])\*(?![*\w])""")

    private fun inlineToHtml(raw: String): String {
        // Tautan diproses sebelum escape agar URL tetap utuh, lalu bagian teksnya di-escape.
        val sb = StringBuilder()
        var last = 0
        for (m in LINK.findAll(raw)) {
            sb.append(formatEmphasis(Entities.escape(raw.substring(last, m.range.first))))
            val href = Entities.escape(m.groupValues[2])
            sb.append("<a href=\"").append(href).append("\">")
                .append(formatEmphasis(Entities.escape(m.groupValues[1])))
                .append("</a>")
            last = m.range.last + 1
        }
        sb.append(formatEmphasis(Entities.escape(raw.substring(last))))
        return sb.toString()
    }

    private fun formatEmphasis(escaped: String): String = escaped
        .replace(BOLD) { "<strong>${it.groupValues[1].ifEmpty { it.groupValues[2] }}</strong>" }
        .replace(ITALIC) { "<em>${it.groupValues[1]}</em>" }
}
