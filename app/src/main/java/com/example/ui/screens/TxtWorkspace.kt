package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DocumentPayload
import com.example.ui.components.DocumentSearchBar
import com.example.ui.components.buildHighlightedAnnotatedString
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PlusJakartaFontFamily
import kotlin.math.roundToInt

@Composable
fun TxtWorkspace(
    content: DocumentPayload.TxtContent,
    isEditMode: Boolean,
    onTextChanged: (String) -> Unit,
    onReplaceAll: (String, String) -> Int,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var useMonospace by remember { mutableStateOf(false) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var replaceFeedback by remember { mutableStateOf<String?>(null) }
    var activeMatchIndex by remember { mutableIntStateOf(0) }

    val readerScrollState = rememberScrollState()

    val matchOffsets = remember(content.text, findQuery) {
        val trimmed = findQuery.trim()
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            buildList {
                var idx = 0
                while (idx < content.text.length) {
                    val found = content.text.indexOf(trimmed, startIndex = idx, ignoreCase = true)
                    if (found < 0) break
                    add(found)
                    idx = found + trimmed.length.coerceAtLeast(1)
                }
            }
        }
    }

    LaunchedEffect(matchOffsets.size) {
        activeMatchIndex = 0
    }

    LaunchedEffect(activeMatchIndex, matchOffsets, isEditMode) {
        if (!isEditMode && matchOffsets.isNotEmpty() && content.text.isNotEmpty()) {
            val offset = matchOffsets[activeMatchIndex.coerceIn(0, matchOffsets.lastIndex)]
            val fraction = (offset.toFloat() / content.text.length.toFloat()).coerceIn(0f, 1f)
            val targetScroll = (readerScrollState.maxValue * fraction).roundToInt()
            readerScrollState.animateScrollTo(targetScroll)
        }
    }

    val wordCount = remember(content.text) {
        if (content.text.isBlank()) 0 else content.text.trim().split(Regex("\\s+")).size
    }
    val lineCount = remember(content.text) {
        if (content.text.isEmpty()) 1 else content.text.lines().size
    }

    val textStyle = TextStyle(
        fontFamily = if (useMonospace) JetBrainsMonoFontFamily else PlusJakartaFontFamily,
        fontSize = if (useMonospace) 14.sp else 16.sp,
        lineHeight = if (useMonospace) 22.sp else 25.sp,
        color = MaterialTheme.colorScheme.onSurface
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$wordCount words • $lineCount lines • ${content.text.length} chars",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = useMonospace,
                    onClick = { useMonospace = !useMonospace },
                    label = { Text("Mono") },
                    leadingIcon = { Icon(Icons.Outlined.Code, contentDescription = null) }
                )
                FilterChip(
                    selected = showFindReplace,
                    onClick = { showFindReplace = !showFindReplace },
                    label = { Text(if (isEditMode) "Find / Replace" else "Find") },
                    leadingIcon = {
                        Icon(
                            if (isEditMode) Icons.Outlined.FindReplace else Icons.Outlined.Search,
                            contentDescription = null
                        )
                    },
                    modifier = Modifier.testTag("txt_find_chip")
                )
            }
        }

        AnimatedVisibility(visible = showFindReplace && !isEditMode) {
            DocumentSearchBar(
                query = findQuery,
                onQueryChange = { findQuery = it },
                matchCount = matchOffsets.size,
                activeMatchIndex = activeMatchIndex,
                onPreviousMatch = {
                    if (matchOffsets.isNotEmpty()) {
                        activeMatchIndex = if (activeMatchIndex <= 0) matchOffsets.lastIndex else activeMatchIndex - 1
                    }
                },
                onNextMatch = {
                    if (matchOffsets.isNotEmpty()) {
                        activeMatchIndex = (activeMatchIndex + 1) % matchOffsets.size
                    }
                },
                onClose = {
                    showFindReplace = false
                    findQuery = ""
                },
                placeholder = "Search text…"
            )
        }

        AnimatedVisibility(visible = isEditMode && showFindReplace) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { findQuery = it; replaceFeedback = null },
                            label = { Text("Find") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceQuery,
                            onValueChange = { replaceQuery = it; replaceFeedback = null },
                            label = { Text("Replace") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val liveStatus = replaceFeedback ?: if (findQuery.isNotBlank()) {
                            if (matchOffsets.isEmpty()) "No matches" else "${matchOffsets.size} match(es)"
                        } else {
                            ""
                        }
                        Text(
                            text = liveStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Button(
                            onClick = {
                                val count = onReplaceAll(findQuery, replaceQuery)
                                val msg = if (count > 0) "Replaced $count occurrence(s)" else "No matches found"
                                replaceFeedback = msg
                                onMessage(msg)
                            },
                            enabled = findQuery.isNotEmpty()
                        ) {
                            Text("Replace All")
                        }
                    }
                }
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(if (isEditMode) rememberScrollState() else readerScrollState)
                    .padding(18.dp)
            ) {
                if (isEditMode) {
                    BasicTextField(
                        value = content.text,
                        onValueChange = onTextChanged,
                        textStyle = textStyle,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("txt_editor_field"),
                        decorationBox = { inner ->
                            if (content.text.isEmpty()) {
                                Text(
                                    text = "Start writing plain text…",
                                    style = textStyle.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                )
                            }
                            inner()
                        }
                    )
                } else {
                    val displayString = if (content.text.isBlank()) {
                        "(Empty text document)"
                    } else {
                        content.text
                    }
                    Text(
                        text = buildHighlightedAnnotatedString(
                            text = displayString,
                            query = if (showFindReplace && content.text.isNotBlank()) findQuery else "",
                            highlightBackground = MaterialTheme.colorScheme.primaryContainer,
                            highlightText = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        style = textStyle,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}
