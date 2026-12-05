package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.ShortText
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DocumentPayload
import com.example.model.DocxBlock
import com.example.model.DocxBlockStyle
import com.example.ui.theme.NewsreaderFontFamily

@Composable
fun DocxWorkspace(
    content: DocumentPayload.DocxContent,
    isEditMode: Boolean,
    onUpdateBlock: (String, String) -> Unit,
    onChangeStyle: (String, DocxBlockStyle) -> Unit,
    onToggleBold: (String) -> Unit,
    onToggleItalic: (String) -> Unit,
    onMoveBlock: (String, Int) -> Unit,
    onDeleteBlock: (String) -> Unit,
    onAddBlock: (DocxBlockStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        if (isEditMode) {
            // Quick Block Insertion Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { onAddBlock(DocxBlockStyle.HEADING_1) },
                    label = { Text("+ Heading 1") },
                    leadingIcon = { Icon(Icons.Outlined.Title, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("docx_add_h1")
                )
                AssistChip(
                    onClick = { onAddBlock(DocxBlockStyle.HEADING_2) },
                    label = { Text("+ Heading 2") },
                    leadingIcon = { Icon(Icons.Outlined.Title, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { onAddBlock(DocxBlockStyle.PARAGRAPH) },
                    label = { Text("+ Paragraph") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ShortText, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("docx_add_paragraph")
                )
                AssistChip(
                    onClick = { onAddBlock(DocxBlockStyle.BULLET) },
                    label = { Text("+ Bullet") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { onAddBlock(DocxBlockStyle.QUOTE) },
                    label = { Text("+ Quote") },
                    leadingIcon = { Icon(Icons.Outlined.FormatQuote, null, Modifier.size(16.dp)) }
                )
            }
        }

        if (!isEditMode) {
            // Paper Reader Layout
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            content.blocks.forEach { block ->
                                DocxReaderBlock(block)
                            }
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        } else {
            // Structured Block Editor
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(
                    items = content.blocks,
                    key = { _, block -> block.id }
                ) { index, block ->
                    DocxEditableBlockCard(
                        block = block,
                        canMoveUp = index > 0,
                        canMoveDown = index < content.blocks.lastIndex,
                        canDelete = content.blocks.size > 1,
                        onTextChange = { onUpdateBlock(block.id, it) },
                        onStyleChange = { onChangeStyle(block.id, it) },
                        onToggleBold = { onToggleBold(block.id) },
                        onToggleItalic = { onToggleItalic(block.id) },
                        onMoveUp = { onMoveBlock(block.id, -1) },
                        onMoveDown = { onMoveBlock(block.id, 1) },
                        onDelete = { onDeleteBlock(block.id) }
                    )
                }
                item { Spacer(Modifier.height(48.dp)) }
            }
        }
    }
}

@Composable
private fun DocxReaderBlock(block: DocxBlock) {
    val weight = if (block.bold || block.style == DocxBlockStyle.HEADING_1 || block.style == DocxBlockStyle.HEADING_2) {
        FontWeight.Bold
    } else {
        FontWeight.Normal
    }
    val fontStyle = if (block.italic || block.style == DocxBlockStyle.QUOTE) {
        FontStyle.Italic
    } else {
        FontStyle.Normal
    }

    when (block.style) {
        DocxBlockStyle.HEADING_1 -> Text(
            text = block.text,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = NewsreaderFontFamily,
                fontWeight = weight,
                fontStyle = fontStyle
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        DocxBlockStyle.HEADING_2 -> Text(
            text = block.text,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = weight,
                fontStyle = fontStyle
            ),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp)
        )
        DocxBlockStyle.BULLET -> Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 8.dp)
        ) {
            Text(
                text = "•",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = block.text,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = weight,
                    fontStyle = fontStyle
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        DocxBlockStyle.QUOTE -> Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(12.dp)) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(24.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = weight,
                        fontStyle = FontStyle.Italic
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        DocxBlockStyle.PARAGRAPH -> Text(
            text = block.text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = weight,
                fontStyle = fontStyle
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DocxEditableBlockCard(
    block: DocxBlock,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canDelete: Boolean,
    onTextChange: (String) -> Unit,
    onStyleChange: (DocxBlockStyle) -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    var styleMenuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box {
                        TextButton(onClick = { styleMenuExpanded = true }) {
                            Text(block.style.label, style = MaterialTheme.typography.labelLarge)
                        }
                        DropdownMenu(
                            expanded = styleMenuExpanded,
                            onDismissRequest = { styleMenuExpanded = false }
                        ) {
                            DocxBlockStyle.entries.forEach { style ->
                                DropdownMenuItem(
                                    text = { Text(style.label) },
                                    onClick = {
                                        styleMenuExpanded = false
                                        onStyleChange(style)
                                    }
                                )
                            }
                        }
                    }
                    FilterChip(
                        selected = block.bold,
                        onClick = onToggleBold,
                        label = { Icon(Icons.Outlined.FormatBold, "Bold", Modifier.size(16.dp)) }
                    )
                    FilterChip(
                        selected = block.italic,
                        onClick = onToggleItalic,
                        label = { Icon(Icons.Outlined.FormatItalic, "Italic", Modifier.size(16.dp)) }
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                        Icon(Icons.Outlined.ArrowUpward, "Move up", Modifier.size(18.dp))
                    }
                    IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                        Icon(Icons.Outlined.ArrowDownward, "Move down", Modifier.size(18.dp))
                    }
                    if (canDelete) {
                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                "Delete block",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = block.text,
                onValueChange = onTextChange,
                placeholder = { Text("Enter ${block.style.label.lowercase()} text…") },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (block.bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
