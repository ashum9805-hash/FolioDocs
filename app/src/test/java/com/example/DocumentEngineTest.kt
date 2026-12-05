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
                com.example.model.DocxBlock(
                    style = com.example.model.DocxBlockStyle.HEADING_1,
                    text = "Project Spec",
                    bold = true
                ),
                com.example.model.DocxBlock(
                    style = com.example.model.DocxBlockStyle.PARAGRAPH,
                    text = "Detailed overview & notes."
                )
            )
        )
        val out = ByteArrayOutputStream()
        com.example.engine.DocxEngine.writeDocx(original, out)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().decodeToString()
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries["word/document.xml"]!!.contains("Project Spec"))
        assertTrue(entries["word/document.xml"]!!.contains("Detailed overview &amp; notes."))
    }

    @Test
    fun pptxWriterProducesValidOoxmlArchive() {
        val original = DocumentPayload.PptxContent(
            slides = listOf(
                com.example.model.PptxSlide(
                    title = "Welcome Deck",
                    bullets = listOf("Point One", "Point Two"),
                    themeId = com.example.model.SlideTheme.MIDNIGHT.id
                ),
                com.example.model.PptxSlide(
                    title = "Roadmap",
                    bullets = listOf("Q1", "Q2")
                )
            )
        )
        val out = ByteArrayOutputStream()
        com.example.engine.PptxEngine.writePptx(original, out)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().decodeToString()
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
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
}
