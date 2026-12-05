package com.example.viewmodel

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DocumentRepository
import com.example.data.LocalGuestStore
import com.example.data.NetworkMonitor
import com.example.data.PreferencesRepository
import com.example.data.UserUiPreferences
import com.example.model.DocFileType
import com.example.model.DocumentListItem
import com.example.model.FolioDocument
import com.example.model.SortOrder
import com.example.model.SyncStatus
import com.example.model.ThemePreference
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class DashboardFilter(val label: String) {
    ALL("All"),
    PINNED("Pinned"),
    PDF("PDF"),
    PPTX("PPTX"),
    DOCX("DOCX"),
    TXT("TXT"),
    TRASH("Trash")
}

data class DashboardSummary(
    val totalCount: Int = 0,
    val offlineReadyCount: Int = 0,
    val pendingSyncCount: Int = 0,
    val trashCount: Int = 0,
    val pdfCount: Int = 0,
    val pptxCount: Int = 0,
    val docxCount: Int = 0,
    val txtCount: Int = 0
)

data class DashboardData(
    val allItems: List<DocumentListItem>,
    val trashedItems: List<DocumentListItem>,
    val filteredItems: List<DocumentListItem>,
    val folders: List<String>,
    val summary: DashboardSummary
)

sealed interface DashboardEvent {
    data class OpenDocument(val document: FolioDocument) : DashboardEvent
    data class ShowMessage(val message: String) : DashboardEvent
    data class ShowUndoDelete(val document: FolioDocument) : DashboardEvent
    data class DocumentDeletedForever(val docId: String) : DashboardEvent
    data class LaunchShareIntent(val intent: Intent) : DashboardEvent
    data class RequireSignIn(val reason: String) : DashboardEvent
}

class DashboardViewModel(
    private val repository: DocumentRepository,
    private val guestStore: LocalGuestStore,
    networkMonitor: NetworkMonitor,
    private val preferencesRepository: PreferencesRepository,
    private val currentUserId: String?
) : ViewModel() {

    val isSignedIn: Boolean = !currentUserId.isNullOrBlank()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(DashboardFilter.ALL)
    val selectedFilter: StateFlow<DashboardFilter> = _selectedFilter.asStateFlow()

    private val _selectedFolder = MutableStateFlow("All Folders")
    val selectedFolder: StateFlow<String> = _selectedFolder.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _events = MutableSharedFlow<DashboardEvent>()
    val events = _events.asSharedFlow()

    init {
        if (!currentUserId.isNullOrBlank()) {
            viewModelScope.launch {
                val pendingGuestDocs = guestStore.drainDocumentsForCloudSync()
                if (pendingGuestDocs.isNotEmpty()) {
                    repository.syncExistingLocalDocuments(pendingGuestDocs)
                }
            }
        }
    }

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnlineFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = true
        )

    val preferences: StateFlow<UserUiPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UserUiPreferences()
        )

    private val documentsStream: StateFlow<UiState<List<DocumentListItem>>> =
        (if (currentUserId.isNullOrBlank()) {
            guestStore.observeDocuments()
        } else {
            repository.observeDocuments(currentUserId)
        })
            .map<List<DocumentListItem>, UiState<List<DocumentListItem>>> { items ->
                UiState.Success(items)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing documents", rootError)
                emit(UiState.Error(rootError.message ?: "Unable to sync documents"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = UiState.Loading
            )

    val dashboardState: StateFlow<UiState<DashboardData>> = combine(
        documentsStream,
        _searchQuery,
        _selectedFilter,
        _selectedFolder,
        preferences
    ) { rawState, query, filter, folder, prefs ->
        when (rawState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(rawState.message)
            is UiState.Success -> {
                val allRawItems = rawState.data
                val activeItems = allRawItems.filter { !it.document.inTrash() }
                val trashedItems = allRawItems.filter { it.document.inTrash() }

                val folders = listOf("All Folders") + activeItems
                    .map { it.document.folderName }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()

                val summary = DashboardSummary(
                    totalCount = activeItems.size,
                    offlineReadyCount = activeItems.count { it.document.offlineAvailable },
                    pendingSyncCount = activeItems.count { it.syncStatus == SyncStatus.PENDING_UPLOAD },
                    trashCount = trashedItems.size,
                    pdfCount = activeItems.count { it.document.resolvedType() == DocFileType.PDF },
                    pptxCount = activeItems.count { it.document.resolvedType() == DocFileType.PPTX },
                    docxCount = activeItems.count { it.document.resolvedType() == DocFileType.DOCX },
                    txtCount = activeItems.count { it.document.resolvedType() == DocFileType.TXT }
                )

                val trimmedQuery = query.trim()
                val sourceList = if (filter == DashboardFilter.TRASH) trashedItems else activeItems
                val filtered = sourceList.filter { item ->
                    val doc = item.document
                    val matchesFilter = when (filter) {
                        DashboardFilter.ALL, DashboardFilter.TRASH -> true
                        DashboardFilter.PINNED -> doc.pinned
                        DashboardFilter.PDF -> doc.resolvedType() == DocFileType.PDF
                        DashboardFilter.PPTX -> doc.resolvedType() == DocFileType.PPTX
                        DashboardFilter.DOCX -> doc.resolvedType() == DocFileType.DOCX
                        DashboardFilter.TXT -> doc.resolvedType() == DocFileType.TXT
                    }
                    val matchesFolder = filter == DashboardFilter.TRASH ||
                        folder == "All Folders" ||
                        doc.folderName.equals(folder, ignoreCase = true)
                    val matchesQuery = trimmedQuery.isBlank() ||
                        doc.title.contains(trimmedQuery, ignoreCase = true) ||
                        doc.summary.contains(trimmedQuery, ignoreCase = true) ||
                        doc.folderName.contains(trimmedQuery, ignoreCase = true)
                    matchesFilter && matchesFolder && matchesQuery
                }.let { list ->
                    if (filter == DashboardFilter.TRASH) {
                        list.sortedByDescending { it.document.trashedAt?.seconds ?: Long.MAX_VALUE }
                    } else {
                        when (prefs.sortOrder) {
                            SortOrder.RECENT -> list.sortedWith(
                                compareByDescending<DocumentListItem> { it.document.pinned }
                                    .thenByDescending { it.document.updatedAt?.seconds ?: Long.MAX_VALUE }
                            )
                            SortOrder.TITLE -> list.sortedWith(
                                compareByDescending<DocumentListItem> { it.document.pinned }
                                    .thenBy { it.document.title.lowercase() }
                            )
                            SortOrder.TYPE -> list.sortedWith(
                                compareByDescending<DocumentListItem> { it.document.pinned }
                                    .thenBy { it.document.fileType }
                                    .thenBy { it.document.title.lowercase() }
                            )
                        }
                    }
                }

                UiState.Success(
                    DashboardData(
                        allItems = activeItems,
                        trashedItems = trashedItems,
                        filteredItems = filtered,
                        folders = folders,
                        summary = summary
                    )
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading
    )

    fun onSearchChanged(query: String) {
        _searchQuery.value = query
    }

    fun onFilterSelected(filter: DashboardFilter) {
        _selectedFilter.value = filter
    }

    fun onFolderSelected(folder: String) {
        _selectedFolder.value = folder
    }

    fun setGridView(isGrid: Boolean) {
        viewModelScope.launch { preferencesRepository.setGridView(isGrid) }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { preferencesRepository.setSortOrder(order) }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { preferencesRepository.setThemePreference(theme) }
    }

    fun createNewDocument(title: String, fileType: DocFileType, folderName: String) {
        if (currentUserId.isNullOrBlank()) {
            viewModelScope.launch {
                _events.emit(
                    DashboardEvent.RequireSignIn("Sign in with Google to create, edit, and save new documents.")
                )
            }
            return
        }
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createDocument(title, fileType, folderName)
            _isBusy.value = false
            result.onSuccess { doc ->
                _events.emit(DashboardEvent.OpenDocument(doc))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Failed to create document")
                )
            }
        }
    }

    fun importFromDevice(uri: Uri) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val result = if (currentUserId.isNullOrBlank()) {
                guestStore.importFromUri(uri)
            } else {
                repository.importFromDeviceUri(uri)
            }
            _isBusy.value = false
            result.onSuccess { doc ->
                _events.emit(DashboardEvent.ShowMessage("Opened ${doc.title}.${doc.extension}"))
                _events.emit(DashboardEvent.OpenDocument(doc))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Unable to open file")
                )
            }
        }
    }

    fun togglePinned(item: DocumentListItem) {
        viewModelScope.launch {
            if (currentUserId.isNullOrBlank()) {
                guestStore.togglePinned(item.document.id)
                return@launch
            }
            val result = repository.togglePinned(item.document.id, !item.document.pinned)
            result.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Failed to update pin")
                )
            }
        }
    }

    fun moveToFolder(docId: String, folderName: String) {
        if (currentUserId.isNullOrBlank()) {
            viewModelScope.launch {
                _events.emit(
                    DashboardEvent.RequireSignIn("Sign in with Google to organize folders across cloud sync.")
                )
            }
            return
        }
        viewModelScope.launch {
            val result = repository.updateFolder(docId, folderName)
            result.onSuccess {
                _events.emit(DashboardEvent.ShowMessage("Moved to $folderName"))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Failed to move document")
                )
            }
        }
    }

    fun deleteDocument(item: DocumentListItem) {
        viewModelScope.launch {
            if (currentUserId.isNullOrBlank()) {
                guestStore.moveToTrash(item.document.id)
                _events.emit(DashboardEvent.ShowUndoDelete(item.document))
                return@launch
            }
            val result = repository.softDeleteDocument(item.document.id)
            result.onSuccess {
                _events.emit(DashboardEvent.ShowUndoDelete(item.document))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Failed to move document to Trash")
                )
            }
        }
    }

    fun restoreDocument(docId: String) {
        viewModelScope.launch {
            if (currentUserId.isNullOrBlank()) {
                guestStore.restoreFromTrash(docId)
                _events.emit(DashboardEvent.ShowMessage("Restored document from Trash"))
                return@launch
            }
            val result = repository.restoreDocument(docId)
            result.onSuccess {
                _events.emit(DashboardEvent.ShowMessage("Restored document from Trash"))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Failed to restore document")
                )
            }
        }
    }

    fun permanentlyDeleteDocument(item: DocumentListItem) {
        viewModelScope.launch {
            if (currentUserId.isNullOrBlank()) {
                guestStore.deleteDocument(item.document.id, item.document.resolvedType())
                _events.emit(DashboardEvent.DocumentDeletedForever(item.document.id))
                _events.emit(DashboardEvent.ShowMessage("Permanently deleted ${item.document.title}"))
                return@launch
            }
            val result = repository.deleteDocument(
                item.document.id,
                item.document.resolvedType()
            )
            result.onSuccess {
                _events.emit(DashboardEvent.DocumentDeletedForever(item.document.id))
                _events.emit(DashboardEvent.ShowMessage("Permanently deleted ${item.document.title}"))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Failed to permanently delete document")
                )
            }
        }
    }

    fun emptyTrash() {
        val trashed = (dashboardState.value as? UiState.Success)?.data?.trashedItems.orEmpty()
        if (trashed.isEmpty()) return
        viewModelScope.launch {
            if (currentUserId.isNullOrBlank()) {
                guestStore.emptyTrash()
                trashed.forEach { _events.emit(DashboardEvent.DocumentDeletedForever(it.document.id)) }
                _events.emit(DashboardEvent.ShowMessage("Emptied Trash (${trashed.size})"))
                return@launch
            }
            val result = repository.emptyTrash(trashed)
            result.onSuccess {
                trashed.forEach { _events.emit(DashboardEvent.DocumentDeletedForever(it.document.id)) }
                _events.emit(DashboardEvent.ShowMessage("Emptied Trash (${trashed.size})"))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Failed to empty Trash")
                )
            }
        }
    }

    fun shareDocument(item: DocumentListItem) {
        viewModelScope.launch {
            val baseDoc = item.document
            val doc = if (!currentUserId.isNullOrBlank()) {
                repository.hydrateDocumentForWorkspace(baseDoc).getOrElse { baseDoc }
            } else {
                baseDoc
            }
            val result = repository.fileVault.createShareIntent(
                docId = doc.id,
                title = doc.title,
                fileType = doc.resolvedType(),
                contentJson = doc.contentJson
            )
            result.onSuccess { intent ->
                _events.emit(DashboardEvent.LaunchShareIntent(intent))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Unable to share file")
                )
            }
        }
    }

    fun exportDocumentToUri(doc: FolioDocument, destinationUri: Uri) {
        viewModelScope.launch {
            val hydrated = if (!currentUserId.isNullOrBlank()) {
                repository.hydrateDocumentForWorkspace(doc).getOrElse { doc }
            } else {
                doc
            }
            val result = repository.fileVault.exportToUri(
                docId = hydrated.id,
                fileType = hydrated.resolvedType(),
                contentJson = hydrated.contentJson,
                destinationUri = destinationUri
            )
            result.onSuccess {
                _events.emit(DashboardEvent.ShowMessage("Saved ${hydrated.title}.${hydrated.extension} to device"))
            }.onFailure { err ->
                _events.emit(
                    DashboardEvent.ShowMessage(err.localizedMessage ?: "Export failed")
                )
            }
        }
    }

    private companion object {
        const val TAG = "DashboardVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
