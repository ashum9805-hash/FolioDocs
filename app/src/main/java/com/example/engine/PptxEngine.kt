package com.example.engine

import com.example.model.DocumentPayload
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object PptxEngine {

    fun readPresentation(bytes: ByteArray, fileName: String): DocumentPayload.PptxContent {
        // Check ZIP magic header ('PK') for OOXML .pptx
        val isZip = bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        if (isZip) {
            return readPptx(ByteArrayInputStream(bytes))
        }
        // Fallback for legacy binary .ppt files
        return readLegacyPpt(bytes, fileName)
    }

    fun readPptx(inputStream: InputStream): DocumentPayload.PptxContent {
        val slideXmlMap = mutableMapOf<Int, ByteArray>()
        val notesXmlMap = mutableMapOf<Int, ByteArray>()

        val slideRegex = Regex("^ppt/slides/slide(\\d+)\\.xml$")
        val notesRegex = Regex("^ppt/notesSlides/notesSlide(\\d+)\\.xml$")

        ZipInputStream(inputStream).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                val slideMatch = slideRegex.matchEntire(name)
                val notesMatch = notesRegex.matchEntire(name)
                when {
                    slideMatch != null -> {
                        val idx = slideMatch.groupValues[1].toIntOrNull() ?: 0
                        slideXmlMap[idx] = zip.readBytes()
                    }
                    notesMatch != null -> {
                        val idx = notesMatch.groupValues[1].toIntOrNull() ?: 0
                        notesXmlMap[idx] = zip.readBytes()
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        if (slideXmlMap.isEmpty()) {
            return DocumentPayload.PptxContent(
                listOf(
                    PptxSlide(
                        title = "Imported Presentation",
                        bullets = listOf("No readable slide XML found; edit and save to generate standard PPTX."),
                        themeId = SlideTheme.IVORY.id
                    )
                )
            )
        }

        val sortedIndices = slideXmlMap.keys.sorted()
        val slides = sortedIndices.mapIndexed { pos, slideIdx ->
            val parsed = parseSlideXml(slideXmlMap.getValue(slideIdx))
            val notes = notesXmlMap[slideIdx]?.let { parseNotesXml(it) }.orEmpty()
            PptxSlide(
                title = parsed.first.ifBlank { "Slide ${pos + 1}" },
                bullets = parsed.second,
                notes = notes,
                themeId = if (pos == 0) SlideTheme.MIDNIGHT.id else SlideTheme.IVORY.id
            )
        }

        return DocumentPayload.PptxContent(slides)
    }

    private fun parseSlideXml(xmlBytes: ByteArray): Pair<String, List<String>> {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inShape = false
        var isTitleShape = false
        var inParagraph = false
        var inText = false
        val paraText = StringBuilder()

        var title = ""
        val bullets = mutableListOf<String>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "sp" -> {
                            inShape = true
                            isTitleShape = false
                        }
                        "ph" -> if (inShape) {
                            val type = parser.getAttributeValue(null, "type") ?: ""
                            if (type == "title" || type == "ctrTitle") {
                                isTitleShape = true
                            }
                        }
                        "p" -> if (inShape) {
                            inParagraph = true
                            paraText.clear()
                        }
                        "t" -> if (inParagraph) inText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inText && inParagraph) {
                        paraText.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (tag) {
                        "t" -> inText = false
                        "p" -> if (inParagraph) {
                            val line = paraText.toString().trim()
                            if (line.isNotBlank()) {
                                if (isTitleShape && title.isBlank()) {
                                    title = line
                                } else if (title.isBlank() && bullets.isEmpty()) {
                                    title = line
                                } else {
                                    bullets.add(line)
                                }
                            }
                            inParagraph = false
                        }
                        "sp" -> inShape = false
                    }
                }
            }
            eventType = parser.next()
        }
        return title to bullets
    }

    private fun parseNotesXml(xmlBytes: ByteArray): String {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inText = false
        val lines = mutableListOf<String>()
        val current = StringBuilder()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    if (tag == "p") current.clear()
                    if (tag == "t") inText = true
                }
                XmlPullParser.TEXT -> if (inText) current.append(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    if (tag == "t") inText = false
                    if (tag == "p") {
                        val txt = current.toString().trim()
                        if (txt.isNotBlank() && txt.toIntOrNull() == null) {
                            lines.add(txt)
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return lines.joinToString("\n")
    }

    private fun readLegacyPpt(bytes: ByteArray, fileName: String): DocumentPayload.PptxContent {
        // Extract readable UTF-16LE and ASCII text runs from binary .ppt OLE2 container
        val extracted = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            if (hi == 0 && lo in 32..126) {
                sb.append(lo.toChar())
                i += 2
            } else {
                if (sb.length >= 6) {
                    val candidate = sb.toString().trim()
                    if (candidate.any { it.isLetter() } && !candidate.startsWith("Root Entry")) {
                        extracted.add(candidate)
                    }
                }
                sb.clear()
                i += 1
            }
        }
        val unique = extracted.distinct().take(40)
        val slides = if (unique.isEmpty()) {
            listOf(
                PptxSlide(
                    title = fileName.substringBeforeLast('.'),
                    bullets = listOf("Imported binary PPT file. Edit slide content here and save as modern PPTX."),
                    themeId = SlideTheme.IVORY.id
                )
            )
        } else {
            unique.chunked(5).mapIndexed { idx, chunk ->
                PptxSlide(
                    title = chunk.firstOrNull() ?: "Slide ${idx + 1}",
                    bullets = chunk.drop(1),
                    themeId = if (idx == 0) SlideTheme.MIDNIGHT.id else SlideTheme.IVORY.id
                )
            }
        }
        return DocumentPayload.PptxContent(slides)
    }

    fun writePptx(content: DocumentPayload.PptxContent, outputStream: OutputStream) {
        val slides = content.slides.ifEmpty {
            listOf(PptxSlide(title = "Slide 1", bullets = emptyList()))
        }
        ZipOutputStream(outputStream).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(slides.size))
            writeZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            writeZipEntry(zip, "ppt/presentation.xml", buildPresentationXml(slides.size))
            writeZipEntry(zip, "ppt/_rels/presentation.xml.rels", buildPresentationRelsXml(slides.size))
            writeZipEntry(zip, "ppt/slideMasters/slideMaster1.xml", SLIDE_MASTER_XML)
            writeZipEntry(zip, "ppt/slideMasters/_rels/slideMaster1.xml.rels", SLIDE_MASTER_RELS_XML)
            writeZipEntry(zip, "ppt/slideLayouts/slideLayout1.xml", SLIDE_LAYOUT_XML)
            writeZipEntry(zip, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", SLIDE_LAYOUT_RELS_XML)
            writeZipEntry(zip, "ppt/theme/theme1.xml", THEME_XML)

            slides.forEachIndexed { idx, slide ->
                val num = idx + 1
                writeZipEntry(zip, "ppt/slides/slide$num.xml", buildSlideXml(slide))
                writeZipEntry(zip, "ppt/slides/_rels/slide$num.xml.rels", SLIDE_RELS_XML)
            }
        }
    }

    private fun buildContentTypesXml(slideCount: Int): String {
        val overrides = (1..slideCount).joinToString("\n") { num ->
            """  <Override PartName="/ppt/slides/slide$num.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  <Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>
  <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
  <Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>
$overrides
</Types>"""
    }

    private fun buildPresentationXml(slideCount: Int): String {
        val sldIds = (1..slideCount).joinToString("\n") { num ->
            """    <p:sldId id="${255 + num}" r:id="rId${num + 1}"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldMasterIdLst>
    <p:sldMasterId id="2147483648" r:id="rId1"/>
  </p:sldMasterIdLst>
  <p:sldIdLst>
$sldIds
  </p:sldIdLst>
  <p:sldSz cx="12192000" cy="6858000"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""
    }

    private fun buildPresentationRelsXml(slideCount: Int): String {
        val slideRels = (1..slideCount).joinToString("\n") { num ->
            """  <Relationship Id="rId${num + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$num.xml"/>"""
        }
        val themeId = slideCount + 2
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>
$slideRels
  <Relationship Id="rId$themeId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>
</Relationships>"""
    }

    private fun buildSlideXml(slide: PptxSlide): String {
        val theme = SlideTheme.fromId(slide.themeId)
        val bgHex = "%06X".format(theme.bgHex and 0xFFFFFF)
        val textHex = "%06X".format(theme.textHex and 0xFFFFFF)

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
                """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">"""
        )
        sb.append("""<p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="$bgHex"/></a:solidFill></p:bgPr></p:bg>""")
        sb.append("""<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>""")

        appendTextShape(
            sb = sb,
            id = "2",
            name = "Title 1",
            phType = "title",
            x = "685800",
            y = "457200",
            cx = "10820400",
            cy = "1371600",
            lines = listOf(slide.title.ifBlank { "Untitled Slide" }),
            fontSize = "3600",
            bold = true,
            colorHex = textHex,
            bulletPrefix = false
        )

        val bodyLines = slide.bullets.filter { it.isNotBlank() }
        appendTextShape(
            sb = sb,
            id = "3",
            name = "Content Placeholder 2",
            phType = "body",
            x = "685800",
            y = "2057400",
            cx = "10820400",
            cy = "4114800",
            lines = bodyLines.ifEmpty { listOf("") },
            fontSize = "2200",
            bold = false,
            colorHex = textHex,
            bulletPrefix = bodyLines.isNotEmpty()
        )

        sb.append("</p:spTree></p:cSld></p:sld>")
        return sb.toString()
    }

    private fun appendTextShape(
        sb: StringBuilder,
        id: String,
        name: String,
        phType: String,
        x: String,
        y: String,
        cx: String,
        cy: String,
        lines: List<String>,
        fontSize: String,
        bold: Boolean,
        colorHex: String,
        bulletPrefix: Boolean
    ) {
        sb.append(
            """<p:sp><p:nvSpPr><p:cNvPr id="$id" name="${escapeXml(name)}"/><p:cNvSpPr/>""" +
                """<p:nvPr><p:ph type="$phType"/></p:nvPr></p:nvSpPr>""" +
                """<p:spPr><a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$cx" cy="$cy"/></a:xfrm></p:spPr>""" +
                """<p:txBody><a:bodyPr/><a:lstStyle/>"""
        )

        lines.forEach { line ->
            val boldAttr = if (bold) """ b="1"""" else ""
            val txt = if (bulletPrefix && line.isNotBlank()) "• $line" else line
            sb.append(
                """<a:p><a:r><a:rPr lang="en-US" sz="$fontSize"$boldAttr>""" +
                    """<a:solidFill><a:srgbClr val="$colorHex"/></a:solidFill></a:rPr>""" +
                    """<a:t>${escapeXml(txt)}</a:t></a:r></a:p>"""
            )
        }

        sb.append("</p:txBody></p:sp>")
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

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""

    private const val SLIDE_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
</Relationships>"""

    private const val SLIDE_MASTER_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
</Relationships>"""

    private const val SLIDE_LAYOUT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>"""

    private const val SLIDE_MASTER_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
             xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
             xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr/>
    </p:spTree>
  </p:cSld>
  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
</p:sldMaster>"""

    private const val SLIDE_LAYOUT_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
             xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
             xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
             type="titleAndObj">
  <p:cSld>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr/>
    </p:spTree>
  </p:cSld>
</p:sldLayout>"""

    private const val THEME_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="FolioTheme">
  <a:themeElements>
    <a:clrScheme name="Folio">
      <a:dk1><a:srgbClr val="171C26"/></a:dk1>
      <a:lt1><a:srgbClr val="FAF8F4"/></a:lt1>
      <a:dk2><a:srgbClr val="152C4C"/></a:dk2>
      <a:lt2><a:srgbClr val="F1EDE4"/></a:lt2>
      <a:accent1><a:srgbClr val="2347D5"/></a:accent1>
      <a:accent2><a:srgbClr val="C84B31"/></a:accent2>
      <a:accent3><a:srgbClr val="D97706"/></a:accent3>
      <a:accent4><a:srgbClr val="1E7E5C"/></a:accent4>
      <a:accent5><a:srgbClr val="5A6270"/></a:accent5>
      <a:accent6><a:srgbClr val="8CA6FF"/></a:accent6>
      <a:hlink><a:srgbClr val="2347D5"/></a:hlink>
      <a:folHlink><a:srgbClr val="1E3A8A"/></a:folHlink>
    </a:clrScheme>
    <a:fontScheme name="FolioFonts">
      <a:majorFont><a:latin typeface="Sans"/></a:majorFont>
      <a:minorFont><a:latin typeface="Sans"/></a:minorFont>
    </a:fontScheme>
    <a:fmtScheme name="FolioFmt">
      <a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
      <a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
      <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
      <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst>
    </a:fmtScheme>
  </a:themeElements>
</a:theme>"""
}
