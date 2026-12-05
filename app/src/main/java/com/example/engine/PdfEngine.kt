package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.model.DocumentPayload
import com.example.model.PdfAnnotation
import com.example.model.PdfPageData
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

object PdfEngine {

    private const val A4_WIDTH = 595
    private const val A4_HEIGHT = 842
    private const val MARGIN = 48f

    fun inspectAndExtractPdf(file: File): DocumentPayload.PdfContent {
        var pageCount = 1
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pageCount = renderer.pageCount.coerceAtLeast(1)
                }
            }
        } catch (_: Exception) {
            pageCount = 1
        }

        val extractedText = extractTextFromPdfBytes(file.readBytes())
        val pages = if (extractedText.isNotBlank()) {
            val chunks = extractedText.split("\u000C").filter { it.isNotBlank() }
            (0 until pageCount).map { idx ->
                val raw = chunks.getOrNull(idx)?.trim().orEmpty()
                val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }
                PdfPageData(
                    pageNumber = idx + 1,
                    heading = lines.firstOrNull().orEmpty(),
                    body = lines.drop(1).joinToString("\n")
                )
            }
        } else {
            (0 until pageCount).map { idx ->
                PdfPageData(
                    pageNumber = idx + 1,
                    heading = "Page ${idx + 1}",
                    body = ""
                )
            }
        }

        return DocumentPayload.PdfContent(
            pages = pages,
            hasNativeBinary = true
        )
    }

    fun renderPdfPageBitmap(file: File, pageIndex: Int, targetWidth: Int = 1080): Bitmap? {
        if (!file.exists()) return null
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex < 0 || pageIndex >= renderer.pageCount) return null
                    renderer.openPage(pageIndex).use { page ->
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val w = targetWidth.coerceIn(320, 1800)
                        val h = (w * ratio).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun writePdf(
        content: DocumentPayload.PdfContent,
        existingPdfFile: File?,
        outputStream: OutputStream
    ) {
        val pdfDocument = PdfDocument()
        val pages = content.pages.ifEmpty { listOf(PdfPageData(pageNumber = 1)) }

        var nativeRenderer: PdfRenderer? = null
        var nativePfd: ParcelFileDescriptor? = null

        try {
            if (content.hasNativeBinary && existingPdfFile != null && existingPdfFile.exists()) {
                try {
                    nativePfd = ParcelFileDescriptor.open(existingPdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    nativeRenderer = PdfRenderer(nativePfd)
                } catch (_: Exception) {
                    nativeRenderer = null
                }
            }

            pages.forEachIndexed { idx, pageData ->
                val nativePageCount = nativeRenderer?.pageCount ?: 0
                if (nativeRenderer != null && idx < nativePageCount) {
                    nativeRenderer.openPage(idx).use { srcPage ->
                        val pageW = srcPage.width.coerceAtLeast(A4_WIDTH)
                        val pageH = srcPage.height.coerceAtLeast(A4_HEIGHT)
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                        val outPage = pdfDocument.startPage(pageInfo)

                        val bmp = Bitmap.createBitmap(pageW * 2, pageH * 2, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        outPage.canvas.drawBitmap(bmp, null, RectF(0f, 0f, pageW.toFloat(), pageH.toFloat()), null)
                        bmp.recycle()

                        drawAnnotationsOnCanvas(outPage.canvas, pageData.annotations, pageW.toFloat(), pageH.toFloat())
                        pdfDocument.finishPage(outPage)
                    }
                } else {
                    val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, idx + 1).create()
                    val outPage = pdfDocument.startPage(pageInfo)
                    drawTypesetPage(outPage.canvas, pageData, idx + 1, pages.size)
                    drawAnnotationsOnCanvas(outPage.canvas, pageData.annotations, A4_WIDTH.toFloat(), A4_HEIGHT.toFloat())
                    pdfDocument.finishPage(outPage)
                }
            }

            pdfDocument.writeTo(outputStream)
        } finally {
            try { nativeRenderer?.close() } catch (_: Exception) {}
            try { nativePfd?.close() } catch (_: Exception) {}
            pdfDocument.close()
        }
    }

    private fun drawTypesetPage(
        canvas: Canvas,
        pageData: PdfPageData,
        pageNumber: Int,
        totalPages: Int
    ) {
        canvas.drawColor(Color.WHITE)
        val usableWidth = (A4_WIDTH - MARGIN * 2).toInt()
        var currentY = MARGIN + 12f

        if (pageData.heading.isNotBlank()) {
            val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#171C26")
                textSize = 20f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            }
            val layout = StaticLayout.Builder
                .obtain(pageData.heading, 0, pageData.heading.length, headingPaint, usableWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1.15f)
                .build()
            canvas.save()
            canvas.translate(MARGIN, currentY)
            layout.draw(canvas)
            canvas.restore()
            currentY += layout.height + 14f

            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E2DDD2")
                strokeWidth = 1.2f
            }
            canvas.drawLine(MARGIN, currentY - 6f, A4_WIDTH - MARGIN, currentY - 6f, rulePaint)
        }

        if (pageData.body.isNotBlank()) {
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2A303D")
                textSize = 11.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val layout = StaticLayout.Builder
                .obtain(pageData.body, 0, pageData.body.length, bodyPaint, usableWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(3f, 1.35f)
                .build()
            canvas.save()
            canvas.translate(MARGIN, currentY)
            layout.draw(canvas)
            canvas.restore()
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7A8190")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(
            "Page $pageNumber of $totalPages",
            A4_WIDTH - MARGIN,
            A4_HEIGHT - 28f,
            footerPaint
        )
    }

    private fun drawAnnotationsOnCanvas(
        canvas: Canvas,
        annotations: List<PdfAnnotation>,
        pageW: Float,
        pageH: Float
    ) {
        annotations.forEach { ann ->
            if (ann.text.isBlank()) return@forEach
            val color = try {
                Color.parseColor(ann.colorHex)
            } catch (_: Exception) {
                Color.parseColor("#2347D5")
            }
            val x = (ann.xFraction.coerceIn(0.05f, 0.72f)) * pageW
            val y = (ann.yFraction.coerceIn(0.05f, 0.85f)) * pageH
            val maxW = (pageW - x - 20f).coerceAtLeast(120f).toInt()

            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.WHITE
                textSize = 10f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val layout = StaticLayout.Builder
                .obtain(ann.text, 0, ann.text.length, textPaint, (maxW - 16).coerceAtLeast(60))
                .build()

            val boxW = (layout.width + 16f).coerceAtMost(maxW.toFloat())
            val boxH = layout.height + 12f

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                alpha = 230
            }
            canvas.drawRoundRect(RectF(x, y, x + boxW, y + boxH), 8f, 8f, bgPaint)
            canvas.save()
            canvas.translate(x + 8f, y + 6f)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun extractTextFromPdfBytes(bytes: ByteArray): String {
        val raw = String(bytes, StandardCharsets.ISO_8859_1)
        val extracted = StringBuilder()

        // First collect any uncompressed BT...ET text operators, plus FlateDecode streams
        val streamRegex = Regex("stream\\r?\\n([\\s\\S]*?)\\r?\\nendstream")
        val matches = streamRegex.findAll(raw)
        for (match in matches) {
            val streamStr = match.groupValues[1]
            val streamBytes = streamStr.toByteArray(StandardCharsets.ISO_8859_1)
            val content = tryInflate(streamBytes) ?: streamStr
            val textOps = extractPdfTextOperators(content)
            if (textOps.isNotBlank()) {
                extracted.append(textOps).append("\u000C")
            }
        }
        return extracted.toString().trim()
    }

    private fun tryInflate(compressed: ByteArray): String? {
        return try {
            val inflater = Inflater()
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var guard = 0
            while (!inflater.finished() && guard < 200) {
                val count = inflater.inflate(buffer)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buffer, 0, count)
                }
                guard++
            }
            inflater.end()
            val result = out.toString(StandardCharsets.ISO_8859_1.name())
            if (result.contains("BT") || result.contains("Tj") || result.contains("TJ")) result else null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractPdfTextOperators(streamContent: String): String {
        if (!streamContent.contains("Tj") && !streamContent.contains("TJ")) return ""
        val sb = StringBuilder()
        val tjRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*Tj")
        val tjArrayRegex = Regex("\\[(.*?)\\]\\s*TJ", RegexOption.DOT_MATCHES_ALL)
        val parenRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)")

        streamContent.lines().forEach { line ->
            var matched = false
            tjRegex.findAll(line).forEach { m ->
                sb.append(unescapePdfString(m.groupValues[1]))
                matched = true
            }
            tjArrayRegex.findAll(line).forEach { arrMatch ->
                parenRegex.findAll(arrMatch.groupValues[1]).forEach { p ->
                    sb.append(unescapePdfString(p.groupValues[1]))
                }
                matched = true
            }
            if (matched) sb.append('\n')
        }
        return sb.toString().replace(Regex("\\n{3,}"), "\n\n").trim()
    }

    private fun unescapePdfString(s: String): String = s
        .replace("\\n", "\n")
        .replace("\\r", "")
        .replace("\\t", " ")
        .replace("\\(", "(")
        .replace("\\)", ")")
        .replace("\\\\", "\\")
}
