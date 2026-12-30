package com.lectures.features.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.components.onEscapeKey
import java.util.Locale

@Composable
internal fun NotesQuickSwitcherDialog(
    notes: List<LectureNote>,
    foldersById: Map<String, NoteFolder>,
    onDismiss: () -> Unit,
    onSelectNote: (LectureNote) -> Unit
) {
    val ext = LocalExtendedColors.current
    var query by remember { mutableStateOf("") }
    var activeIndex by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val matches = remember(query, notes, foldersById) {
        val q = query.trim().lowercase(Locale.ROOT)
        val filtered = if (q.isEmpty()) {
            notes.sortedByDescending { it.updatedAt }
        } else {
            notes.filter { note ->
                val course = note.naturalKey.substringBefore("|").lowercase(Locale.ROOT)
                val title = note.title.orEmpty().lowercase(Locale.ROOT)
                val folderPath = NoteFolderTreeHelper.folderPathString(
                    NoteFolderTreeHelper.effectiveFolderId(note, foldersById),
                    foldersById
                ).lowercase(Locale.ROOT)
                title.contains(q) || course.contains(q) || folderPath.contains(q)
            }.sortedByDescending { it.updatedAt }
        }
        filtered.take(20)
    }

    LaunchedEffect(matches.size) {
        if (activeIndex >= matches.size) activeIndex = (matches.size - 1).coerceAtLeast(0)
    }
    LaunchedEffect(activeIndex, matches.size) {
        if (matches.isNotEmpty()) {
            listState.animateScrollToItem(activeIndex.coerceIn(0, matches.lastIndex))
        }
    }
    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ext.surfaceCard,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, ext.borderSubtle),
            modifier = Modifier
                .widthIn(min = 340.dp, max = 560.dp)
                .fillMaxWidth(0.92f)
                .onEscapeKey(onDismiss)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionDown -> {
                                if (matches.isNotEmpty()) {
                                    activeIndex = (activeIndex + 1).coerceAtMost(matches.lastIndex)
                                }
                                true
                            }
                            Key.DirectionUp -> {
                                if (matches.isNotEmpty()) {
                                    activeIndex = (activeIndex - 1).coerceAtLeast(0)
                                }
                                true
                            }
                            Key.Enter -> {
                                matches.getOrNull(activeIndex)?.let {
                                    onSelectNote(it)
                                    true
                                } ?: false
                            }
                            else -> false
                        }
                    } else false
                }
                .testTag("notes_quick_switcher_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .padding(start = 14.dp, end = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Jump to note by title, course, or folder…",
                                fontSize = 13.5.sp,
                                color = ext.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                activeIndex = 0
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("quick_switcher_input")
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp).desktopHandCursor()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close quick switcher",
                            tint = ext.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HorizontalDivider(color = ext.borderSubtle)
                if (matches.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No matching notes",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                    ) {
                        itemsIndexed(matches, key = { _, note -> note.naturalKey }) { index, note ->
                            val isActive = index == activeIndex
                            val course = note.naturalKey.substringBefore("|").ifBlank { "General" }
                            val folderPath = NoteFolderTreeHelper.folderPathString(
                                NoteFolderTreeHelper.effectiveFolderId(note, foldersById),
                                foldersById
                            )
                            val subtitle = if (folderPath.isNotBlank()) "$course · $folderPath" else course
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                        else Color.Transparent
                                    )
                                    .clickable { onSelectNote(note) }
                                    .desktopHoverable(enabled = !isActive)
                                    .desktopHandCursor()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = if (isActive) MaterialTheme.colorScheme.primary else ext.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = note.title?.takeIf { it.isNotBlank() } ?: "Untitled Note",
                                        fontSize = 13.5.sp,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = subtitle,
                                        fontSize = 11.5.sp,
                                        color = ext.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = ext.borderSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "↑/↓ Navigate · Enter Open · Esc Close",
                        fontSize = 11.sp,
                        color = ext.textMuted
                    )
                    Text(
                        text = "${matches.size} shown",
                        fontSize = 11.sp,
                        color = ext.textMuted
                    )
                }
            }
        }
    }
}

@Composable
internal fun NotesShortcutsDialog(
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val workspaceShortcuts = remember {
        listOf(
            "Ctrl + O" to "Open Quick Switcher (Ctrl + K alias in browser)",
            "Ctrl + N" to "Create new note",
            "Ctrl + Shift + N" to "Create new folder",
            "Ctrl + F" to "Focus search bar",
            "Ctrl + E" to "Edit active note / toggle Preview",
            "Ctrl + Shift + M" to "Move active or selected notes to folder",
            "Ctrl + 1–6 / Ctrl + ," to "Switch tabs / open Settings",
            "↑ / ↓" to "Select previous / next note (when search unfocused)",
            "Enter" to "Edit active note (when search unfocused)",
            "Delete" to "Delete active note (when search unfocused)",
            "Ctrl + /" to "Show keyboard shortcuts / guide",
            "Esc" to "Close dialog, clear selection, or clear search"
        )
    }
    val editorShortcuts = remember {
        listOf(
            "Ctrl + S" to "Save note",
            "Ctrl + E" to "Toggle Write / Split ↔ Preview",
            "Ctrl + L" to "Toggle checkbox / task item",
            "Ctrl + K" to "Insert [[Wiki link]]",
            "Ctrl + B / Ctrl + I" to "Bold / Italic",
            "Ctrl + ` / Ctrl + Shift + K" to "Inline code",
            "Ctrl + Shift + H" to "Highlight ==text==",
            "Ctrl + Shift + S" to "Strikethrough ~~text~~",
            "Tab / Shift + Tab" to "Indent / Outdent line(s)",
            "Ctrl + D" to "Delete current line(s)",
            "Ctrl + Z / Ctrl + Y" to "Undo / Redo"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(min = 360.dp, max = 520.dp)
            .onEscapeKey(onDismiss)
            .testTag("notes_shortcuts_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Outlined.Keyboard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(text = "Keyboard Shortcuts", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "WORKSPACE",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 0.6.sp
                )
                workspaceShortcuts.forEach { (keys, description) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = description,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ext.surfaceElevated,
                            border = BorderStroke(1.dp, ext.borderSubtle)
                        ) {
                            Text(
                                text = keys,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = ext.borderSubtle)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "EDITOR",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 0.6.sp
                )
                editorShortcuts.forEach { (keys, description) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = description,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ext.surfaceElevated,
                            border = BorderStroke(1.dp, ext.borderSubtle)
                        ) {
                            Text(
                                text = keys,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
