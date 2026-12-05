package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DocumentPayload
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import com.example.ui.components.DocumentSearchBar
import com.example.ui.components.PptxSlideshowDialog
import com.example.ui.theme.NewsreaderFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PptxWorkspace(
    content: DocumentPayload.PptxContent,
    selectedSlideIndex: Int,
    isEditMode: Boolean,
    onSelectSlide: (Int) -> Unit,
    onUpdateSlide: (title: String?, bulletsText: String?, notes: String?, themeId: String?) -> Unit,
    onAddSlide: () -> Unit,
    onDuplicateSlide: () -> Unit,
    onMoveSlide: (Int) -> Unit,
    onDeleteSlide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val slides = content.slides
    val safeIndex = selectedSlideIndex.coerceIn(0, (slides.size - 1).coerceAtLeast(0))
    val currentSlide = slides.getOrNull(safeIndex) ?: PptxSlide(title = "Slide 1")
    val slideTheme = SlideTheme.fromId(currentSlide.themeId)

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var activeMatchIndex by remember { mutableIntStateOf(0) }
    var showSlideGridSheet by remember { mutableStateOf(false) }
    var showSlideshow by remember { mutableStateOf(false) }

    val thumbRowState = rememberLazyListState()

    val matchingSlideIndices = remember(slides, searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            slides.mapIndexedNotNull { index, slide ->
                val matches = slide.title.contains(trimmed, ignoreCase = true) ||
                    slide.bullets.any { it.contains(trimmed, ignoreCase = true) } ||
                    slide.notes.contains(trimmed, ignoreCase = true)
                if (matches) index else null
            }
        }
    }

    LaunchedEffect(matchingSlideIndices) {
        activeMatchIndex = 0
        val first = matchingSlideIndices.firstOrNull()
        if (first != null && first != safeIndex) {
            onSelectSlide(first)
        }
    }

    LaunchedEffect(safeIndex) {
        if (slides.isNotEmpty()) {
            thumbRowState.animateScrollToItem(safeIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Deck Controls Bar (Slides count, Search, Grid Jump, Present)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Slide ${safeIndex + 1} / ${slides.size}",
                style = MaterialTheme.typography.titleSmall
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { showSearch = !showSearch },
                    modifier = Modifier.testTag("pptx_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search slides",
                        tint = if (showSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = { showSlideGridSheet = true },
                    modifier = Modifier.testTag("pptx_slide_grid_button")
                ) {
                    Icon(Icons.Outlined.GridView, "Slide thumbnail grid")
                }
                FilledTonalButton(
                    onClick = { showSlideshow = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("pptx_present_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Slideshow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Present")
                }
            }
        }

        AnimatedVisibility(visible = showSearch) {
            val activeSlide = matchingSlideIndices.getOrNull(activeMatchIndex)
            DocumentSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                matchCount = matchingSlideIndices.size,
                activeMatchIndex = activeMatchIndex,
                onPreviousMatch = {
                    if (matchingSlideIndices.isNotEmpty()) {
                        activeMatchIndex = if (activeMatchIndex <= 0) {
                            matchingSlideIndices.lastIndex
                        } else {
                            activeMatchIndex - 1
                        }
                        onSelectSlide(matchingSlideIndices[activeMatchIndex])
                    }
                },
                onNextMatch = {
                    if (matchingSlideIndices.isNotEmpty()) {
                        activeMatchIndex = (activeMatchIndex + 1) % matchingSlideIndices.size
                        onSelectSlide(matchingSlideIndices[activeMatchIndex])
                    }
                },
                onClose = {
                    showSearch = false
                    searchQuery = ""
                },
                placeholder = "Search slides & notes…",
                matchLabel = if (matchingSlideIndices.isEmpty() || activeSlide == null) {
                    null
                } else {
                    "Match ${activeMatchIndex + 1} of ${matchingSlideIndices.size} • Slide ${activeSlide + 1}"
                }
            )
        }
        // 16:9 Live Slide Canvas
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(slideTheme.bgHex)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .background(Color(slideTheme.accentHex), RoundedCornerShape(2.dp))
                    )
                    Text(
                        text = currentSlide.title.ifBlank { "Untitled Slide" },
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = NewsreaderFontFamily
                        ),
                        color = Color(slideTheme.textHex),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        currentSlide.bullets.filter { it.isNotBlank() }.take(5).forEach { bullet ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "•",
                                    color = Color(slideTheme.accentHex),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = bullet,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(slideTheme.textHex).copy(alpha = 0.9f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = slideTheme.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(slideTheme.textHex).copy(alpha = 0.55f)
                    )
                    Text(
                        text = "${safeIndex + 1} / ${slides.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(slideTheme.accentHex)
                    )
                }
            }
        }

        // Slide Thumbnail Strip & Navigation
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Slides (${slides.size})",
                style = MaterialTheme.typography.titleSmall
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onSelectSlide(safeIndex - 1) },
                    enabled = safeIndex > 0
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Previous slide")
                }
                IconButton(
                    onClick = { onSelectSlide(safeIndex + 1) },
                    enabled = safeIndex < slides.lastIndex
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Next slide")
                }
            }
        }

        LazyRow(
            state = thumbRowState,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(slides) { index, slide ->
                val active = index == safeIndex
                val t = SlideTheme.fromId(slide.themeId)
                Surface(
                    modifier = Modifier
                        .width(126.dp)
                        .height(74.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectSlide(index) }
                        .testTag("slide_thumb_$index"),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(t.bgHex),
                    border = BorderStroke(
                        width = if (active) 2.5.dp else 1.dp,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = slide.title.ifBlank { "Slide ${index + 1}" },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(t.textHex),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "#${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(t.accentHex)
                        )
                    }
                }
            }
        }

        if (isEditMode) {
            // Slide Actions Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onAddSlide,
                    label = { Text("Add Slide") },
                    leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("pptx_add_slide")
                )
                AssistChip(
                    onClick = onDuplicateSlide,
                    label = { Text("Duplicate") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { onMoveSlide(-1) },
                    enabled = safeIndex > 0,
                    label = { Text("Move Left") }
                )
                AssistChip(
                    onClick = { onMoveSlide(1) },
                    enabled = safeIndex < slides.lastIndex,
                    label = { Text("Move Right") }
                )
                if (slides.size > 1) {
                    AssistChip(
                        onClick = onDeleteSlide,
                        label = { Text("Delete", color = MaterialTheme.colorScheme.error) },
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

            // Slide Theme Swatches
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Theme:", style = MaterialTheme.typography.labelLarge)
                SlideTheme.entries.forEach { theme ->
                    val isThemeSelected = theme.id == slideTheme.id
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.RadioButton) {
                                onUpdateSlide(null, null, null, theme.id)
                            }
                            .semantics {
                                contentDescription = "${theme.label} slide theme"
                                selected = isThemeSelected
                            }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(theme.bgHex))
                                .border(
                                    width = if (isThemeSelected) 3.dp else 1.dp,
                                    color = if (isThemeSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                        )
                    }
                }
            }

            OutlinedTextField(
                value = currentSlide.title,
                onValueChange = { onUpdateSlide(it, null, null, null) },
                label = { Text("Slide Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("pptx_slide_title_input")
            )

            OutlinedTextField(
                value = currentSlide.bullets.joinToString("\n"),
                onValueChange = { onUpdateSlide(null, it, null, null) },
                label = { Text("Bullet Points (one per line)") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("pptx_slide_bullets_input")
            )

            OutlinedTextField(
                value = currentSlide.notes,
                onValueChange = { onUpdateSlide(null, null, it, null) },
                label = { Text("Speaker Notes") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        } else if (currentSlide.notes.isNotBlank()) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Speaker Notes",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = currentSlide.notes,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }

    if (showSlideGridSheet) {
        ModalBottomSheet(onDismissRequest = { showSlideGridSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Jump to Slide (${slides.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    itemsIndexed(slides) { index, slide ->
                        val active = index == safeIndex
                        val t = SlideTheme.fromId(slide.themeId)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(t.bgHex),
                            border = BorderStroke(
                                width = if (active) 2.5.dp else 1.dp,
                                color = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 10f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showSlideGridSheet = false
                                    onSelectSlide(index)
                                }
                                .testTag("pptx_grid_slide_$index")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = slide.title.ifBlank { "Slide ${index + 1}" },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color(t.textHex),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val firstBullet = slide.bullets.firstOrNull { it.isNotBlank() }
                                    if (!firstBullet.isNullOrBlank()) {
                                        Text(
                                            text = "• $firstBullet",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(t.textHex).copy(alpha = 0.78f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = "#${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(t.accentHex),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showSlideshow) {
        PptxSlideshowDialog(
            slides = slides,
            initialSlideIndex = safeIndex,
            onExit = { currentSlideIdx ->
                showSlideshow = false
                onSelectSlide(currentSlideIdx)
            }
        )
    }
}
