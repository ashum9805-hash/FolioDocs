package com.example.ui.previews

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.example.data.UserUiPreferences
import com.example.model.DocFileType
import com.example.model.DocumentListItem
import com.example.model.DocumentPayload
import com.example.model.DocxBlock
import com.example.model.DocxBlockStyle
import com.example.model.FolioDocument
import com.example.model.PdfAnnotation
import com.example.model.PdfPageData
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import com.example.model.SyncStatus
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DocxWorkspace
import com.example.ui.screens.PdfWorkspace
import com.example.ui.screens.PptxWorkspace
import com.example.ui.theme.FolioDocsTheme
import com.example.viewmodel.DashboardData
import com.example.viewmodel.DashboardFilter
import com.example.viewmodel.DashboardSummary
import com.example.viewmodel.UiState

private fun sampleDashboardData(
    emptyFiltered: Boolean = false
): DashboardData {
    val items = listOf(
        DocumentListItem(
            document = FolioDocument(
                id = "doc_1",
                title = "Extremely Long Quarterly Architecture & Reliability Migration Plan Across Cloud Storage",
                fileType = "DOCX",
                extension = "docx",
                folderName = "Architecture",
                summary = "Detailed technical specification covering offline persistence, conflict-free merges, and cross-device sync.",
                sizeBytes = 48_200L,
                pageCount = 12L,
                pinned = true
            ),
            syncStatus = SyncStatus.SYNCED,
            localFileExists = true
        ),
        DocumentListItem(
            document = FolioDocument(
                id = "doc_2",
                title = "2026 Product Roadmap Deck",
                fileType = "PPTX",
                extension = "pptx",
                folderName = "Decks",
                summary = "Executive overview • Q1–Q4 launch milestones and offline document editor.",
                sizeBytes = 124_900L,
                pageCount = 8L,
                pinned = false
            ),
            syncStatus = SyncStatus.PENDING_UPLOAD,
            localFileExists = true
        ),
        DocumentListItem(
            document = FolioDocument(
                id = "doc_3",
                title = "Field Inspection Report",
                fileType = "PDF",
                extension = "pdf",
                folderName = "Reports",
                summary = "Signed inspection checklist with page annotations.",
                sizeBytes = 312_000L,
                pageCount = 4L,
                pinned = false
            ),
            syncStatus = SyncStatus.OFFLINE_CACHED,
            localFileExists = true
        ),
        DocumentListItem(
            document = FolioDocument(
                id = "doc_4",
                title = "Release Notes Draft",
                fileType = "TXT",
                extension = "txt",
                folderName = "Notes",
                summary = "Guest browsing enabled; Google Sign-In prompted on create, edit, and save.",
                sizeBytes = 2_450L,
                pageCount = 1L,
                pinned = false
            ),
            syncStatus = SyncStatus.SYNCED,
            localFileExists = true
        )
    )
    return DashboardData(
        allItems = items,
        trashedItems = emptyList(),
        filteredItems = if (emptyFiltered) emptyList() else items,
        folders = listOf("All Folders", "Architecture", "Decks", "Empty Archive", "Notes", "Reports"),
        summary = DashboardSummary(
            totalCount = items.size,
            offlineReadyCount = items.size,
            pendingSyncCount = 1,
            pdfCount = 1,
            pptxCount = 1,
            docxCount = 1,
            txtCount = 1
        )
    )
}

@Composable
private fun PreviewDashboardHost(
    darkTheme: Boolean = false,
    isSignedIn: Boolean = true,
    isOnline: Boolean = true,
    isGridView: Boolean = false,
    selectedFolder: String = "All Folders",
    state: UiState<DashboardData> = UiState.Success(sampleDashboardData())
) {
    FolioDocsTheme(darkTheme = darkTheme) {
        DashboardScreen(
            isSignedIn = isSignedIn,
            userEmail = "alex.chen@example.com",
            userName = "Alex Chen",
            dashboardState = state,
            searchQuery = "",
            selectedFilter = DashboardFilter.ALL,
            selectedFolder = selectedFolder,
            preferences = UserUiPreferences(isGridView = isGridView),
            isOnline = isOnline,
            isBusy = false,
            snackbarHostState = remember { SnackbarHostState() },
            onSearchChanged = {},
            onFilterSelected = {},
            onFolderSelected = {},
            onToggleGridView = {},
            onSortChanged = {},
            onThemeChanged = {},
            onImportFromDevice = {},
            onCreateDocument = { _, _, _ -> },
            onOpenDocument = {},
            onTogglePin = {},
            onMoveFolder = { _, _ -> },
            onExportDocument = {},
            onShareDocument = {},
            onDeleteDocument = {},
            onRestoreDocument = {},
            onPermanentlyDeleteDocument = {},
            onEmptyTrash = {},
            onRequestSignIn = {},
            onSignOut = {}
        )
    }
}

@Preview(name = "Dashboard Light", showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun DashboardLightPreview() {
    PreviewDashboardHost(darkTheme = false, isSignedIn = true, isOnline = true)
}

@Preview(name = "Dashboard Dark & Guest", showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun DashboardDarkGuestPreview() {
    PreviewDashboardHost(darkTheme = true, isSignedIn = false, isOnline = true, isGridView = true)
}

@Preview(name = "Dashboard Narrow Phone", showBackground = true, widthDp = 320, heightDp = 640)
@Composable
private fun DashboardNarrowPhonePreview() {
    PreviewDashboardHost(darkTheme = false, isSignedIn = true, isOnline = false)
}

@Preview(name = "Dashboard Tablet Grid", showBackground = true, widthDp = 1024, heightDp = 768)
@Composable
private fun DashboardTabletPreview() {
    PreviewDashboardHost(darkTheme = false, isSignedIn = true, isOnline = true, isGridView = true)
}

@Preview(name = "Dashboard Large Text (1.6x)", showBackground = true, widthDp = 390, heightDp = 844, fontScale = 1.6f)
@Composable
private fun DashboardLargeTextPreview() {
    PreviewDashboardHost(darkTheme = false, isSignedIn = true, isOnline = false)
}

@Preview(name = "Dashboard Empty Folder Edge Case", showBackground = true, widthDp = 412, heightDp = 844)
@Composable
private fun DashboardEmptyFolderPreview() {
    PreviewDashboardHost(
        selectedFolder = "Empty Archive",
        state = UiState.Success(sampleDashboardData(emptyFiltered = true))
    )
}

@Preview(name = "Dashboard Error State Edge Case", showBackground = true, widthDp = 412, heightDp = 844)
@Composable
private fun DashboardErrorPreview() {
    PreviewDashboardHost(
        state = UiState.Error("Unable to reach Firestore while offline cache is empty. Check your connection and try again.")
    )
}

@Preview(name = "DOCX Reader Dark", showBackground = true, widthDp = 412, heightDp = 800)
@Composable
private fun WorkspaceDocxDarkPreview() {
    FolioDocsTheme(darkTheme = true) {
        DocxWorkspace(
            content = DocumentPayload.DocxContent(
                blocks = listOf(
                    DocxBlock(style = DocxBlockStyle.HEADING_1, text = "FolioDocs Architecture", bold = true),
                    DocxBlock(style = DocxBlockStyle.PARAGRAPH, text = "Offline-first multi-format editor supporting PDF, PPTX, DOCX, and TXT."),
                    DocxBlock(style = DocxBlockStyle.QUOTE, text = "Zero-permission file access via Android Storage Access Framework.")
                )
            ),
            isEditMode = false,
            onUpdateBlock = { _, _ -> },
            onChangeStyle = { _, _ -> },
            onToggleBold = {},
            onToggleItalic = {},
            onMoveBlock = { _, _ -> },
            onDeleteBlock = {},
            onAddBlock = {}
        )
    }
}

@Preview(name = "PPTX Editor Light", showBackground = true, widthDp = 412, heightDp = 840)
@Composable
private fun WorkspacePptxEditPreview() {
    FolioDocsTheme(darkTheme = false) {
        PptxWorkspace(
            content = DocumentPayload.PptxContent(
                slides = listOf(
                    PptxSlide(
                        title = "Q4 Mobile Sync Launch",
                        bullets = listOf("Offline editing", "Instant PDF stamps", "OOXML export"),
                        notes = "Highlight guest browsing support.",
                        themeId = SlideTheme.MIDNIGHT.id
                    ),
                    PptxSlide(title = "Next Steps", themeId = SlideTheme.IVORY.id)
                )
            ),
            selectedSlideIndex = 0,
            isEditMode = true,
            onSelectSlide = {},
            onUpdateSlide = { _, _, _, _ -> },
            onAddSlide = {},
            onDuplicateSlide = {},
            onMoveSlide = {},
            onDeleteSlide = {}
        )
    }
}

@Preview(name = "PDF Reader Light", showBackground = true, widthDp = 412, heightDp = 840)
@Composable
private fun WorkspacePdfPreview() {
    FolioDocsTheme(darkTheme = false) {
        PdfWorkspace(
            content = DocumentPayload.PdfContent(
                pages = listOf(
                    PdfPageData(
                        pageNumber = 1,
                        heading = "Inspection Summary",
                        body = "All structural checks verified for deployment.",
                        annotations = listOf(
                            PdfAnnotation(text = "Approved ✓", xFraction = 0.2f, yFraction = 0.25f)
                        )
                    )
                )
            ),
            selectedPageIndex = 0,
            pdfBitmap = null,
            isRenderingPdf = false,
            isEditMode = false,
            isSignedIn = false,
            onRequireSignIn = {},
            onSelectPage = {},
            onUpdatePageText = { _, _ -> },
            onAddPage = {},
            onDeletePage = {},
            onAddAnnotation = { _, _, _, _ -> },
            onRemoveAnnotation = {}
        )
    }
}
