package id.polinema.lms.core.viewer

import id.polinema.lms.core.network.HasUserMessage
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser

data class SheetData(
    val name: String,
    val rows: List<List<String>>,
    val truncated: Boolean,
)

data class WorkbookData(val sheets: List<SheetData>)

class SpreadsheetException(message: String) : IOException(message), HasUserMessage

/**
 * Pembaca `.xlsx` ringan (Office Open XML = ZIP berisi XML) tanpa dependensi tambahan.
 *
 * Mendukung shared strings (termasuk rich text run), inline string, boolean, angka, rumus
 * (menampilkan nilai cache), dan sel jarang (sparse) lewat referensi `A1`. Dibatasi
 * [maxRows]×[maxCols] dan ukuran entri ZIP agar aman terhadap berkas raksasa / zip bomb.
 * Format tanggal tidak dikonversi (ditampilkan sebagai nilai seri Excel).
 */
class XlsxReader(
    private val maxRows: Int = 1_000,
    private val maxCols: Int = 50,
    private val maxEntryBytes: Long = 25L * 1024 * 1024,
    /** Batas seluruh bagian yang dibaca; satu berkas bisa berisi ratusan sheet. */
    private val maxTotalBytes: Long = 60L * 1024 * 1024,
) {

    fun read(file: File): WorkbookData = file.inputStream().use { read(it) }

    fun read(input: InputStream): WorkbookData {
        val entries = HashMap<String, String>()
        var remaining = maxTotalBytes
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                val wanted = name == "xl/workbook.xml" || name == "xl/sharedStrings.xml" ||
                    name == "xl/_rels/workbook.xml.rels" ||
                    (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))
                if (wanted && !entry.isDirectory) {
                    val (text, size) = readLimited(zip, minOf(maxEntryBytes, remaining))
                    entries[name] = text
                    remaining -= size
                }
            }
        }
        val workbook = entries["xl/workbook.xml"] ?: throw SpreadsheetException("Berkas ini bukan .xlsx yang valid.")
        val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(xml(it)) }.orEmpty()
        val rels = entries["xl/_rels/workbook.xml.rels"]?.let { xml(it) }
            ?.select("Relationship")
            ?.associate { it.attr("Id") to it.attr("Target") }
            .orEmpty()

        val sheets = xml(workbook).select("sheet").mapIndexedNotNull { index, sheet ->
            val rid = sheet.attr("r:id")
            val target = rels[rid]?.let { normalizeTarget(it) } ?: "xl/worksheets/sheet${index + 1}.xml"
            val sheetXml = entries[target] ?: return@mapIndexedNotNull null
            parseSheet(sheet.attr("name").ifBlank { "Sheet${index + 1}" }, xml(sheetXml), shared)
        }
        return WorkbookData(sheets)
    }

    private fun readLimited(zip: ZipInputStream, limit: Long): Pair<String, Long> {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = zip.read(chunk)
            if (n < 0) break
            total += n
            if (total > limit) throw SpreadsheetException("Spreadsheet terlalu besar untuk dipratinjau. Buka dengan aplikasi lain.")
            buf.write(chunk, 0, n)
        }
        return buf.toString(Charsets.UTF_8.name()) to total
    }

    private fun normalizeTarget(target: String): String {
        val t = target.removePrefix("/")
        return if (t.startsWith("xl/")) t else "xl/$t"
    }

    private fun xml(text: String): Document = Jsoup.parse(text, "", Parser.xmlParser())

    private fun parseSharedStrings(doc: Document): List<String> =
        doc.select("si").map { si -> si.select("t").joinToString("") { it.wholeText() } }

    private fun parseSheet(name: String, doc: Document, shared: List<String>): SheetData {
        val grid = sortedMapOf<Int, MutableMap<Int, String>>()
        var truncated = false
        var nextRowIndex = 0
        for (row in doc.select("sheetData > row")) {
            val rowIndex = row.attr("r").toIntOrNull()?.minus(1) ?: nextRowIndex
            nextRowIndex = rowIndex + 1
            if (rowIndex >= maxRows) {
                truncated = true
                break
            }
            var nextCol = 0
            for (c in row.select("c")) {
                val col = c.attr("r").takeIf { it.isNotBlank() }?.let { columnIndex(it) } ?: nextCol
                nextCol = col + 1
                if (col >= maxCols) {
                    truncated = true
                    continue
                }
                val value = cellValue(c, shared)
                if (value.isNotEmpty()) grid.getOrPut(rowIndex) { HashMap() }[col] = value
            }
        }
        if (grid.isEmpty()) return SheetData(name, emptyList(), truncated)
        val lastRow = grid.lastKey()
        val width = grid.values.maxOf { it.keys.max() } + 1
        val rows = (0..lastRow).map { r -> List(width) { c -> grid[r]?.get(c).orEmpty() } }
        return SheetData(name, rows, truncated)
    }

    private fun cellValue(c: org.jsoup.nodes.Element, shared: List<String>): String {
        val type = c.attr("t")
        val v = c.selectFirst("v")?.text().orEmpty()
        return when (type) {
            "s" -> v.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
            "inlineStr" -> c.select("is t").joinToString("") { it.wholeText() }
            "b" -> if (v == "1") "TRUE" else "FALSE"
            "str", "e" -> v
            else -> formatNumber(v)
        }
    }

    private fun formatNumber(raw: String): String {
        if (raw.isBlank()) return ""
        val d = raw.toDoubleOrNull() ?: return raw
        return if (d == Math.floor(d) && !d.isInfinite() && kotlin.math.abs(d) < 1e15) {
            d.toLong().toString()
        } else {
            // Hilangkan noise floating point (0.30000000000000004 → 0.3).
            java.math.BigDecimal(d).round(java.math.MathContext(12)).stripTrailingZeros().toPlainString()
        }
    }

    companion object {
        /** "B12" → 1, "AA3" → 26. */
        fun columnIndex(ref: String): Int {
            var n = 0
            for (ch in ref) {
                if (!ch.isLetter()) break
                n = n * 26 + (ch.uppercaseChar() - 'A' + 1)
            }
            return n - 1
        }

        fun columnLabel(index: Int): String {
            var i = index + 1
            val sb = StringBuilder()
            while (i > 0) {
                val rem = (i - 1) % 26
                sb.append('A' + rem)
                i = (i - 1) / 26
            }
            return sb.reverse().toString()
        }
    }
}
