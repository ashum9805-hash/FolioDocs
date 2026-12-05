package com.example.viewmodel

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DocumentRepository
import com.example.engine.DocumentContentSerializer
import com.example.engine.PdfEngine
import com.example.model.DocFileType
import com.example.model.DocumentPayload
import com.example.model.DocxBlock
import com.example.model.DocxBlockStyle
import com.example.model.FolioDocument
import com.example.model.PdfAnnotation
import com.example.model.PdfPageData
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class WorkspaceUiState(
    val document: FolioDocument,
    val title: String,
    val folderName: String,
    val payload: DocumentPayload,
    val isEditMode: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false,
    val selectedSlideIndex: Int = 0,
    val selectedPdfPageIndex: Int = 0,
    val pdfBitmap: Bitmap? = null,
    val isRenderingPdf: Boolean = false
)

sealed interface WorkspaceEvent {
    data class ShowMessage(val message: String) : WorkspaceEvent
    data class LaunchShareIntent(val intent: Intent) : WorkspaceEvent
    data object SavedAndSynced : WorkspaceEvent
}

class WorkspaceViewModel(
    private val repository: DocumentRepository,
    initialDocument: FolioDocument,
    private val isSignedIn: Boolean = true
) : ViewModel() {

    private val fileType: DocFileType = initialDocument.resolvedType()
    private val initialPayload: DocumentPayload =
        DocumentContentSerializer.deserialize(fileType, initialDocument.contentJson)

    private val _uiState = MutableStateFlow(
        WorkspaceUiState(
            document = initialDocument,
            title = initialDocument.title,
            folderName = initialDocument.folderName,
            payload = initialPayload,
            isEditMode = isSignedIn && fileType == DocFileType.TXT
        )
    )
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<WorkspaceEvent>()
    val events = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.fileVault.ensureLocalFileMaterialized(
                docId = initialDocument.id,
                fileType = fileType,
                contentJson = initialDocument.contentJson
            )
            if (fileType == DocFileType.PDF) {
                renderCurrentPdfPage()
            }
        }
    }

    fun setEditMode(editMode: Boolean) {
        _uiState.update { it.copy(isEditMode = editMode) }
    }

    fun updateTitle(newTitle: String) {
        _uiState.update {
            it.copy(title = newTitle.take(160), hasUnsavedChanges = true)
        }
    }

    fun updateFolder(newFolder: String) {
        _uiState.update {
            it.copy(folderName = newFolder.take(40), hasUnsavedChanges = true)
        }
    }

    // --- TXT OPERATIONS ---
    fun updateTxtText(text: String) {
        _uiState.update { state ->
            state.copy(
                payload = DocumentPayload.TxtContent(text),
                hasUnsavedChanges = true
            )
        }
    }

    fun replaceTxtAll(find: String, replace: String): Int {
        if (find.isEmpty()) return 0
        val current = (_uiState.value.payload as? DocumentPayload.TxtContent)?.text ?: return 0
        var count = 0
        var idx = current.indexOf(find, ignoreCase = false)
        while (idx >= 0) {
            count++
            idx = current.indexOf(find, idx + find.length, ignoreCase = false)
        }
        if (count > 0) {
            updateTxtText(current.replace(find, replace))
        }
        return count
    }

    // --- DOCX OPERATIONS ---
    fun updateDocxBlock(blockId: String, newText: String) {
        updateDocx { blocks ->
            blocks.map { if (it.id == blockId) it.copy(text = newText) else it }
        }
    }

    fun updateDocxBlockStyle(blockId: String, style: DocxBlockStyle) {
        updateDocx { blocks ->
            blocks.map { if (it.id == blockId) it.copy(style = style) else it }
        }
    }

    fun toggleDocxBold(blockId: String) {
        updateDocx { blocks ->
            blocks.map { if (it.id == blockId) it.copy(bold = !it.bold) else it }
        }
    }

    fun toggleDocxItalic(blockId: String) {
        updateDocx { blocks ->
            blocks.map { if (it.id == blockId) it.copy(italic = !it.italic) else it }
        }
    }

    fun addDocxBlock(style: DocxBlockStyle) {
        updateDocx { blocks ->
            blocks + DocxBlock(style = style, text = "")
        }
    }

    fun moveDocxBlock(blockId: String, direction: Int) {
        updateDocx { blocks ->
            val idx = blocks.indexOfFirst { it.id == blockId }
            val target = idx + direction
            if (idx < 0 || target !in blocks.indices) return@updateDocx blocks
            blocks.toMutableList().apply {
                val item = removeAt(idx)
                add(target, item)
            }
        }
    }

    fun deleteDocxBlock(blockId: String) {
        updateDocx { blocks ->
            if (blocks.size <= 1) blocks else blocks.filterNot { it.id == blockId }
        }
    }

    private inline fun updateDocx(transform: (List<DocxBlock>) -> List<DocxBlock>) {
        _uiState.update { state ->
            val current = (state.payload as? DocumentPayload.DocxContent) ?: return@update state
            state.copy(
                payload = current.copy(blocks = transform(current.blocks)),
                hasUnsavedChanges = true
            )
        }
    }

    // --- PPTX OPERATIONS ---
    fun selectSlide(index: Int) {
        _uiState.update { state ->
            val slides = (state.payload as? DocumentPayload.PptxContent)?.slides ?: return@update state
            state.copy(selectedSlideIndex = index.coerceIn(0, (slides.size - 1).coerceAtLeast(0)))
        }
    }

    fun updateCurrentSlide(
        title: String? = null,
        bulletsText: String? = null,
        notes: String? = null,
        themeId: String? = null
    ) {
        _uiState.update { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@update state
            val idx = state.selectedSlideIndex.coerceIn(0, (pptx.slides.size - 1).coerceAtLeast(0))
            val updatedSlides = pptx.slides.mapIndexed { i, slide ->
                if (i != idx) slide
                else slide.copy(
                    title = title ?: slide.title,
                    bullets = bulletsText?.lines()?.map { it.trimStart('•', ' ') } ?: slide.bullets,
                    notes = notes ?: slide.notes,
                    themeId = themeId ?: slide.themeId
                )
            }
            state.copy(payload = pptx.copy(slides = updatedSlides), hasUnsavedChanges = true)
        }
    }

    fun addSlide() {
        _uiState.update { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@update state
            val newSlide = PptxSlide(
                title = "Slide ${pptx.slides.size + 1}",
                bullets = listOf("Key point 1", "Key point 2"),
                notes = "",
                themeId = SlideTheme.IVORY.id
            )
            val newSlides = pptx.slides + newSlide
            state.copy(
                payload = pptx.copy(slides = newSlides),
                selectedSlideIndex = newSlides.lastIndex,
                hasUnsavedChanges = true
            )
        }
    }

    fun duplicateCurrentSlide() {
        _uiState.update { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@update state
            val idx = state.selectedSlideIndex.coerceIn(0, (pptx.slides.size - 1).coerceAtLeast(0))
            val source = pptx.slides.getOrNull(idx) ?: return@update state
            val copy = source.copy(
                id = UUID.randomUUID().toString(),
                title = "${source.title} (Copy)"
            )
            val mutable = pptx.slides.toMutableList().apply { add(idx + 1, copy) }
            state.copy(
                payload = pptx.copy(slides = mutable),
                selectedSlideIndex = idx + 1,
                hasUnsavedChanges = true
            )
        }
    }

    fun moveCurrentSlide(direction: Int) {
        _uiState.update { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@update state
            val idx = state.selectedSlideIndex
            val target = idx + direction
            if (idx !in pptx.slides.indices || target !in pptx.slides.indices) return@update state
            val mutable = pptx.slides.toMutableList().apply {
                val s = removeAt(idx)
                add(target, s)
            }
            state.copy(
                payload = pptx.copy(slides = mutable),
                selectedSlideIndex = target,
                hasUnsavedChanges = true
            )
        }
    }

    fun deleteCurrentSlide() {
        _uiState.update { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@update state
            if (pptx.slides.size <= 1) return@update state
            val idx = state.selectedSlideIndex.coerceIn(0, pptx.slides.lastIndex)
            val remaining = pptx.slides.toMutableList().apply { removeAt(idx) }
            state.copy(
                payload = pptx.copy(slides = remaining),
                selectedSlideIndex = idx.coerceAtMost(remaining.lastIndex),
                hasUnsavedChanges = true
            )
        }
    }

    // --- PDF OPERATIONS ---
    fun selectPdfPage(index: Int) {
        _uiState.update { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@update state
            val clamped = index.coerceIn(0, (pdf.pages.size - 1).coerceAtLeast(0))
            state.copy(selectedPdfPageIndex = clamped)
        }
        renderCurrentPdfPage()
    }

    fun updateCurrentPdfPageText(heading: String? = null, body: String? = null) {
        _uiState.update { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@update state
            val idx = state.selectedPdfPageIndex.coerceIn(0, (pdf.pages.size - 1).coerceAtLeast(0))
            val updatedPages = pdf.pages.mapIndexed { i, p ->
                if (i != idx) p else p.copy(
                    heading = heading ?: p.heading,
                    body = body ?: p.body
                )
            }
            state.copy(
                payload = pdf.copy(pages = updatedPages),
                hasUnsavedChanges = true
            )
        }
    }

    fun addPdfPage() {
        _uiState.update { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@update state
            val nextNum = pdf.pages.size + 1
            val updatedPages = pdf.pages + PdfPageData(
                pageNumber = nextNum,
                heading = "Page $nextNum",
                body = ""
            )
            state.copy(
                payload = pdf.copy(pages = updatedPages),
                selectedPdfPageIndex = updatedPages.lastIndex,
                hasUnsavedChanges = true
            )
        }
        renderCurrentPdfPage()
    }

    fun deleteCurrentPdfPage() {
        _uiState.update { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@update state
            if (pdf.pages.size <= 1) return@update state
            val idx = state.selectedPdfPageIndex.coerceIn(0, pdf.pages.lastIndex)
            val remaining = pdf.pages.toMutableList().apply { removeAt(idx) }
                .mapIndexed { i, page -> page.copy(pageNumber = i + 1) }
            state.copy(
                payload = pdf.copy(pages = remaining),
                selectedPdfPageIndex = idx.coerceAtMost(remaining.lastIndex),
                hasUnsavedChanges = true
            )
        }
        renderCurrentPdfPage()
    }

    fun addPdfAnnotation(text: String, xFraction: Float, yFraction: Float, colorHex: String) {
        if (text.isBlank()) return
        _uiState.update { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@update state
            val idx = state.selectedPdfPageIndex.coerceIn(0, (pdf.pages.size - 1).coerceAtLeast(0))
            val annotation = PdfAnnotation(
                text = text.trim(),
                xFraction = xFraction.coerceIn(0.05f, 0.75f),
                yFraction = yFraction.coerceIn(0.05f, 0.85f),
                colorHex = colorHex
            )
            val updatedPages = pdf.pages.mapIndexed { i, p ->
                if (i != idx) p else p.copy(annotations = p.annotations + annotation)
            }
            state.copy(
                payload = pdf.copy(pages = updatedPages),
                hasUnsavedChanges = true
            )
        }
    }

    fun removePdfAnnotation(annotationId: String) {
        _uiState.update { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@update state
            val idx = state.selectedPdfPageIndex.coerceIn(0, (pdf.pages.size - 1).coerceAtLeast(0))
            val updatedPages = pdf.pages.mapIndexed { i, p ->
                if (i != idx) p else p.copy(
                    annotations = p.annotations.filterNot { it.id == annotationId }
                )
            }
            state.copy(
                payload = pdf.copy(pages = updatedPages),
                hasUnsavedChanges = true
            )
        }
    }

    private fun renderCurrentPdfPage() {
        val state = _uiState.value
        if (fileType != DocFileType.PDF) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRenderingPdf = true) }
            val file: File = repository.fileVault.getLocalFile(state.document.id, DocFileType.PDF)
            val bitmap = withContext(Dispatchers.IO) {
                PdfEngine.renderPdfPageBitmap(file, state.selectedPdfPageIndex)
            }
            _uiState.update { it.copy(pdfBitmap = bitmap, isRenderingPdf = false) }
        }
    }

    // --- SAVE, EXPORT, SHARE ---
    fun saveChanges() {
        val state = _uiState.value
        if (state.isSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val result = repository.saveDocumentEdits(
                docId = state.document.id,
                title = state.title,
                folderName = state.folderName,
                fileType = fileType,
                payload = state.payload,
                pinned = state.document.pinned,
                sourceUriString = state.document.sourceUriString
            )
            _uiState.update { it.copy(isSaving = false) }
            result.onSuccess {
                val updatedJson = DocumentContentSerializer.serialize(state.payload)
                _uiState.update {
                    it.copy(
                        hasUnsavedChanges = false,
                        document = it.document.copy(
                            title = state.title.ifBlank { "Untitled Document" },
                            folderName = state.folderName.ifBlank { "Workspace" },
                            contentJson = updatedJson
                        )
                    )
                }
                if (fileType == DocFileType.PDF) {
                    renderCurrentPdfPage()
                }
                _events.emit(WorkspaceEvent.SavedAndSynced)
            }.onFailure { err ->
                _events.emit(
                    WorkspaceEvent.ShowMessage(err.localizedMessage ?: "Failed to save changes")
                )
            }
        }
    }

    fun exportToDevice(destinationUri: Uri) {
        val state = _uiState.value
        viewModelScope.launch {
            // Write current in-memory edits to local file before exporting
            repository.fileVault.writeLocalDocument(state.document.id, fileType, state.payload)
            val contentJson = DocumentContentSerializer.serialize(state.payload)
            val result = repository.fileVault.exportToUri(
                docId = state.document.id,
                fileType = fileType,
                contentJson = contentJson,
                destinationUri = destinationUri
            )
            result.onSuccess {
                _events.emit(
                    WorkspaceEvent.ShowMessage("Exported ${state.title}.${fileType.extension}")
                )
            }.onFailure { err ->
                _events.emit(
                    WorkspaceEvent.ShowMessage(err.localizedMessage ?: "Export failed")
                )
            }
        }
    }

    fun shareDocument() {
        val state = _uiState.value
        viewModelScope.launch {
            repository.fileVault.writeLocalDocument(state.document.id, fileType, state.payload)
            val contentJson = DocumentContentSerializer.serialize(state.payload)
            val result = repository.fileVault.createShareIntent(
                docId = state.document.id,
                title = state.title,
                fileType = fileType,
                contentJson = contentJson
            )
            result.onSuccess { intent ->
                _events.emit(WorkspaceEvent.LaunchShareIntent(intent))
            }.onFailure { err ->
                _events.emit(
                    WorkspaceEvent.ShowMessage(err.localizedMessage ?: "Share failed")
                )
            }
        }
    }
}
