package com.example.engine

import com.example.model.DocumentPayload
import com.example.model.DocxBlock
import com.example.model.DocxBlockStyle
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object DocxEngine {

    fun readDocx(inputStream: InputStream): DocumentPayload.DocxContent {
        var documentXmlBytes: ByteArray? = null
        ZipInputStream(inputStream).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    documentXmlBytes = zip.readBytes()
                    break
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val xmlBytes = documentXmlBytes
            ?: return DocumentPayload.DocxContent(
                listOf(
                    DocxBlock(
                        style = DocxBlockStyle.PARAGRAPH,
                        text = "Unable to locate word/document.xml inside this file. If this is an older binary .doc file, save or edit your text here to export as modern .docx."
                    )
                )
            )

        val blocks = parseDocumentXml(xmlBytes)
        return DocumentPayload.DocxContent(
            blocks = blocks.ifEmpty {
                listOf(DocxBlock(style = DocxBlockStyle.PARAGRAPH, text = ""))
            }
        )
    }

    private fun parseDocumentXml(xmlBytes: ByteArray): List<DocxBlock> {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        val blocks = mutableListOf<DocxBlock>()
        var inParagraph = false
        var inParagraphProps = false
        var inRunProps = false
        var inText = false
        var currentStyle = DocxBlockStyle.PARAGRAPH
        var isBold = false
        var isItalic = false
        val paragraphText = StringBuilder()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tagName = parser.name?.substringAfter(':') ?: ""
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (tagName) {
                        "p" -> {
                            inParagraph = true
                            currentStyle = DocxBlockStyle.PARAGRAPH
                            isBold = false
                            isItalic = false
                            paragraphText.clear()
                        }
                        "pPr" -> if (inParagraph) inParagraphProps = true
                        "rPr" -> if (inParagraph) inRunProps = true
                        "pStyle" -> if (inParagraphProps) {
                            val valAttr = parser.getAttributeValue(null, "w:val")
                                ?: parser.getAttributeValue(null, "val")
                                ?: ""
                            currentStyle = when {
                                valAttr.contains("Heading1", ignoreCase = true) ||
                                    valAttr.equals("Title", ignoreCase = true) -> DocxBlockStyle.HEADING_1
                                valAttr.contains("Heading2", ignoreCase = true) ||
                                    valAttr.contains("Heading3", ignoreCase = true) ||
                                    valAttr.equals("Subtitle", ignoreCase = true) -> DocxBlockStyle.HEADING_2
                                valAttr.contains("List", ignoreCase = true) -> DocxBlockStyle.BULLET
                                valAttr.contains("Quote", ignoreCase = true) -> DocxBlockStyle.QUOTE
                                else -> currentStyle
                            }
                        }
                        "numPr" -> if (inParagraphProps) {
                            currentStyle = DocxBlockStyle.BULLET
                        }
                        "b" -> if (inRunProps) isBold = true
                        "i" -> if (inRunProps) isItalic = true
                        "t" -> if (inParagraph) inText = true
                        "tab" -> if (inParagraph) paragraphText.append("    ")
                        "br" -> if (inParagraph) paragraphText.append("\n")
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inParagraph) {
                        paragraphText.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tagName) {
                        "t" -> inText = false
                        "rPr" -> inRunProps = false
                        "pPr" -> inParagraphProps = false
                        "p" -> {
                            val text = paragraphText.toString().trimEnd()
                            if (text.isNotBlank()) {
                                blocks.add(
                                    DocxBlock(
                                        style = currentStyle,
                                        text = text,
                                        bold = isBold || currentStyle == DocxBlockStyle.HEADING_1 || currentStyle == DocxBlockStyle.HEADING_2,
                                        italic = isItalic || currentStyle == DocxBlockStyle.QUOTE
                                    )
                                )
                            }
                            inParagraph = false
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return blocks
    }

    fun writeDocx(content: DocumentPayload.DocxContent, outputStream: OutputStream) {
        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "word/_rels/document.xml.rels", DOCUMENT_RELS_XML)
            writeZipEntry(zip, "word/styles.xml", STYLES_XML)
            writeZipEntry(zip, "word/document.xml", buildDocumentXml(content))
        }
    }

    private fun buildDocumentXml(content: DocumentPayload.DocxContent): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""")

        val blocks = content.blocks.ifEmpty {
            listOf(DocxBlock(style = DocxBlockStyle.PARAGRAPH, text = ""))
        }

        blocks.forEach { block ->
            val styleVal = when (block.style) {
                DocxBlockStyle.HEADING_1 -> "Heading1"
                DocxBlockStyle.HEADING_2 -> "Heading2"
                DocxBlockStyle.BULLET -> "ListParagraph"
                DocxBlockStyle.QUOTE -> "Quote"
                DocxBlockStyle.PARAGRAPH -> "Normal"
            }
            sb.append("""<w:p><w:pPr><w:pStyle w:val="$styleVal"/></w:pPr>""")

            val lines = block.text.split("\n")
            lines.forEachIndexed { idx, line ->
                sb.append("<w:r><w:rPr>")
                if (block.bold || block.style == DocxBlockStyle.HEADING_1 || block.style == DocxBlockStyle.HEADING_2) {
                    sb.append("<w:b/>")
                }
                if (block.italic || block.style == DocxBlockStyle.QUOTE) {
                    sb.append("<w:i/>")
                }
                val fontSizeHalfPt = when (block.style) {
                    DocxBlockStyle.HEADING_1 -> "36"
                    DocxBlockStyle.HEADING_2 -> "28"
                    else -> "22"
                }
                sb.append("""<w:sz w:val="$fontSizeHalfPt"/></w:rPr>""")
                val prefix = if (block.style == DocxBlockStyle.BULLET && idx == 0) "• " else ""
                sb.append("""<w:t xml:space="preserve">${escapeXml(prefix + line)}</w:t>""")
                if (idx < lines.lastIndex) {
                    sb.append("<w:br/>")
                }
                sb.append("</w:r>")
            }

            sb.append("</w:p>")
        }

        sb.append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/></w:sectPr></w:body></w:document>""")
        return sb.toString()
    }

    private fun escapeXml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private const val CONTENT_TYPES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private const val DOCUMENT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private const val STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:pPr><w:spacing w:after="160" w:line="276" w:lineRule="auto"/></w:pPr>
    <w:rPr><w:sz w:val="22"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="240" w:after="120"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="36"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="200" w:after="80"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="28"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="ListParagraph">
    <w:name w:val="List Paragraph"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:ind w:left="480"/></w:pPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Quote">
    <w:name w:val="Quote"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:ind w:left="480"/></w:pPr>
    <w:rPr><w:i/></w:rPr>
  </w:style>
</w:styles>"""
}
