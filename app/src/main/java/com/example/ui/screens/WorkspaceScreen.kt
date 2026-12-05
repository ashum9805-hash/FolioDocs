package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DocumentPayload
import com.example.model.FolioDocument
import com.example.ui.components.FormatBadgePill
import com.example.ui.components.formatTimestamp
import com.example.viewmodel.AutoSaveState
import com.example.viewmodel.SyncConflictState
import com.example.viewmodel.WorkspaceEvent
import com.example.viewmodel.WorkspaceViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    viewModel: WorkspaceViewModel,
    isSignedIn: Boolean,
    onRequireSignIn: (String) -> Unit,
    onNavigateBack: () -> Unit,
    onExportRequested: (FolioDocument) -> Unit,
    isSplitPane: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showDiscardDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var titleDraft by remember(uiState.title) { mutableStateOf(uiState.title) }
    var folderDraft by remember(uiState.folderName) { mutableStateOf(uiState.folderName) }

    val handleBack = {
        if (uiState.hasUnsavedChanges) {
            showDiscardDialog = true
        } else {
            onNavigateBack()
        }
    }

    BackHandler(onBack = handleBack)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.flushPendingSave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is WorkspaceEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is WorkspaceEvent.SavedAndSynced -> snackbarHostState.showSnackbar("Saved locally & queued for cloud sync")
                is WorkspaceEvent.LaunchShareIntent -> {
                    context.startActivity(event.intent)
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = handleBack,
                        modifier = Modifier.testTag("workspace_back_button")
                    ) {
                        Icon(
                            imageVector = if (isSplitPane) Icons.Outlined.Close else Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = if (isSplitPane) "Close document pane" else "Back to dashboard"
                        )
                    }
                },
                title = {
                    Column(
                        modifier = Modifier
                            .clickable(enabled = !uiState.isRemoteTrashed) {
                                if (!isSignedIn) {
                                    onRequireSignIn("Sign in with Google to rename and organize documents.")
                                } else {
                                    titleDraft = uiState.title
                                    folderDraft = uiState.folderName
                                    showRenameDialog = true
                                }
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = uiState.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            FormatBadgePill(uiState.document.resolvedType())
                        }
                        Text(
                            text = when {
                                !isSignedIn -> "${uiState.folderName} • Read-only preview"
                                uiState.isRemoteTrashed -> "${uiState.folderName} • Moved to Trash"
                                uiState.isHydratingCloud -> "${uiState.folderName} • Syncing cloud chunks…"
                                uiState.isSaving -> "${uiState.folderName} • Saving…"
                                uiState.hasUnsavedChanges -> "${uiState.folderName} • Unsaved edits"
                                uiState.autoSaveState == AutoSaveState.SAVED -> "${uiState.folderName} • Auto-saved"
                                else -> "${uiState.folderName} • Tap title to rename"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                uiState.isRemoteTrashed -> MaterialTheme.colorScheme.error
                                uiState.hasUnsavedChanges -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onExportRequested(uiState.document) },
                        enabled = !uiState.isHydratingCloud,
                        modifier = Modifier.testTag("workspace_export_button")
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = "Save to device")
                    }
                    IconButton(
                        onClick = { viewModel.shareDocument() },
                        enabled = !uiState.isHydratingCloud,
                        modifier = Modifier.testTag("workspace_share_button")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share document")
                    }
                    FilledTonalButton(
                        onClick = {
                            if (!isSignedIn) {
                                onRequireSignIn("Sign in with Google to edit and save changes to cloud sync.")
                            } else {
                                viewModel.saveChanges()
                            }
                        },
                        enabled = !uiState.isHydratingCloud &&
                            !uiState.isSaving &&
                            !uiState.isRemoteTrashed &&
                            uiState.syncConflict == null &&
                            (uiState.hasUnsavedChanges || !isSignedIn),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("workspace_save_button")
                    ) {
                        if (uiState.isSaving) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
            ) {
            // Read / Edit Mode Segmented Toggle
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                SegmentedButton(
                    selected = !uiState.isEditMode,
                    onClick = { viewModel.setEditMode(false) },
                    enabled = !uiState.isHydratingCloud,
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(Icons.Outlined.Visibility, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("mode_read_button")
                ) {
                    Text("Read")
                }
                SegmentedButton(
                    selected = uiState.isEditMode,
                    onClick = {
                        if (!isSignedIn) {
                            onRequireSignIn("Sign in with Google to edit this document and save your changes.")
                        } else {
                            viewModel.setEditMode(true)
                        }
                    },
                    enabled = !uiState.isHydratingCloud && !uiState.isRemoteTrashed && uiState.syncConflict == null,
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("mode_edit_button")
                ) {
                    Text("Edit")
                }
            }

            if (uiState.isRemoteTrashed) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("remote_trashed_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "This document was moved to Trash on another device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = viewModel::restoreRemoteTrashed,
                            modifier = Modifier.testTag("workspace_restore_trashed_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestoreFromTrash,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Restore")
                        }
                    }
                }
            }

            if (uiState.cloudHydrationError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = uiState.cloudHydrationError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::retryCloudHydration) {
                            Text("Retry")
                        }
                    }
                }
            }

            if (uiState.isHydratingCloud) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDownload,
                            contentDescription = "Downloading large cloud document",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        CircularProgressIndicator()
                        Text(
                            text = "Downloading large document from cloud sync…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
            if (isSignedIn && (uiState.isEditMode || uiState.canUndo || uiState.canRedo || uiState.autoSaveState != AutoSaveState.IDLE)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = viewModel::undo,
                            enabled = uiState.canUndo,
                            modifier = Modifier.testTag("workspace_undo_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Undo,
                                contentDescription = "Undo"
                            )
                        }
                        IconButton(
                            onClick = viewModel::redo,
                            enabled = uiState.canRedo,
                            modifier = Modifier.testTag("workspace_redo_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Redo,
                                contentDescription = "Redo"
                            )
                        }
                    }

                    AutoSaveStatusPill(autoSaveState = uiState.autoSaveState)
                }
            }

            when (val payload = uiState.payload) {
                is DocumentPayload.TxtContent -> TxtWorkspace(
                    content = payload,
                    isEditMode = uiState.isEditMode,
                    onTextChanged = viewModel::updateTxtText,
                    onReplaceAll = viewModel::replaceTxtAll,
                    onMessage = { /* Handled via snackbar if needed */ }
                )
                is DocumentPayload.DocxContent -> DocxWorkspace(
                    content = payload,
                    isEditMode = uiState.isEditMode,
                    onUpdateBlock = viewModel::updateDocxBlock,
                    onChangeStyle = viewModel::updateDocxBlockStyle,
                    onToggleBold = viewModel::toggleDocxBold,
                    onToggleItalic = viewModel::toggleDocxItalic,
                    onMoveBlock = viewModel::moveDocxBlock,
                    onDeleteBlock = viewModel::deleteDocxBlock,
                    onAddBlock = viewModel::addDocxBlock
                )
                is DocumentPayload.PptxContent -> PptxWorkspace(
                    content = payload,
                    selectedSlideIndex = uiState.selectedSlideIndex,
                    isEditMode = uiState.isEditMode,
                    onSelectSlide = viewModel::selectSlide,
                    onUpdateSlide = viewModel::updateCurrentSlide,
                    onAddSlide = viewModel::addSlide,
                    onDuplicateSlide = viewModel::duplicateCurrentSlide,
                    onMoveSlide = viewModel::moveCurrentSlide,
                    onDeleteSlide = viewModel::deleteCurrentSlide
                )
                is DocumentPayload.PdfContent -> PdfWorkspace(
                    content = payload,
                    selectedPageIndex = uiState.selectedPdfPageIndex,
                    pdfBitmap = uiState.pdfBitmap,
                    isRenderingPdf = uiState.isRenderingPdf,
                    isEditMode = uiState.isEditMode,
                    isSignedIn = isSignedIn,
                    onRequireSignIn = onRequireSignIn,
                    onSelectPage = viewModel::selectPdfPage,
                    onUpdatePageText = viewModel::updateCurrentPdfPageText,
                    onAddPage = viewModel::addPdfPage,
                    onDeletePage = viewModel::deleteCurrentPdfPage,
                    onAddAnnotation = viewModel::addPdfAnnotation,
                    onRemoveAnnotation = viewModel::removePdfAnnotation
                )
            }
            }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename & Organize") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { if (it.length <= 160) titleDraft = it },
                        label = { Text("Document Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = folderDraft,
                        onValueChange = { if (it.length <= 40) folderDraft = it },
                        label = { Text("Folder") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateTitle(titleDraft.trim().ifBlank { "Untitled Document" })
                        viewModel.updateFolder(folderDraft.trim().ifBlank { "Workspace" })
                        showRenameDialog = false
                    }
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Unsaved Changes") },
            text = { Text("Save your edits to local storage and cloud sync before closing?") },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        if (!isSignedIn) {
                            onRequireSignIn("Sign in with Google to save your edits to cloud sync.")
                        } else {
                            viewModel.saveChanges()
                            onNavigateBack()
                        }
                    }
                ) {
                    Text("Save & Close")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onNavigateBack()
                    }
                ) {
                    Text("Discard")
                }
            }
        )
    }

    uiState.syncConflict?.let { conflict ->
        SyncConflictDialog(
            conflict = conflict,
            isSaving = uiState.isSaving,
            onKeepLocal = viewModel::resolveConflictKeepLocal,
            onUseCloud = viewModel::resolveConflictUseCloud,
            onKeepBoth = viewModel::resolveConflictKeepBoth
        )
    }
}

@Composable
private fun SyncConflictDialog(
    conflict: SyncConflictState,
    isSaving: Boolean,
    onKeepLocal: () -> Unit,
    onUseCloud: () -> Unit,
    onKeepBoth: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {},
        icon = {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = "Sync conflict",
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("Cloud Sync Conflict") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "This document changed in the cloud while you had unsaved local edits. Choose which version to keep:",
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Your Local Edits",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "${conflict.localSnapshot.title} • ${conflict.localSnapshot.folderName}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Cloud Version (${formatTimestamp(conflict.remoteDocument.updatedAt)})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${conflict.remoteDocument.title} • ${conflict.remoteDocument.folderName}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (conflict.remoteSummary.isNotBlank()) {
                            Text(
                                text = conflict.remoteSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onKeepLocal,
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("conflict_keep_local_button")
                    ) {
                        Text("Keep Mine (Overwrite Cloud)")
                    }
                    OutlinedButton(
                        onClick = onUseCloud,
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("conflict_use_cloud_button")
                    ) {
                        Text("Use Cloud (Discard Mine)")
                    }
                    OutlinedButton(
                        onClick = onKeepBoth,
                        enabled = !isSaving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("conflict_keep_both_button")
                    ) {
                        Text("Keep Both (Save Copy)")
                    }
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun AutoSaveStatusPill(autoSaveState: AutoSaveState) {
    if (autoSaveState == AutoSaveState.IDLE) return

    val (icon, label, tint) = when (autoSaveState) {
        AutoSaveState.PENDING -> Triple(
            Icons.Outlined.Schedule,
            "Auto-save pending",
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        AutoSaveState.SAVING -> Triple(
            Icons.Outlined.Save,
            "Saving…",
            MaterialTheme.colorScheme.primary
        )
        AutoSaveState.SAVED -> Triple(
            Icons.Outlined.CloudDone,
            "Auto-saved",
            MaterialTheme.colorScheme.tertiary
        )
        AutoSaveState.ERROR -> Triple(
            Icons.Outlined.ErrorOutline,
            "Save failed — retry",
            MaterialTheme.colorScheme.error
        )
        AutoSaveState.IDLE -> return
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tint.copy(alpha = 0.1f),
        modifier = Modifier.testTag("autosave_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (autoSaveState == AutoSaveState.SAVING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = tint
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}

