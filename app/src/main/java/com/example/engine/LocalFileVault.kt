package com.example.engine

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.model.DocFileType
import com.example.model.DocumentPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream

data class ImportedDocumentResult(
    val docId: String,
    val title: String,
    val fileType: DocFileType,
    val payload: DocumentPayload,
    val sizeBytes: Long,
    val localFile: File
)

class LocalFileVault(private val context: Context) {

    private val docsDir: File
        get() = File(context.filesDir, "documents").apply {
            if (!exists()) mkdirs()
        }

    fun getLocalFile(docId: String, fileType: DocFileType): File {
        return File(docsDir, "$docId.${fileType.extension}")
    }

    fun hasLocalFile(docId: String, fileType: DocFileType): Boolean {
        val file = getLocalFile(docId, fileType)
        return file.exists() && file.length() > 0L
    }

    suspend fun importFromUri(uri: Uri, docId: String): Result<ImportedDocumentResult> =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val mimeType = resolver.getType(uri)
                val displayName = queryDisplayName(uri) ?: "Imported_Document"
                val fileType = DocFileType.fromFileName(displayName, mimeType)
                val cleanTitle = displayName.substringBeforeLast('.').ifBlank { "Imported Document" }

                val rawBytes = resolver.openInputStream(uri)?.use { stream ->
                    val maxBytes = 50_000_000
                    val buffer = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val read = stream.read(buffer)
                        if (read == -1) break
                        total += read
                        require(total <= maxBytes) { "File exceeds the 50 MB limit." }
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                } ?: error("Could not open selected file.")

                val targetFile = getLocalFile(docId, fileType)
                FileOutputStream(targetFile).use { it.write(rawBytes) }

                val payload: DocumentPayload = when (fileType) {
                    DocFileType.TXT -> TxtEngine.readTxt(ByteArrayInputStream(rawBytes))
                    DocFileType.DOCX -> DocxEngine.readDocx(ByteArrayInputStream(rawBytes))
                    DocFileType.PPTX -> PptxEngine.readPresentation(rawBytes, displayName)
                    DocFileType.PDF -> PdfEngine.inspectAndExtractPdf(targetFile)
                }

                // If legacy .ppt or .doc was imported, normalize local binary to valid .pptx/.docx on save
                if (displayName.endsWith(".ppt", ignoreCase = true) && payload is DocumentPayload.PptxContent) {
                    FileOutputStream(targetFile).use { PptxEngine.writePptx(payload, it) }
                }

                Result.success(
                    ImportedDocumentResult(
                        docId = docId,
                        title = cleanTitle.take(160),
                        fileType = fileType,
                        payload = payload,
                        sizeBytes = targetFile.length(),
                        localFile = targetFile
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun writeLocalDocument(
        docId: String,
        fileType: DocFileType,
        payload: DocumentPayload
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val file = getLocalFile(docId, fileType)
            val tempFile = File(docsDir, "$docId.tmp.${fileType.extension}")
            val existingPdf = if (fileType == DocFileType.PDF && file.exists()) file else null

            FileOutputStream(tempFile).use { out ->
                when (payload) {
                    is DocumentPayload.TxtContent -> TxtEngine.writeTxt(payload, out)
                    is DocumentPayload.DocxContent -> DocxEngine.writeDocx(payload, out)
                    is DocumentPayload.PptxContent -> PptxEngine.writePptx(payload, out)
                    is DocumentPayload.PdfContent -> PdfEngine.writePdf(payload, existingPdf, out)
                }
            }
            if (file.exists()) file.delete()
            if (!tempFile.renameTo(file)) {
                tempFile.copyTo(file, overwrite = true)
                tempFile.delete()
            }
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun ensureLocalFileMaterialized(
        docId: String,
        fileType: DocFileType,
        contentJson: String
    ): File = withContext(Dispatchers.IO) {
        val file = getLocalFile(docId, fileType)
        if (!file.exists() || file.length() == 0L) {
            val payload = DocumentContentSerializer.deserialize(fileType, contentJson)
            writeLocalDocument(docId, fileType, payload)
        }
        file
    }

    suspend fun writeLocalRawBytes(
        docId: String,
        fileType: DocFileType,
        bytes: ByteArray
    ): File = withContext(Dispatchers.IO) {
        val file = getLocalFile(docId, fileType)
        val tempFile = File(docsDir, "$docId.tmp.${fileType.extension}")
        FileOutputStream(tempFile).use { it.write(bytes) }
        if (file.exists()) file.delete()
        if (!tempFile.renameTo(file)) {
            tempFile.copyTo(file, overwrite = true)
            tempFile.delete()
        }
        file
    }

    suspend fun readLocalRawBytesIfWithinLimit(
        docId: String,
        fileType: DocFileType,
        maxBytes: Long
    ): ByteArray? = withContext(Dispatchers.IO) {
        val file = getLocalFile(docId, fileType)
        if (!file.exists() || file.length() <= 0L || file.length() > maxBytes) {
            null
        } else {
            file.readBytes()
        }
    }

    suspend fun exportToUri(
        docId: String,
        fileType: DocFileType,
        contentJson: String,
        destinationUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val file = ensureLocalFileMaterialized(docId, fileType, contentJson)
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Unable to open destination file for writing.")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createShareIntent(
        docId: String,
        title: String,
        fileType: DocFileType,
        contentJson: String
    ): Result<Intent> = withContext(Dispatchers.IO) {
        try {
            val sourceFile = ensureLocalFileMaterialized(docId, fileType, contentJson)
            val safeTitle = title.replace(Regex("[^a-zA-Z0-9_\\- ]"), "").trim().ifBlank { "Document" }
            val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val cutoffMs = System.currentTimeMillis() - 60L * 60L * 1000L
            exportDir.listFiles()?.forEach { existing ->
                if (existing.lastModified() < cutoffMs) {
                    existing.delete()
                }
            }
            val shareFile = File(exportDir, "$safeTitle.${fileType.extension}")
            sourceFile.copyTo(shareFile, overwrite = true)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                shareFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = fileType.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, safeTitle)
                clipData = ClipData.newRawUri(safeTitle, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Result.success(Intent.createChooser(intent, "Share $safeTitle.${fileType.extension}"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteLocalFile(docId: String, fileType: DocFileType) {
        val file = getLocalFile(docId, fileType)
        if (file.exists()) file.delete()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }
}
