package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FindReplace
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
import androidx.compose.runtime.getValue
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
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PlusJakartaFontFamily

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
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = useMonospace,
                    onClick = { useMonospace = !useMonospace },
                    label = { Text("Mono") },
                    leadingIcon = { Icon(Icons.Outlined.Code, contentDescription = null) }
                )
                if (isEditMode) {
                    FilterChip(
                        selected = showFindReplace,
                        onClick = { showFindReplace = !showFindReplace },
                        label = { Text("Find") },
                        leadingIcon = { Icon(Icons.Outlined.FindReplace, contentDescription = null) }
                    )
                }
            }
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
                        Text(
                            text = replaceFeedback.orEmpty(),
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
                    .verticalScroll(rememberScrollState())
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
                    Text(
                        text = content.text.ifBlank { "(Empty text document)" },
                        style = textStyle,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}
