package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.UUID

enum class DocFileType(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    PDF("PDF", "pdf", "application/pdf"),
    PPTX("PPTX", "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    DOCX("DOCX", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TXT("TXT", "txt", "text/plain");

    companion object {
        fun fromRaw(raw: String?): DocFileType {
            val normalized = raw?.trim()?.uppercase()
            return when (normalized) {
                "PDF" -> PDF
                "PPT", "PPTX" -> PPTX
                "DOC", "DOCX" -> DOCX
                else -> TXT
            }
        }

        fun fromFileName(name: String, mimeType: String? = null): DocFileType {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when {
                ext == "pdf" || mimeType == "application/pdf" -> PDF
                ext == "pptx" || ext == "ppt" ||
                    mimeType?.contains("presentation") == true ||
                    mimeType?.contains("powerpoint") == true -> PPTX
                ext == "docx" || ext == "doc" ||
                    mimeType?.contains("wordprocessingml") == true ||
                    mimeType?.contains("msword") == true -> DOCX
                else -> TXT
            }
        }
    }
}

enum class SyncStatus {
    SYNCED,
    PENDING_UPLOAD,
    OFFLINE_CACHED
}

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK
}

enum class SortOrder(val label: String) {
    RECENT("Recent"),
    TITLE("Title A–Z"),
    TYPE("Format")
}

@Keep
@IgnoreExtraProperties
data class FolioDocument(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val fileType: String = "TXT",
    val extension: String = "txt",
    val folderName: String = "Workspace",
    val summary: String = "",
    val contentJson: String = "",
    val sizeBytes: Long = 0L,
    val pageCount: Long = 1L,
    val pinned: Boolean = false,
    val offlineAvailable: Boolean = true,
    val sourceUriString: String? = null,
    val payloadChunkCount: Int = 0,
    val binaryChunkCount: Int = 0,
    val trashedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedType(): DocFileType = DocFileType.fromRaw(fileType)

    fun inTrash(): Boolean = trashedAt != null

    fun toCreateMap(): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to userId,
            "title" to title.take(160).ifBlank { "Untitled Document" },
            "fileType" to resolvedType().label,
            "extension" to resolvedType().extension,
            "folderName" to folderName.take(40).ifBlank { "Workspace" },
            "summary" to summary.take(400),
            "contentJson" to contentJson.take(450000),
            "sizeBytes" to sizeBytes.coerceIn(0L, 50_000_000L),
            "pageCount" to pageCount.coerceIn(1L, 500L),
            "pinned" to pinned,
            "offlineAvailable" to offlineAvailable,
            "sourceUriString" to sourceUriString?.take(1000),
            "payloadChunkCount" to payloadChunkCount.coerceIn(0, 50),
            "binaryChunkCount" to binaryChunkCount.coerceIn(0, 50),
            "trashedAt" to trashedAt,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

data class DocumentListItem(
    val document: FolioDocument,
    val syncStatus: SyncStatus,
    val localFileExists: Boolean
)

// Structured editable payloads per format

sealed interface DocumentPayload {
    data class TxtContent(
        val text: String = ""
    ) : DocumentPayload

    data class DocxContent(
        val blocks: List<DocxBlock> = emptyList()
    ) : DocumentPayload

    data class PptxContent(
        val slides: List<PptxSlide> = emptyList()
    ) : DocumentPayload

    data class PdfContent(
        val pages: List<PdfPageData> = emptyList(),
        val hasNativeBinary: Boolean = false
    ) : DocumentPayload
}

enum class DocxBlockStyle(val label: String) {
    HEADING_1("Heading 1"),
    HEADING_2("Heading 2"),
    PARAGRAPH("Paragraph"),
    BULLET("Bullet"),
    QUOTE("Quote");

    companion object {
        fun fromRaw(raw: String?): DocxBlockStyle =
            entries.firstOrNull { it.name == raw } ?: PARAGRAPH
    }
}

data class DocxBlock(
    val id: String = UUID.randomUUID().toString(),
    val style: DocxBlockStyle = DocxBlockStyle.PARAGRAPH,
    val text: String = "",
    val bold: Boolean = false,
    val italic: Boolean = false
)

enum class SlideTheme(
    val id: String,
    val label: String,
    val bgHex: Long,
    val textHex: Long,
    val accentHex: Long
) {
    IVORY("ivory", "Ivory Paper", 0xFFFAF8F4, 0xFF171C26, 0xFF2347D5),
    MIDNIGHT("midnight", "Midnight Ink", 0xFF152C4C, 0xFFF8FAFC, 0xFF8CA6FF),
    TERRACOTTA("terracotta", "Terracotta", 0xFF4A1E16, 0xFFFEF2EF, 0xFFF59E0B),
    SAGE("sage", "Forest Sage", 0xFF13382C, 0xFFECFDF5, 0xFF34D399),
    COBALT("cobalt", "Studio Cobalt", 0xFF1E3A8A, 0xFFF8FAFC, 0xFFFBBF24);

    companion object {
        fun fromId(id: String?): SlideTheme =
            entries.firstOrNull { it.id == id } ?: IVORY
    }
}

data class PptxSlide(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val bullets: List<String> = emptyList(),
    val notes: String = "",
    val themeId: String = SlideTheme.IVORY.id
)

data class PdfAnnotation(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    val xFraction: Float = 0.15f,
    val yFraction: Float = 0.15f,
    val colorHex: String = "#2347D5"
)

data class PdfPageData(
    val pageNumber: Int = 1,
    val heading: String = "",
    val body: String = "",
    val annotations: List<PdfAnnotation> = emptyList()
)
