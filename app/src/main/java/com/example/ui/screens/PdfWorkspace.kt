package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.DocumentPayload
import com.example.model.PdfPageData
import com.example.ui.components.DocumentSearchBar
import com.example.ui.theme.DocxCobalt
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkSlate
import com.example.ui.theme.PdfTerracotta
import com.example.ui.theme.PptxSaffron
import com.example.ui.theme.TxtSage
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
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
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var pendingNoteCoords by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var noteInput by remember { mutableStateOf("") }
    var noteColorHex by remember { mutableStateOf("#2347D5") }

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIndex by remember { mutableIntStateOf(0) }
    var showPageGridSheet by remember { mutableStateOf(false) }

    val matchingPageIndices = remember(pages, searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            pages.mapIndexedNotNull { index, page ->
                val matches = page.heading.contains(trimmed, ignoreCase = true) ||
                    page.body.contains(trimmed, ignoreCase = true) ||
                    page.annotations.any { it.text.contains(trimmed, ignoreCase = true) }
                if (matches) index else null
            }
        }
    }

    LaunchedEffect(matchingPageIndices) {
        activeMatchIndex = 0
        val first = matchingPageIndices.firstOrNull()
        if (first != null && first != safeIndex) {
            onSelectPage(first)
        }
    }

    LaunchedEffect(safeIndex) {
        zoomLevel = 1f
        panOffset = Offset.Zero
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Page Navigation, Thumbnail Jump, Search & Zoom Bar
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
                    text = "${safeIndex + 1} / ${pages.size}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showPageGridSheet = true }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
                IconButton(
                    onClick = { onSelectPage(safeIndex + 1) },
                    enabled = safeIndex < pages.lastIndex
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next page")
                }
                IconButton(
                    onClick = { showPageGridSheet = true },
                    modifier = Modifier.testTag("pdf_page_grid_button")
                ) {
                    Icon(Icons.Outlined.GridView, "Page grid jump")
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { showSearch = !showSearch },
                    modifier = Modifier.testTag("pdf_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search inside PDF",
                        tint = if (showSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = {
                        val nextZoom = (zoomLevel - 0.25f).coerceAtLeast(1f)
                        zoomLevel = nextZoom
                        if (nextZoom <= 1.01f) panOffset = Offset.Zero
                    },
                    enabled = zoomLevel > 1f
                ) {
                    Icon(Icons.Outlined.ZoomOut, "Zoom out")
                }
                Text(
                    text = "${(zoomLevel * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(enabled = zoomLevel > 1.01f) {
                            zoomLevel = 1f
                            panOffset = Offset.Zero
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                )
                IconButton(
                    onClick = { zoomLevel = (zoomLevel + 0.25f).coerceAtMost(3f) },
                    enabled = zoomLevel < 3f
                ) {
                    Icon(Icons.Outlined.ZoomIn, "Zoom in")
                }
            }
        }

        AnimatedVisibility(visible = showSearch) {
            val activePage = matchingPageIndices.getOrNull(activeMatchIndex)
            DocumentSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                matchCount = matchingPageIndices.size,
                activeMatchIndex = activeMatchIndex,
                onPreviousMatch = {
                    if (matchingPageIndices.isNotEmpty()) {
                        activeMatchIndex = if (activeMatchIndex <= 0) {
                            matchingPageIndices.lastIndex
                        } else {
                            activeMatchIndex - 1
                        }
                        onSelectPage(matchingPageIndices[activeMatchIndex])
                    }
                },
                onNextMatch = {
                    if (matchingPageIndices.isNotEmpty()) {
                        activeMatchIndex = (activeMatchIndex + 1) % matchingPageIndices.size
                        onSelectPage(matchingPageIndices[activeMatchIndex])
                    }
                },
                onClose = {
                    showSearch = false
                    searchQuery = ""
                },
                placeholder = "Search PDF text & stamps…",
                matchLabel = if (matchingPageIndices.isEmpty() || activePage == null) {
                    null
                } else {
                    "Match ${activeMatchIndex + 1} of ${matchingPageIndices.size} • Page ${activePage + 1}"
                }
            )
        }

        if (!isEditMode) {
            // Rendered PDF Page Surface + Pinch-to-Zoom + Tap-to-Annotate
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSignedIn) {
                        "Pinch to zoom • Tap page to pin a stamp"
                    } else {
                        "Pinch or double-tap to zoom • Sign in to edit"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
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

            val density = LocalDensity.current
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f / 1.414f)
                    .clip(RoundedCornerShape(14.dp))
                    .clipToBounds()
            ) {
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(safeIndex, widthPx, heightPx) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val nextZoom = (zoomLevel * zoomChange).coerceIn(1f, 3f)
                                        val maxPanX = (widthPx * (nextZoom - 1f)) / 2f
                                        val maxPanY = (heightPx * (nextZoom - 1f)) / 2f
                                        zoomLevel = nextZoom
                                        panOffset = if (nextZoom <= 1.01f) {
                                            Offset.Zero
                                        } else {
                                            Offset(
                                                x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                                y = (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                                            )
                                        }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    } else if (pressedCount == 1 && zoomLevel > 1.01f) {
                                        val panChange = event.calculatePan()
                                        if (panChange != Offset.Zero) {
                                            val maxPanX = (widthPx * (zoomLevel - 1f)) / 2f
                                            val maxPanY = (heightPx * (zoomLevel - 1f)) / 2f
                                            panOffset = Offset(
                                                x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                                y = (panOffset.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                                            )
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                ) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoomLevel
                                scaleY = zoomLevel
                                translationX = panOffset.x
                                translationY = panOffset.y
                            }
                            .pointerInput(safeIndex, isSignedIn) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomLevel > 1.05f) {
                                            zoomLevel = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            zoomLevel = 2f
                                            panOffset = Offset.Zero
                                        }
                                    },
                                    onTap = { offset ->
                                        if (isSignedIn) {
                                            val xf = (offset.x / size.width.toFloat()).coerceIn(0.05f, 0.72f)
                                            val yf = (offset.y / size.height.toFloat()).coerceIn(0.05f, 0.85f)
                                            pendingNoteCoords = xf to yf
                                        }
                                    }
                                )
                            }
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
                                                color = InkSlate,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = currentPage.body.ifBlank { "Blank PDF page" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = InkMuted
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
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clickable(
                                                            role = Role.Button,
                                                            onClickLabel = "Remove note ${ann.text}"
                                                        ) { onRemoveAnnotation(ann.id) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Close,
                                                        contentDescription = "Remove note ${ann.text}",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(16.dp)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple("#2347D5", DocxCobalt, "Cobalt stamp color"),
                            Triple("#C84B31", PdfTerracotta, "Terracotta stamp color"),
                            Triple("#1E7E5C", TxtSage, "Sage stamp color"),
                            Triple("#D97706", PptxSaffron, "Saffron stamp color")
                        ).forEach { (hex, swatchColor, label) ->
                            val selected = noteColorHex == hex
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .semantics { contentDescription = label }
                                    .clickable(role = Role.RadioButton) { noteColorHex = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(swatchColor)
                                        .border(
                                            width = if (selected) 2.5.dp else 0.dp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                )
                            }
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

    if (showPageGridSheet) {
        ModalBottomSheet(onDismissRequest = { showPageGridSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Jump to Page (${pages.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 138.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    itemsIndexed(pages) { index, page ->
                        val isActive = index == safeIndex
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(
                                width = if (isActive) 2.5.dp else 1.dp,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showPageGridSheet = false
                                    onSelectPage(index)
                                }
                                .testTag("pdf_grid_page_$index")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Page ${index + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = page.heading.ifBlank { "Untitled page" },
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = page.body.ifBlank { "No extracted text" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (page.annotations.isNotEmpty()) {
                                    Text(
                                        text = "${page.annotations.size} stamp(s)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
