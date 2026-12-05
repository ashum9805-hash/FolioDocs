package com.example.engine

import com.example.model.DocFileType
import com.example.model.DocumentPayload
import com.example.model.DocxBlock
import com.example.model.DocxBlockStyle
import com.example.model.PdfAnnotation
import com.example.model.PdfPageData
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object DocumentContentSerializer {

    fun serialize(payload: DocumentPayload): String {
        val root = JSONObject()
        when (payload) {
            is DocumentPayload.TxtContent -> {
                root.put("format", "TXT")
                root.put("text", payload.text)
            }
            is DocumentPayload.DocxContent -> {
                root.put("format", "DOCX")
                val arr = JSONArray()
                payload.blocks.forEach { block ->
                    arr.put(
                        JSONObject().apply {
                            put("id", block.id)
                            put("style", block.style.name)
                            put("text", block.text)
                            put("bold", block.bold)
                            put("italic", block.italic)
                        }
                    )
                }
                root.put("blocks", arr)
            }
            is DocumentPayload.PptxContent -> {
                root.put("format", "PPTX")
                val arr = JSONArray()
                payload.slides.forEach { slide ->
                    val bulletsArr = JSONArray()
                    slide.bullets.forEach { bulletsArr.put(it) }
                    arr.put(
                        JSONObject().apply {
                            put("id", slide.id)
                            put("title", slide.title)
                            put("bullets", bulletsArr)
                            put("notes", slide.notes)
                            put("themeId", slide.themeId)
                        }
                    )
                }
                root.put("slides", arr)
            }
            is DocumentPayload.PdfContent -> {
                root.put("format", "PDF")
                root.put("hasNativeBinary", payload.hasNativeBinary)
                val pagesArr = JSONArray()
                payload.pages.forEach { page ->
                    val annArr = JSONArray()
                    page.annotations.forEach { ann ->
                        annArr.put(
                            JSONObject().apply {
                                put("id", ann.id)
                                put("text", ann.text)
                                put("xFraction", ann.xFraction.toDouble())
                                put("yFraction", ann.yFraction.toDouble())
                                put("colorHex", ann.colorHex)
                            }
                        )
                    }
                    pagesArr.put(
                        JSONObject().apply {
                            put("pageNumber", page.pageNumber)
                            put("heading", page.heading)
                            put("body", page.body)
                            put("annotations", annArr)
                        }
                    )
                }
                root.put("pages", pagesArr)
            }
        }
        return root.toString()
    }

    fun deserialize(fileType: DocFileType, contentJson: String): DocumentPayload {
        if (contentJson.isBlank()) {
            return emptyPayload(fileType)
        }
        return try {
            val root = JSONObject(contentJson)
            when (fileType) {
                DocFileType.TXT -> DocumentPayload.TxtContent(
                    text = root.optString("text", "")
                )
                DocFileType.DOCX -> {
                    val arr = root.optJSONArray("blocks") ?: JSONArray()
                    val blocks = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            add(
                                DocxBlock(
                                    id = obj.optString("id", UUID.randomUUID().toString()),
                                    style = DocxBlockStyle.fromRaw(obj.optString("style")),
                                    text = obj.optString("text", ""),
                                    bold = obj.optBoolean("bold", false),
                                    italic = obj.optBoolean("italic", false)
                                )
                            )
                        }
                    }
                    DocumentPayload.DocxContent(blocks.ifEmpty {
                        listOf(DocxBlock(style = DocxBlockStyle.PARAGRAPH, text = ""))
                    })
                }
                DocFileType.PPTX -> {
                    val arr = root.optJSONArray("slides") ?: JSONArray()
                    val slides = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val bulletsArr = obj.optJSONArray("bullets") ?: JSONArray()
                            val bullets = buildList {
                                for (j in 0 until bulletsArr.length()) {
                                    add(bulletsArr.optString(j, ""))
                                }
                            }
                            add(
                                PptxSlide(
                                    id = obj.optString("id", UUID.randomUUID().toString()),
                                    title = obj.optString("title", "Slide ${i + 1}"),
                                    bullets = bullets,
                                    notes = obj.optString("notes", ""),
                                    themeId = obj.optString("themeId", SlideTheme.IVORY.id)
                                )
                            )
                        }
                    }
                    DocumentPayload.PptxContent(slides.ifEmpty {
                        listOf(PptxSlide(title = "Slide 1", bullets = listOf("")))
                    })
                }
                DocFileType.PDF -> {
                    val hasNative = root.optBoolean("hasNativeBinary", false)
                    val arr = root.optJSONArray("pages") ?: JSONArray()
                    val pages = buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val annArr = obj.optJSONArray("annotations") ?: JSONArray()
                            val annotations = buildList {
                                for (j in 0 until annArr.length()) {
                                    val a = annArr.optJSONObject(j) ?: continue
                                    add(
                                        PdfAnnotation(
                                            id = a.optString("id", UUID.randomUUID().toString()),
                                            text = a.optString("text", ""),
                                            xFraction = a.optDouble("xFraction", 0.15).toFloat(),
                                            yFraction = a.optDouble("yFraction", 0.15).toFloat(),
                                            colorHex = a.optString("colorHex", "#2347D5")
                                        )
                                    )
                                }
                            }
                            add(
                                PdfPageData(
                                    pageNumber = obj.optInt("pageNumber", i + 1),
                                    heading = obj.optString("heading", ""),
                                    body = obj.optString("body", ""),
                                    annotations = annotations
                                )
                            )
                        }
                    }
                    DocumentPayload.PdfContent(
                        pages = pages.ifEmpty { listOf(PdfPageData(pageNumber = 1)) },
                        hasNativeBinary = hasNative
                    )
                }
            }
        } catch (_: Exception) {
            emptyPayload(fileType)
        }
    }

    fun computeSummary(payload: DocumentPayload): String {
        val raw = when (payload) {
            is DocumentPayload.TxtContent -> payload.text
            is DocumentPayload.DocxContent ->
                payload.blocks.joinToString(" ") { it.text }
            is DocumentPayload.PptxContent ->
                payload.slides.joinToString(" • ") { s ->
                    listOf(s.title, s.bullets.firstOrNull().orEmpty())
                        .filter { it.isNotBlank() }
                        .joinToString(": ")
                }
            is DocumentPayload.PdfContent ->
                payload.pages.joinToString(" ") { p ->
                    listOf(p.heading, p.body).filter { it.isNotBlank() }.joinToString(" ")
                }
        }
        val cleaned = raw.replace(Regex("\\s+"), " ").trim()
        return if (cleaned.length > 220) cleaned.take(217) + "…" else cleaned
    }

    fun computePageCount(payload: DocumentPayload): Long = when (payload) {
        is DocumentPayload.TxtContent -> {
            val lines = payload.text.lines().size
            (lines / 40 + 1).toLong().coerceAtLeast(1L)
        }
        is DocumentPayload.DocxContent ->
            (payload.blocks.size / 12 + 1).toLong().coerceAtLeast(1L)
        is DocumentPayload.PptxContent ->
            payload.slides.size.toLong().coerceAtLeast(1L)
        is DocumentPayload.PdfContent ->
            payload.pages.size.toLong().coerceAtLeast(1L)
    }

    fun createStarterPayload(fileType: DocFileType, title: String): DocumentPayload {
        val cleanTitle = title.ifBlank { "Untitled Document" }
        return when (fileType) {
            DocFileType.TXT -> DocumentPayload.TxtContent(
                text = "$cleanTitle\n${"=".repeat(cleanTitle.length.coerceAtMost(32))}\n\nStart writing plain text notes, drafts, or checklists here.\n"
            )
            DocFileType.DOCX -> DocumentPayload.DocxContent(
                blocks = listOf(
                    DocxBlock(style = DocxBlockStyle.HEADING_1, text = cleanTitle, bold = true),
                    DocxBlock(
                        style = DocxBlockStyle.PARAGRAPH,
                        text = "Executive summary or opening paragraph. Tap any block to edit text, toggle bold/italic formatting, or change heading styles."
                    ),
                    DocxBlock(style = DocxBlockStyle.HEADING_2, text = "Key Highlights", bold = true),
                    DocxBlock(style = DocxBlockStyle.BULLET, text = "First key takeaway or action item"),
                    DocxBlock(style = DocxBlockStyle.BULLET, text = "Second supporting detail")
                )
            )
            DocFileType.PPTX -> DocumentPayload.PptxContent(
                slides = listOf(
                    PptxSlide(
                        title = cleanTitle,
                        bullets = listOf(
                            "Subtitle or presenter overview",
                            "Key objective for this presentation"
                        ),
                        notes = "Opening remarks for the title slide.",
                        themeId = SlideTheme.MIDNIGHT.id
                    ),
                    PptxSlide(
                        title = "Agenda & Key Points",
                        bullets = listOf(
                            "Context & problem statement",
                            "Proposed solution & timeline",
                            "Next steps & ownership"
                        ),
                        notes = "Walk through each milestone with the team.",
                        themeId = SlideTheme.IVORY.id
                    )
                )
            )
            DocFileType.PDF -> DocumentPayload.PdfContent(
                pages = listOf(
                    PdfPageData(
                        pageNumber = 1,
                        heading = cleanTitle,
                        body = "This PDF document is authored natively on your device. You can edit headings, body text, add extra pages, or place page annotations and export a standard PDF file anytime."
                    )
                ),
                hasNativeBinary = false
            )
        }
    }

    private fun emptyPayload(fileType: DocFileType): DocumentPayload = when (fileType) {
        DocFileType.TXT -> DocumentPayload.TxtContent("")
        DocFileType.DOCX -> DocumentPayload.DocxContent(listOf(DocxBlock()))
        DocFileType.PPTX -> DocumentPayload.PptxContent(listOf(PptxSlide(title = "Slide 1")))
        DocFileType.PDF -> DocumentPayload.PdfContent(listOf(PdfPageData(pageNumber = 1)))
    }
}
