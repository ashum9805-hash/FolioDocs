package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.SpeakerNotes
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.PptxSlide
import com.example.model.SlideTheme
import com.example.ui.theme.DeskCharcoal
import com.example.ui.theme.NewsreaderFontFamily
import com.example.ui.theme.ParchmentMuted
import com.example.ui.theme.ParchmentText
import kotlinx.coroutines.launch

@Composable
fun PptxSlideshowDialog(
    slides: List<PptxSlide>,
    initialSlideIndex: Int,
    onExit: (currentSlideIndex: Int) -> Unit
) {
    if (slides.isEmpty()) return

    val safeInitial = initialSlideIndex.coerceIn(0, slides.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial) { slides.size }
    val scope = rememberCoroutineScope()
    var showSpeakerNotes by remember { mutableStateOf(false) }

    val handleExit = { onExit(pagerState.currentPage) }

    Dialog(
        onDismissRequest = handleExit,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = handleExit)

        Surface(
            color = DeskCharcoal,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Presenter Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Slideshow • ${pagerState.currentPage + 1} / ${slides.size}",
                            style = MaterialTheme.typography.titleSmall,
                            color = ParchmentText,
                            fontWeight = FontWeight.SemiBold
                        )
                        val activeTheme = SlideTheme.fromId(slides[pagerState.currentPage].themeId)
                        Text(
                            text = "Swipe or tap arrows to advance • ${activeTheme.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ParchmentMuted
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { showSpeakerNotes = !showSpeakerNotes },
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = if (showSpeakerNotes) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    ParchmentText
                                }
                            ),
                            modifier = Modifier.testTag("slideshow_notes_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.SpeakerNotes,
                                contentDescription = if (showSpeakerNotes) "Hide speaker notes" else "Show speaker notes"
                            )
                        }
                        IconButton(
                            onClick = handleExit,
                            colors = IconButtonDefaults.iconButtonColors(contentColor = ParchmentText),
                            modifier = Modifier.testTag("slideshow_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Exit slideshow"
                            )
                        }
                    }
                }

                // Centered Pager Stage
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth()
                    ) { page ->
                        val slide = slides[page]
                        val theme = SlideTheme.fromId(slide.themeId)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(theme.bgHex)),
                            border = BorderStroke(1.dp, Color(theme.accentHex).copy(alpha = 0.35f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(48.dp)
                                            .height(4.dp)
                                            .background(Color(theme.accentHex), RoundedCornerShape(2.dp))
                                    )
                                    Text(
                                        text = slide.title.ifBlank { "Slide ${page + 1}" },
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontFamily = NewsreaderFontFamily
                                        ),
                                        color = Color(theme.textHex),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        slide.bullets.filter { it.isNotBlank() }.forEach { bullet ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Text(
                                                    text = "•",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = Color(theme.accentHex),
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = bullet,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = Color(theme.textHex).copy(alpha = 0.92f)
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
                                        text = theme.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(theme.textHex).copy(alpha = 0.55f)
                                    )
                                    Text(
                                        text = "${page + 1} / ${slides.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(theme.accentHex),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Expandable Speaker Notes Drawer
                AnimatedVisibility(visible = showSpeakerNotes) {
                    val notes = slides[pagerState.currentPage].notes
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(14.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Speaker Notes",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = notes.ifBlank { "No speaker notes for this slide." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (notes.isBlank()) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                // Bottom Progress & Prev/Next Controls
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(
                        progress = { (pagerState.currentPage + 1f) / slides.size.toFloat() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                                }
                            },
                            enabled = pagerState.currentPage > 0,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("slideshow_prev_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Previous slide")
                        }

                        Text(
                            text = slides[pagerState.currentPage].title.ifBlank { "Slide ${pagerState.currentPage + 1}" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = ParchmentText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                        )

                        FilledTonalIconButton(
                            onClick = {
                                scope.launch {
                                    pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(slides.lastIndex))
                                }
                            },
                            enabled = pagerState.currentPage < slides.lastIndex,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("slideshow_next_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = "Next slide")
                        }
                    }
                }
            }
        }
    }
}
