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
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

enum class AutoSaveState {
    IDLE,
    PENDING,
    SAVING,
    SAVED,
    ERROR
}

data class EditorSnapshot(
    val title: String,
    val folderName: String,
    val payload: DocumentPayload
)

data class SyncConflictState(
    val localSnapshot: EditorSnapshot,
    val remoteDocument: FolioDocument,
    val remoteSummary: String
)

data class WorkspaceUiState(
    val document: FolioDocument,
    val title: String,
    val folderName: String,
    val payload: DocumentPayload,
    val isEditMode: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val autoSaveState: AutoSaveState = AutoSaveState.IDLE,
    val selectedSlideIndex: Int = 0,
    val selectedPdfPageIndex: Int = 0,
    val pdfBitmap: Bitmap? = null,
    val isRenderingPdf: Boolean = false,
    val isHydratingCloud: Boolean = false,
    val cloudHydrationError: String? = null,
    val syncConflict: SyncConflictState? = null,
    val isRemoteTrashed: Boolean = false
)

sealed interface WorkspaceEvent {
    data class ShowMessage(val message: String) : WorkspaceEvent
    data class LaunchShareIntent(val intent: Intent) : WorkspaceEvent
    data object SavedAndSynced : WorkspaceEvent
}

class WorkspaceViewModel(
    private val repository: DocumentRepository,
    private val initialDocument: FolioDocument,
    private val isSignedIn: Boolean = true
) : ViewModel() {

    private val fileType: DocFileType = initialDocument.resolvedType()
    private val initialPayload: DocumentPayload =
        DocumentContentSerializer.deserialize(fileType, initialDocument.contentJson)
    private val initialNeedsCloudHydration: Boolean = isSignedIn && (
        (initialDocument.payloadChunkCount > 0 && initialDocument.contentJson.isBlank()) ||
            (initialDocument.binaryChunkCount > 0 && !repository.fileVault.hasLocalFile(initialDocument.id, fileType))
        )

    private val history = EditorHistory<EditorSnapshot>()
    private var lastSavedSnapshot = EditorSnapshot(
        title = initialDocument.title,
        folderName = initialDocument.folderName,
        payload = initialPayload
    )
    private var baseCloudUpdatedAt: Timestamp? = initialDocument.updatedAt
    private var autoSaveJob: Job? = null

    private val _uiState = MutableStateFlow(
        WorkspaceUiState(
            document = initialDocument,
            title = initialDocument.title,
            folderName = initialDocument.folderName,
            payload = initialPayload,
            isEditMode = isSignedIn && fileType == DocFileType.TXT && !initialNeedsCloudHydration,
            isHydratingCloud = initialNeedsCloudHydration,
            isRemoteTrashed = initialDocument.inTrash()
        )
    )
    val uiState: StateFlow<WorkspaceUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<WorkspaceEvent>()
    val events = _events.asSharedFlow()

    init {
        if (initialNeedsCloudHydration) {
            hydrateFromCloud(initialDocument, startObserverAfter = true)
        } else {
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
            if (isSignedIn) {
                observeRemoteUpdates()
            }
        }
    }

    fun retryCloudHydration() {
        val current = _uiState.value
        if (current.isHydratingCloud || !isSignedIn) return
        hydrateFromCloud(current.document, startObserverAfter = false)
    }

    private fun Timestamp.isNewerThan(other: Timestamp): Boolean {
        return seconds > other.seconds || (seconds == other.seconds && nanoseconds > other.nanoseconds)
    }

    private fun observeRemoteUpdates() {
        val uid = repository.currentUserIdOrNull() ?: return
        viewModelScope.launch {
            repository.observeDocumentUpdates(uid, initialDocument.id).collect { update ->
                val remote = update?.document ?: return@collect
                if (update.hasPendingWrites) return@collect
                val current = _uiState.value
                if (current.isSaving || current.isHydratingCloud) return@collect

                if (remote.inTrash()) {
                    autoSaveJob?.cancel()
                    _uiState.update { it.copy(isRemoteTrashed = true) }
                    return@collect
                } else if (current.isRemoteTrashed) {
                    _uiState.update { it.copy(isRemoteTrashed = false) }
                }

                val remoteTs = remote.updatedAt
                val baseTs = baseCloudUpdatedAt
                val isNewerRemote = when {
                    remoteTs == null -> false
                    baseTs == null -> true
                    else -> remoteTs.isNewerThan(baseTs)
                }
                if (!isNewerRemote) return@collect

                val hydratedRemote = repository.hydrateDocumentForWorkspace(remote).getOrElse { remote }
                val remotePayload = withContext(Dispatchers.Default) {
                    DocumentContentSerializer.deserialize(fileType, hydratedRemote.contentJson)
                }
                val remoteSnapshot = EditorSnapshot(
                    title = hydratedRemote.title,
                    folderName = hydratedRemote.folderName,
                    payload = remotePayload
                )

                if (remoteSnapshot == lastSavedSnapshot) {
                    baseCloudUpdatedAt = hydratedRemote.updatedAt
                    _uiState.update { it.copy(document = hydratedRemote) }
                    return@collect
                }

                if (!current.hasUnsavedChanges) {
                    lastSavedSnapshot = remoteSnapshot
                    baseCloudUpdatedAt = hydratedRemote.updatedAt
                    history.clear()
                    val slideCount = (remotePayload as? DocumentPayload.PptxContent)?.slides?.size ?: 1
                    val pageCount = (remotePayload as? DocumentPayload.PdfContent)?.pages?.size ?: 1
                    _uiState.update { state ->
                        state.copy(
                            document = hydratedRemote,
                            title = hydratedRemote.title,
                            folderName = hydratedRemote.folderName,
                            payload = remotePayload,
                            selectedSlideIndex = state.selectedSlideIndex.coerceIn(0, (slideCount - 1).coerceAtLeast(0)),
                            selectedPdfPageIndex = state.selectedPdfPageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
                            canUndo = false,
                            canRedo = false,
                            hasUnsavedChanges = false,
                            autoSaveState = AutoSaveState.SAVED
                        )
                    }
                    if (fileType == DocFileType.PDF) {
                        renderCurrentPdfPage()
                    }
                    _events.emit(WorkspaceEvent.ShowMessage("Updated from cloud sync"))
                } else {
                    autoSaveJob?.cancel()
                    _uiState.update { state ->
                        state.copy(
                            syncConflict = SyncConflictState(
                                localSnapshot = state.toSnapshot(),
                                remoteDocument = hydratedRemote,
                                remoteSummary = hydratedRemote.summary
                            )
                        )
                    }
                }
            }
        }
    }

    private fun hydrateFromCloud(doc: FolioDocument, startObserverAfter: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isHydratingCloud = true, cloudHydrationError = null) }
            val result = repository.hydrateDocumentForWorkspace(doc)
            result.onSuccess { hydratedDoc ->
                val hydratedPayload = withContext(Dispatchers.Default) {
                    DocumentContentSerializer.deserialize(fileType, hydratedDoc.contentJson)
                }
                val currentState = _uiState.value
                baseCloudUpdatedAt = hydratedDoc.updatedAt ?: baseCloudUpdatedAt
                if (!currentState.hasUnsavedChanges) {
                    lastSavedSnapshot = EditorSnapshot(
                        title = hydratedDoc.title,
                        folderName = hydratedDoc.folderName,
                        payload = hydratedPayload
                    )
                    _uiState.update { state ->
                        state.copy(
                            document = hydratedDoc,
                            payload = hydratedPayload,
                            isHydratingCloud = false,
                            cloudHydrationError = null
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            document = hydratedDoc,
                            isHydratingCloud = false,
                            cloudHydrationError = null
                        )
                    }
                }
                if (fileType == DocFileType.PDF) {
                    renderCurrentPdfPage()
                }
            }.onFailure { err ->
                val message = err.localizedMessage ?: "Unable to download large cloud content."
                _uiState.update { state ->
                    state.copy(
                        isHydratingCloud = false,
                        cloudHydrationError = message
                    )
                }
                _events.emit(WorkspaceEvent.ShowMessage(message))
                if (fileType == DocFileType.PDF) {
                    renderCurrentPdfPage()
                }
            }
            if (startObserverAfter && isSignedIn) {
                observeRemoteUpdates()
            }
        }
    }

    fun setEditMode(editMode: Boolean) {
        _uiState.update { it.copy(isEditMode = editMode) }
    }

    fun updateTitle(newTitle: String) {
        applyEdit(editGroup = null) { state ->
            state.copy(title = newTitle.take(160))
        }
    }

    fun updateFolder(newFolder: String) {
        applyEdit(editGroup = null) { state ->
            state.copy(folderName = newFolder.take(40))
        }
    }

    // --- UNDO / REDO ---
    fun undo() {
        val currentState = _uiState.value
        val currentSnapshot = currentState.toSnapshot()
        val previous = history.undo(currentSnapshot) ?: return
        applyRestoredSnapshot(previous)
    }

    fun redo() {
        val currentState = _uiState.value
        val currentSnapshot = currentState.toSnapshot()
        val next = history.redo(currentSnapshot) ?: return
        applyRestoredSnapshot(next)
    }

    private fun applyRestoredSnapshot(snapshot: EditorSnapshot) {
        val dirty = snapshot != lastSavedSnapshot
        _uiState.update { state ->
            val slideCount = (snapshot.payload as? DocumentPayload.PptxContent)?.slides?.size ?: 1
            val pageCount = (snapshot.payload as? DocumentPayload.PdfContent)?.pages?.size ?: 1
            state.copy(
                title = snapshot.title,
                folderName = snapshot.folderName,
                payload = snapshot.payload,
                selectedSlideIndex = state.selectedSlideIndex.coerceIn(0, (slideCount - 1).coerceAtLeast(0)),
                selectedPdfPageIndex = state.selectedPdfPageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
                hasUnsavedChanges = dirty,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                autoSaveState = when {
                    state.isSaving -> AutoSaveState.SAVING
                    dirty -> AutoSaveState.PENDING
                    else -> AutoSaveState.SAVED
                }
            )
        }
        if (dirty) {
            scheduleAutoSave()
        } else {
            autoSaveJob?.cancel()
        }
    }

    private inline fun applyEdit(
        editGroup: String?,
        transform: (WorkspaceUiState) -> WorkspaceUiState
    ) {
        var didChange = false
        var isDirty = false
        _uiState.update { current ->
            val updated = transform(current)
            val prevSnap = current.toSnapshot()
            val nextSnap = updated.toSnapshot()
            if (prevSnap != nextSnap) {
                history.record(prevSnap, nextSnap, editGroup = editGroup)
                didChange = true
            }
            isDirty = nextSnap != lastSavedSnapshot
            updated.copy(
                hasUnsavedChanges = isDirty,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                autoSaveState = when {
                    updated.isSaving -> AutoSaveState.SAVING
                    isDirty -> AutoSaveState.PENDING
                    else -> updated.autoSaveState
                }
            )
        }
        if (didChange) {
            if (isDirty) scheduleAutoSave() else autoSaveJob?.cancel()
        }
    }

    private fun scheduleAutoSave() {
        if (!isSignedIn) return
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS)
            performSave(isAutoSave = true)
        }
    }

    fun flushPendingSave() {
        if (!isSignedIn || !_uiState.value.hasUnsavedChanges) return
        autoSaveJob?.cancel()
        viewModelScope.launch {
            performSave(isAutoSave = true)
        }
    }

    // --- TXT OPERATIONS ---
    fun updateTxtText(text: String) {
        applyEdit(editGroup = "txt") { state ->
            state.copy(payload = DocumentPayload.TxtContent(text))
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
            applyEdit(editGroup = null) { state ->
                state.copy(payload = DocumentPayload.TxtContent(current.replace(find, replace)))
            }
        }
        return count
    }

    // --- DOCX OPERATIONS ---
    fun updateDocxBlock(blockId: String, newText: String) {
        updateDocx(editGroup = "docx:$blockId") { blocks ->
            blocks.map { if (it.id == blockId) it.copy(text = newText) else it }
        }
    }

    fun updateDocxBlockStyle(blockId: String, style: DocxBlockStyle) {
        updateDocx(editGroup = null) { blocks ->
            blocks.map { if (it.id == blockId) it.copy(style = style) else it }
        }
    }

    fun toggleDocxBold(blockId: String) {
        updateDocx(editGroup = null) { blocks ->
            blocks.map { if (it.id == blockId) it.copy(bold = !it.bold) else it }
        }
    }

    fun toggleDocxItalic(blockId: String) {
        updateDocx(editGroup = null) { blocks ->
            blocks.map { if (it.id == blockId) it.copy(italic = !it.italic) else it }
        }
    }

    fun addDocxBlock(style: DocxBlockStyle) {
        updateDocx(editGroup = null) { blocks ->
            blocks + DocxBlock(style = style, text = "")
        }
    }

    fun moveDocxBlock(blockId: String, direction: Int) {
        updateDocx(editGroup = null) { blocks ->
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
        updateDocx(editGroup = null) { blocks ->
            if (blocks.size <= 1) blocks else blocks.filterNot { it.id == blockId }
        }
    }

    private inline fun updateDocx(
        editGroup: String?,
        transform: (List<DocxBlock>) -> List<DocxBlock>
    ) {
        applyEdit(editGroup = editGroup) { state ->
            val current = (state.payload as? DocumentPayload.DocxContent) ?: return@applyEdit state
            state.copy(payload = current.copy(blocks = transform(current.blocks)))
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
        val group = if (themeId != null) null else "pptx:${_uiState.value.selectedSlideIndex}"
        applyEdit(editGroup = group) { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@applyEdit state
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
            state.copy(payload = pptx.copy(slides = updatedSlides))
        }
    }

    fun addSlide() {
        applyEdit(editGroup = null) { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@applyEdit state
            val newSlide = PptxSlide(
                title = "Slide ${pptx.slides.size + 1}",
                bullets = listOf("Key point 1", "Key point 2"),
                notes = "",
                themeId = SlideTheme.IVORY.id
            )
            val newSlides = pptx.slides + newSlide
            state.copy(
                payload = pptx.copy(slides = newSlides),
                selectedSlideIndex = newSlides.lastIndex
            )
        }
    }

    fun duplicateCurrentSlide() {
        applyEdit(editGroup = null) { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@applyEdit state
            val idx = state.selectedSlideIndex.coerceIn(0, (pptx.slides.size - 1).coerceAtLeast(0))
            val source = pptx.slides.getOrNull(idx) ?: return@applyEdit state
            val copy = source.copy(
                id = UUID.randomUUID().toString(),
                title = "${source.title} (Copy)"
            )
            val mutable = pptx.slides.toMutableList().apply { add(idx + 1, copy) }
            state.copy(
                payload = pptx.copy(slides = mutable),
                selectedSlideIndex = idx + 1
            )
        }
    }

    fun moveCurrentSlide(direction: Int) {
        applyEdit(editGroup = null) { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@applyEdit state
            val idx = state.selectedSlideIndex
            val target = idx + direction
            if (idx !in pptx.slides.indices || target !in pptx.slides.indices) return@applyEdit state
            val mutable = pptx.slides.toMutableList().apply {
                val s = removeAt(idx)
                add(target, s)
            }
            state.copy(
                payload = pptx.copy(slides = mutable),
                selectedSlideIndex = target
            )
        }
    }

    fun deleteCurrentSlide() {
        applyEdit(editGroup = null) { state ->
            val pptx = state.payload as? DocumentPayload.PptxContent ?: return@applyEdit state
            if (pptx.slides.size <= 1) return@applyEdit state
            val idx = state.selectedSlideIndex.coerceIn(0, pptx.slides.lastIndex)
            val remaining = pptx.slides.toMutableList().apply { removeAt(idx) }
            state.copy(
                payload = pptx.copy(slides = remaining),
                selectedSlideIndex = idx.coerceAtMost(remaining.lastIndex)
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
        val group = "pdf:${_uiState.value.selectedPdfPageIndex}"
        applyEdit(editGroup = group) { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@applyEdit state
            val idx = state.selectedPdfPageIndex.coerceIn(0, (pdf.pages.size - 1).coerceAtLeast(0))
            val updatedPages = pdf.pages.mapIndexed { i, p ->
                if (i != idx) p else p.copy(
                    heading = heading ?: p.heading,
                    body = body ?: p.body
                )
            }
            state.copy(payload = pdf.copy(pages = updatedPages))
        }
    }

    fun addPdfPage() {
        applyEdit(editGroup = null) { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@applyEdit state
            val nextNum = pdf.pages.size + 1
            val updatedPages = pdf.pages + PdfPageData(
                pageNumber = nextNum,
                heading = "Page $nextNum",
                body = ""
            )
            state.copy(
                payload = pdf.copy(pages = updatedPages),
                selectedPdfPageIndex = updatedPages.lastIndex
            )
        }
        renderCurrentPdfPage()
    }

    fun deleteCurrentPdfPage() {
        applyEdit(editGroup = null) { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@applyEdit state
            if (pdf.pages.size <= 1) return@applyEdit state
            val idx = state.selectedPdfPageIndex.coerceIn(0, pdf.pages.lastIndex)
            val remaining = pdf.pages.toMutableList().apply { removeAt(idx) }
                .mapIndexed { i, page -> page.copy(pageNumber = i + 1) }
            state.copy(
                payload = pdf.copy(pages = remaining),
                selectedPdfPageIndex = idx.coerceAtMost(remaining.lastIndex)
            )
        }
        renderCurrentPdfPage()
    }

    fun addPdfAnnotation(text: String, xFraction: Float, yFraction: Float, colorHex: String) {
        if (text.isBlank()) return
        applyEdit(editGroup = null) { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@applyEdit state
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
            state.copy(payload = pdf.copy(pages = updatedPages))
        }
    }

    fun removePdfAnnotation(annotationId: String) {
        applyEdit(editGroup = null) { state ->
            val pdf = state.payload as? DocumentPayload.PdfContent ?: return@applyEdit state
            val idx = state.selectedPdfPageIndex.coerceIn(0, (pdf.pages.size - 1).coerceAtLeast(0))
            val updatedPages = pdf.pages.mapIndexed { i, p ->
                if (i != idx) p else p.copy(
                    annotations = p.annotations.filterNot { it.id == annotationId }
                )
            }
            state.copy(payload = pdf.copy(pages = updatedPages))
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

    // --- SAVE, CONFLICT RESOLUTION, EXPORT, SHARE ---
    fun saveChanges() {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            performSave(isAutoSave = false, forceOverwrite = false)
        }
    }

    fun restoreRemoteTrashed() {
        if (!isSignedIn) return
        viewModelScope.launch {
            repository.restoreDocument(_uiState.value.document.id)
                .onSuccess {
                    _uiState.update { it.copy(isRemoteTrashed = false) }
                    _events.emit(WorkspaceEvent.ShowMessage("Restored document from Trash"))
                }
                .onFailure { err ->
                    _events.emit(
                        WorkspaceEvent.ShowMessage(err.localizedMessage ?: "Unable to restore document")
                    )
                }
        }
    }

    fun resolveConflictKeepLocal() {
        autoSaveJob?.cancel()
        _uiState.update { it.copy(syncConflict = null) }
        viewModelScope.launch {
            performSave(isAutoSave = false, forceOverwrite = true)
        }
    }

    fun resolveConflictUseCloud() {
        val conflict = _uiState.value.syncConflict ?: return
        autoSaveJob?.cancel()
        viewModelScope.launch {
            val remote = conflict.remoteDocument
            val remotePayload = withContext(Dispatchers.Default) {
                DocumentContentSerializer.deserialize(fileType, remote.contentJson)
            }
            repository.fileVault.writeLocalDocument(remote.id, fileType, remotePayload)
            lastSavedSnapshot = EditorSnapshot(
                title = remote.title,
                folderName = remote.folderName,
                payload = remotePayload
            )
            baseCloudUpdatedAt = remote.updatedAt
            history.clear()
            val slideCount = (remotePayload as? DocumentPayload.PptxContent)?.slides?.size ?: 1
            val pageCount = (remotePayload as? DocumentPayload.PdfContent)?.pages?.size ?: 1
            _uiState.update { state ->
                state.copy(
                    document = remote,
                    title = remote.title,
                    folderName = remote.folderName,
                    payload = remotePayload,
                    selectedSlideIndex = state.selectedSlideIndex.coerceIn(0, (slideCount - 1).coerceAtLeast(0)),
                    selectedPdfPageIndex = state.selectedPdfPageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
                    hasUnsavedChanges = false,
                    canUndo = false,
                    canRedo = false,
                    syncConflict = null,
                    autoSaveState = AutoSaveState.SAVED
                )
            }
            if (fileType == DocFileType.PDF) {
                renderCurrentPdfPage()
            }
            _events.emit(WorkspaceEvent.ShowMessage("Loaded latest cloud version"))
        }
    }

    fun resolveConflictKeepBoth() {
        val conflict = _uiState.value.syncConflict ?: return
        autoSaveJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val local = conflict.localSnapshot
            val copyTitle = "${local.title.take(140)} (Conflict Copy)"
            val copyResult = repository.createDocumentWithPayload(
                title = copyTitle,
                fileType = fileType,
                folderName = local.folderName,
                payload = local.payload
            )
            copyResult.onSuccess {
                val remote = conflict.remoteDocument
                val remotePayload = withContext(Dispatchers.Default) {
                    DocumentContentSerializer.deserialize(fileType, remote.contentJson)
                }
                repository.fileVault.writeLocalDocument(remote.id, fileType, remotePayload)
                lastSavedSnapshot = EditorSnapshot(
                    title = remote.title,
                    folderName = remote.folderName,
                    payload = remotePayload
                )
                baseCloudUpdatedAt = remote.updatedAt
                history.clear()
                val slideCount = (remotePayload as? DocumentPayload.PptxContent)?.slides?.size ?: 1
                val pageCount = (remotePayload as? DocumentPayload.PdfContent)?.pages?.size ?: 1
                _uiState.update { state ->
                    state.copy(
                        document = remote,
                        title = remote.title,
                        folderName = remote.folderName,
                        payload = remotePayload,
                        selectedSlideIndex = state.selectedSlideIndex.coerceIn(0, (slideCount - 1).coerceAtLeast(0)),
                        selectedPdfPageIndex = state.selectedPdfPageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
                        isSaving = false,
                        hasUnsavedChanges = false,
                        canUndo = false,
                        canRedo = false,
                        syncConflict = null,
                        autoSaveState = AutoSaveState.SAVED
                    )
                }
                if (fileType == DocFileType.PDF) {
                    renderCurrentPdfPage()
                }
                _events.emit(
                    WorkspaceEvent.ShowMessage("Saved your edits as \"$copyTitle\" & loaded cloud version")
                )
            }.onFailure { err ->
                _uiState.update { it.copy(isSaving = false) }
                _events.emit(
                    WorkspaceEvent.ShowMessage(err.localizedMessage ?: "Failed to save conflict copy")
                )
            }
        }
    }

    private suspend fun performSave(isAutoSave: Boolean, forceOverwrite: Boolean = false) {
        val state = _uiState.value
        if (state.isSaving || !isSignedIn) return
        if (state.syncConflict != null && !forceOverwrite) return
        if (state.isRemoteTrashed) return
        val saveSnapshot = state.toSnapshot()

        _uiState.update { it.copy(isSaving = true, autoSaveState = AutoSaveState.SAVING) }
        val result = repository.saveDocumentEdits(
            docId = state.document.id,
            title = saveSnapshot.title,
            folderName = saveSnapshot.folderName,
            fileType = fileType,
            payload = saveSnapshot.payload,
            pinned = state.document.pinned,
            sourceUriString = state.document.sourceUriString,
            expectedBaseUpdatedAt = baseCloudUpdatedAt,
            forceOverwrite = forceOverwrite
        )

        result.onSuccess { refreshedDoc ->
            lastSavedSnapshot = saveSnapshot
            refreshedDoc?.updatedAt?.let { baseCloudUpdatedAt = it }
            val updatedJson = DocumentContentSerializer.serialize(saveSnapshot.payload)
            var stillDirty = false
            _uiState.update { latest ->
                stillDirty = latest.toSnapshot() != saveSnapshot
                latest.copy(
                    isSaving = false,
                    hasUnsavedChanges = stillDirty,
                    syncConflict = null,
                    autoSaveState = if (stillDirty) AutoSaveState.PENDING else AutoSaveState.SAVED,
                    document = (refreshedDoc ?: latest.document).copy(
                        title = saveSnapshot.title.ifBlank { "Untitled Document" },
                        folderName = saveSnapshot.folderName.ifBlank { "Workspace" },
                        contentJson = updatedJson
                    )
                )
            }
            if (fileType == DocFileType.PDF) {
                renderCurrentPdfPage()
            }
            if (stillDirty) {
                scheduleAutoSave()
            } else if (!isAutoSave) {
                _events.emit(WorkspaceEvent.SavedAndSynced)
            }
        }.onFailure { err ->
            if (err is DocumentRepository.SyncConflictException) {
                autoSaveJob?.cancel()
                _uiState.update { latest ->
                    latest.copy(
                        isSaving = false,
                        autoSaveState = AutoSaveState.ERROR,
                        syncConflict = SyncConflictState(
                            localSnapshot = saveSnapshot,
                            remoteDocument = err.remoteDocument,
                            remoteSummary = err.remoteDocument.summary
                        )
                    )
                }
            } else {
                _uiState.update { latest ->
                    latest.copy(
                        isSaving = false,
                        autoSaveState = AutoSaveState.ERROR
                    )
                }
                if (!isAutoSave) {
                    _events.emit(
                        WorkspaceEvent.ShowMessage(err.localizedMessage ?: "Failed to save changes")
                    )
                }
            }
        }
    }

    fun exportToDevice(destinationUri: Uri) {
        val state = _uiState.value
        viewModelScope.launch {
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

    private fun WorkspaceUiState.toSnapshot() = EditorSnapshot(
        title = title,
        folderName = folderName,
        payload = payload
    )

    private companion object {
        const val AUTO_SAVE_DEBOUNCE_MS = 2000L
    }
}
