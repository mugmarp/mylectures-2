package com.lectures.features.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.core.storage.AttachmentStore
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.ui.LocalAppTheme
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.DesktopTooltip
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val DESKTOP_NOTE_TAGS = listOf(
    "Lecture",
    "Tutorial",
    "Lab",
    "Assignment",
    "Exam Prep",
    "Summary",
    "Reference"
)

/**
 * Clean flat in-place Obsidian-style desktop editor rendered inside an active workspace tab.
 * Never replaces the sidebar/tabs/inspector shell and never renders on mobile.
 */
@Composable
internal fun NotesDesktopInlineEditor(
    note: LectureNote,
    editorMode: DesktopEditorMode,
    allNotes: List<LectureNote>,
    availableCourses: List<CourseOption>,
    foldersById: Map<String, NoteFolder>,
    onSaveUpdate: suspend (
        naturalKey: String,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?,
        folderId: String?
    ) -> String?,
    onFlushUpdate: (
        naturalKey: String,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?,
        folderId: String?
    ) -> Unit,
    onNoteRekeyed: (oldKey: String, newKey: String) -> Unit = { _, _ -> },
    onToggleChecklist: (LectureNote, Int) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onRequestMoveFolder: () -> Unit,
    onOpenFlashcards: () -> Unit,
    onStatusChanged: (autoSaveStatus: NoteAutoSaveStatus, sizeStatus: NoteSizeStatus, isDirty: Boolean, words: Int, chars: Int) -> Unit,
    onModeChanged: (DesktopEditorMode) -> Unit,
    onEditorFocusedChanged: (Boolean) -> Unit = {},
    writeScrollState: ScrollState = rememberScrollState(),
    previewScrollState: ScrollState = rememberScrollState(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val isDark = LocalAppTheme.current.isDark
    val primaryColor = MaterialTheme.colorScheme.primary
    val coroutineScope = rememberCoroutineScope()
    val bodyFocusRequester = remember { FocusRequester() }

    val noteKey = note.naturalKey
    val courseCode = remember(noteKey) {
        noteKey.split("|").firstOrNull()?.ifBlank { "GEN101" } ?: "GEN101"
    }

    var title by remember(noteKey) { mutableStateOf(note.title.orEmpty()) }
    var contentField by remember(noteKey) { mutableStateOf(TextFieldValue(note.content)) }
    var tag by remember(noteKey) { mutableStateOf(note.tag?.ifBlank { "Lecture" } ?: "Lecture") }
    var selectedCourse by remember(noteKey) { mutableStateOf(courseCode) }
    var alarmMinutes by remember(noteKey) { mutableStateOf(note.alarmMinutes) }

    // Sync external updates (e.g., checklist toggled from right Inspector) when editor is clean
    var isDirty by remember(noteKey) { mutableStateOf(false) }
    var autoSaveStatus by remember(noteKey) { mutableStateOf(NoteAutoSaveStatus.CLEAN) }
    LaunchedEffect(note.content, note.title, note.tag, note.alarmMinutes) {
        if (!isDirty && note.content != contentField.text) {
            contentField = contentField.copy(text = note.content)
        }
        if (!isDirty && note.title.orEmpty() != title) {
            title = note.title.orEmpty()
        }
        if (!isDirty && !note.tag.isNullOrBlank() && note.tag != tag) {
            tag = note.tag
        }
        if (!isDirty && note.alarmMinutes != alarmMinutes) {
            alarmMinutes = note.alarmMinutes
        }
    }

    // Cursor-aware 100-step Undo / Redo stacks
    val undoStack = remember(noteKey) { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember(noteKey) { mutableStateListOf<TextFieldValue>() }
    var lastCommittedSnapshotAt by remember(noteKey) { mutableStateOf(0L) }

    val pushUndoSnapshot: (TextFieldValue, Boolean) -> Unit = { prev, force ->
        val now = System.currentTimeMillis()
        if (force || undoStack.isEmpty() || now - lastCommittedSnapshotAt > 650L) {
            if (undoStack.lastOrNull()?.text != prev.text) {
                undoStack.add(prev)
                if (undoStack.size > 100) undoStack.removeAt(0)
                lastCommittedSnapshotAt = now
            }
        }
    }

    val performUndo: () -> Unit = {
        if (undoStack.isNotEmpty()) {
            redoStack.add(contentField)
            if (redoStack.size > 100) redoStack.removeAt(0)
            contentField = undoStack.removeAt(undoStack.lastIndex)
            isDirty = true
            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
        }
    }

    val performRedo: () -> Unit = {
        if (redoStack.isNotEmpty()) {
            undoStack.add(contentField)
            if (undoStack.size > 100) undoStack.removeAt(0)
            contentField = redoStack.removeAt(redoStack.lastIndex)
            isDirty = true
            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
        }
    }

    val commitContentEdit: (TextFieldValue) -> Unit = { rawNext ->
        val prev = contentField
        val continued = continueMarkdownListOnNewline(prev.text, rawNext)
        if (continued.text != prev.text) {
            val delta = continued.text.length - prev.text.length
            val insertedPos = (rawNext.selection.start - 1).coerceIn(0, continued.text.lastIndex.coerceAtLeast(0))
            val insertedChar = continued.text.getOrNull(insertedPos)
            val isBoundary = delta < 0 || kotlin.math.abs(delta) > 1 || insertedChar == ' ' || insertedChar == '\n'
            pushUndoSnapshot(prev, isBoundary)
            redoStack.clear()
            isDirty = true
            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
        }
        contentField = continued
    }

    val wrapSelection: (String, String, String) -> Unit = { prefix, suffix, placeholder ->
        val prev = contentField
        pushUndoSnapshot(prev, true)
        redoStack.clear()
        val text = prev.text
        val start = prev.selection.min.coerceIn(0, text.length)
        val end = prev.selection.max.coerceIn(start, text.length)
        val selected = text.substring(start, end).ifEmpty { placeholder }
        val nextText = text.substring(0, start) + prefix + selected + suffix + text.substring(end)
        val selStart = start + prefix.length
        val selEnd = selStart + selected.length
        contentField = TextFieldValue(nextText, TextRange(selStart, selEnd))
        isDirty = true
        autoSaveStatus = NoteAutoSaveStatus.UNSAVED
    }

    val insertLinePrefix: (String) -> Unit = { prefix ->
        val prev = contentField
        pushUndoSnapshot(prev, true)
        redoStack.clear()
        val text = prev.text
        val cursor = prev.selection.start.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0))
            .let { if (cursor == 0 || it == -1) 0 else it + 1 }
        val nextText = text.substring(0, lineStart) + prefix + text.substring(lineStart)
        contentField = TextFieldValue(nextText, TextRange(cursor + prefix.length))
        isDirty = true
        autoSaveStatus = NoteAutoSaveStatus.UNSAVED
    }

    val applyLineEdit: (MarkdownUtils.TextEditResult) -> Unit = { res ->
        val prev = contentField
        if (res.text != prev.text) {
            pushUndoSnapshot(prev, true)
            redoStack.clear()
            contentField = TextFieldValue(res.text, TextRange(res.selectionStart, res.selectionEnd))
            isDirty = true
            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
        }
    }

    // Track actual BasicTextField focus so keyboard shortcuts work when unfocused or in Preview
    var titleFocused by remember(noteKey) { mutableStateOf(false) }
    var bodyFocused by remember(noteKey) { mutableStateOf(false) }
    val latestOnFocusChanged by rememberUpdatedState(onEditorFocusedChanged)
    LaunchedEffect(titleFocused, bodyFocused, editorMode) {
        val activeFocus = editorMode != DesktopEditorMode.PREVIEW && (titleFocused || bodyFocused)
        latestOnFocusChanged(activeFocus)
    }
    DisposableEffect(noteKey) {
        onDispose { latestOnFocusChanged(false) }
    }

    // Find & Replace bar
    var showFindBar by remember(noteKey) { mutableStateOf(false) }
    var findQuery by remember(noteKey) { mutableStateOf("") }
    var replaceText by remember(noteKey) { mutableStateOf("") }
    var showReplace by remember(noteKey) { mutableStateOf(false) }
    var matchCase by remember(noteKey) { mutableStateOf(false) }
    var activeMatchIdx by remember(noteKey) { mutableIntStateOf(0) }
    val matchOffsets = remember(contentField.text, findQuery, matchCase) {
        findAllQueryOffsets(contentField.text, findQuery, matchCase = matchCase)
    }
    LaunchedEffect(matchOffsets.size) {
        activeMatchIdx = if (matchOffsets.isEmpty()) 0 else activeMatchIdx.coerceIn(0, matchOffsets.lastIndex)
    }

    // Auto-save debounce
    val latestOnSaveUpdate by rememberUpdatedState(onSaveUpdate)
    val latestOnFlushUpdate by rememberUpdatedState(onFlushUpdate)
    val latestOnNoteRekeyed by rememberUpdatedState(onNoteRekeyed)
    val latestTitle by rememberUpdatedState(title)
    val latestContent by rememberUpdatedState(contentField.text)
    val latestTag by rememberUpdatedState(tag)
    val latestCourse by rememberUpdatedState(selectedCourse)
    val latestAlarmMinutes by rememberUpdatedState(alarmMinutes)
    val latestNote by rememberUpdatedState(note)

    LaunchedEffect(isDirty, title, contentField.text, tag, selectedCourse, alarmMinutes, noteKey) {
        if (!isDirty) return@LaunchedEffect
        delay(650L)
        autoSaveStatus = NoteAutoSaveStatus.SAVING
        val savedKey = latestOnSaveUpdate(
            noteKey,
            latestCourse,
            latestTitle,
            latestContent,
            latestAlarmMinutes,
            latestTag,
            latestNote.attachedClass,
            latestNote.attachmentName,
            latestNote.attachmentPath,
            latestNote.folderId
        )
        if (savedKey != null) {
            isDirty = false
            autoSaveStatus = NoteAutoSaveStatus.SAVED
            if (savedKey != noteKey) {
                latestOnNoteRekeyed(noteKey, savedKey)
            }
        } else {
            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
        }
    }

    // Flush unsaved edits via ViewModel scope so tab close/switch never cancels the write
    val latestIsDirty by rememberUpdatedState(isDirty)
    DisposableEffect(noteKey) {
        onDispose {
            if (latestIsDirty) {
                val snapshotNote = latestNote
                latestOnFlushUpdate(
                    noteKey,
                    latestCourse,
                    latestTitle,
                    latestContent,
                    latestAlarmMinutes,
                    latestTag,
                    snapshotNote.attachedClass,
                    snapshotNote.attachmentName,
                    snapshotNote.attachmentPath,
                    snapshotNote.folderId
                )
            }
        }
    }

    // Report status to the quiet bottom bar
    val sizeStatus = remember(contentField.text) { computeNoteSizeStatus(contentField.text) }
    val wordCount = remember(contentField.text) {
        contentField.text.trim().takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0
    }
    val charCount = contentField.text.length
    LaunchedEffect(autoSaveStatus, sizeStatus, isDirty, wordCount, charCount) {
        onStatusChanged(autoSaveStatus, sizeStatus, isDirty, wordCount, charCount)
    }

    val liveTransformation = remember(isDark, primaryColor) {
        MarkdownLiveVisualTransformation(isDark, primaryColor)
    }
    val activeWikiQuery = remember(contentField) {
        findActiveWikiLinkQuery(contentField.text, contentField.selection.start)
    }
    val activeSlashQuery = remember(contentField) {
        findActiveSlashCommand(contentField.text, contentField.selection.start)
    }

    var showTagMenu by remember { mutableStateOf(false) }
    var showCourseMenu by remember { mutableStateOf(false) }
    var showAlertMenu by remember { mutableStateOf(false) }
    var showTemplateMenu by remember { mutableStateOf(false) }

    val folderName = remember(note.folderId, foldersById) {
        note.folderId?.let { foldersById[it]?.name } ?: "Unfiled"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val cmd = (event.isCtrlPressed || event.isMetaPressed) && !event.isAltPressed
                    val alt = event.isAltPressed
                    val shift = event.isShiftPressed
                    val canEditBody = editorMode != DesktopEditorMode.PREVIEW && bodyFocused
                    when {
                        cmd && !shift && event.key == Key.Z && editorMode != DesktopEditorMode.PREVIEW -> {
                            performUndo()
                            true
                        }
                        cmd && ((shift && event.key == Key.Z) || (!shift && event.key == Key.Y)) && editorMode != DesktopEditorMode.PREVIEW -> {
                            performRedo()
                            true
                        }
                        cmd && shift && event.key == Key.E -> {
                            onModeChanged(
                                if (editorMode == DesktopEditorMode.SPLIT) DesktopEditorMode.WRITE else DesktopEditorMode.SPLIT
                            )
                            true
                        }
                        cmd && !shift && event.key == Key.B && canEditBody -> {
                            wrapSelection("**", "**", "bold")
                            true
                        }
                        cmd && !shift && event.key == Key.I && canEditBody -> {
                            wrapSelection("*", "*", "italic")
                            true
                        }
                        cmd && !shift && event.key == Key.K && canEditBody -> {
                            wrapSelection("[[", "]]", "Course Note")
                            true
                        }
                        cmd && (event.key == Key.Grave || (shift && event.key == Key.K)) && canEditBody -> {
                            wrapSelection("`", "`", "code")
                            true
                        }
                        cmd && shift && event.key == Key.H && canEditBody -> {
                            wrapSelection("==", "==", "highlight")
                            true
                        }
                        cmd && shift && event.key == Key.S && canEditBody -> {
                            wrapSelection("~~", "~~", "strikethrough")
                            true
                        }
                        cmd && !shift && event.key == Key.L && canEditBody -> {
                            applyLineEdit(
                                MarkdownUtils.toggleTaskCheckboxInSelection(
                                    contentField.text,
                                    contentField.selection.min,
                                    contentField.selection.max
                                )
                            )
                            true
                        }
                        cmd && !shift && event.key == Key.D && canEditBody -> {
                            applyLineEdit(
                                MarkdownUtils.deleteLinesInSelection(
                                    contentField.text,
                                    contentField.selection.min,
                                    contentField.selection.max
                                )
                            )
                            true
                        }
                        !cmd && !alt && event.key == Key.Tab && canEditBody -> {
                            val res = if (shift) {
                                MarkdownUtils.outdentLinesInSelection(
                                    contentField.text,
                                    contentField.selection.min,
                                    contentField.selection.max
                                )
                            } else {
                                MarkdownUtils.indentLinesInSelection(
                                    contentField.text,
                                    contentField.selection.min,
                                    contentField.selection.max
                                )
                            }
                            applyLineEdit(res)
                            true
                        }
                        cmd && !shift && event.key == Key.F -> {
                            showFindBar = true
                            true
                        }
                        cmd && !shift && event.key == Key.S -> {
                            coroutineScope.launch {
                                autoSaveStatus = NoteAutoSaveStatus.SAVING
                                val savedKey = latestOnSaveUpdate(
                                    noteKey,
                                    selectedCourse,
                                    title,
                                    contentField.text,
                                    alarmMinutes,
                                    tag,
                                    note.attachedClass,
                                    note.attachmentName,
                                    note.attachmentPath,
                                    note.folderId
                                )
                                if (savedKey != null) {
                                    isDirty = false
                                    autoSaveStatus = NoteAutoSaveStatus.SAVED
                                    if (savedKey != noteKey) {
                                        latestOnNoteRekeyed(noteKey, savedKey)
                                    }
                                } else {
                                    autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                }
                            }
                            true
                        }
                        event.key == Key.Escape && showFindBar -> {
                            showFindBar = false
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .testTag("desktop_inline_editor")
    ) {
        // Slim flat formatting & mode toolbar (replaces heavy floating bottom bar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(ext.surfaceCard.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            ) {
                if (editorMode != DesktopEditorMode.PREVIEW) {
                    CompactToolbarButton(
                        icon = Icons.AutoMirrored.Outlined.Undo,
                        description = "Undo (Ctrl+Z)",
                        enabled = undoStack.isNotEmpty(),
                        onClick = performUndo
                    )
                    CompactToolbarButton(
                        icon = Icons.AutoMirrored.Outlined.Redo,
                        description = "Redo (Ctrl+Shift+Z)",
                        enabled = redoStack.isNotEmpty(),
                        onClick = performRedo
                    )
                    ToolbarHairline()
                    CompactToolbarButton(
                        icon = Icons.Default.FormatBold,
                        description = "Bold (Ctrl+B)",
                        onClick = { wrapSelection("**", "**", "bold") }
                    )
                    CompactToolbarButton(
                        icon = Icons.Default.FormatItalic,
                        description = "Italic (Ctrl+I)",
                        onClick = { wrapSelection("*", "*", "italic") }
                    )
                    CompactToolbarTextButton("H2", "Heading 2") { insertLinePrefix("## ") }
                    CompactToolbarTextButton("H3", "Heading 3") { insertLinePrefix("### ") }
                    CompactToolbarTextButton("==", "Highlight / Cloze (Ctrl+Shift+H)") { wrapSelection("==", "==", "key term") }
                    ToolbarHairline()
                    CompactToolbarButton(
                        icon = Icons.Default.FormatListBulleted,
                        description = "Bullet list",
                        onClick = { insertLinePrefix("- ") }
                    )
                    CompactToolbarButton(
                        icon = Icons.Outlined.CheckBox,
                        description = "Toggle checklist (Ctrl+L)",
                        onClick = {
                            applyLineEdit(
                                MarkdownUtils.toggleTaskCheckboxInSelection(
                                    contentField.text,
                                    contentField.selection.min,
                                    contentField.selection.max
                                )
                            )
                        }
                    )
                    CompactToolbarButton(
                        icon = Icons.Default.FormatQuote,
                        description = "Quote / Callout",
                        onClick = { insertLinePrefix("> ") }
                    )
                    CompactToolbarButton(
                        icon = Icons.Default.Code,
                        description = "Inline code (Ctrl+`)",
                        onClick = { wrapSelection("`", "`", "code") }
                    )
                    ToolbarHairline()
                    Box {
                        CompactToolbarButton(
                            icon = Icons.Default.AutoAwesome,
                            description = "Insert template",
                            onClick = { showTemplateMenu = true }
                        )
                        DropdownMenu(
                            expanded = showTemplateMenu,
                            onDismissRequest = { showTemplateMenu = false }
                        ) {
                            NoteTemplatesRepository.templates.forEach { tpl ->
                                DropdownMenuItem(
                                    text = { Text(tpl.title, fontSize = 12.5.sp) },
                                    onClick = {
                                        showTemplateMenu = false
                                        pushUndoSnapshot(contentField, true)
                                        val separator = if (contentField.text.isBlank()) "" else "\n\n"
                                        val next = contentField.text + separator + tpl.content
                                        contentField = TextFieldValue(next, TextRange(next.length))
                                        isDirty = true
                                        autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                    }
                                )
                            }
                        }
                    }
                }
                CompactToolbarButton(
                    icon = Icons.Outlined.Search,
                    description = "Find in note (Ctrl+F)",
                    tint = if (showFindBar) primaryColor else null,
                    onClick = { showFindBar = !showFindBar }
                )
                CompactToolbarButton(
                    icon = Icons.Outlined.Style,
                    description = "Study flashcards",
                    onClick = onOpenFlashcards
                )
                CompactToolbarButton(
                    icon = Icons.Outlined.ContentCopy,
                    description = "Copy Markdown",
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val md = buildString {
                            if (title.isNotBlank()) append("# $title\n\n")
                            append(contentField.text)
                        }
                        clipboard.setPrimaryClip(ClipData.newPlainText(title.ifBlank { "Lecture Note" }, md))
                        Toast.makeText(context, "Markdown copied", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Write | Split | Preview compact segmented control
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
            ) {
                listOf(
                    Triple(DesktopEditorMode.WRITE, "Write", "Write mode (Ctrl+E)"),
                    Triple(DesktopEditorMode.SPLIT, "Split", "Split editor & live preview (Ctrl+Shift+E)"),
                    Triple(DesktopEditorMode.PREVIEW, "Read", "Reading view (Ctrl+E)")
                ).forEach { (mode, label, tip) ->
                    val selected = mode == editorMode
                    DesktopTooltip(tip) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (selected) primaryColor.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onModeChanged(mode) }
                                .desktopHoverable(enabled = !selected)
                                .desktopHandCursor()
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                                .testTag("desktop_mode_${mode.name.lowercase()}")
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) primaryColor else ext.textSecondary
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = ext.borderSubtle)

        // Optional Find & Replace bar
        AnimatedVisibility(visible = showFindBar) {
            Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                InNoteFindBar(
                    query = findQuery,
                    matchCount = matchOffsets.size,
                    activeMatchIndex = activeMatchIdx,
                    onQueryChange = {
                        findQuery = it
                        activeMatchIdx = 0
                    },
                    onPrevious = {
                        if (matchOffsets.isNotEmpty()) {
                            activeMatchIdx = if (activeMatchIdx <= 0) matchOffsets.lastIndex else activeMatchIdx - 1
                            val offset = matchOffsets[activeMatchIdx]
                            contentField = contentField.copy(selection = TextRange(offset, (offset + findQuery.length).coerceAtMost(contentField.text.length)))
                        }
                    },
                    onNext = {
                        if (matchOffsets.isNotEmpty()) {
                            activeMatchIdx = (activeMatchIdx + 1) % matchOffsets.size
                            val offset = matchOffsets[activeMatchIdx]
                            contentField = contentField.copy(selection = TextRange(offset, (offset + findQuery.length).coerceAtMost(contentField.text.length)))
                        }
                    },
                    onClose = { showFindBar = false },
                    showReplace = showReplace,
                    onToggleReplace = { showReplace = !showReplace },
                    replaceText = replaceText,
                    onReplaceTextChange = { replaceText = it },
                    onReplaceCurrent = {
                        val offset = matchOffsets.getOrNull(activeMatchIdx)
                        if (offset != null && findQuery.isNotEmpty()) {
                            pushUndoSnapshot(contentField, true)
                            val end = (offset + findQuery.length).coerceAtMost(contentField.text.length)
                            val nextText = contentField.text.substring(0, offset) + replaceText + contentField.text.substring(end)
                            contentField = TextFieldValue(nextText, TextRange(offset, offset + replaceText.length))
                            isDirty = true
                            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                        }
                    },
                    onReplaceAll = {
                        if (findQuery.isNotEmpty()) {
                            pushUndoSnapshot(contentField, true)
                            val (replaced, count) = replaceAllQueryMatches(contentField.text, findQuery, replaceText, matchCase = matchCase)
                            if (count > 0) {
                                contentField = TextFieldValue(replaced, TextRange(contentField.selection.start.coerceIn(0, replaced.length)))
                                isDirty = true
                                autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                Toast.makeText(context, "Replaced $count match${if (count == 1) "" else "es"}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    matchCase = matchCase,
                    onToggleMatchCase = { matchCase = !matchCase }
                )
            }
        }

        // Main editor / split / preview area
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (editorMode == DesktopEditorMode.WRITE || editorMode == DesktopEditorMode.SPLIT) {
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .then(
                                if (editorMode == DesktopEditorMode.WRITE) {
                                    Modifier.widthIn(max = 780.dp)
                                } else {
                                    Modifier
                                }
                            )
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .verticalScroll(writeScrollState)
                            .padding(
                                horizontal = if (editorMode == DesktopEditorMode.WRITE) 40.dp else 22.dp,
                                vertical = 22.dp
                            )
                    ) {
                        // Borderless document title
                        BasicTextField(
                            value = title,
                            onValueChange = {
                                title = it
                                isDirty = true
                                autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                            },
                            singleLine = false,
                            textStyle = TextStyle(
                                fontSize = 27.sp,
                                lineHeight = 33.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(primaryColor),
                            decorationBox = { inner ->
                                Box {
                                    if (title.isEmpty()) {
                                        Text(
                                            text = "Untitled note",
                                            fontSize = 27.sp,
                                            lineHeight = 33.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = ext.textMuted.copy(alpha = 0.55f)
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { titleFocused = it.isFocused }
                                .testTag("desktop_editor_title_input")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Sleek flat inline Properties strip (Obsidian-style key-value bar)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 12.dp)
                        ) {
                            Box {
                                PropertyChip(
                                    icon = Icons.Outlined.School,
                                    label = selectedCourse,
                                    tint = primaryColor,
                                    tooltip = "Change course",
                                    onClick = { showCourseMenu = true }
                                )
                                DropdownMenu(
                                    expanded = showCourseMenu,
                                    onDismissRequest = { showCourseMenu = false }
                                ) {
                                    availableCourses.forEach { course ->
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(course.code, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                                    if (course.code.equals(selectedCourse, ignoreCase = true)) {
                                                        Icon(Icons.Default.Check, null, tint = primaryColor, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            },
                                            onClick = {
                                                showCourseMenu = false
                                                selectedCourse = course.code
                                                isDirty = true
                                                autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                            }
                                        )
                                    }
                                }
                            }

                            PropertyChip(
                                icon = Icons.Outlined.Folder,
                                label = folderName,
                                tooltip = "Move to folder (Ctrl+Shift+M)",
                                onClick = onRequestMoveFolder
                            )

                            Box {
                                PropertyChip(
                                    icon = Icons.Outlined.Tag,
                                    label = tag,
                                    tooltip = "Change tag",
                                    onClick = { showTagMenu = true }
                                )
                                DropdownMenu(
                                    expanded = showTagMenu,
                                    onDismissRequest = { showTagMenu = false }
                                ) {
                                    DESKTOP_NOTE_TAGS.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(option, fontSize = 12.5.sp)
                                                    if (option.equals(tag, ignoreCase = true)) {
                                                        Icon(Icons.Default.Check, null, tint = primaryColor, modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            },
                                            onClick = {
                                                showTagMenu = false
                                                tag = option
                                                isDirty = true
                                                autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                            }
                                        )
                                    }
                                }
                            }

                            alarmMinutes?.let { mins ->
                                Box {
                                    PropertyChip(
                                        icon = Icons.Default.NotificationsActive,
                                        label = "${mins}m alert",
                                        tint = primaryColor,
                                        tooltip = "Change or remove alert",
                                        onClick = { showAlertMenu = true }
                                    )
                                    DropdownMenu(
                                        expanded = showAlertMenu,
                                        onDismissRequest = { showAlertMenu = false }
                                    ) {
                                        listOf(5, 10, 15, 30, 60).forEach { option ->
                                            DropdownMenuItem(
                                                text = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text("${option}m before", fontSize = 12.5.sp)
                                                        if (option == mins) {
                                                            Icon(Icons.Default.Check, null, tint = primaryColor, modifier = Modifier.size(14.dp))
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    showAlertMenu = false
                                                    alarmMinutes = option
                                                    isDirty = true
                                                    autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                                }
                                            )
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Remove alert", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                showAlertMenu = false
                                                alarmMinutes = null
                                                isDirty = true
                                                autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                            }
                                        )
                                    }
                                }
                            }
                            note.attachmentName?.takeIf { it.isNotBlank() }?.let { att ->
                                PropertyChip(
                                    icon = Icons.Default.AttachFile,
                                    label = att,
                                    tooltip = "Open attachment",
                                    onClick = {
                                        val path = note.attachmentPath
                                        if (!path.isNullOrBlank()) {
                                            val uri = AttachmentStore.contentUriFor(context, path)
                                            if (uri != null) {
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                try {
                                                    context.startActivity(intent)
                                                } catch (_: Exception) {
                                                    Toast.makeText(context, "No app available to open this file", Toast.LENGTH_SHORT).show()
                                                }
                                            } else {
                                                Toast.makeText(context, "Attachment file not found", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            Toast.makeText(context, "Attachment file not found", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        }

                        HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.7f))
                        Spacer(modifier = Modifier.height(14.dp))

                        // Inline Markdown body editor
                        BasicTextField(
                            value = contentField,
                            onValueChange = commitContentEdit,
                            visualTransformation = liveTransformation,
                            textStyle = TextStyle(
                                fontSize = 14.5.sp,
                                lineHeight = 23.sp,
                                fontFamily = FontFamily.SansSerif,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(primaryColor),
                            decorationBox = { inner ->
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    if (contentField.text.isEmpty()) {
                                        Text(
                                            text = "Start writing… Use / for blocks, [[ for note links, or - [ ] for tasks.",
                                            fontSize = 14.5.sp,
                                            lineHeight = 23.sp,
                                            color = ext.textMuted.copy(alpha = 0.65f)
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 320.dp)
                                .focusRequester(bodyFocusRequester)
                                .onFocusChanged { bodyFocused = it.isFocused }
                                .testTag("desktop_editor_body_input")
                        )

                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    runCatching { bodyFocusRequester.requestFocus() }
                                }
                        )
                    }
                }
            }

            if (editorMode == DesktopEditorMode.SPLIT) {
                VerticalDivider(color = ext.borderSubtle)
            }

            if (editorMode == DesktopEditorMode.SPLIT || editorMode == DesktopEditorMode.PREVIEW) {
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier
                            .then(
                                if (editorMode == DesktopEditorMode.PREVIEW) {
                                    Modifier.widthIn(max = 780.dp)
                                } else {
                                    Modifier
                                }
                            )
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .verticalScroll(previewScrollState)
                            .padding(
                                horizontal = if (editorMode == DesktopEditorMode.PREVIEW) 40.dp else 22.dp,
                                vertical = 22.dp
                            )
                    ) {
                        if (editorMode == DesktopEditorMode.SPLIT) {
                            Text(
                                text = title.ifBlank { "Untitled Note" },
                                fontSize = 23.sp,
                                lineHeight = 29.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                        }
                        if (contentField.text.isBlank()) {
                            Text(
                                text = "Live preview will appear here as you write.",
                                fontSize = 13.5.sp,
                                color = ext.textMuted
                            )
                        } else {
                            MarkdownViewer(
                                markdown = contentField.text,
                                onToggleChecklist = { lineIdx ->
                                    if (isDirty) {
                                        // Directly mutate local buffer so edits aren't overwritten
                                        val lines = contentField.text.lines().toMutableList()
                                        if (lineIdx in lines.indices) {
                                            val line = lines[lineIdx]
                                            val toggled = when {
                                                line.contains("- [ ]") -> line.replaceFirst("- [ ]", "- [x]")
                                                line.contains("- [x]") -> line.replaceFirst("- [x]", "- [ ]")
                                                line.contains("- [X]") -> line.replaceFirst("- [X]", "- [ ]")
                                                else -> line
                                            }
                                            lines[lineIdx] = toggled
                                            pushUndoSnapshot(contentField, true)
                                            contentField = contentField.copy(text = lines.joinToString("\n"))
                                            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                                        }
                                    } else {
                                        onToggleChecklist(note, lineIdx)
                                    }
                                },
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = { url ->
                                    val safeUrl = MarkdownUtils.sanitizeWebUrl(url)
                                    if (safeUrl != null) {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
                                        }
                                    } else {
                                        Toast.makeText(context, "Unsupported or invalid link", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(64.dp))
                    }
                }
            }
        }

        // Context-aware [[WikiLink]] & /Slash autocomplete strips at bottom of editor pane
        if (editorMode != DesktopEditorMode.PREVIEW) {
            if (activeWikiQuery != null) {
                WikiLinkAutocompleteStrip(
                    query = activeWikiQuery.query,
                    allNotes = allNotes,
                    currentNoteKey = noteKey,
                    onSelectNoteTitle = { pickedTitle ->
                        pushUndoSnapshot(contentField, true)
                        contentField = applyWikiLinkSuggestion(contentField, activeWikiQuery, pickedTitle)
                        isDirty = true
                        autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                    }
                )
            } else if (activeSlashQuery != null) {
                NoteSlashCommandPalette(
                    query = activeSlashQuery.query,
                    onSelectCommand = { cmd ->
                        pushUndoSnapshot(contentField, true)
                        contentField = applySlashCommand(contentField, activeSlashQuery, cmd)
                        isDirty = true
                        autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                    }
                )
            }
        }
    }
}

@Composable
private fun PropertyChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color? = null,
    tooltip: String? = null,
    onClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val chipContent: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onClick)
                .desktopHoverable()
                .desktopHandCursor()
                .padding(horizontal = 6.dp, vertical = 3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint ?: ext.textMuted,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = tint ?: ext.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (tooltip != null) {
        DesktopTooltip(tooltip, chipContent)
    } else {
        chipContent()
    }
}

@Composable
private fun CompactToolbarButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
    DesktopTooltip(description) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(5.dp))
                .clickable(enabled = enabled, onClick = onClick)
                .desktopHoverable(enabled = enabled)
                .desktopHandCursor(enabled = enabled)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = when {
                    !enabled -> ext.textMuted.copy(alpha = 0.35f)
                    tint != null -> tint
                    else -> ext.textSecondary
                },
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun CompactToolbarTextButton(
    label: String,
    description: String,
    onClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
    DesktopTooltip(description) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(26.dp)
                .clip(RoundedCornerShape(5.dp))
                .clickable(onClick = onClick)
                .desktopHoverable()
                .desktopHandCursor()
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ext.textSecondary
            )
        }
    }
}

@Composable
private fun ToolbarHairline() {
    val ext = LocalExtendedColors.current
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(16.dp)
            .background(ext.borderSubtle)
    )
}
