package com.example

import com.example.engine.DocumentContentSerializer
import com.example.engine.TxtEngine
import com.example.model.DocFileType
import com.example.model.DocumentPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

import com.example.engine.DocxEngine
import com.example.engine.PptxEngine
import com.example.model.DocxBlock
import com.example.model.DocxBlockStyle
import com.example.model.FolioDocument
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import com.google.firebase.firestore.FieldValue
import org.junit.Assert.assertFalse

class DocumentEngineTest {

    @Test
    fun txtRoundTripPreservesUtf8Content() {
        val original = DocumentPayload.TxtContent("Line 1\nLine 2 — FolioDocs")
        val out = ByteArrayOutputStream()
        TxtEngine.writeTxt(original, out)

        val parsed = TxtEngine.readTxt(ByteArrayInputStream(out.toByteArray()))
        assertEquals(original.text, parsed.text)
    }

    @Test
    fun docxWriterProducesValidOoxmlArchive() {
        val original = DocumentPayload.DocxContent(
            blocks = listOf(
                DocxBlock(
                    style = DocxBlockStyle.HEADING_1,
                    text = "Project Spec",
                    bold = true
                ),
                DocxBlock(
                    style = DocxBlockStyle.PARAGRAPH,
                    text = "Detailed overview & notes."
                )
            )
        )
        val out = ByteArrayOutputStream()
        DocxEngine.writeDocx(original, out)

        val entries = readZipEntries(out.toByteArray())
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries["word/document.xml"]!!.contains("Project Spec"))
        assertTrue(entries["word/document.xml"]!!.contains("Detailed overview &amp; notes."))
    }

    @Test
    fun pptxWriterProducesValidOoxmlArchive() {
        val original = DocumentPayload.PptxContent(
            slides = listOf(
                PptxSlide(
                    title = "Welcome Deck",
                    bullets = listOf("Point One", "Point Two"),
                    themeId = SlideTheme.MIDNIGHT.id
                ),
                PptxSlide(
                    title = "Roadmap",
                    bullets = listOf("Q1", "Q2")
                )
            )
        )
        val out = ByteArrayOutputStream()
        PptxEngine.writePptx(original, out)

        val entries = readZipEntries(out.toByteArray())
        assertTrue(entries.containsKey("ppt/presentation.xml"))
        assertTrue(entries.containsKey("ppt/slides/slide1.xml"))
        assertTrue(entries.containsKey("ppt/slides/slide2.xml"))
        assertTrue(entries["ppt/slides/slide1.xml"]!!.contains("Welcome Deck"))
        assertTrue(entries["ppt/slides/slide2.xml"]!!.contains("Roadmap"))
    }

    @Test
    fun computeSummaryAndPageCountWorkForAllFormats() {
        DocFileType.entries.forEach { type ->
            val starter = DocumentContentSerializer.createStarterPayload(type, "Sample ${type.label}")
            assertTrue(DocumentContentSerializer.computePageCount(starter) >= 1L)
            assertTrue(DocumentContentSerializer.computeSummary(starter).isNotBlank())
        }
    }

    @Test
    fun longTextAndMultiScriptUnicodeArePreservedAcrossEngines() {
        val unicodeChunk = "日本語メモ • التقرير المالي 🚀 — €100 & <tag> \"quote\" 'apos'\n"
        val longUnicodeText = unicodeChunk.repeat(400) // ~25 KB UTF-8

        // TXT round-trip
        val txtOut = ByteArrayOutputStream()
        TxtEngine.writeTxt(DocumentPayload.TxtContent(longUnicodeText), txtOut)
        val txtParsed = TxtEngine.readTxt(ByteArrayInputStream(txtOut.toByteArray()))
        assertEquals(longUnicodeText, txtParsed.text)

        // DOCX OOXML XML-escaping + UTF-8 check
        val docxOut = ByteArrayOutputStream()
        DocxEngine.writeDocx(
            DocumentPayload.DocxContent(
                blocks = listOf(
                    DocxBlock(style = DocxBlockStyle.HEADING_1, text = unicodeChunk.trim(), bold = true),
                    DocxBlock(style = DocxBlockStyle.PARAGRAPH, text = longUnicodeText)
                )
            ),
            docxOut
        )
        val docxXml = readZipEntries(docxOut.toByteArray())["word/document.xml"]!!
        assertTrue(docxXml.contains("日本語メモ"))
        assertTrue(docxXml.contains("التقرير المالي"))
        assertTrue(docxXml.contains("🚀"))
        assertTrue(docxXml.contains("&amp; &lt;tag&gt;"))

        // PPTX OOXML XML-escaping + UTF-8 check
        val pptxOut = ByteArrayOutputStream()
        PptxEngine.writePptx(
            DocumentPayload.PptxContent(
                slides = listOf(
                    PptxSlide(
                        title = "国際会議 • 🚀",
                        bullets = listOf("Point A & <B>", unicodeChunk.trim()),
                        notes = longUnicodeText.take(2000)
                    )
                )
            ),
            pptxOut
        )
        val pptxEntries = readZipEntries(pptxOut.toByteArray())
        val slide1Xml = pptxEntries["ppt/slides/slide1.xml"]!!
        assertTrue(slide1Xml.contains("国際会議 • 🚀"))
        assertTrue(slide1Xml.contains("Point A &amp; &lt;B&gt;"))
        assertTrue(slide1Xml.contains("التقرير المالي"))
        assertTrue(slide1Xml.contains("日本語メモ"))
    }

    @Test
    fun invalidFileTypesAndCorruptArchivesDegradeGracefully() {
        // Unknown or null raw file types fall back safely to TXT
        assertEquals(DocFileType.TXT, DocFileType.fromRaw(null))
        assertEquals(DocFileType.TXT, DocFileType.fromRaw("   "))
        assertEquals(DocFileType.TXT, DocFileType.fromRaw("exe"))
        assertEquals(DocFileType.DOCX, DocFileType.fromRaw(" doc "))
        assertEquals(DocFileType.PPTX, DocFileType.fromRaw("ppt"))

        // Legacy and unknown filename detection
        assertEquals(DocFileType.PPTX, DocFileType.fromFileName("deck.ppt"))
        assertEquals(DocFileType.DOCX, DocFileType.fromFileName("memo.doc"))
        assertEquals(DocFileType.PDF, DocFileType.fromFileName("unknown_ext", "application/pdf"))
        assertEquals(DocFileType.TXT, DocFileType.fromFileName("archive.zip", "application/octet-stream"))

        // Empty or corrupt archive passed to legacy PPT fallback produces safe readable slide
        val fallbackDeck = PptxEngine.readPresentation("Hello\nWorld\nSlide Text".encodeToByteArray(), "legacy.ppt")
        assertTrue(fallbackDeck.slides.isNotEmpty())
        val emptyDeck = PptxEngine.readPresentation(ByteArray(0), "empty.ppt")
        assertTrue(emptyDeck.slides.isNotEmpty())
    }

    @Test
    fun folioDocumentToCreateMapSanitizesInvalidBoundsAndSetsServerTimestamps() {
        val raw = FolioDocument(
            id = "doc_invalid_bounds",
            userId = "uid_123",
            title = "   ",
            fileType = "DOCX",
            extension = "docx",
            folderName = "",
            summary = "S".repeat(500),
            contentJson = "{}",
            sizeBytes = -500L,
            pageCount = 0L,
            pinned = true,
            offlineAvailable = true,
            sourceUriString = null
        )

        val map = raw.toCreateMap()
        assertEquals("Untitled Document", map["title"])
        assertEquals("Workspace", map["folderName"])
        assertEquals(400, (map["summary"] as String).length)
        assertEquals(0L, map["sizeBytes"])
        assertEquals(1L, map["pageCount"])
        assertFalse(map.containsKey("sourceUriString"))
        assertEquals(FieldValue.serverTimestamp(), map["createdAt"])
        assertEquals(FieldValue.serverTimestamp(), map["updatedAt"])

        // Upper-bound clamping
        val oversized = raw.copy(
            title = "T".repeat(250),
            folderName = "F".repeat(90),
            sizeBytes = 99_999_999L,
            pageCount = 999L,
            sourceUriString = "content://" + "a".repeat(1200)
        ).toCreateMap()
        assertEquals(160, (oversized["title"] as String).length)
        assertEquals(40, (oversized["folderName"] as String).length)
        assertEquals(50_000_000L, oversized["sizeBytes"])
        assertEquals(500L, oversized["pageCount"])
        assertEquals(1000, (oversized["sourceUriString"] as String).length)
    }

    @Test
    fun computeSummaryTruncatesLongUnicodeContentCleanly() {
        val longText = "日本語テスト ".repeat(100)
        val summary = DocumentContentSerializer.computeSummary(DocumentPayload.TxtContent(longText))
        assertTrue(summary.length <= 220)
        assertTrue(summary.endsWith("…"))
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, String> {
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().decodeToString()
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return entries
    }
}
