package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DocumentPayload
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import com.example.ui.theme.NewsreaderFontFamily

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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Theme:", style = MaterialTheme.typography.labelLarge)
                SlideTheme.entries.forEach { theme ->
                    val selected = theme.id == slideTheme.id
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(theme.bgHex))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .clickable { onUpdateSlide(null, null, null, theme.id) }
                    )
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
}
