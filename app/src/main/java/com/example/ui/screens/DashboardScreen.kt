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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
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
    onSignOut: () -> Unit
) {
    var showCreateSheet by remember { mutableStateOf(false) }
    var createInitialType by remember { mutableStateOf(DocFileType.DOCX) }
    var moveTargetDoc by remember { mutableStateOf<FolioDocument?>(null) }
    var deleteCandidate by remember { mutableStateOf<DocumentListItem?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }

    val openCreateWith = { type: DocFileType ->
        createInitialType = type
        showCreateSheet = true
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
                        NetworkSyncChip(isOnline = isOnline, pendingCount = pendingCount)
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
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable { showAccountMenu = true }
                                .testTag("account_avatar_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                val initial = (userName.firstOrNull() ?: userEmail.firstOrNull() ?: 'F')
                                    .uppercaseChar().toString()
                                Text(
                                    text = initial,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showAccountMenu,
                            onDismissRequest = { showAccountMenu = false }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Text(
                                    text = userName.ifBlank { "Google Account" },
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (userEmail.isNotBlank()) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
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

                // Quick Create & Device Import Studio Bar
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
                            .height(48.dp)
                            .testTag("import_device_button")
                    ) {
                        Icon(
                            Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Open File", maxLines = 1)
                    }
                    DocFileType.entries.forEach { type ->
                        QuickFormatCreateButton(
                            fileType = type,
                            onClick = { openCreateWith(type) },
                            modifier = Modifier.weight(0.68f).height(48.dp)
                        )
                    }
                }

                // Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DashboardFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { onFilterSelected(filter) },
                            label = { Text(filter.label) },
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
                        Text(
                            text = dashboardState.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                is UiState.Success -> {
                    val data = dashboardState.data
                    if (data.folders.size > 1) {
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

                    if (data.allItems.isNotEmpty()) {
                        DashboardMetricsStrip(
                            summary = data.summary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    if (data.filteredItems.isEmpty()) {
                        EmptyVaultView(
                            isFiltered = data.allItems.isNotEmpty(),
                            onImport = onImportFromDevice,
                            onCreateNew = { openCreateWith(DocFileType.DOCX) }
                        )
                    } else {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val columns = when {
                                maxWidth >= 840.dp -> 3
                                maxWidth >= 560.dp -> 2
                                preferences.isGridView -> 2
                                else -> 1
                            }
                            if (preferences.isGridView || columns > 1) {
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
                                            onOpen = { onOpenDocument(item.document) },
                                            onTogglePin = { onTogglePin(item) },
                                            onExport = { onExportDocument(item.document) },
                                            onShare = { onShareDocument(item) },
                                            onMoveFolder = { moveTargetDoc = item.document },
                                            onDelete = { deleteCandidate = item }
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
                                            onOpen = { onOpenDocument(item.document) },
                                            onTogglePin = { onTogglePin(item) },
                                            onExport = { onExportDocument(item.document) },
                                            onShare = { onShareDocument(item) },
                                            onMoveFolder = { moveTargetDoc = item.document },
                                            onDelete = { deleteCandidate = item }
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

    deleteCandidate?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete Document?") },
            text = {
                Text("\"${item.document.title}\" will be removed from your device and cloud workspace.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDocument(item)
                        deleteCandidate = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun NetworkSyncChip(isOnline: Boolean, pendingCount: Int) {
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
            modifier = Modifier.fillMaxSize(),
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
                fontWeight = FontWeight.Bold
            )
        }
    }
}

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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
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

@Composable
private fun EmptyVaultView(
    isFiltered: Boolean,
    onImport: () -> Unit,
    onCreateNew: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_vault),
            contentDescription = "Empty document folio",
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(170.dp)
                .clip(RoundedCornerShape(20.dp)),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = if (isFiltered) "No matching documents" else stringResource(R.string.empty_vault_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isFiltered) {
                "Try clearing your search or selecting a different format filter."
            } else {
                stringResource(R.string.empty_vault_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!isFiltered) {
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onImport, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_import_device))
                }
                Button(onClick = onCreateNew, modifier = Modifier.height(48.dp)) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_new_document))
                }
            }
        }
    }
}
