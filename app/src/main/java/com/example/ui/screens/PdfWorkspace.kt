package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.DocumentPayload
import com.example.model.PdfPageData
import kotlin.math.roundToInt

@Composable
fun PdfWorkspace(
    content: DocumentPayload.PdfContent,
    selectedPageIndex: Int,
    pdfBitmap: Bitmap?,
    isRenderingPdf: Boolean,
    isEditMode: Boolean,
    isSignedIn: Boolean = true,
    onRequireSignIn: (String) -> Unit = {},
    onSelectPage: (Int) -> Unit,
    onUpdatePageText: (heading: String?, body: String?) -> Unit,
    onAddPage: () -> Unit,
    onDeletePage: () -> Unit,
    onAddAnnotation: (text: String, xFrac: Float, yFrac: Float, colorHex: String) -> Unit,
    onRemoveAnnotation: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val pages = content.pages
    val safeIndex = selectedPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val currentPage = pages.getOrNull(safeIndex) ?: PdfPageData(pageNumber = 1)

    var zoomLevel by remember { mutableFloatStateOf(1f) }
    var pendingNoteCoords by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var noteInput by remember { mutableStateOf("") }
    var noteColorHex by remember { mutableStateOf("#2347D5") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Page Navigation & Zoom Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onSelectPage(safeIndex - 1) },
                    enabled = safeIndex > 0
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous page")
                }
                Text(
                    text = "Page ${safeIndex + 1} / ${pages.size}",
                    style = MaterialTheme.typography.titleSmall
                )
                IconButton(
                    onClick = { onSelectPage(safeIndex + 1) },
                    enabled = safeIndex < pages.lastIndex
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next page")
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { zoomLevel = (zoomLevel - 0.25f).coerceAtLeast(1f) },
                    enabled = zoomLevel > 1f
                ) {
                    Icon(Icons.Outlined.ZoomOut, "Zoom out")
                }
                Text(
                    text = "${(zoomLevel * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall
                )
                IconButton(
                    onClick = { zoomLevel = (zoomLevel + 0.25f).coerceAtMost(2f) },
                    enabled = zoomLevel < 2f
                ) {
                    Icon(Icons.Outlined.ZoomIn, "Zoom in")
                }
            }
        }

        if (!isEditMode) {
            // Rendered PDF Page Surface + Tap-to-Annotate
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSignedIn) {
                        "Tap anywhere on the page to pin a note stamp"
                    } else {
                        "Reading preview • Sign in to annotate or edit"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AssistChip(
                    onClick = {
                        if (!isSignedIn) {
                            onRequireSignIn("Sign in with Google to add note stamps and save PDF changes.")
                        } else {
                            pendingNoteCoords = 0.14f to 0.14f
                        }
                    },
                    label = { Text("+ Stamp") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.StickyNote2, null, Modifier.size(16.dp)) }
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (zoomLevel > 1f) Modifier.padding(end = 16.dp) else Modifier
                        )
                ) {
                    val baseWidth = maxWidth * zoomLevel
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .size(width = baseWidth, height = baseWidth * 1.414f)
                            .then(
                                if (isSignedIn) {
                                    Modifier.pointerInput(safeIndex) {
                                        detectTapGestures { offset ->
                                            val xf = (offset.x / size.width.toFloat()).coerceIn(0.05f, 0.72f)
                                            val yf = (offset.y / size.height.toFloat()).coerceIn(0.05f, 0.85f)
                                            pendingNoteCoords = xf to yf
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            when {
                                isRenderingPdf -> {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                }
                                pdfBitmap != null -> {
                                    Image(
                                        bitmap = pdfBitmap.asImageBitmap(),
                                        contentDescription = "PDF Page ${safeIndex + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    // Live fallback paper preview before initial write completes
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (currentPage.heading.isNotBlank()) {
                                            Text(
                                                text = currentPage.heading,
                                                style = MaterialTheme.typography.titleLarge,
                                                color = Color(0xFF171C26),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = currentPage.body.ifBlank { "Blank PDF page" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color(0xFF2A303D)
                                        )
                                    }
                                }
                            }

                            // Interactive annotation chips overlay
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val wPx = constraints.maxWidth.toFloat()
                                val hPx = constraints.maxHeight.toFloat()
                                currentPage.annotations.forEach { ann ->
                                    val bgColor = try {
                                        Color(android.graphics.Color.parseColor(ann.colorHex))
                                    } catch (_: Exception) {
                                        MaterialTheme.colorScheme.primary
                                    }
                                    Surface(
                                        color = bgColor.copy(alpha = 0.92f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .offset {
                                                IntOffset(
                                                    (ann.xFraction * wPx).roundToInt(),
                                                    (ann.yFraction * hPx).roundToInt()
                                                )
                                            }
                                            .padding(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = ann.text,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (isSignedIn) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Close,
                                                    contentDescription = "Remove note",
                                                    tint = Color.White,
                                                    modifier = Modifier
                                                        .size(14.dp)
                                                        .clickable { onRemoveAnnotation(ann.id) }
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
        } else {
            // PDF Author & Edit Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onAddPage,
                    label = { Text("Add Page") },
                    leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("pdf_add_page")
                )
                AssistChip(
                    onClick = { pendingNoteCoords = 0.14f to 0.14f },
                    label = { Text("Add Note Stamp") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.StickyNote2, null, Modifier.size(16.dp)) }
                )
                if (pages.size > 1) {
                    AssistChip(
                        onClick = onDeletePage,
                        label = { Text("Delete Page", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }

            if (content.hasNativeBinary) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Imported PDF binary preserved: saving bakes your note stamps onto the original pages and appends any new pages.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = currentPage.heading,
                onValueChange = { onUpdatePageText(it, null) },
                label = { Text("Page ${safeIndex + 1} Heading") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("pdf_heading_input")
            )

            OutlinedTextField(
                value = currentPage.body,
                onValueChange = { onUpdatePageText(null, it) },
                label = { Text("Page ${safeIndex + 1} Content") },
                minLines = 8,
                modifier = Modifier.fillMaxWidth().testTag("pdf_body_input")
            )

            if (currentPage.annotations.isNotEmpty()) {
                Text("Page Note Stamps", style = MaterialTheme.typography.titleSmall)
                currentPage.annotations.forEach { ann ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ann.text, style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { onRemoveAnnotation(ann.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, "Remove stamp", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }

    pendingNoteCoords?.let { (xf, yf) ->
        AlertDialog(
            onDismissRequest = { pendingNoteCoords = null; noteInput = "" },
            title = { Text("Add PDF Note Stamp") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { if (it.length <= 120) noteInput = it },
                        label = { Text("Annotation text") },
                        placeholder = { Text("e.g. Approved • Review Section 2") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("#2347D5", "#C84B31", "#1E7E5C", "#D97706").forEach { hex ->
                            val selected = noteColorHex == hex
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(android.graphics.Color.parseColor(hex)))
                                    .border(
                                        width = if (selected) 2.5.dp else 0.dp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { noteColorHex = hex }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddAnnotation(noteInput, xf, yf, noteColorHex)
                        pendingNoteCoords = null
                        noteInput = ""
                    },
                    enabled = noteInput.isNotBlank()
                ) {
                    Text("Pin Stamp")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingNoteCoords = null; noteInput = "" }) {
                    Text("Cancel")
                }
            }
        )
    }
}
