package id.polinema.lms.core.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ViewerParsersTest {

    @Test
    fun parsesMoodleJobsheetHtmlIntoBlocks() {
        val html = """
            <h3>Langkah Praktikum</h3>
            <p>Buka <strong>Android Studio</strong> lalu baca <a href="https://lmsslc.polinema.ac.id/x">panduan</a>.</p>
            <ol><li>Buat project</li><li>Jalankan <code>./gradlew</code></li></ol>
            <pre>fun main() {
    println("Halo")
}</pre>
            <table><tr><th>No</th><th>Nama</th></tr><tr><td>1</td><td>Budi</td></tr></table>
            <p><img src="https://lmsslc.polinema.ac.id/pluginfile.php/1/a.png" alt="diagram"></p>
            <blockquote>Kerjakan mandiri</blockquote>
        """.trimIndent()
        val blocks = HtmlBlockParser.parse(html)
        assertEquals(HtmlBlock.Heading(3, listOf(InlineSpan("Langkah Praktikum"))), blocks[0])
        val para = blocks[1] as HtmlBlock.Paragraph
        assertTrue(para.spans.any { it.bold && it.text == "Android Studio" })
        assertTrue(para.spans.any { it.link == "https://lmsslc.polinema.ac.id/x" && it.text == "panduan" })
        val list = blocks[2] as HtmlBlock.ListBlock
        assertTrue(list.ordered)
        assertTrue(list.items[1].any { it.code && it.text == "./gradlew" })
        assertEquals("fun main() {\n    println(\"Halo\")\n}", (blocks[3] as HtmlBlock.Code).text)
        val table = blocks[4] as HtmlBlock.Table
        assertTrue(table.hasHeader)
        assertEquals(listOf(listOf("No", "Nama"), listOf("1", "Budi")), table.rows)
        assertEquals("diagram", (blocks[5] as HtmlBlock.Image).alt)
        assertTrue(blocks[6] is HtmlBlock.Quote)
    }

    @Test
    fun ignoresMoodleFileTypeIcons() {
        val html = """<ul><li><img src="https://lmsslc.polinema.ac.id/theme/image.php/boost/core/1/f/pdf" alt="UTS.pdf"> <a href="https://lmsslc.polinema.ac.id/pluginfile.php/1/UTS.pdf">UTS.pdf</a></li></ul>"""
        val list = HtmlBlockParser.parse(html).single() as HtmlBlock.ListBlock
        assertEquals("UTS.pdf", list.items.single().joinToString("") { it.text })
    }

    @Test
    fun keepsLineBreaksInsideParagraph() {
        val p = HtmlBlockParser.parse("<p>Baris 1<br>Baris 2</p>").single() as HtmlBlock.Paragraph
        assertEquals("Baris 1\nBaris 2", p.spans.joinToString("") { it.text })
    }

    private fun xlsx(vararg files: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            for ((name, body) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    private val workbookXml = """<?xml version="1.0"?><workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Nilai" sheetId="1" r:id="rId1"/></sheets></workbook>"""
    private val relsXml = """<?xml version="1.0"?><Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>"""

    @Test
    fun readsSharedInlineNumericAndSparseCells() {
        val shared = """<sst><si><t>Nama</t></si><si><r><t>Bu</t></r><r><t>di</t></r></si></sst>"""
        val sheet = """
            <worksheet><sheetData>
              <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="inlineStr"><is><t>Lulus</t></is></c></row>
              <row r="3"><c r="A3" t="s"><v>1</v></c><c r="B3"><v>87.5</v></c><c r="C3" t="b"><v>1</v></c><c r="D3"><f>B3*2</f><v>175</v></c><c r="E3"><v>0.30000000000000004</v></c></row>
            </sheetData></worksheet>
        """.trimIndent()
        val wb = XlsxReader().read(
            ByteArrayInputStream(
                xlsx(
                    "xl/workbook.xml" to workbookXml,
                    "xl/_rels/workbook.xml.rels" to relsXml,
                    "xl/sharedStrings.xml" to shared,
                    "xl/worksheets/sheet1.xml" to sheet,
                ),
            ),
        )
        val s = wb.sheets.single()
        assertEquals("Nilai", s.name)
        assertEquals(listOf("Nama", "", "Lulus", "", ""), s.rows[0])
        assertEquals(listOf("", "", "", "", ""), s.rows[1])
        assertEquals(listOf("Budi", "87.5", "TRUE", "175", "0.3"), s.rows[2])
    }

    @Test
    fun truncatesHugeSheets() {
        val rows = (1..30).joinToString("") { r -> """<row r="$r"><c r="A$r"><v>$r</v></c><c r="Z$r"><v>1</v></c></row>""" }
        val wb = XlsxReader(maxRows = 10, maxCols = 5).read(
            ByteArrayInputStream(
                xlsx(
                    "xl/workbook.xml" to workbookXml,
                    "xl/_rels/workbook.xml.rels" to relsXml,
                    "xl/worksheets/sheet1.xml" to "<worksheet><sheetData>$rows</sheetData></worksheet>",
                ),
            ),
        )
        val s = wb.sheets.single()
        assertTrue(s.truncated)
        assertEquals(10, s.rows.size)
        assertEquals(1, s.rows[0].size)
    }

    @Test(expected = IOException::class)
    fun rejectsZipBombEntries() {
        XlsxReader(maxEntryBytes = 1_000).read(
            ByteArrayInputStream(xlsx("xl/workbook.xml" to workbookXml, "xl/worksheets/sheet1.xml" to "x".repeat(5_000))),
        )
    }

    @Test
    fun columnHelpersRoundTrip() {
        assertEquals(0, XlsxReader.columnIndex("A1"))
        assertEquals(27, XlsxReader.columnIndex("AB12"))
        assertEquals("AB", XlsxReader.columnLabel(27))
        assertEquals("Z", XlsxReader.columnLabel(25))
    }

    /** Poin 56 */
    @Test
    fun rejectsWorkbookWhoseSheetsTogetherAreTooLarge() {
        val sheets = (1..6).map { "xl/worksheets/sheet$it.xml" to "x".repeat(1_000) }.toTypedArray()
        val thrown = runCatching {
            XlsxReader(maxEntryBytes = 2_000, maxTotalBytes = 5_000).read(ByteArrayInputStream(xlsx("xl/workbook.xml" to "<workbook/>", *sheets)))
        }.exceptionOrNull()
        assertTrue("$thrown", thrown is SpreadsheetException)
    }

    /** Poin 19 */
    @Test
    fun veryTallImagesAreScaledByPixelCount() {
        assertEquals(1, BitmapDecoder.sampleSize(1_080, 2_400, 2_048))
        assertEquals(2, BitmapDecoder.sampleSize(4_096, 3_000, 2_048))
        val sample = BitmapDecoder.sampleSize(1_080, 60_000, 2_048)
        assertTrue("$sample", (1_080L / sample) * (60_000L / sample) <= 12_000_000L)
    }

    /** Poin 14: nama tanpa ekstensi, isinya PDF. */
    @Test
    fun kindIsDetectedFromContentWhenTheNameDoesNotHelp() {
        fun file(vararg bytes: Int) = java.io.File.createTempFile("berkas", "").apply { writeBytes(ByteArray(bytes.size) { bytes[it].toByte() }); deleteOnExit() }
        assertEquals(FileViewerKind.PDF, FileViewerKind.detect(file(0x25, 0x50, 0x44, 0x46, 0x2d, 0x31), "Modul Pertemuan 3"))
        assertEquals(FileViewerKind.IMAGE, FileViewerKind.detect(file(0xff, 0xd8, 0xff, 0xe0), "Foto papan"))
        assertEquals(FileViewerKind.OTHER, FileViewerKind.detect(file(), "kosong"))
        assertEquals(FileViewerKind.OTHER, FileViewerKind.detect(file(1, 2, 3), "arsip.rar"))
    }

    /** Poin 48 */
    @Test
    fun nestedListsKeepTheirLevelAndImagesInsideAreShown() {
        val img = "https://lmsslc.polinema.ac.id/pluginfile.php/1/a.png"
        val html = """<ol><li>Satu<ul><li>Anak</li></ul></li><li>Dua <img src="$img" alt="langkah"></li><li>Tiga</li></ol>"""
        val blocks = HtmlBlockParser.parse(html)
        val first = blocks[0] as HtmlBlock.ListBlock
        assertEquals(listOf("Satu", "Anak", "Dua"), first.items.map { spans -> spans.joinToString("") { it.text } })
        assertEquals(listOf(0, 1, 0), first.levels)
        assertEquals(listOf("1.", "•", "2."), first.markers)
        assertEquals(HtmlBlock.Image(img, "langkah"), blocks[1])
        assertEquals(listOf("3."), (blocks[2] as HtmlBlock.ListBlock).markers)
    }

    @Test
    fun imagesInsideTableCellsFollowTheTable() {
        val img = "https://lmsslc.polinema.ac.id/pluginfile.php/1/b.png"
        val blocks = HtmlBlockParser.parse("""<table><tr><td>Hasil</td><td><img src="$img" alt="output"></td></tr></table>""")
        assertTrue(blocks[0] is HtmlBlock.Table)
        assertEquals(listOf(HtmlBlock.Image(img, "output")), blocks.drop(1))
        assertEquals(1, HtmlBlockParser.parse("""<table><tr><td><img src="$img" alt=""></td></tr></table>""").count { it is HtmlBlock.Image })
    }
}
