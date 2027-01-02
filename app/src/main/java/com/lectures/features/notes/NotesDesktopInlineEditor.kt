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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    onStatusChanged: (noteKey: String, autoSaveStatus: NoteAutoSaveStatus, sizeStatus: NoteSizeStatus, isDirty: Boolean, words: Int, chars: Int) -> Unit,
    onModeChanged: (DesktopEditorMode) -> Unit,
    onEditorFocusedChanged: (Boolean) -> Unit = {},
    sessionKey: String = note.naturalKey,
    noteExistsByTitle: (String) -> Boolean = { true },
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

    // Keep session state keyed by tab/sessionKey so course rekeying or Edit <-> Read never wipes undo/focus
    var currentNoteKey by remember(sessionKey) { mutableStateOf(note.naturalKey) }
    val initialCourseCode = remember(sessionKey) {
        note.naturalKey.split("|").firstOrNull()?.ifBlank { "GEN101" } ?: "GEN101"
    }

    val restoredDraft = remember(sessionKey) {
        val draft = NoteDraftStore.load(context, note.naturalKey)
        if (draft != null && draft.savedAt > note.updatedAt) draft else null
    }

    var title by remember(sessionKey) { mutableStateOf(restoredDraft?.title ?: note.title.orEmpty()) }
    var contentField by remember(sessionKey) {
        mutableStateOf(TextFieldValue(restoredDraft?.content ?: note.content))
    }
    var tag by remember(sessionKey) {
        mutableStateOf(restoredDraft?.tag?.ifBlank { "Lecture" } ?: note.tag?.ifBlank { "Lecture" } ?: "Lecture")
    }
    var selectedCourse by remember(sessionKey) {
        mutableStateOf(restoredDraft?.courseCode?.takeIf { it.isNotBlank() } ?: initialCourseCode)
    }
    var alarmMinutes by remember(sessionKey) {
        mutableStateOf(if (restoredDraft != null) restoredDraft.alarmMinutes else note.alarmMinutes)
    }
    var attachedClass by remember(sessionKey) {
        mutableStateOf(restoredDraft?.attachedClass ?: note.attachedClass)
    }
    var attachmentName by remember(sessionKey) {
        mutableStateOf(restoredDraft?.attachmentName?.takeIf { it.isNotBlank() } ?: note.attachmentName)
    }
    var attachmentPath by remember(sessionKey) {
        mutableStateOf(if (restoredDraft != null) restoredDraft.attachmentPath else note.attachmentPath)
    }
    var folderId by remember(sessionKey) {
        mutableStateOf(
            if (restoredDraft != null && restoredDraft.hasFolderOverride) restoredDraft.folderId else note.folderId
        )
    }

    // Monotonic revision counters eliminate Ctrl+S / mid-save dirty races
    var dirtyRevision by remember(sessionKey) { mutableIntStateOf(if (restoredDraft != null) 1 else 0) }
    var savedRevision by remember(sessionKey) { mutableIntStateOf(0) }
    val isDirty = dirtyRevision != savedRevision
    var autoSaveStatus by remember(sessionKey) {
        mutableStateOf(if (restoredDraft != null) NoteAutoSaveStatus.UNSAVED else NoteAutoSaveStatus.CLEAN)
    }
    val markDirty: () -> Unit = {
        dirtyRevision += 1
        autoSaveStatus = NoteAutoSaveStatus.UNSAVED
    }

    // Sync external updates (e.g., checklist toggled from right Inspector, move folder, rename) when clean
    LaunchedEffect(
        note.naturalKey,
        note.content,
        note.title,
        note.tag,
        note.alarmMinutes,
        note.folderId,
        note.attachedClass,
        note.attachmentName,
        note.attachmentPath
    ) {
        if (note.naturalKey != currentNoteKey && !isDirty) {
            currentNoteKey = note.naturalKey
            selectedCourse = note.naturalKey.split("|").firstOrNull()?.ifBlank { "GEN101" } ?: "GEN101"
        }
        if (!isDirty) {
            if (note.content != contentField.text) {
                contentField = contentField.copy(
                    text = note.content,
                    selection = TextRange(
                        contentField.selection.start.coerceIn(0, note.content.length),
                        contentField.selection.end.coerceIn(0, note.content.length)
                    )
                )
            }
            if (note.title.orEmpty() != title) title = note.title.orEmpty()
            val resolvedTag = note.tag?.ifBlank { "Lecture" } ?: "Lecture"
            if (resolvedTag != tag) tag = resolvedTag
            if (note.alarmMinutes != alarmMinutes) alarmMinutes = note.alarmMinutes
            if (note.folderId != folderId) folderId = note.folderId
            if (note.attachedClass != attachedClass) attachedClass = note.attachedClass
            if (note.attachmentName != attachmentName) attachmentName = note.attachmentName
            if (note.attachmentPath != attachmentPath) attachmentPath = note.attachmentPath
        }
    }

    // Cursor-aware 100-step Undo / Redo stacks
    val undoStack = remember(sessionKey) { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember(sessionKey) { mutableStateListOf<TextFieldValue>() }
    var lastCommittedSnapshotAt by remember(sessionKey) { mutableStateOf(0L) }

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
            markDirty()
        }
    }

    val performRedo: () -> Unit = {
        if (redoStack.isNotEmpty()) {
            undoStack.add(contentField)
            if (undoStack.size > 100) undoStack.removeAt(0)
            contentField = redoStack.removeAt(redoStack.lastIndex)
            markDirty()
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
            markDirty()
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
        markDirty()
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
        markDirty()
    }

    val applyLineEdit: (MarkdownUtils.TextEditResult) -> Unit = { res ->
        val prev = contentField
        if (res.text != prev.text) {
            pushUndoSnapshot(prev, true)
            redoStack.clear()
            contentField = TextFieldValue(res.text, TextRange(res.selectionStart, res.selectionEnd))
            markDirty()
        }
    }

    // Track actual BasicTextField focus so keyboard shortcuts work when unfocused or in Preview
    var titleFocused by remember(sessionKey) { mutableStateOf(false) }
    var bodyFocused by remember(sessionKey) { mutableStateOf(false) }
    val latestOnFocusChanged by rememberUpdatedState(onEditorFocusedChanged)
    LaunchedEffect(titleFocused, bodyFocused, editorMode) {
        val activeFocus = editorMode != DesktopEditorMode.PREVIEW && (titleFocused || bodyFocused)
        latestOnFocusChanged(activeFocus)
    }
    DisposableEffect(sessionKey) {
        onDispose { latestOnFocusChanged(false) }
    }

    // Find & Replace bar
    var showFindBar by remember(sessionKey) { mutableStateOf(false) }
    var findQuery by remember(sessionKey) { mutableStateOf("") }
    var replaceText by remember(sessionKey) { mutableStateOf("") }
    var showReplace by remember(sessionKey) { mutableStateOf(false) }
    var matchCase by remember(sessionKey) { mutableStateOf(false) }
    var activeMatchIdx by remember(sessionKey) { mutableIntStateOf(0) }
    val matchOffsets = remember(contentField.text, findQuery, matchCase) {
        findAllQueryOffsets(contentField.text, findQuery, matchCase = matchCase)
    }
    LaunchedEffect(matchOffsets.size) {
        activeMatchIdx = if (matchOffsets.isEmpty()) 0 else activeMatchIdx.coerceIn(0, matchOffsets.lastIndex)
    }

    // Periodic 2-second auto-save loop + NoteDraftStore crash protection
    val latestOnSaveUpdate by rememberUpdatedState(onSaveUpdate)
    val latestOnFlushUpdate by rememberUpdatedState(onFlushUpdate)
    val latestOnNoteRekeyed by rememberUpdatedState(onNoteRekeyed)
    val latestCurrentNoteKey by rememberUpdatedState(currentNoteKey)
    val latestTitle by rememberUpdatedState(title)
    val latestContent by rememberUpdatedState(contentField.text)
    val latestTag by rememberUpdatedState(tag)
    val latestCourse by rememberUpdatedState(selectedCourse)
    val latestAlarmMinutes by rememberUpdatedState(alarmMinutes)
    val latestAttachedClass by rememberUpdatedState(attachedClass)
    val latestAttachmentName by rememberUpdatedState(attachmentName)
    val latestAttachmentPath by rememberUpdatedState(attachmentPath)
    val latestFolderId by rememberUpdatedState(folderId)
    val latestDirtyRevision by rememberUpdatedState(dirtyRevision)
    val latestIsDirty by rememberUpdatedState(isDirty)

    val persistCurrentSnapshot: suspend () -> Boolean = {
        val targetRev = latestDirtyRevision
        val targetKey = latestCurrentNoteKey
        val snapshotDraft = NoteDraft(
            courseCode = latestCourse,
            title = latestTitle,
            content = latestContent,
            tag = latestTag,
            attachedClass = latestAttachedClass.orEmpty(),
            alarmMinutes = latestAlarmMinutes,
            attachmentName = latestAttachmentName.orEmpty(),
            attachmentPath = latestAttachmentPath,
            savedAt = System.currentTimeMillis(),
            folderId = latestFolderId,
            hasFolderOverride = false
        )
        withContext(Dispatchers.IO) {
            NoteDraftStore.save(context, targetKey, snapshotDraft)
        }
        autoSaveStatus = NoteAutoSaveStatus.SAVING
        val savedKey = latestOnSaveUpdate(
            targetKey,
            latestCourse,
            latestTitle,
            latestContent,
            latestAlarmMinutes,
            latestTag,
            latestAttachedClass,
            latestAttachmentName,
            latestAttachmentPath,
            latestFolderId
        )
        if (savedKey != null) {
            savedRevision = maxOf(savedRevision, targetRev)
            if (savedKey != targetKey) {
                withContext(Dispatchers.IO) { NoteDraftStore.clear(context, targetKey) }
                currentNoteKey = savedKey
                latestOnNoteRekeyed(targetKey, savedKey)
            }
            if (latestDirtyRevision == savedRevision) {
                withContext(Dispatchers.IO) { NoteDraftStore.clear(context, savedKey) }
                autoSaveStatus = NoteAutoSaveStatus.SAVED
            } else {
                autoSaveStatus = NoteAutoSaveStatus.UNSAVED
            }
            true
        } else {
            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
            false
        }
    }

    // Runs ~2s after edits start and repeats every 2s until no more changes remain
    LaunchedEffect(sessionKey, isDirty) {
        if (!isDirty) return@LaunchedEffect
        while (latestIsDirty) {
            delay(NotesViewModel.AUTO_SAVE_INTERVAL_MS)
            if (!latestIsDirty) break
            persistCurrentSnapshot()
        }
    }

    // Flush unsaved edits immediately via ViewModel scope when switching tabs or closing
    DisposableEffect(sessionKey) {
        onDispose {
            if (latestIsDirty) {
                val targetKey = latestCurrentNoteKey
                NoteDraftStore.save(
                    context,
                    targetKey,
                    NoteDraft(
                        courseCode = latestCourse,
                        title = latestTitle,
                        content = latestContent,
                        tag = latestTag,
                        attachedClass = latestAttachedClass.orEmpty(),
                        alarmMinutes = latestAlarmMinutes,
                        attachmentName = latestAttachmentName.orEmpty(),
                        attachmentPath = latestAttachmentPath,
                        savedAt = System.currentTimeMillis(),
                        folderId = latestFolderId,
                        hasFolderOverride = false
                    )
                )
                latestOnFlushUpdate(
                    targetKey,
                    latestCourse,
                    latestTitle,
                    latestContent,
                    latestAlarmMinutes,
                    latestTag,
                    latestAttachedClass,
                    latestAttachmentName,
                    latestAttachmentPath,
                    latestFolderId
                )
                NoteDraftStore.clear(context, targetKey)
            }
        }
    }

    // Report status to the quiet bottom bar using the editor's own currentNoteKey
    val sizeStatus = remember(contentField.text) { computeNoteSizeStatus(contentField.text) }
    val wordCount = remember(contentField.text) {
        contentField.text.trim().takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0
    }
    val charCount = contentField.text.length
    LaunchedEffect(currentNoteKey, autoSaveStatus, sizeStatus, isDirty, wordCount, charCount) {
        onStatusChanged(currentNoteKey, autoSaveStatus, sizeStatus, isDirty, wordCount, charCount)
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

    val folderName = remember(folderId, foldersById) {
        folderId?.let { foldersById[it]?.name } ?: "Unfiled"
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
                            coroutineScope.launch { persistCurrentSnapshot() }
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
                                        redoStack.clear()
                                        val separator = if (contentField.text.isBlank()) "" else "\n\n"
                                        val next = contentField.text + separator + tpl.content
                                        contentField = TextFieldValue(next, TextRange(next.length))
                                        markDirty()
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
                            redoStack.clear()
                            val end = (offset + findQuery.length).coerceAtMost(contentField.text.length)
                            val nextText = contentField.text.substring(0, offset) + replaceText + contentField.text.substring(end)
                            contentField = TextFieldValue(nextText, TextRange(offset, offset + replaceText.length))
                            markDirty()
                        }
                    },
                    onReplaceAll = {
                        if (findQuery.isNotEmpty()) {
                            pushUndoSnapshot(contentField, true)
                            redoStack.clear()
                            val (replaced, count) = replaceAllQueryMatches(contentField.text, findQuery, replaceText, matchCase = matchCase)
                            if (count > 0) {
                                contentField = TextFieldValue(replaced, TextRange(contentField.selection.start.coerceIn(0, replaced.length)))
                                markDirty()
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
                                markDirty()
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
                                                markDirty()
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
                                                markDirty()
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
                                                    markDirty()
                                                }
                                            )
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Remove alert", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                showAlertMenu = false
                                                alarmMinutes = null
                                                markDirty()
                                            }
                                        )
                                    }
                                }
                            }
                            attachmentName?.takeIf { it.isNotBlank() }?.let { att ->
                                PropertyChip(
                                    icon = Icons.Default.AttachFile,
                                    label = att,
                                    tooltip = "Open attachment",
                                    onClick = {
                                        val path = attachmentPath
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
                        // Always render full reading header in PREVIEW mode so editor never unmounts on Edit <-> Read
                        if (editorMode == DesktopEditorMode.PREVIEW) {
                            val updatedLabel = remember(note.updatedAt) {
                                if (note.updatedAt > 0L) {
                                    SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(note.updatedAt))
                                } else null
                            }
                            val checklist = remember(contentField.text) {
                                MarkdownUtils.countChecklistProgress(contentField.text)
                            }
                            Text(
                                text = title.ifBlank { "Untitled Note" },
                                fontSize = 26.sp,
                                lineHeight = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(primaryColor.copy(alpha = 0.12f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = selectedCourse,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = primaryColor
                                    )
                                }
                                if (tag.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ext.surfaceElevated)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = tag,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (checklist != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ext.surfaceElevated)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = "${checklist.first}/${checklist.second} tasks",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                alarmMinutes?.let { mins ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.NotificationsActive,
                                            contentDescription = null,
                                            tint = primaryColor,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "${mins}m alert",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                if (updatedLabel != null) {
                                    Text(
                                        text = updatedLabel,
                                        fontSize = 11.5.sp,
                                        color = ext.textMuted
                                    )
                                }
                            }
                            if (!attachedClass.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Linked: $attachedClass",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!attachmentName.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = ext.surfaceCard,
                                    border = BorderStroke(1.dp, ext.borderSubtle),
                                    modifier = Modifier
                                        .clickable {
                                            val path = attachmentPath
                                            if (!path.isNullOrBlank()) {
                                                val uri = AttachmentStore.contentUriFor(context, path)
                                                if (uri != null) {
                                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                                        setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                    }
                                                    runCatching { context.startActivity(intent) }.onFailure {
                                                        Toast.makeText(context, "No app available to open this file", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        }
                                        .desktopHandCursor()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.AttachFile,
                                            contentDescription = null,
                                            tint = primaryColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = attachmentName.orEmpty(),
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(18.dp))
                            HorizontalDivider(color = ext.borderSubtle)
                            Spacer(modifier = Modifier.height(20.dp))
                        } else {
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
                                text = if (editorMode == DesktopEditorMode.PREVIEW) {
                                    "This note is empty. Click Edit above (or press Ctrl+E) to start writing."
                                } else {
                                    "Live preview will appear here as you write."
                                },
                                fontSize = 13.5.sp,
                                color = ext.textMuted
                            )
                        } else {
                            MarkdownViewer(
                                markdown = contentField.text,
                                onToggleChecklist = { lineIdx ->
                                    val toggled = MarkdownUtils.toggleChecklistAt(contentField.text, lineIdx)
                                    if (toggled != contentField.text) {
                                        pushUndoSnapshot(contentField, true)
                                        redoStack.clear()
                                        contentField = contentField.copy(
                                            text = toggled,
                                            selection = TextRange(
                                                contentField.selection.start.coerceIn(0, toggled.length),
                                                contentField.selection.end.coerceIn(0, toggled.length)
                                            )
                                        )
                                        markDirty()
                                    }
                                },
                                onWikiLinkClick = onWikiLinkClick,
                                onWikiLinkExists = noteExistsByTitle,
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
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    enabled = editorMode == DesktopEditorMode.PREVIEW
                                ) { onModeChanged(DesktopEditorMode.WRITE) }
                        )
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
                    currentNoteKey = currentNoteKey,
                    onSelectNoteTitle = { pickedTitle ->
                        pushUndoSnapshot(contentField, true)
                        redoStack.clear()
                        contentField = applyWikiLinkSuggestion(contentField, activeWikiQuery, pickedTitle)
                        markDirty()
                    }
                )
            } else if (activeSlashQuery != null) {
                NoteSlashCommandPalette(
                    query = activeSlashQuery.query,
                    onSelectCommand = { cmd ->
                        pushUndoSnapshot(contentField, true)
                        redoStack.clear()
                        contentField = applySlashCommand(contentField, activeSlashQuery, cmd)
                        markDirty()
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
