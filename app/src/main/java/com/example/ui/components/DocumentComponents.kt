package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DocFileType
import com.example.model.DocumentListItem
import com.example.model.SyncStatus
import com.example.ui.theme.DocxCobalt
import com.example.ui.theme.DocxCobaltBg
import com.example.ui.theme.PdfTerracotta
import com.example.ui.theme.PdfTerracottaBg
import com.example.ui.theme.PptxSaffron
import com.example.ui.theme.PptxSaffronBg
import com.example.ui.theme.SyncAmber
import com.example.ui.theme.SyncEmerald
import com.example.ui.theme.TxtSage
import com.example.ui.theme.TxtSageBg
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

fun formatAccentColor(type: DocFileType): Color = when (type) {
    DocFileType.PDF -> PdfTerracotta
    DocFileType.PPTX -> PptxSaffron
    DocFileType.DOCX -> DocxCobalt
    DocFileType.TXT -> TxtSage
}

fun formatBadgeBg(type: DocFileType): Color = when (type) {
    DocFileType.PDF -> PdfTerracottaBg
    DocFileType.PPTX -> PptxSaffronBg
    DocFileType.DOCX -> DocxCobaltBg
    DocFileType.TXT -> TxtSageBg
}

fun formatIcon(type: DocFileType): ImageVector = when (type) {
    DocFileType.PDF -> Icons.Outlined.PictureAsPdf
    DocFileType.PPTX -> Icons.Outlined.Slideshow
    DocFileType.DOCX -> Icons.AutoMirrored.Outlined.Article
    DocFileType.TXT -> Icons.AutoMirrored.Outlined.Notes
}

fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
}

fun formatTimestamp(ts: Timestamp?): String {
    val date = (ts ?: Timestamp.now()).toDate()
    return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
}

@Composable
fun FormatBadgePill(
    fileType: DocFileType,
    modifier: Modifier = Modifier
) {
    val accent = formatAccentColor(fileType)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = formatBadgeBg(fileType)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = formatIcon(fileType),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = fileType.label,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SyncBadgePill(
    status: SyncStatus,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    val (icon, label, tint) = when {
        status == SyncStatus.PENDING_UPLOAD ->
            Triple(Icons.Outlined.CloudUpload, "Pending sync", SyncAmber)
        !isOnline || status == SyncStatus.OFFLINE_CACHED ->
            Triple(Icons.Outlined.CloudOff, "Offline ready", MaterialTheme.colorScheme.onSurfaceVariant)
        else ->
            Triple(Icons.Outlined.CloudDone, "Synced", SyncEmerald)
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint
        )
    }
}

@Composable
fun DocumentGridCard(
    item: DocumentListItem,
    isOnline: Boolean,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onMoveFolder: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    onRestore: () -> Unit = {},
    onDeleteForever: () -> Unit = {}
) {
    val doc = item.document
    val isTrashed = doc.inTrash()
    val type = doc.resolvedType()
    val accent = formatAccentColor(type)
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .testTag("doc_card_${doc.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Subtle top format accent bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(accent)
            )
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FormatBadgePill(type)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isTrashed) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = "In Trash",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onTogglePin,
                                modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (doc.pinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = if (doc.pinned) "Unpin document" else "Pin document",
                                    tint = if (doc.pinned) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.minimumInteractiveComponentSize().size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Document options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DocumentActionsMenu(
                                expanded = menuExpanded,
                                isTrashed = isTrashed,
                                onDismiss = { menuExpanded = false },
                                onExport = onExport,
                                onShare = onShare,
                                onMoveFolder = onMoveFolder,
                                onDelete = onDelete,
                                onRestore = onRestore,
                                onDeleteForever = onDeleteForever
                            )
                        }
                    }
                }

                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = doc.summary.ifBlank { "Empty ${type.label} document — tap to start writing." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = doc.folderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "${doc.pageCount}p • ${formatFileSize(doc.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SyncBadgePill(status = item.syncStatus, isOnline = isOnline)
                    Text(
                        text = formatTimestamp(doc.updatedAt ?: doc.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun DocumentListRow(
    item: DocumentListItem,
    isOnline: Boolean,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onMoveFolder: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
    onRestore: () -> Unit = {},
    onDeleteForever: () -> Unit = {}
) {
    val doc = item.document
    val isTrashed = doc.inTrash()
    val type = doc.resolvedType()
    val accent = formatAccentColor(type)
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .testTag("doc_row_${doc.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = formatBadgeBg(type),
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = formatIcon(type),
                        contentDescription = type.label,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = doc.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!isTrashed && doc.pinned) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = "Pinned",
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = if (isTrashed) {
                        "${type.label} • Trashed ${formatTimestamp(doc.trashedAt ?: doc.updatedAt)}"
                    } else {
                        "${type.label} • ${doc.folderName} • ${doc.pageCount}p • ${formatFileSize(doc.sizeBytes)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                SyncBadgePill(status = item.syncStatus, isOnline = isOnline)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isTrashed) {
                    IconButton(
                        onClick = onRestore,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("restore_doc_${doc.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RestoreFromTrash,
                            contentDescription = "Restore document",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    IconButton(onClick = onTogglePin) {
                        Icon(
                            imageVector = if (doc.pinned) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (doc.pinned) "Unpin" else "Pin",
                            tint = if (doc.pinned) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DocumentActionsMenu(
                        expanded = menuExpanded,
                        isTrashed = isTrashed,
                        onDismiss = { menuExpanded = false },
                        onExport = onExport,
                        onShare = onShare,
                        onMoveFolder = onMoveFolder,
                        onDelete = onDelete,
                        onRestore = onRestore,
                        onDeleteForever = onDeleteForever
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentActionsMenu(
    expanded: Boolean,
    isTrashed: Boolean,
    onDismiss: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onMoveFolder: () -> Unit,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (isTrashed) {
            DropdownMenuItem(
                text = { Text("Restore") },
                leadingIcon = { Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null) },
                onClick = { onDismiss(); onRestore() }
            )
            DropdownMenuItem(
                text = { Text("Save copy to device") },
                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                onClick = { onDismiss(); onExport() }
            )
            DropdownMenuItem(
                text = { Text("Delete forever", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = { onDismiss(); onDeleteForever() }
            )
        } else {
            DropdownMenuItem(
                text = { Text("Save copy to device") },
                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                onClick = { onDismiss(); onExport() }
            )
            DropdownMenuItem(
                text = { Text("Share file") },
                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                onClick = { onDismiss(); onShare() }
            )
            DropdownMenuItem(
                text = { Text("Move to folder") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                onClick = { onDismiss(); onMoveFolder() }
            )
            DropdownMenuItem(
                text = { Text("Move to Trash", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = { onDismiss(); onDelete() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateDocumentSheet(
    initialType: DocFileType = DocFileType.DOCX,
    existingFolders: List<String>,
    onDismiss: () -> Unit,
    onCreate: (title: String, type: DocFileType, folder: String) -> Unit
) {
    var selectedType by remember { mutableStateOf(initialType) }
    var title by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("Workspace") }

    val presetFolders = remember(existingFolders) {
        (listOf("Workspace", "Work", "Personal", "Notes", "Decks") + existingFolders)
            .filter { it != "All Folders" && it.isNotBlank() }
            .distinct()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Create New Document",
                style = MaterialTheme.typography.headlineSmall
            )

            Text(
                text = "Format",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DocFileType.entries.forEach { type ->
                    val selected = selectedType == type
                    val accent = formatAccentColor(type)
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedType = type }
                            .testTag("create_type_${type.extension}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) formatBadgeBg(type) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = formatIcon(type),
                                contentDescription = type.label,
                                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = type.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 160) title = it },
                label = { Text("Document Title") },
                placeholder = { Text("e.g. Project Proposal") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("create_title_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = folder,
                    onValueChange = { if (it.length <= 40) folder = it },
                    label = { Text("Folder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    presetFolders.take(5).forEach { suggestion ->
                        FilterChip(
                            selected = folder.equals(suggestion, ignoreCase = true),
                            onClick = { folder = suggestion },
                            label = { Text(suggestion) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val finalTitle = title.trim().ifBlank { "Untitled ${selectedType.label}" }
                        val finalFolder = folder.trim().ifBlank { "Workspace" }
                        onCreate(finalTitle, selectedType, finalFolder)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("confirm_create_button")
                ) {
                    Text("Create")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoveFolderDialog(
    currentFolder: String,
    existingFolders: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var folderInput by remember { mutableStateOf(currentFolder) }
    val options = remember(existingFolders) {
        (listOf("Workspace", "Work", "Personal", "Notes", "Decks") + existingFolders)
            .filter { it != "All Folders" && it.isNotBlank() }
            .distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = folderInput,
                    onValueChange = { if (it.length <= 40) folderInput = it },
                    label = { Text("Folder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.take(6).forEach { option ->
                        FilterChip(
                            selected = folderInput.equals(option, ignoreCase = true),
                            onClick = { folderInput = option },
                            label = { Text(option) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(folderInput.trim().ifBlank { "Workspace" }) }
            ) {
                Text("Move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
