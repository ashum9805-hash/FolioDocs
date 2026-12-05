package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UserUiPreferences
import com.example.model.DocFileType
import com.example.model.DocumentListItem
import com.example.model.FolioDocument
import com.example.model.SortOrder
import com.example.model.ThemePreference
import com.example.ui.components.CreateDocumentSheet
import com.example.ui.components.DocumentGridCard
import com.example.ui.components.DocumentListRow
import com.example.ui.components.MoveFolderDialog
import com.example.ui.components.formatAccentColor
import com.example.ui.components.formatBadgeBg
import com.example.ui.components.formatIcon
import com.example.ui.theme.SyncAmber
import com.example.ui.theme.SyncEmerald
import com.example.viewmodel.DashboardData
import com.example.viewmodel.DashboardFilter
import com.example.viewmodel.DashboardSummary
import com.example.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    isSignedIn: Boolean,
    userEmail: String,
    userName: String,
    dashboardState: UiState<DashboardData>,
    searchQuery: String,
    selectedFilter: DashboardFilter,
    selectedFolder: String,
    preferences: UserUiPreferences,
    isOnline: Boolean,
    isBusy: Boolean,
    snackbarHostState: SnackbarHostState,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (DashboardFilter) -> Unit,
    onFolderSelected: (String) -> Unit,
    onToggleGridView: (Boolean) -> Unit,
    onSortChanged: (SortOrder) -> Unit,
    onThemeChanged: (ThemePreference) -> Unit,
    onImportFromDevice: () -> Unit,
    onCreateDocument: (String, DocFileType, String) -> Unit,
    onOpenDocument: (FolioDocument) -> Unit,
    onTogglePin: (DocumentListItem) -> Unit,
    onMoveFolder: (String, String) -> Unit,
    onExportDocument: (FolioDocument) -> Unit,
    onShareDocument: (DocumentListItem) -> Unit,
    onDeleteDocument: (DocumentListItem) -> Unit,
    onRestoreDocument: (String) -> Unit,
    onPermanentlyDeleteDocument: (DocumentListItem) -> Unit,
    onEmptyTrash: () -> Unit,
    onRequestSignIn: (String) -> Unit,
    onSignOut: () -> Unit,
    isSplitPaneList: Boolean = false,
    selectedDocumentId: String? = null
) {
    var showCreateSheet by remember { mutableStateOf(false) }
    var createInitialType by remember { mutableStateOf(DocFileType.DOCX) }
    var moveTargetDoc by remember { mutableStateOf<FolioDocument?>(null) }
    var permanentDeleteCandidate by remember { mutableStateOf<DocumentListItem?>(null) }
    var trashedTapCandidate by remember { mutableStateOf<DocumentListItem?>(null) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }

    val openCreateWith = { type: DocFileType ->
        if (!isSignedIn) {
            onRequestSignIn("Sign in with Google to create, edit, and save new ${type.label} documents.")
        } else {
            createInitialType = type
            showCreateSheet = true
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val pendingCount = (dashboardState as? UiState.Success)?.data?.summary?.pendingSyncCount ?: 0
                        NetworkSyncChip(
                            isSignedIn = isSignedIn,
                            isOnline = isOnline,
                            pendingCount = pendingCount,
                            onSignInClick = {
                                onRequestSignIn("Sign in with Google to enable cloud sync across sessions.")
                            }
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onToggleGridView(!preferences.isGridView) },
                        modifier = Modifier.testTag("toggle_view_button")
                    ) {
                        Icon(
                            imageVector = if (preferences.isGridView) Icons.Outlined.ViewAgenda else Icons.Outlined.GridView,
                            contentDescription = "Toggle grid or list layout"
                        )
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort options")
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = order.label,
                                            fontWeight = if (preferences.sortOrder == order) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showSortMenu = false
                                        onSortChanged(order)
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        Surface(
                            shape = CircleShape,
                            color = if (isSignedIn) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable { showAccountMenu = true }
                                .testTag("account_avatar_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isSignedIn) {
                                    val initial = (userName.firstOrNull() ?: userEmail.firstOrNull() ?: 'F')
                                        .uppercaseChar().toString()
                                    Text(
                                        text = initial,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.PersonOutline,
                                        contentDescription = "Account menu",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        DropdownMenu(
                            expanded = showAccountMenu,
                            onDismissRequest = { showAccountMenu = false }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(
                                    text = if (isSignedIn) userName.ifBlank { "Google Account" } else "Local Browsing Mode",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (isSignedIn && userEmail.isNotBlank()) userEmail else "Sign in to edit & sync to cloud",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when (preferences.themePreference) {
                                            ThemePreference.SYSTEM -> "Theme: System"
                                            ThemePreference.LIGHT -> "Theme: Light Paper"
                                            ThemePreference.DARK -> "Theme: Dark Desk"
                                        }
                                    )
                                },
                                leadingIcon = { Icon(Icons.Outlined.Contrast, contentDescription = null) },
                                onClick = {
                                    val next = when (preferences.themePreference) {
                                        ThemePreference.SYSTEM -> ThemePreference.LIGHT
                                        ThemePreference.LIGHT -> ThemePreference.DARK
                                        ThemePreference.DARK -> ThemePreference.SYSTEM
                                    }
                                    onThemeChanged(next)
                                }
                            )
                            if (isSignedIn) {
                                DropdownMenuItem(
                                    text = { Text("Sign out", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.Logout,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        onSignOut()
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Sign in with Google", color = MaterialTheme.colorScheme.primary) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.Login,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    },
                                    onClick = {
                                        showAccountMenu = false
                                        onRequestSignIn("Sign in with Google to edit, create, and sync documents.")
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { openCreateWith(DocFileType.DOCX) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.action_new_document)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("fab_new_document")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Search & Quick Action Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = { Text(stringResource(R.string.dashboard_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_search_input")
                )

                // Quick Create & Device Import Studio Bar (responsive for narrow screens & large text)
                val fontScale = LocalDensity.current.fontScale
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val stackRows = maxWidth < 360.dp || fontScale > 1.25f
                    if (!stackRows) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onImportFromDevice,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("import_device_button")
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Open File", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DocFileType.entries.forEach { type ->
                                QuickFormatCreateButton(
                                    fileType = type,
                                    onClick = { openCreateWith(type) },
                                    modifier = Modifier.weight(0.68f).defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onImportFromDevice,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("import_device_button")
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Open File from Device")
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DocFileType.entries.forEach { type ->
                                    QuickFormatCreateButton(
                                        fileType = type,
                                        onClick = { openCreateWith(type) },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Filter Chips
                val trashCount = (dashboardState as? UiState.Success)?.data?.summary?.trashCount ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DashboardFilter.entries.forEach { filter ->
                        val chipLabel = if (filter == DashboardFilter.TRASH && trashCount > 0) {
                            "${filter.label} ($trashCount)"
                        } else {
                            filter.label
                        }
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { onFilterSelected(filter) },
                            label = { Text(chipLabel) },
                            modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            when (dashboardState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier.widthIn(max = 460.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = "Error",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = "Unable to load documents",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = dashboardState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
                is UiState.Success -> {
                    val data = dashboardState.data
                    val isTrashFilter = selectedFilter == DashboardFilter.TRASH
                    if (!isTrashFilter && data.folders.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            data.folders.forEach { folder ->
                                val active = selectedFolder.equals(folder, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (active) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onFolderSelected(folder) }
                                ) {
                                    Text(
                                        text = folder,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (!isSignedIn) {
                        GuestBrowseBanner(
                            onSignInClick = {
                                onRequestSignIn("Sign in with Google to create, edit, and save documents across devices.")
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    } else if (!isOnline) {
                        OfflineNoticeBanner(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    if (isTrashFilter) {
                        if (data.trashedItems.isNotEmpty()) {
                            TrashNoticeBanner(
                                trashedCount = data.trashedItems.size,
                                onEmptyTrash = { showEmptyTrashDialog = true },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    } else if (data.allItems.isNotEmpty()) {
                        DashboardMetricsStrip(
                            summary = data.summary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    if (data.filteredItems.isEmpty()) {
                        if (isTrashFilter) {
                            EmptyTrashView(hasSearchQuery = searchQuery.isNotBlank())
                        } else {
                            EmptyVaultView(
                                isFiltered = data.allItems.isNotEmpty(),
                                selectedFolder = selectedFolder,
                                onImport = onImportFromDevice,
                                onCreateNew = { openCreateWith(DocFileType.DOCX) }
                            )
                        }
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val columns = when {
                                isSplitPaneList -> 1
                                maxWidth >= 840.dp -> 3
                                maxWidth >= 560.dp -> 2
                                preferences.isGridView -> 2
                                else -> 1
                            }
                            val useGrid = !isSplitPaneList && (preferences.isGridView || columns > 1)
                            if (useGrid) {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(columns),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 8.dp,
                                        bottom = 96.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(
                                        items = data.filteredItems,
                                        key = { it.document.id }
                                    ) { item ->
                                        DocumentGridCard(
                                            item = item,
                                            isOnline = isOnline,
                                            isSelected = !item.document.inTrash() && item.document.id == selectedDocumentId,
                                            onOpen = {
                                                if (item.document.inTrash()) {
                                                    trashedTapCandidate = item
                                                } else {
                                                    onOpenDocument(item.document)
                                                }
                                            },
                                            onTogglePin = { onTogglePin(item) },
                                            onExport = { onExportDocument(item.document) },
                                            onShare = { onShareDocument(item) },
                                            onMoveFolder = {
                                                if (!isSignedIn) {
                                                    onRequestSignIn("Sign in with Google to organize folders across cloud sync.")
                                                } else {
                                                    moveTargetDoc = item.document
                                                }
                                            },
                                            onDelete = { onDeleteDocument(item) },
                                            onRestore = { onRestoreDocument(item.document.id) },
                                            onDeleteForever = { permanentDeleteCandidate = item }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 8.dp,
                                        bottom = 96.dp
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(
                                        items = data.filteredItems,
                                        key = { it.document.id }
                                    ) { item ->
                                        DocumentListRow(
                                            item = item,
                                            isOnline = isOnline,
                                            isSelected = !item.document.inTrash() && item.document.id == selectedDocumentId,
                                            onOpen = {
                                                if (item.document.inTrash()) {
                                                    trashedTapCandidate = item
                                                } else {
                                                    onOpenDocument(item.document)
                                                }
                                            },
                                            onTogglePin = { onTogglePin(item) },
                                            onExport = { onExportDocument(item.document) },
                                            onShare = { onShareDocument(item) },
                                            onMoveFolder = {
                                                if (!isSignedIn) {
                                                    onRequestSignIn("Sign in with Google to organize folders across cloud sync.")
                                                } else {
                                                    moveTargetDoc = item.document
                                                }
                                            },
                                            onDelete = { onDeleteDocument(item) },
                                            onRestore = { onRestoreDocument(item.document.id) },
                                            onDeleteForever = { permanentDeleteCandidate = item }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        val folders = (dashboardState as? UiState.Success)?.data?.folders.orEmpty()
        CreateDocumentSheet(
            initialType = createInitialType,
            existingFolders = folders,
            onDismiss = { showCreateSheet = false },
            onCreate = { title, type, folder ->
                showCreateSheet = false
                onCreateDocument(title, type, folder)
            }
        )
    }

    moveTargetDoc?.let { doc ->
        val folders = (dashboardState as? UiState.Success)?.data?.folders.orEmpty()
        MoveFolderDialog(
            currentFolder = doc.folderName,
            existingFolders = folders,
            onDismiss = { moveTargetDoc = null },
            onConfirm = { newFolder ->
                onMoveFolder(doc.id, newFolder)
                moveTargetDoc = null
            }
        )
    }

    trashedTapCandidate?.let { item ->
        AlertDialog(
            onDismissRequest = { trashedTapCandidate = null },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Item is in Trash") },
            text = {
                Text("\"${item.document.title}\" is currently in Trash. Restore it to open and edit, or delete it permanently.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRestoreDocument(item.document.id)
                        trashedTapCandidate = null
                    },
                    modifier = Modifier.testTag("dialog_restore_trashed_button")
                ) {
                    Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            permanentDeleteCandidate = item
                            trashedTapCandidate = null
                        }
                    ) {
                        Text("Delete forever", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { trashedTapCandidate = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    permanentDeleteCandidate?.let { item ->
        AlertDialog(
            onDismissRequest = { permanentDeleteCandidate = null },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete Forever?") },
            text = {
                Text("\"${item.document.title}\" and all synced cloud chunks will be permanently deleted. This cannot be undone.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        onPermanentlyDeleteDocument(item)
                        permanentDeleteCandidate = null
                    },
                    modifier = Modifier.testTag("confirm_permanent_delete_button")
                ) {
                    Text("Delete forever")
                }
            },
            dismissButton = {
                TextButton(onClick = { permanentDeleteCandidate = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showEmptyTrashDialog) {
        val count = (dashboardState as? UiState.Success)?.data?.trashedItems?.size ?: 0
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Empty Trash?") },
            text = {
                Text("Permanently delete $count item${if (count == 1) "" else "s"} in Trash? This cannot be undone.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    onClick = {
                        showEmptyTrashDialog = false
                        onEmptyTrash()
                    },
                    modifier = Modifier.testTag("confirm_empty_trash_button")
                ) {
                    Text("Empty Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun NetworkSyncChip(
    isSignedIn: Boolean,
    isOnline: Boolean,
    pendingCount: Int,
    onSignInClick: () -> Unit
) {
    if (!isSignedIn) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onSignInClick)
                .testTag("dashboard_sign_in_chip")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.Login,
                    contentDescription = "Sign in",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Sign in",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        return
    }

    val (icon, text, color) = when {
        !isOnline -> Triple(Icons.Outlined.CloudOff, "Offline", MaterialTheme.colorScheme.onSurfaceVariant)
        pendingCount > 0 -> Triple(Icons.Outlined.CloudSync, "Syncing ($pendingCount)", SyncAmber)
        else -> Triple(Icons.Outlined.CloudDone, "Synced", SyncEmerald)
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = color.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = text, tint = color, modifier = Modifier.size(14.dp))
            Text(text = text, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

@Composable
private fun QuickFormatCreateButton(
    fileType: DocFileType,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = formatAccentColor(fileType)
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("quick_create_${fileType.extension}"),
        shape = RoundedCornerShape(14.dp),
        color = formatBadgeBg(fileType),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = formatIcon(fileType),
                contentDescription = "New ${fileType.label}",
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "+${fileType.label}",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun GuestBrowseBanner(
    onSignInClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Browsing locally • Open & read files freely. Sign in to edit or save.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            TextButton(
                onClick = onSignInClick,
                modifier = Modifier.testTag("guest_banner_signin_button")
            ) {
                Text("Sign in")
            }
        }
    }
}

@Composable
private fun OfflineNoticeBanner(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = "Offline mode",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Offline mode • Cached documents stay editable and queue automatically for sync.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DashboardMetricsStrip(
    summary: DashboardSummary,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${summary.totalCount} docs • ${summary.offlineReadyCount} offline-ready",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "PDF ${summary.pdfCount} · PPT ${summary.pptxCount} · DOC ${summary.docxCount} · TXT ${summary.txtCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyVaultView(
    isFiltered: Boolean,
    selectedFolder: String,
    onImport: () -> Unit,
    onCreateNew: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_vault),
            contentDescription = "Empty document folio",
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth(0.75f)
                .height(170.dp)
                .clip(RoundedCornerShape(20.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = when {
                isFiltered && selectedFolder != "All Folders" -> "No documents in \"$selectedFolder\""
                isFiltered -> "No matching documents"
                else -> stringResource(R.string.empty_vault_title)
            },
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isFiltered) {
                "Try clearing your search, switching folders, or selecting a different format filter."
            } else {
                stringResource(R.string.empty_vault_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!isFiltered) {
            Spacer(Modifier.height(18.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onImport,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_import_device))
                }
                Button(
                    onClick = onCreateNew,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_new_document))
                }
            }
        }
    }
}

@Composable
private fun TrashNoticeBanner(
    trashedCount: Int,
    onEmptyTrash: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "$trashedCount item${if (trashedCount == 1) "" else "s"} in Trash. Restore or delete forever.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            TextButton(
                onClick = onEmptyTrash,
                modifier = Modifier.testTag("empty_trash_button")
            ) {
                Text("Empty Trash", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun EmptyTrashView(hasSearchQuery: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Empty trash",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (hasSearchQuery) "No matching items in Trash" else "Trash is empty",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasSearchQuery) {
                "Clear the search filter to see all trashed documents."
            } else {
                "Documents you move to Trash appear here so you can restore or delete them permanently."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
