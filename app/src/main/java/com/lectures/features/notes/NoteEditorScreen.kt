package com.lectures.features.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusable
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.TimetableApplication
import com.lectures.core.storage.AttachmentStore
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.ui.Chrome
import com.lectures.ui.LocalAppTheme
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.AdaptiveSheetOrDialog
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.rememberLecturesWindow
import com.lectures.ui.rememberPrefersReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val NUMBERED_LIST_LINE_REGEX = Regex("^(\\d+)\\.\\s*")
private val WEEKDAY_IN_KEY_REGEX = Regex("(Mon|Tue|Wed|Thu|Fri|Sat|Sun)", RegexOption.IGNORE_CASE)

enum class NoteEditorTab {
    WRITE,
    SPLIT,
    PREVIEW
}

private enum class DesktopInspectorDrawer {
    OUTLINE,
    DETAILS,
    TEMPLATES,
    GUIDE
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteEditorScreen(
    initialNote: LectureNote? = null,
    initialTab: NoteEditorTab = NoteEditorTab.WRITE,
    availableCourses: List<CourseOption>,
    timetableClasses: List<TimetableEntry>,
    initialFolderId: String? = initialNote?.folderId,
    allNotes: List<LectureNote> = emptyList(),
    availableFolders: List<NoteFolder> = emptyList(),
    foldersById: Map<String, NoteFolder> = emptyMap(),
    folderTree: List<FolderTreeNode> = emptyList(),
    onFolderChanged: ((String?) -> Unit)? = null,
    onCreateFolderQuick: ((name: String, parentId: String?, colorHex: String?) -> Unit)? = null,
    onAttachmentError: ((String) -> Unit)? = null,
    onWikiLinkExists: ((String) -> Boolean)? = null,
    onWikiLinkClick: ((String) -> Unit)? = null,
    onOpenQuickSwitcher: (() -> Unit)? = null,
    onLoadAttachments: (suspend (String) -> List<NoteAttachment>)? = null,
    onAutoSave: (suspend (
        naturalKey: String,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?,
        folderId: String?,
        folderExplicitlySet: Boolean,
        attachments: List<NoteAttachment>,
        allowRekey: Boolean,
        isInitialCreate: Boolean
    ) -> String?)? = null,
    onFlushAutoSave: ((
        naturalKey: String,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?,
        folderId: String?,
        folderExplicitlySet: Boolean,
        attachments: List<NoteAttachment>,
        allowRekey: Boolean,
        isInitialCreate: Boolean,
        onComplete: (String?) -> Unit
    ) -> Unit)? = null,
    onSaveAttachmentsChanged: ((List<NoteAttachment>) -> Unit)? = null,
    onLinkUnlinkedMention: ((sourceNote: LectureNote, targetTitle: String) -> Unit)? = null,
    onSave: (
        naturalKey: String?,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?
    ) -> Unit,
    onCancel: () -> Unit,
    onDirtyChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val noteKey = initialNote?.naturalKey ?: "__new__"
    val resolvedCourseDefault = initialNote?.naturalKey?.split("|")?.firstOrNull()
        ?: availableCourses.firstOrNull()?.code
        ?: "GEN101"
    var initialCourse by remember(noteKey) { mutableStateOf(resolvedCourseDefault) }
    var courseExplicitlySelected by remember(noteKey) { mutableStateOf(false) }
    val initialTitleVal = initialNote?.title ?: ""
    val initialContentVal = initialNote?.content ?: ""
    val initialAlarm = initialNote?.alarmMinutes
    val initialTag = initialNote?.tag ?: "Lecture"
    val initialClassText = initialNote?.attachedClass ?: ""
    val initialAttachment = initialNote?.attachmentName ?: ""
    val initialAttachmentPath = initialNote?.attachmentPath

    val restoredDraft = remember(noteKey) {
        val draft = NoteDraftStore.load(context, noteKey)
        if (draft != null && draft.savedAt > (initialNote?.updatedAt ?: 0L)) draft else null
    }
    val startClassText = restoredDraft?.attachedClass ?: initialClassText

    val matchedInitialClass = remember(noteKey, timetableClasses, startClassText) {
        if (initialNote == null && startClassText.isBlank()) null
        else initialNote?.let { note -> timetableClasses.firstOrNull { it.naturalKey == note.naturalKey } }
            ?: startClassText.takeIf { it.isNotBlank() }?.let { attached ->
                val codePart = attached.substringBefore(":").trim()
                val timePart = attached.substringAfter("·", "").trim()
                timetableClasses.firstOrNull { entry ->
                    entry.courseCode.equals(codePart, ignoreCase = true) &&
                        (timePart.isBlank() || (attached.contains(entry.day, ignoreCase = true) && attached.contains(entry.startTime)))
                }
            }
    }
    val initialLocation = matchedInitialClass?.room?.trim()
        ?.takeIf { it.isNotBlank() && it.uppercase(Locale.ROOT) !in listOf("TBA", "TBD", "NONE", "N/A") }
        ?: ""
    val initialLecturer = matchedInitialClass?.lecturer?.trim().orEmpty()

    var activeNoteKey by remember(noteKey) {
        mutableStateOf(initialNote?.naturalKey ?: "$resolvedCourseDefault|Note|${System.currentTimeMillis()}")
    }
    var hasPersistedNote by remember(noteKey) { mutableStateOf(initialNote != null) }
    var selectedCourse by remember(noteKey) {
        mutableStateOf(restoredDraft?.courseCode?.takeIf { it.isNotBlank() } ?: initialCourse)
    }
    LaunchedEffect(noteKey, availableCourses) {
        if (initialNote == null && restoredDraft == null && !courseExplicitlySelected) {
            val firstCourse = availableCourses.firstOrNull()?.code
            if (firstCourse != null && selectedCourse == initialCourse && initialCourse == "GEN101") {
                initialCourse = firstCourse
                selectedCourse = firstCourse
                if (!hasPersistedNote) {
                    activeNoteKey = "$firstCourse|Note|${System.currentTimeMillis()}"
                }
            }
        }
    }
    var title by remember(noteKey) { mutableStateOf(restoredDraft?.title ?: initialTitleVal) }
    var contentValue by remember(noteKey) {
        val startText = restoredDraft?.content ?: initialContentVal
        mutableStateOf(
            TextFieldValue(
                text = startText,
                selection = TextRange(startText.length)
            )
        )
    }
    var selectedAlarmMinutes by remember(noteKey) {
        mutableStateOf(if (restoredDraft != null) restoredDraft.alarmMinutes else initialAlarm)
    }
    var tag by remember(noteKey) { mutableStateOf(restoredDraft?.tag ?: initialTag) }
    var attachedClassText by remember(noteKey) { mutableStateOf(startClassText) }
    var attachedLocation by remember(noteKey) { mutableStateOf(initialLocation) }
    var lecturer by remember(noteKey) { mutableStateOf(initialLecturer) }
    var attachmentName by remember(noteKey) { mutableStateOf(restoredDraft?.attachmentName ?: initialAttachment) }
    var attachmentPath by remember(noteKey) {
        mutableStateOf(if (restoredDraft != null) restoredDraft.attachmentPath else initialAttachmentPath)
    }
    val attachmentsList = remember(noteKey) {
        mutableStateListOf<NoteAttachment>().apply {
            val draftItems = restoredDraft?.attachments.orEmpty()
            if (draftItems.isNotEmpty()) {
                addAll(draftItems.map { it.toEntity(noteKey) })
            } else if (!initialAttachmentPath.isNullOrBlank()) {
                add(
                    NoteAttachment(
                        noteKey = noteKey,
                        displayName = initialAttachment.ifBlank { initialAttachmentPath.substringAfterLast('/') },
                        relativePath = initialAttachmentPath
                    )
                )
            }
        }
    }
    val initialAttachmentPathsSnapshot = remember(noteKey) {
        mutableStateListOf<String>().apply {
            addAll(attachmentsList.map { it.relativePath })
        }
    }
    LaunchedEffect(noteKey, onLoadAttachments) {
        val loader = onLoadAttachments ?: return@LaunchedEffect
        val existingKey = initialNote?.naturalKey ?: return@LaunchedEffect
        val loaded = loader(existingKey)
        if (loaded.isNotEmpty() && restoredDraft?.attachments.isNullOrEmpty()) {
            attachmentsList.clear()
            attachmentsList.addAll(loaded)
            initialAttachmentPathsSnapshot.clear()
            initialAttachmentPathsSnapshot.addAll(loaded.map { it.relativePath })
            if (attachmentPath.isNullOrBlank()) {
                attachmentName = loaded.first().displayName
                attachmentPath = loaded.first().relativePath
            }
        }
    }
    var lightboxAttachment by remember(noteKey) { mutableStateOf<NoteAttachment?>(null) }
    val syncPrimaryAttachmentMirror: () -> Unit = {
        val primary = attachmentsList.firstOrNull()
        attachmentName = primary?.displayName.orEmpty()
        attachmentPath = primary?.relativePath
    }
    var selectedFolderId by rememberSaveable(noteKey) {
        mutableStateOf(
            if (restoredDraft != null && restoredDraft.hasFolderOverride) restoredDraft.folderId else initialFolderId
        )
    }
    var lastObservedInitialFolderId by rememberSaveable(noteKey) { mutableStateOf(initialFolderId) }
    LaunchedEffect(initialFolderId) {
        if (initialFolderId != lastObservedInitialFolderId) {
            lastObservedInitialFolderId = initialFolderId
            selectedFolderId = initialFolderId
        }
    }
    val selectedFolderBreadcrumb = remember(selectedFolderId, foldersById) {
        NoteFolderTreeHelper.folderPathString(selectedFolderId, foldersById).ifBlank { null }
    }
    val selectedFolderLabel = remember(selectedFolderBreadcrumb) {
        selectedFolderBreadcrumb?.substringAfterLast(" / ") ?: "Unfiled"
    }
    val showFolderPickerControl = availableFolders.isNotEmpty() || onFolderChanged != null
    val hasLocalAttachmentFile = remember(attachmentPath, context) {
        !attachmentPath.isNullOrBlank() && AttachmentStore.resolveFile(context, attachmentPath) != null
    }
    val localAvailableAttachmentPaths = remember(attachmentsList.size, attachmentPath, context) {
        attachmentsList
            .map { it.relativePath }
            .filter { it.isNotBlank() && AttachmentStore.resolveFile(context, it) != null }
            .toSet()
    }

    val undoStack = remember(noteKey) { mutableStateListOf<TextFieldValue>() }
    val redoStack = remember(noteKey) { mutableStateListOf<TextFieldValue>() }
    val lastUndoPushTimeMs = remember(noteKey) { longArrayOf(0L) }

    val commitContentEdit: (TextFieldValue, Boolean) -> Unit = { newValue, forceSnapshot ->
        if (newValue.text != contentValue.text) {
            val now = System.currentTimeMillis()
            val deltaLen = kotlin.math.abs(newValue.text.length - contentValue.text.length)
            val cursor = newValue.selection.end.coerceIn(0, newValue.text.length)
            val prevCharAtCursor = if (cursor > 0) newValue.text[cursor - 1] else '\u0000'
            val oldCursor = contentValue.selection.end.coerceIn(0, contentValue.text.length)
            val prevOldChar = if (oldCursor > 0) contentValue.text[oldCursor - 1] else '\u0000'
            val wordBreak = (prevCharAtCursor == ' ' || prevCharAtCursor == '\n') &&
                prevCharAtCursor != prevOldChar
            val shouldPush = forceSnapshot ||
                undoStack.isEmpty() ||
                (now - lastUndoPushTimeMs[0]) > 800L ||
                deltaLen > 12 ||
                wordBreak
            if (shouldPush) {
                undoStack.add(contentValue)
                if (undoStack.size > 100) undoStack.removeAt(0)
                lastUndoPushTimeMs[0] = now
            }
            redoStack.clear()
        }
        contentValue = newValue
    }

    val performUndo: () -> Unit = {
        if (undoStack.isNotEmpty()) {
            redoStack.add(contentValue)
            contentValue = undoStack.removeAt(undoStack.lastIndex)
            lastUndoPushTimeMs[0] = 0L
        }
    }

    val performRedo: () -> Unit = {
        if (redoStack.isNotEmpty()) {
            undoStack.add(contentValue)
            contentValue = redoStack.removeAt(redoStack.lastIndex)
            lastUndoPushTimeMs[0] = 0L
        }
    }

    val windowInfo = rememberLecturesWindow()
    val useDesktopSplitWorkspace = windowInfo.isDualPane
    var currentTab by rememberSaveable(noteKey, initialTab) {
        mutableStateOf(if (!useDesktopSplitWorkspace && initialTab == NoteEditorTab.SPLIT) NoteEditorTab.WRITE else initialTab)
    }
    LaunchedEffect(useDesktopSplitWorkspace) {
        if (!useDesktopSplitWorkspace && currentTab == NoteEditorTab.SPLIT) {
            currentTab = NoteEditorTab.WRITE
        }
    }
    var desktopDrawer by rememberSaveable(noteKey) { mutableStateOf(DesktopInspectorDrawer.DETAILS) }
    var showDesktopInspector by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showDesktopFormattingBar by rememberSaveable(noteKey) { mutableStateOf(false) }
    var lastEditTab by rememberSaveable(noteKey) {
        mutableStateOf(if (useDesktopSplitWorkspace && initialTab == NoteEditorTab.SPLIT) NoteEditorTab.SPLIT else NoteEditorTab.WRITE)
    }
    LaunchedEffect(currentTab) {
        if (currentTab != NoteEditorTab.PREVIEW) {
            lastEditTab = currentTab
        }
    }
    val editorFocusRequester = remember { FocusRequester() }
    val editorShellFocusRequester = remember { FocusRequester() }
    var editorHasFocus by remember { mutableStateOf(false) }

    val isDark = LocalAppTheme.current.isDark
    val reducedMotion = rememberPrefersReducedMotion()
    val primaryColor = MaterialTheme.colorScheme.primary
    val coroutineScope = rememberCoroutineScope()
    var isCopyingAttachment by remember { mutableStateOf(false) }
    val stagedNewPaths = remember(noteKey) { mutableStateListOf<String>() }

    val cleanupOrphanedAttachments: (keepPaths: Set<String>) -> Unit = { keepPaths ->
        val candidates = (stagedNewPaths + initialAttachmentPathsSnapshot + listOfNotNull(initialAttachmentPath))
            .distinct()
            .filter { it !in keepPaths }
        if (candidates.isNotEmpty()) {
            val appContext = context.applicationContext
            val cleanupScope = (appContext as? TimetableApplication)?.applicationScope
                ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
            cleanupScope.launch(Dispatchers.IO) {
                candidates.forEach { AttachmentStore.delete(appContext, it) }
            }
        }
    }

    val draftSettled = remember(noteKey) { booleanArrayOf(false) }

    val discardAndCancel: () -> Unit = {
        draftSettled[0] = true
        NoteDraftStore.clear(context, noteKey)
        val persistedPaths = initialAttachmentPathsSnapshot.toSet() + setOfNotNull(initialAttachmentPath)
        cleanupOrphanedAttachments(persistedPaths)
        onCancel()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val fallback = "Whiteboard_${System.currentTimeMillis() % 10000}.jpg"
            isCopyingAttachment = true
            coroutineScope.launch {
                val (displayName, copiedPath, mimeType, sizeBytes) = withContext(Dispatchers.IO) {
                    val name = AttachmentStore.queryDisplayName(context, uri) ?: fallback
                    val path = AttachmentStore.copyIntoPrivateStorage(context, uri, fallback)
                    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "image/*"
                    val fileSize = path?.let { AttachmentStore.resolveFile(context, it)?.length() } ?: 0L
                    listOf(name, path, mime, fileSize)
                }
                isCopyingAttachment = false
                val safeName = displayName as String
                val safePath = copiedPath as? String
                val safeMime = mimeType as? String
                val safeSize = sizeBytes as? Long ?: 0L
                if (safePath != null) {
                    val newItem = NoteAttachment(
                        noteKey = noteKey,
                        displayName = safeName,
                        relativePath = safePath,
                        mimeType = safeMime,
                        sizeBytes = safeSize
                    )
                    if (attachmentsList.none { it.relativePath == safePath }) {
                        attachmentsList.add(newItem)
                    }
                    syncPrimaryAttachmentMirror()
                    stagedNewPaths.add(safePath)
                    val cleanAlt = safeName.substringBeforeLast('.').replace('[', ' ').replace(']', ' ').ifBlank { "Image" }
                    val imageSnippet = "![$cleanAlt]($safePath)"
                    val currentText = contentValue.text
                    val pos = contentValue.selection.start.coerceIn(0, currentText.length)
                    val prefix = if (pos > 0 && currentText[pos - 1] != '\n') "\n\n" else ""
                    val updated = currentText.substring(0, pos) + prefix + imageSnippet + "\n" + currentText.substring(pos)
                    commitContentEdit(
                        TextFieldValue(
                            updated,
                            TextRange((pos + prefix.length + imageSnippet.length + 1).coerceIn(0, updated.length))
                        ),
                        true
                    )
                } else {
                    onAttachmentError?.invoke("Could not attach photo (file unreadable or over 25 MB)")
                }
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fallback = "Slides_${selectedCourse.ifBlank { "Lecture" }}.pdf"
            isCopyingAttachment = true
            coroutineScope.launch {
                val (displayName, copiedPath, mimeType, sizeBytes) = withContext(Dispatchers.IO) {
                    val name = AttachmentStore.queryDisplayName(context, uri) ?: fallback
                    val path = AttachmentStore.copyIntoPrivateStorage(context, uri, fallback)
                    val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                    val fileSize = path?.let { AttachmentStore.resolveFile(context, it)?.length() } ?: 0L
                    listOf(name, path, mime, fileSize)
                }
                isCopyingAttachment = false
                val safeName = displayName as String
                val safePath = copiedPath as? String
                val safeMime = mimeType as? String
                val safeSize = sizeBytes as? Long ?: 0L
                if (safePath != null) {
                    val newItem = NoteAttachment(
                        noteKey = noteKey,
                        displayName = safeName,
                        relativePath = safePath,
                        mimeType = safeMime,
                        sizeBytes = safeSize
                    )
                    if (attachmentsList.none { it.relativePath == safePath }) {
                        attachmentsList.add(newItem)
                    }
                    syncPrimaryAttachmentMirror()
                    stagedNewPaths.add(safePath)
                } else {
                    onAttachmentError?.invoke("Could not attach file (file unreadable or over 25 MB)")
                }
            }
        }
    }

    var showClassPicker by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showCoursePickerModal by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showTagPicker by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showFolderPicker by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showQuickCreateFolderDialog by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showTemplatesSheet by rememberSaveable(noteKey) { mutableStateOf(false) }
    var pendingTemplate by remember { mutableStateOf<NoteTemplate?>(null) }
    var pendingWikiLink by remember { mutableStateOf<String?>(null) }
    var showHelpSheet by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showDiscardConfirmDialog by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showCustomReminderDialog by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showDetailsSheet by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showOutlineSheet by rememberSaveable(noteKey) { mutableStateOf(false) }
    var showFlashcardsDialog by rememberSaveable(noteKey) { mutableStateOf(false) }
    val noteFlashcards = remember(contentValue.text, title, selectedCourse, noteKey) {
        NoteFlashcardEngine.extractFromMarkdown(
            markdown = contentValue.text,
            noteKey = noteKey,
            noteTitle = title.ifBlank { "Lecture Note" },
            courseCode = selectedCourse
        )
    }
    var showMoreMenu by remember(noteKey) { mutableStateOf(false) }
    var showFindBar by rememberSaveable(noteKey) { mutableStateOf(false) }
    var findQuery by rememberSaveable(noteKey) { mutableStateOf("") }
    var showReplaceBar by rememberSaveable(noteKey) { mutableStateOf(false) }
    var replaceQuery by rememberSaveable(noteKey) { mutableStateOf("") }
    var findMatchCase by rememberSaveable(noteKey) { mutableStateOf(false) }
    var activeFindMatchIdx by remember(noteKey) { mutableStateOf(0) }
    var isExportingPdf by remember(noteKey) { mutableStateOf(false) }

    val activeWikiLinkQuery = remember(contentValue.text, contentValue.selection) {
        if (contentValue.selection.collapsed) {
            findActiveWikiLinkQuery(contentValue.text, contentValue.selection.start)
        } else null
    }
    val activeSlashQuery = remember(contentValue.text, contentValue.selection, activeWikiLinkQuery) {
        if (activeWikiLinkQuery == null && contentValue.selection.collapsed) {
            findActiveSlashCommand(contentValue.text, contentValue.selection.start)
        } else null
    }
    val incomingBacklinks = remember(allNotes, initialNote?.naturalKey, title) {
        computeIncomingBacklinks(initialNote?.naturalKey, title, allNotes)
    }
    val unlinkedMentions = remember(allNotes, initialNote?.naturalKey, title) {
        computeUnlinkedMentions(initialNote?.naturalKey, title, allNotes)
    }
    val readingStats = remember(contentValue.text) {
        MarkdownUtils.computeNoteReadingStats(contentValue.text)
    }
    val findMatches = remember(contentValue.text, findQuery, findMatchCase) {
        findAllQueryOffsets(contentValue.text, findQuery, findMatchCase)
    }
    LaunchedEffect(findMatches.size) {
        if (findMatches.isEmpty()) activeFindMatchIdx = 0
        else if (activeFindMatchIdx >= findMatches.size) activeFindMatchIdx = 0
    }
    val jumpToCharOffset: (Int, Int) -> Unit = { start, len ->
        val safeStart = start.coerceIn(0, contentValue.text.length)
        val safeEnd = (safeStart + len).coerceIn(safeStart, contentValue.text.length)
        currentTab = if (useDesktopSplitWorkspace && currentTab == NoteEditorTab.PREVIEW) lastEditTab else NoteEditorTab.WRITE
        contentValue = contentValue.copy(selection = TextRange(safeStart, safeEnd))
        runCatching { editorFocusRequester.requestFocus() }
    }
    val replaceCurrentMatch: () -> Unit = {
        if (findMatches.isNotEmpty() && findQuery.isNotEmpty()) {
            val idx = activeFindMatchIdx.coerceIn(0, findMatches.lastIndex)
            val start = findMatches[idx]
            val end = (start + findQuery.length).coerceAtMost(contentValue.text.length)
            val nextText = contentValue.text.replaceRange(start, end, replaceQuery)
            val cursor = (start + replaceQuery.length).coerceIn(0, nextText.length)
            commitContentEdit(TextFieldValue(nextText, TextRange(cursor)), true)
        }
    }
    val replaceAllMatches: () -> Unit = {
        if (findMatches.isNotEmpty() && findQuery.isNotEmpty()) {
            val (nextText, replacedCount) = replaceAllQueryMatches(
                text = contentValue.text,
                query = findQuery,
                replacement = replaceQuery,
                matchCase = findMatchCase
            )
            if (replacedCount > 0) {
                commitContentEdit(TextFieldValue(nextText, TextRange(0)), true)
                Toast.makeText(
                    context,
                    "Replaced $replacedCount ${if (replacedCount == 1) "match" else "matches"}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    val exportMarkdownAction: () -> Unit = {
        NoteExportHelper.shareNoteAsMarkdown(
            context = context,
            title = title,
            courseCode = selectedCourse,
            content = contentValue.text
        ).onFailure {
            Toast.makeText(context, "Could not share note", Toast.LENGTH_SHORT).show()
        }
    }
    val exportPdfAction: () -> Unit = {
        if (!isExportingPdf) {
            isExportingPdf = true
            coroutineScope.launch {
                val res = NoteExportHelper.exportAndShareNoteAsPdf(
                    context = context,
                    title = title,
                    courseCode = selectedCourse,
                    content = contentValue.text
                )
                isExportingPdf = false
                res.onFailure {
                    Toast.makeText(context, "Could not export PDF", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val canScheduleClassAlert = attachedClassText.isNotBlank() ||
        WEEKDAY_IN_KEY_REGEX.containsMatchIn(initialNote?.naturalKey.orEmpty())

    val sizeStatus = remember(contentValue.text) {
        computeNoteSizeStatus(contentValue.text)
    }

    val currentAttachmentPaths = attachmentsList.map { it.relativePath }.toSet()
    val attachmentsModified = currentAttachmentPaths != initialAttachmentPathsSnapshot.toSet()

    val isModified = selectedCourse != initialCourse ||
        title != initialTitleVal ||
        contentValue.text != initialContentVal ||
        selectedAlarmMinutes != initialAlarm ||
        tag != initialTag ||
        attachedClassText != initialClassText ||
        attachmentName != initialAttachment ||
        attachmentPath != initialAttachmentPath ||
        attachmentsModified ||
        selectedFolderId != initialFolderId

    var autoSaveStatus by remember(noteKey) { mutableStateOf(NoteAutoSaveStatus.CLEAN) }
    var lastAutosavedSignature by remember(noteKey) { mutableStateOf<String?>(null) }
    val currentSnapshotSignature = remember(
        selectedCourse,
        title,
        contentValue.text,
        selectedAlarmMinutes,
        tag,
        attachedClassText,
        attachmentName,
        attachmentPath,
        currentAttachmentPaths,
        selectedFolderId
    ) {
        listOf(
            selectedCourse,
            title,
            contentValue.text,
            selectedAlarmMinutes?.toString().orEmpty(),
            tag,
            attachedClassText,
            attachmentName,
            attachmentPath.orEmpty(),
            currentAttachmentPaths.sorted().joinToString(","),
            selectedFolderId.orEmpty()
        ).joinToString("\u001F")
    }
    val hasUnsavedChangesAfterAutosave = isModified && currentSnapshotSignature != lastAutosavedSignature

    val latestIsModified by rememberUpdatedState(hasUnsavedChangesAfterAutosave)
    val latestCourse by rememberUpdatedState(selectedCourse)
    val latestTitle by rememberUpdatedState(title)
    val latestContent by rememberUpdatedState(contentValue.text)
    val latestTag by rememberUpdatedState(tag)
    val latestAttachedClass by rememberUpdatedState(attachedClassText)
    val latestAlarmMinutes by rememberUpdatedState(selectedAlarmMinutes)
    val latestAttachmentName by rememberUpdatedState(attachmentName)
    val latestAttachmentPath by rememberUpdatedState(attachmentPath)
    val latestFolderId by rememberUpdatedState(selectedFolderId)
    val latestInitialFolderId by rememberUpdatedState(initialFolderId)
    val latestAttachments by rememberUpdatedState(attachmentsList.toList())
    val latestCanScheduleAlarm by rememberUpdatedState(canScheduleClassAlert)
    val latestIsCopying by rememberUpdatedState(isCopyingAttachment)
    val latestSnapshotSignature by rememberUpdatedState(currentSnapshotSignature)
    val latestActiveNoteKey by rememberUpdatedState(activeNoteKey)
    val latestHasPersistedNote by rememberUpdatedState(hasPersistedNote)
    val latestOnAutoSave by rememberUpdatedState(onAutoSave)
    val latestOnFlushAutoSave by rememberUpdatedState(onFlushAutoSave)

    LaunchedEffect(hasUnsavedChangesAfterAutosave) {
        onDirtyChanged(hasUnsavedChangesAfterAutosave)
    }
    // Periodic auto-save: starts ~2s after edits begin and repeats every 2s until clean
    LaunchedEffect(noteKey, hasUnsavedChangesAfterAutosave, isCopyingAttachment) {
        if (hasUnsavedChangesAfterAutosave) {
            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
            while (latestIsModified && !draftSettled[0]) {
                delay(NotesViewModel.AUTO_SAVE_INTERVAL_MS)
                if (draftSettled[0] || latestIsCopying || !latestIsModified) break

                val snapshotSig = latestSnapshotSignature
                val folderChanged = latestFolderId != latestInitialFolderId
                val draftSnapshot = NoteDraft(
                    courseCode = latestCourse,
                    title = latestTitle,
                    content = latestContent,
                    tag = latestTag,
                    attachedClass = latestAttachedClass,
                    alarmMinutes = latestAlarmMinutes,
                    attachmentName = latestAttachmentName,
                    attachmentPath = latestAttachmentPath,
                    savedAt = System.currentTimeMillis(),
                    folderId = latestFolderId,
                    hasFolderOverride = folderChanged,
                    attachments = latestAttachments.map { it.toDraft() }
                )
                withContext(Dispatchers.IO) {
                    NoteDraftStore.save(context, noteKey, draftSnapshot)
                }

                val autoSaver = latestOnAutoSave
                if (autoSaver != null && !draftSettled[0] && !latestIsCopying) {
                    autoSaveStatus = NoteAutoSaveStatus.SAVING
                    val wasInitialCreate = !latestHasPersistedNote
                    val savedKey = autoSaver(
                        latestActiveNoteKey,
                        latestCourse,
                        latestTitle.ifBlank { "Untitled Note" },
                        latestContent,
                        if (latestCanScheduleAlarm) latestAlarmMinutes else null,
                        latestTag,
                        latestAttachedClass,
                        latestAttachmentName,
                        latestAttachmentPath,
                        latestFolderId,
                        folderChanged || wasInitialCreate,
                        latestAttachments,
                        !wasInitialCreate,
                        wasInitialCreate
                    )
                    if (savedKey != null) {
                        activeNoteKey = savedKey
                        hasPersistedNote = true
                        lastAutosavedSignature = snapshotSig
                        withContext(Dispatchers.IO) {
                            NoteDraftStore.clear(context, noteKey)
                            if (savedKey != noteKey) {
                                NoteDraftStore.clear(context, savedKey)
                            }
                        }
                        if (latestSnapshotSignature == snapshotSig) {
                            autoSaveStatus = NoteAutoSaveStatus.SAVED
                            break
                        } else {
                            autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                        }
                    } else {
                        autoSaveStatus = NoteAutoSaveStatus.UNSAVED
                    }
                } else if (autoSaver == null) {
                    break
                }
            }
        } else {
            if (lastAutosavedSignature == null) {
                autoSaveStatus = NoteAutoSaveStatus.CLEAN
            }
            withContext(Dispatchers.IO) {
                NoteDraftStore.clear(context, noteKey)
            }
        }
    }
    DisposableEffect(noteKey) {
        onDispose {
            onDirtyChanged(false)
            if (!draftSettled[0] && latestIsModified && !latestIsCopying) {
                val folderChanged = latestFolderId != latestInitialFolderId
                val draftSnapshot = NoteDraft(
                    courseCode = latestCourse,
                    title = latestTitle,
                    content = latestContent,
                    tag = latestTag,
                    attachedClass = latestAttachedClass,
                    alarmMinutes = latestAlarmMinutes,
                    attachmentName = latestAttachmentName,
                    attachmentPath = latestAttachmentPath,
                    savedAt = System.currentTimeMillis(),
                    folderId = latestFolderId,
                    hasFolderOverride = folderChanged,
                    attachments = latestAttachments.map { it.toDraft() }
                )
                val flusher = latestOnFlushAutoSave
                if (flusher != null) {
                    val wasInitialCreate = !latestHasPersistedNote
                    val targetKey = latestActiveNoteKey
                    val appCtx = context.applicationContext
                    NoteDraftStore.save(appCtx, noteKey, draftSnapshot)
                    flusher(
                        targetKey,
                        latestCourse,
                        latestTitle.ifBlank { "Untitled Note" },
                        latestContent,
                        if (latestCanScheduleAlarm) latestAlarmMinutes else null,
                        latestTag,
                        latestAttachedClass,
                        latestAttachmentName,
                        latestAttachmentPath,
                        latestFolderId,
                        folderChanged || wasInitialCreate,
                        latestAttachments,
                        !wasInitialCreate,
                        wasInitialCreate
                    ) { savedKey ->
                        if (savedKey != null) {
                            NoteDraftStore.clear(appCtx, noteKey)
                            if (savedKey != noteKey) NoteDraftStore.clear(appCtx, savedKey)
                        }
                    }
                } else {
                    NoteDraftStore.save(context, noteKey, draftSnapshot)
                }
            }
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val handleBackPress: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
        if (isCopyingAttachment) {
            showDiscardConfirmDialog = true
        } else if (hasUnsavedChangesAfterAutosave) {
            val flusher = onFlushAutoSave
            if (flusher != null) {
                val finalAttachments = attachmentsList.toList()
                val finalAttachmentName = finalAttachments.firstOrNull()?.displayName ?: attachmentName
                val finalAttachmentPath = finalAttachments.firstOrNull()?.relativePath ?: attachmentPath
                val folderChanged = selectedFolderId != initialFolderId
                val wasInitialCreate = !hasPersistedNote
                val appCtx = context.applicationContext
                draftSettled[0] = true
                flusher(
                    activeNoteKey,
                    selectedCourse,
                    title.ifBlank { "Untitled Note" },
                    contentValue.text,
                    if (canScheduleClassAlert) selectedAlarmMinutes else null,
                    tag,
                    attachedClassText,
                    finalAttachmentName,
                    finalAttachmentPath,
                    selectedFolderId,
                    folderChanged || wasInitialCreate,
                    finalAttachments,
                    !wasInitialCreate,
                    wasInitialCreate
                ) { savedKey ->
                    if (savedKey != null) {
                        NoteDraftStore.clear(appCtx, noteKey)
                        if (savedKey != noteKey) NoteDraftStore.clear(appCtx, savedKey)
                    }
                }
                val keepPaths = finalAttachments.map { it.relativePath }.toSet() + setOfNotNull(finalAttachmentPath)
                cleanupOrphanedAttachments(keepPaths)
                onCancel()
            } else {
                showDiscardConfirmDialog = true
            }
        } else if (hasPersistedNote && lastAutosavedSignature != null) {
            draftSettled[0] = true
            NoteDraftStore.clear(context, noteKey)
            if (activeNoteKey != noteKey) NoteDraftStore.clear(context, activeNoteKey)
            val keepPaths = attachmentsList.map { it.relativePath }.toSet() + setOfNotNull(attachmentPath)
            cleanupOrphanedAttachments(keepPaths)
            onCancel()
        } else {
            discardAndCancel()
        }
    }

    BackHandler(enabled = true, onBack = handleBackPress)

    val applyMarkdown: (String, String, String) -> Unit = { prefix, suffix, defaultPlaceholder ->
        val text = contentValue.text
        val selection = contentValue.selection
        if (selection.start != selection.end) {
            val selectedText = text.substring(selection.start, selection.end)
            val newText = text.substring(0, selection.start) + prefix + selectedText + suffix + text.substring(selection.end)
            val newCursor = selection.end + prefix.length + suffix.length
            commitContentEdit(TextFieldValue(text = newText, selection = TextRange(newCursor)), true)
        } else {
            val newText = text.substring(0, selection.start) + prefix + defaultPlaceholder + suffix + text.substring(selection.start)
            val newStart = selection.start + prefix.length
            val newEnd = newStart + defaultPlaceholder.length
            commitContentEdit(TextFieldValue(text = newText, selection = TextRange(newStart, newEnd)), true)
        }
    }

    val insertLinePrefix: (String) -> Unit = { linePrefix ->
        val text = contentValue.text
        val insertPos = contentValue.selection.start
        val needsLeadingNewline = insertPos > 0 && text[insertPos - 1] != '\n'
        val insertion = if (needsLeadingNewline) "\n$linePrefix" else linePrefix
        val newText = text.substring(0, insertPos) + insertion + text.substring(insertPos)
        commitContentEdit(TextFieldValue(text = newText, selection = TextRange(insertPos + insertion.length)), true)
    }

    val insertSnippet: (String) -> Unit = { snippet ->
        val text = contentValue.text
        val insertPos = contentValue.selection.start
        val needsLeadingNewline = insertPos > 0 && text[insertPos - 1] != '\n' && !snippet.startsWith("\n")
        val insertion = if (needsLeadingNewline) "\n$snippet" else snippet
        val newText = text.substring(0, insertPos) + insertion + text.substring(insertPos)
        commitContentEdit(TextFieldValue(text = newText, selection = TextRange(insertPos + insertion.length)), true)
    }

    val insertDateStamp: () -> Unit = {
        val formatter = SimpleDateFormat("EEEE, MMM d, yyyy", Locale.getDefault())
        insertSnippet("**${formatter.format(Date())}**\n")
    }

    val toggleChecklistInPreview: (Int) -> Unit = { lineIndex ->
        commitContentEdit(contentValue.copy(text = MarkdownUtils.toggleChecklistAt(contentValue.text, lineIndex)), true)
    }

    val wordsCount = remember(contentValue.text) {
        contentValue.text.trim().split("\\s+".toRegex()).filter { it.isNotBlank() }.size
    }
    val charsCount = remember(contentValue.text) { contentValue.text.length }
    val checklistProgress = remember(contentValue.text) {
        MarkdownUtils.countChecklistProgress(contentValue.text)
    }

    val scrollState = rememberScrollState()

    if (showDiscardConfirmDialog) {
        DiscardNoteConfirmDialog(
            onDiscard = {
                showDiscardConfirmDialog = false
                discardAndCancel()
            },
            onDismiss = { showDiscardConfirmDialog = false }
        )
    }

    if (showCoursePickerModal) {
        NoteCoursePickerDialog(
            selectedCourse = selectedCourse,
            availableCourses = availableCourses,
            onSelectCourse = {
                courseExplicitlySelected = true
                selectedCourse = it
            },
            onDismiss = { showCoursePickerModal = false }
        )
    }

    if (showTagPicker) {
        NoteTagPickerDialog(
            currentTag = tag,
            onSelectTag = { tag = it },
            onDismiss = { showTagPicker = false }
        )
    }

    if (showClassPicker) {
        NoteClassPickerDialog(
            attachedClassText = attachedClassText,
            selectedCourse = selectedCourse,
            timetableClasses = timetableClasses,
            onDetachClass = {
                attachedClassText = ""
                attachedLocation = ""
                lecturer = ""
                if (!WEEKDAY_IN_KEY_REGEX.containsMatchIn(initialNote?.naturalKey.orEmpty())) {
                    selectedAlarmMinutes = null
                }
            },
            onAttachClass = { classText, locText, lectName ->
                attachedClassText = classText
                attachedLocation = locText
                lecturer = lectName
            },
            onDismiss = { showClassPicker = false }
        )
    }

    val applyTemplate: (NoteTemplate) -> Unit = { tpl ->
        val todayFormatted = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())
        if (title.isBlank() || title == "New Note") {
            title = tpl.defaultTitle
                .replace("[Course Code]", selectedCourse)
                .replace("[Topic / Unit]", selectedCourse)
                .replace("[Experiment / Task]", selectedCourse)
                .replace("[Assignment Title]", selectedCourse)
                .replace("[Subject]", selectedCourse)
        }
        tag = tpl.tag
        val topicVal = title.takeIf {
            it.isNotBlank() &&
                !it.startsWith("Lecture:") &&
                !it.startsWith("Lab Practical:") &&
                !it.startsWith("Coursework:") &&
                !it.startsWith("Quick Notes:")
        } ?: selectedCourse
        val lecturerVal = lecturer.ifBlank { "Lecturer" }
        val roomVal = attachedLocation.removePrefix("📍").trim().ifBlank { "Lecture Hall" }
        val filledContent = tpl.content
            .replace("[Course Code]", selectedCourse)
            .replace("[Topic / Unit Title]", topicVal)
            .replace("[Topic / Unit]", topicVal)
            .replace("[Experiment Name]", topicVal)
            .replace("[Experiment / Task]", topicVal)
            .replace("[Station #]", "Group A / Station 1")
            .replace("[Assignment Title]", topicVal)
            .replace("[Due Date & Time]", "TBD")
            .replace("[Subject]", topicVal)
            .replace("[Lecturer Name]", lecturerVal)
            .replace("[Lecture Room]", roomVal)
            .replace("[Date]", todayFormatted)
        commitContentEdit(TextFieldValue(text = filledContent, selection = TextRange(filledContent.length)), true)
    }

    if (showTemplatesSheet) {
        NoteTemplatesBottomSheet(
            onDismiss = { showTemplatesSheet = false },
            onSelectTemplate = { tpl ->
                if (contentValue.text.isBlank()) applyTemplate(tpl) else pendingTemplate = tpl
            }
        )
    }

    if (pendingTemplate != null) {
        val targetTemplate = pendingTemplate!!
        NoteTemplateConfirmDialog(
            targetTemplate = targetTemplate,
            onConfirmReplace = {
                applyTemplate(targetTemplate)
                pendingTemplate = null
            },
            onDismiss = { pendingTemplate = null }
        )
    }

    if (showHelpSheet) {
        MarkdownHelpBottomSheet(
            onDismiss = { showHelpSheet = false },
            onInsertSnippet = insertSnippet
        )
    }

    if (showFolderPicker) {
        MoveToFolderSheet(
            title = "Move Note to Folder",
            currentFolderId = selectedFolderId,
            allFolders = availableFolders,
            folderTree = folderTree,
            onDismiss = { showFolderPicker = false },
            onSelectFolder = { destId ->
                selectedFolderId = destId
                showFolderPicker = false
                if (hasPersistedNote) {
                    onFolderChanged?.invoke(destId)
                }
            },
            onCreateNewFolder = {
                showFolderPicker = false
                if (onCreateFolderQuick != null) {
                    showQuickCreateFolderDialog = true
                }
            }
        )
    }

    if (showQuickCreateFolderDialog && onCreateFolderQuick != null) {
        CreateOrEditFolderDialog(
            existingFolder = null,
            initialParentId = selectedFolderId,
            allFolders = availableFolders,
            onDismiss = { showQuickCreateFolderDialog = false },
            onConfirm = { name, parentId, colorHex ->
                showQuickCreateFolderDialog = false
                onCreateFolderQuick(name, parentId, colorHex)
            }
        )
    }

    val saveNoteAction: () -> Unit = {
        if (!isCopyingAttachment) {
            focusManager.clearFocus()
            keyboardController?.hide()
            val finalAttachments = attachmentsList.toList()
            val finalAttachmentName = finalAttachments.firstOrNull()?.displayName ?: attachmentName
            val finalAttachmentPath = finalAttachments.firstOrNull()?.relativePath ?: attachmentPath
            draftSettled[0] = true
            NoteDraftStore.clear(context, noteKey)
            if (activeNoteKey != noteKey) NoteDraftStore.clear(context, activeNoteKey)
            onFolderChanged?.invoke(selectedFolderId)
            onSaveAttachmentsChanged?.invoke(finalAttachments)
            onSave(
                if (hasPersistedNote) activeNoteKey else null,
                selectedCourse,
                title.ifBlank { "Untitled Note" },
                contentValue.text,
                if (canScheduleClassAlert) selectedAlarmMinutes else null,
                tag,
                attachedClassText,
                finalAttachmentName,
                finalAttachmentPath
            )
            val keepPaths = finalAttachments.map { it.relativePath }.toSet() + setOfNotNull(finalAttachmentPath)
            cleanupOrphanedAttachments(keepPaths)
        }
    }

    val handleWikiLinkRequest: (String) -> Unit = { linkTitle ->
        if (onWikiLinkExists != null && !onWikiLinkExists(linkTitle)) {
            Toast.makeText(context, "Linked note \"$linkTitle\" not found", Toast.LENGTH_SHORT).show()
        } else if (hasUnsavedChangesAfterAutosave) {
            pendingWikiLink = linkTitle
        } else {
            draftSettled[0] = true
            NoteDraftStore.clear(context, noteKey)
            val persistedPaths = initialAttachmentPathsSnapshot.toSet() + setOfNotNull(initialAttachmentPath)
            cleanupOrphanedAttachments(persistedPaths)
            onWikiLinkClick?.invoke(linkTitle)
        }
    }

    if (pendingWikiLink != null) {
        val targetLink = pendingWikiLink!!
        UnsavedWikiLinkNavigationDialog(
            targetTitle = targetLink,
            onSaveAndOpen = {
                pendingWikiLink = null
                if (onWikiLinkExists != null && !onWikiLinkExists(targetLink)) {
                    Toast.makeText(context, "Linked note \"$targetLink\" not found", Toast.LENGTH_SHORT).show()
                } else {
                    saveNoteAction()
                    onWikiLinkClick?.invoke(targetLink)
                }
            },
            onDiscardAndOpen = {
                pendingWikiLink = null
                draftSettled[0] = true
                NoteDraftStore.clear(context, noteKey)
                val persistedPaths = initialAttachmentPathsSnapshot.toSet() + setOfNotNull(initialAttachmentPath)
                cleanupOrphanedAttachments(persistedPaths)
                onWikiLinkClick?.invoke(targetLink)
            },
            onDismiss = { pendingWikiLink = null }
        )
    }

    val effectiveTab = if (!useDesktopSplitWorkspace && currentTab == NoteEditorTab.SPLIT) NoteEditorTab.WRITE else currentTab
    val hasEditorOverlayOpen = showTemplatesSheet || showHelpSheet || showCoursePickerModal ||
        showTagPicker || showFolderPicker || showQuickCreateFolderDialog || showClassPicker ||
        showCustomReminderDialog || showDiscardConfirmDialog || showDetailsSheet ||
        showOutlineSheet || pendingWikiLink != null

    LaunchedEffect(effectiveTab, hasEditorOverlayOpen) {
        if (!hasEditorOverlayOpen) {
            if (effectiveTab == NoteEditorTab.PREVIEW) {
                editorHasFocus = false
                runCatching { editorShellFocusRequester.requestFocus() }
            }
        }
    }

    val applyLineEdit: (MarkdownUtils.TextEditResult) -> Unit = { result ->
        if (result.text != contentValue.text ||
            result.selectionStart != contentValue.selection.start ||
            result.selectionEnd != contentValue.selection.end
        ) {
            commitContentEdit(
                TextFieldValue(
                    text = result.text,
                    selection = TextRange(result.selectionStart, result.selectionEnd)
                ),
                true
            )
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .focusRequester(editorShellFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
                val cmd = (event.isCtrlPressed || event.isMetaPressed) && !event.isAltPressed
                val shift = event.isShiftPressed
                val alt = event.isAltPressed
                val canEditBody = effectiveTab != NoteEditorTab.PREVIEW && editorHasFocus && !hasEditorOverlayOpen
                when {
                    cmd && !shift && !hasEditorOverlayOpen && event.key == Key.S -> {
                        saveNoteAction()
                        true
                    }
                    cmd && shift && canEditBody && event.key == Key.S -> {
                        applyMarkdown("~~", "~~", "Strikethrough")
                        true
                    }
                    cmd && !shift && event.key == Key.E && !hasEditorOverlayOpen -> {
                        currentTab = if (effectiveTab == NoteEditorTab.PREVIEW) {
                            if (useDesktopSplitWorkspace) lastEditTab else NoteEditorTab.WRITE
                        } else {
                            lastEditTab = effectiveTab
                            NoteEditorTab.PREVIEW
                        }
                        true
                    }
                    cmd && !shift && event.key == Key.O && onOpenQuickSwitcher != null && !hasEditorOverlayOpen -> {
                        onOpenQuickSwitcher()
                        true
                    }
                    cmd && !shift && event.key == Key.F && !hasEditorOverlayOpen -> {
                        showFindBar = !showFindBar
                        true
                    }
                    cmd && effectiveTab != NoteEditorTab.PREVIEW && !hasEditorOverlayOpen && event.key == Key.Z -> {
                        if (shift) performRedo() else performUndo()
                        true
                    }
                    cmd && effectiveTab != NoteEditorTab.PREVIEW && !hasEditorOverlayOpen && event.key == Key.Y -> {
                        performRedo()
                        true
                    }
                    cmd && !shift && canEditBody && event.key == Key.B -> {
                        applyMarkdown("**", "**", "Bold text")
                        true
                    }
                    cmd && !shift && canEditBody && event.key == Key.I -> {
                        applyMarkdown("*", "*", "Italic text")
                        true
                    }
                    cmd && !shift && canEditBody && event.key == Key.K -> {
                        applyMarkdown("[[", "]]", "Course Note")
                        true
                    }
                    cmd && canEditBody && (event.key == Key.Grave || (shift && event.key == Key.K)) -> {
                        applyMarkdown("`", "`", "code")
                        true
                    }
                    cmd && shift && canEditBody && event.key == Key.H -> {
                        applyMarkdown("==", "==", "highlight")
                        true
                    }
                    cmd && !shift && canEditBody && event.key == Key.L -> {
                        applyLineEdit(
                            MarkdownUtils.toggleTaskCheckboxInSelection(
                                contentValue.text,
                                contentValue.selection.min,
                                contentValue.selection.max
                            )
                        )
                        true
                    }
                    cmd && !shift && canEditBody && event.key == Key.D -> {
                        applyLineEdit(
                            MarkdownUtils.deleteLinesInSelection(
                                contentValue.text,
                                contentValue.selection.min,
                                contentValue.selection.max
                            )
                        )
                        true
                    }
                    !cmd && !alt && canEditBody && event.key == Key.Tab -> {
                        val res = if (shift) {
                            MarkdownUtils.outdentLinesInSelection(
                                contentValue.text,
                                contentValue.selection.min,
                                contentValue.selection.max
                            )
                        } else {
                            MarkdownUtils.indentLinesInSelection(
                                contentValue.text,
                                contentValue.selection.min,
                                contentValue.selection.max
                            )
                        }
                        applyLineEdit(res)
                        true
                    }
                    cmd && !shift && !hasEditorOverlayOpen && event.key == Key.Slash -> {
                        if (useDesktopSplitWorkspace) {
                            if (showDesktopInspector && desktopDrawer == DesktopInspectorDrawer.GUIDE) {
                                desktopDrawer = DesktopInspectorDrawer.DETAILS
                            } else {
                                showDesktopInspector = true
                                desktopDrawer = DesktopInspectorDrawer.GUIDE
                            }
                        } else {
                            showHelpSheet = !showHelpSheet
                        }
                        true
                    }
                    event.key == Key.Escape -> {
                        when {
                            pendingWikiLink != null -> {
                                pendingWikiLink = null
                                true
                            }
                            useDesktopSplitWorkspace && showDesktopInspector && desktopDrawer != DesktopInspectorDrawer.DETAILS -> {
                                desktopDrawer = DesktopInspectorDrawer.DETAILS
                                true
                            }
                            useDesktopSplitWorkspace && showDesktopInspector -> {
                                showDesktopInspector = false
                                true
                            }
                            !showTemplatesSheet && !showHelpSheet && !showCoursePickerModal && !showTagPicker && !showFolderPicker && !showQuickCreateFolderDialog && !showClassPicker && !showCustomReminderDialog && !showDiscardConfirmDialog -> {
                                handleBackPress()
                                true
                            }
                            else -> false
                        }
                    }
                    else -> false
                }
            } else false
        },
        topBar = {
            NoteEditorTopBar(
                context = context,
                isNewNote = initialNote == null,
                title = title,
                selectedCourse = selectedCourse,
                selectedFolderLabel = selectedFolderBreadcrumb ?: selectedFolderLabel,
                showFolderPickerControl = showFolderPickerControl,
                selectedFolderId = selectedFolderId,
                contentText = contentValue.text,
                autoSaveStatus = autoSaveStatus,
                sizeStatus = sizeStatus,
                effectiveTab = effectiveTab,
                useDesktopSplitWorkspace = useDesktopSplitWorkspace,
                windowInfo = windowInfo,
                reducedMotion = reducedMotion,
                showFindBar = showFindBar,
                showDesktopInspector = showDesktopInspector,
                showMoreMenu = showMoreMenu,
                isExportingPdf = isExportingPdf,
                isCopyingAttachment = isCopyingAttachment,
                onBack = handleBackPress,
                onOpenFolderPicker = { showFolderPicker = true },
                onSelectTab = { currentTab = it },
                onToggleFindBar = { showFindBar = !showFindBar },
                onToggleInspector = { showDesktopInspector = !showDesktopInspector },
                onSetShowMoreMenu = { showMoreMenu = it },
                onOpenOutline = { showOutlineSheet = true },
                onOpenDetails = { showDetailsSheet = true },
                onOpenTemplates = { showTemplatesSheet = true },
                onExportMarkdown = exportMarkdownAction,
                onExportPdf = exportPdfAction,
                flashcardCount = noteFlashcards.size,
                onStudyFlashcards = { showFlashcardsDialog = true },
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                onUndo = performUndo,
                onRedo = performRedo,
                onSave = saveNoteAction,
                onClearFocusForWrite = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }
            )
        },
        bottomBar = {
            if (!useDesktopSplitWorkspace && effectiveTab == NoteEditorTab.WRITE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .navigationBarsPadding()
                ) {
                    val activeWiki = activeWikiLinkQuery
                    val activeSlash = activeSlashQuery
                    if (activeWiki != null) {
                        WikiLinkAutocompleteStrip(
                            query = activeWiki.query,
                            allNotes = allNotes,
                            currentNoteKey = initialNote?.naturalKey,
                            onSelectNoteTitle = { pickedTitle ->
                                commitContentEdit(applyWikiLinkSuggestion(contentValue, activeWiki, pickedTitle), true)
                            }
                        )
                    } else if (activeSlash != null) {
                        NoteSlashCommandPalette(
                            query = activeSlash.query,
                            onSelectCommand = { cmd ->
                                commitContentEdit(applySlashCommand(contentValue, activeSlash, cmd), true)
                            }
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                        shadowElevation = 4.dp,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                            MarkdownFormattingToolbar(
                                isDark = isDark,
                                applyMarkdown = applyMarkdown,
                                insertLinePrefix = insertLinePrefix,
                                insertSnippet = insertSnippet,
                                insertDateStamp = insertDateStamp
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (useDesktopSplitWorkspace) {
            val openUrlAction: (String) -> Unit = { rawUrl ->
                val safeUrl = MarkdownUtils.sanitizeWebUrl(rawUrl)
                if (safeUrl == null) {
                    onAttachmentError?.invoke("Unsupported or invalid link")
                } else {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
                    } catch (_: Exception) {
                        onAttachmentError?.invoke("Unable to open link")
                    }
                }
            }
            val openAttachmentAction: () -> Unit = {
                val path = attachmentPath
                val uri = if (path != null) AttachmentStore.contentUriFor(context, path) else null
                if (uri == null) {
                    onAttachmentError?.invoke("Attachment file is missing")
                } else {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        onAttachmentError?.invoke("No app can open this file")
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = if (effectiveTab == NoteEditorTab.SPLIT || showDesktopInspector) 1520.dp else 860.dp)
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // LEFT/CENTER EDITOR PANE
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it },
                            textStyle = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            decorationBox = { innerTextField ->
                                if (title.isEmpty()) {
                                    Text(
                                        "Enter note title or lecture topic...",
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                    )
                                }
                                innerTextField()
                            }
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        val dockedInspectorVisible = showDesktopInspector && windowInfo.isWideWorkspace

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AssistChip(
                                onClick = { showCoursePickerModal = true },
                                leadingIcon = { Icon(Icons.Outlined.School, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                label = { Text(selectedCourse.ifBlank { "Select Course" }, fontWeight = FontWeight.SemiBold, fontSize = 12.sp) },
                                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.desktopHandCursor()
                            )
                            if (showFolderPickerControl) {
                                AssistChip(
                                    onClick = { showFolderPicker = true },
                                    leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text(selectedFolderLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.desktopHandCursor().testTag("editor_folder_chip")
                                )
                            }
                            AssistChip(
                                onClick = { showTagPicker = true },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                label = { Text(tag, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.desktopHandCursor()
                            )
                            if (!dockedInspectorVisible) {
                                AssistChip(
                                    onClick = { showClassPicker = true },
                                    leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                    label = {
                                        Text(
                                            if (attachedClassText.isNotBlank()) attachedClassText.substringBefore(" · ") else "Attach Class",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 220.dp)
                                        )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.desktopHandCursor()
                                )
                                AssistChip(
                                    onClick = {
                                        if (canScheduleClassAlert) {
                                            showCustomReminderDialog = true
                                        } else {
                                            showClassPicker = true
                                        }
                                    },
                                    leadingIcon = { Icon(Icons.Outlined.Alarm, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                    label = {
                                        val alertText = if (selectedAlarmMinutes != null) "${selectedAlarmMinutes}m alert" else "Add Alert"
                                        Text(alertText, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.desktopHandCursor()
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
                                if (effectiveTab != NoteEditorTab.PREVIEW || !dockedInspectorVisible) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (effectiveTab != NoteEditorTab.PREVIEW) {
                                            FilterChip(
                                                selected = showDesktopFormattingBar,
                                                onClick = { showDesktopFormattingBar = !showDesktopFormattingBar },
                                                label = {
                                                    Text(
                                                        "Format",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                },
                                                modifier = Modifier.desktopHandCursor().testTag("note_editor_format_toggle")
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.width(1.dp))
                                        }
                                        if (!dockedInspectorVisible) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                AssistChip(
                                                    onClick = {
                                                        showDesktopInspector = true
                                                        desktopDrawer = DesktopInspectorDrawer.TEMPLATES
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Default.AutoAwesome,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            "Templates",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.desktopHandCursor()
                                                )
                                                AssistChip(
                                                    onClick = {
                                                        showDesktopInspector = true
                                                        desktopDrawer = DesktopInspectorDrawer.GUIDE
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.AutoMirrored.Outlined.HelpOutline,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    },
                                                    label = {
                                                        Text(
                                                            "Guide",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            maxLines = 1,
                                                            softWrap = false
                                                        )
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier.desktopHandCursor()
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = if (effectiveTab == NoteEditorTab.SPLIT) "Markdown · Split" else "Markdown",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                    Spacer(modifier = Modifier.height(10.dp))
                                }

                                AnimatedVisibility(visible = showFindBar) {
                                    Column {
                                        InNoteFindBar(
                                            query = findQuery,
                                            matchCount = findMatches.size,
                                            activeMatchIndex = activeFindMatchIdx,
                                            onQueryChange = {
                                                findQuery = it
                                                activeFindMatchIdx = 0
                                            },
                                            onPrevious = {
                                                if (findMatches.isNotEmpty()) {
                                                    val prev = if (activeFindMatchIdx <= 0) findMatches.lastIndex else activeFindMatchIdx - 1
                                                    activeFindMatchIdx = prev
                                                    jumpToCharOffset(findMatches[prev], findQuery.length)
                                                }
                                            },
                                            onNext = {
                                                if (findMatches.isNotEmpty()) {
                                                    val next = (activeFindMatchIdx + 1) % findMatches.size
                                                    activeFindMatchIdx = next
                                                    jumpToCharOffset(findMatches[next], findQuery.length)
                                                }
                                            },
                                            onClose = {
                                                showFindBar = false
                                                showReplaceBar = false
                                                findQuery = ""
                                            },
                                            showReplace = showReplaceBar,
                                            onToggleReplace = { showReplaceBar = !showReplaceBar },
                                            replaceText = replaceQuery,
                                            onReplaceTextChange = { replaceQuery = it },
                                            onReplaceCurrent = replaceCurrentMatch,
                                            onReplaceAll = replaceAllMatches,
                                            matchCase = findMatchCase,
                                            onToggleMatchCase = { findMatchCase = !findMatchCase }
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                }

                                val activeDesktopWiki = activeWikiLinkQuery
                                val activeDesktopSlash = activeSlashQuery
                                if (activeDesktopWiki != null && effectiveTab != NoteEditorTab.PREVIEW) {
                                    WikiLinkAutocompleteStrip(
                                        query = activeDesktopWiki.query,
                                        allNotes = allNotes,
                                        currentNoteKey = initialNote?.naturalKey,
                                        onSelectNoteTitle = { pickedTitle ->
                                            commitContentEdit(applyWikiLinkSuggestion(contentValue, activeDesktopWiki, pickedTitle), true)
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                } else if (activeDesktopSlash != null && effectiveTab != NoteEditorTab.PREVIEW) {
                                    NoteSlashCommandPalette(
                                        query = activeDesktopSlash.query,
                                        onSelectCommand = { cmd ->
                                            commitContentEdit(applySlashCommand(contentValue, activeDesktopSlash, cmd), true)
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                }

                                AnimatedVisibility(visible = effectiveTab != NoteEditorTab.PREVIEW && showDesktopFormattingBar) {
                                    Column {
                                        MarkdownFormattingToolbar(
                                            isDark = isDark,
                                            applyMarkdown = applyMarkdown,
                                            insertLinePrefix = insertLinePrefix,
                                            insertSnippet = insertSnippet,
                                            insertDateStamp = insertDateStamp,
                                            canUndo = undoStack.isNotEmpty(),
                                            canRedo = redoStack.isNotEmpty(),
                                            onUndo = performUndo,
                                            onRedo = performRedo
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                    }
                                }

                                val liveTransformation = remember(isDark, primaryColor) {
                                    MarkdownLiveVisualTransformation(isDark, primaryColor)
                                }

                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    if (effectiveTab == NoteEditorTab.WRITE || effectiveTab == NoteEditorTab.SPLIT) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState())
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    try { editorFocusRequester.requestFocus() } catch (e: Exception) {
                                                        if (com.lectures.BuildConfig.DEBUG) {
                                                            android.util.Log.d("NoteEditorScreen", "Editor focus request ignored: ${e.message}")
                                                        }
                                                    }
                                                }
                                        ) {
                                            BasicTextField(
                                                value = contentValue,
                                                onValueChange = { commitContentEdit(continueMarkdownListOnNewline(contentValue.text, it), false) },
                                                visualTransformation = liveTransformation,
                                                textStyle = TextStyle(fontSize = 15.sp, lineHeight = 24.sp, color = MaterialTheme.colorScheme.onSurface),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 360.dp)
                                                    .focusRequester(editorFocusRequester)
                                                    .onFocusChanged { editorHasFocus = it.isFocused }
                                                    .testTag("note_content_editor"),
                                                decorationBox = { innerTextField ->
                                                    if (contentValue.text.isEmpty()) {
                                                        Text(
                                                            "Start taking lecture notes, revision points, or checklists...\n• Live Markdown highlighting & live right preview\n• Ctrl+S save · Ctrl+E preview · Ctrl+L checkbox · Ctrl+K [[link]]",
                                                            fontSize = 14.sp,
                                                            lineHeight = 22.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                        )
                                                    }
                                                    innerTextField()
                                                }
                                            )
                                        }
                                    }

                                    if (effectiveTab == NoteEditorTab.SPLIT) {
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .fillMaxHeight()
                                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                        )
                                    }

                                    if (effectiveTab == NoteEditorTab.PREVIEW || effectiveTab == NoteEditorTab.SPLIT) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState())
                                                .testTag("note_live_preview_pane")
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("LIVE PREVIEW", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, letterSpacing = 0.5.sp)
                                                if (checklistProgress != null) {
                                                    val (done, total) = checklistProgress
                                                    val ext = LocalExtendedColors.current
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(if (done == total) ext.successBg else MaterialTheme.colorScheme.primaryContainer)
                                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                                    ) {
                                                        Text(
                                                            "☑ $done / $total",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (done == total) ext.successText else MaterialTheme.colorScheme.onPrimaryContainer
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                            Spacer(modifier = Modifier.height(10.dp))
                                            MarkdownViewer(
                                                markdown = contentValue.text,
                                                onToggleChecklist = toggleChecklistInPreview,
                                                onWikiLinkClick = handleWikiLinkRequest,
                                                onWikiLinkExists = onWikiLinkExists,
                                                onUrlClick = openUrlAction
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Ctrl+S Save · Ctrl+E Preview · Ctrl+L Task · Ctrl+O Switch · Ctrl+/ Guide", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text("$wordsCount words · $charsCount chars", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    val inspectorBody: @Composable () -> Unit = {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(horizontal = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(
                                    DesktopInspectorDrawer.OUTLINE to "Outline",
                                    DesktopInspectorDrawer.DETAILS to "Details",
                                    DesktopInspectorDrawer.TEMPLATES to "Templates",
                                    DesktopInspectorDrawer.GUIDE to "Guide"
                                ).forEach { (drawerMode, label) ->
                                    val active = desktopDrawer == drawerMode
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 48.dp)
                                            .desktopHandCursor()
                                            .selectable(
                                                selected = active,
                                                role = Role.Tab,
                                                onClick = { desktopDrawer = drawerMode }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (active) MaterialTheme.colorScheme.primaryContainer
                                                    else Color.Transparent
                                                )
                                                .desktopHoverable(enabled = !active)
                                                .padding(horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            AnimatedContent(
                                targetState = desktopDrawer,
                                transitionSpec = { MotionSpec.fadeTransform(reducedMotion = reducedMotion) },
                                modifier = Modifier.weight(1f),
                                label = "note_inspector_drawer_switch"
                            ) { activeDrawer ->
                                when (activeDrawer) {
                                    DesktopInspectorDrawer.OUTLINE -> {
                                        val headings = remember(contentValue.text) { extractMarkdownHeadings(contentValue.text) }
                                        val links = remember(contentValue.text) { extractWikiLinkTargets(contentValue.text) }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text("OUTLINE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.6.sp)
                                            if (headings.isEmpty()) {
                                                Text("Add # headings to build an outline.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            } else {
                                                headings.forEach { heading ->
                                                    Text(
                                                        text = heading.title,
                                                        fontSize = if (heading.level == 1) 13.sp else 12.sp,
                                                        fontWeight = if (heading.level == 1) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (heading.level == 1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .clickable {
                                                                val offset = lineIndexToCharOffset(contentValue.text, heading.lineIndex)
                                                                jumpToCharOffset(offset, 0)
                                                            }
                                                            .padding(start = ((heading.level - 1) * 10).dp, top = 6.dp, bottom = 6.dp, end = 6.dp)
                                                            .desktopHandCursor()
                                                    )
                                                }
                                            }
                                            if (links.isNotEmpty()) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                Text("WIKI LINKS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.6.sp)
                                                links.forEach { link ->
                                                    Text(
                                                        text = "[[$link]]",
                                                        fontSize = 12.sp,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { handleWikiLinkRequest(link) }
                                                            .padding(vertical = 4.dp)
                                                            .desktopHandCursor()
                                                    )
                                                }
                                            }
                                            if (incomingBacklinks.isNotEmpty()) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                Text("BACKLINKS (${incomingBacklinks.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.6.sp)
                                                incomingBacklinks.forEach { source ->
                                                    val label = source.title?.takeIf { it.isNotBlank() } ?: source.naturalKey
                                                    Text(
                                                        text = label,
                                                        fontSize = 12.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { handleWikiLinkRequest(label) }
                                                            .padding(vertical = 4.dp)
                                                            .desktopHandCursor()
                                                    )
                                                }
                                            }
                                            if (unlinkedMentions.isNotEmpty()) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                                Text("UNLINKED MENTIONS (${unlinkedMentions.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 0.6.sp)
                                                unlinkedMentions.forEach { source ->
                                                    val label = source.title?.takeIf { it.isNotBlank() } ?: source.naturalKey
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = label,
                                                            fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .clickable { handleWikiLinkRequest(label) }
                                                                .padding(vertical = 4.dp)
                                                                .desktopHandCursor()
                                                        )
                                                        if (onLinkUnlinkedMention != null) {
                                                            androidx.compose.material3.TextButton(
                                                                onClick = { onLinkUnlinkedMention(source, title.trim()) },
                                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                                            ) {
                                                                Text("Link", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                            NoteReadingStatsRow(stats = readingStats)
                                        }
                                    }
                                    DesktopInspectorDrawer.DETAILS -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            if (attachedClassText.isNotBlank()) {
                                                AttachedTimetableClassCard(
                                                    attachedClassText = attachedClassText,
                                                    attachedLocation = attachedLocation,
                                                    lecturer = lecturer,
                                                    onClick = { showClassPicker = true }
                                                )
                                            }
                                            PreClassAlertReminderCard(
                                                canScheduleClassAlert = canScheduleClassAlert,
                                                selectedAlarmMinutes = selectedAlarmMinutes,
                                                onOpenClassPicker = { showClassPicker = true },
                                                onSelectAlarmMinutes = { selectedAlarmMinutes = it },
                                                onOpenCustomDialog = { showCustomReminderDialog = true }
                                            )
                                            NoteAttachmentsSection(
                                                isCopyingAttachment = isCopyingAttachment,
                                                attachmentName = attachmentName,
                                                attachmentPath = attachmentPath,
                                                hasLocalFile = hasLocalAttachmentFile,
                                                attachments = attachmentsList.toList(),
                                                localAvailablePaths = localAvailableAttachmentPaths,
                                                onPickDocument = {
                                                    documentPickerLauncher.launch(
                                                        arrayOf(
                                                            "application/pdf",
                                                            "application/msword",
                                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                            "application/vnd.ms-powerpoint",
                                                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                                            "text/*"
                                                        )
                                                    )
                                                },
                                                onPickPhoto = {
                                                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                },
                                                onOpenAttachment = openAttachmentAction,
                                                onRemoveAttachment = {
                                                    attachmentsList.clear()
                                                    attachmentName = ""
                                                    attachmentPath = null
                                                },
                                                onOpenAttachmentItem = { item ->
                                                    if (item.isImage) {
                                                        lightboxAttachment = item
                                                    } else {
                                                        val uri = AttachmentStore.contentUriFor(context, item.relativePath)
                                                        if (uri == null) {
                                                            onAttachmentError?.invoke("Attachment file is missing")
                                                        } else {
                                                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                                                setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            }
                                                            runCatching { context.startActivity(intent) }
                                                                .onFailure { onAttachmentError?.invoke("No app can open this file") }
                                                        }
                                                    }
                                                },
                                                onRemoveAttachmentItem = { item ->
                                                    attachmentsList.removeAll { it.id == item.id || it.relativePath == item.relativePath }
                                                    syncPrimaryAttachmentMirror()
                                                }
                                            )
                                        }
                                    }
                                    DesktopInspectorDrawer.TEMPLATES -> {
                                        NoteTemplatesContent(
                                            onDismiss = { desktopDrawer = DesktopInspectorDrawer.DETAILS },
                                            onSelectTemplate = { tpl ->
                                                if (contentValue.text.isBlank()) applyTemplate(tpl) else pendingTemplate = tpl
                                            },
                                            modifier = Modifier.fillMaxSize().padding(14.dp)
                                        )
                                    }
                                    DesktopInspectorDrawer.GUIDE -> {
                                        MarkdownHelpContent(
                                            onDismiss = { desktopDrawer = DesktopInspectorDrawer.DETAILS },
                                            onInsertSnippet = insertSnippet,
                                            modifier = Modifier.fillMaxSize().padding(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // RIGHT DOCKED INSPECTOR PANE on wide workspaces (>= 960dp); modal on 840–959dp
                    if (windowInfo.isWideWorkspace) {
                        AnimatedVisibility(
                            visible = showDesktopInspector,
                            enter = if (reducedMotion) fadeIn() else expandHorizontally() + fadeIn(),
                            exit = if (reducedMotion) fadeOut() else shrinkHorizontally() + fadeOut()
                        ) {
                            val inspectorWidth = if (windowInfo.isExtraLargeWidth) 340.dp else 300.dp
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .width(inspectorWidth)
                                    .fillMaxHeight()
                                    .testTag("note_editor_inspector")
                            ) {
                                inspectorBody()
                            }
                        }
                    } else if (showDesktopInspector) {
                        AdaptiveSheetOrDialog(
                            onDismissRequest = { showDesktopInspector = false },
                            sheetTestTag = "note_editor_inspector",
                            containerColor = MaterialTheme.colorScheme.surface,
                            desktopMaxWidth = 460.dp
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 560.dp)
                            ) {
                                inspectorBody()
                            }
                        }
                    }
                }
            }
        } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .let { mod ->
                    if (effectiveTab != NoteEditorTab.WRITE) mod.navigationBarsPadding() else mod
                },
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    textStyle = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    decorationBox = { innerTextField ->
                        if (title.isEmpty()) {
                            Text(
                                "Enter note title or lecture topic...",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                        }
                        innerTextField()
                    }
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    thickness = 1.dp,
                    modifier = Modifier.padding(vertical = 6.dp)
                )

                // Compact single-line metadata pill replacing crowded 7-chip scroller
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showDetailsSheet = true }
                            .testTag("note_mobile_details_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Outlined.School,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            val metaSummary = buildString {
                                append(selectedCourse.ifBlank { "Course" })
                                append(" · ")
                                append(tag)
                                if (showFolderPickerControl && selectedFolderLabel.isNotBlank() && selectedFolderLabel != "All Notes") {
                                    append(" · ")
                                    append(selectedFolderLabel)
                                }
                                val fileCount = attachmentsList.size.takeIf { it > 0 } ?: if (attachmentName.isNotBlank()) 1 else 0
                                if (fileCount == 1) append(" · 1 file")
                                else if (fileCount > 1) append(" · $fileCount files")
                                if (selectedAlarmMinutes != null) append(" · ${selectedAlarmMinutes}m")
                            }
                            Text(
                                text = metaSummary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NoteSaveAndSizeStatusBadge(
                            autoSaveStatus = autoSaveStatus,
                            sizeStatus = sizeStatus,
                            compact = true,
                            forceText = true
                        )
                        Text(
                            text = "$wordsCount w",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = 1,
                            softWrap = false
                        )
                        IconButton(
                            onClick = { showOutlineSheet = true },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ViewList,
                                contentDescription = "Outline & Links",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showFindBar) {
                    Column {
                        Spacer(modifier = Modifier.height(6.dp))
                        InNoteFindBar(
                            query = findQuery,
                            matchCount = findMatches.size,
                            activeMatchIndex = activeFindMatchIdx,
                            onQueryChange = {
                                findQuery = it
                                activeFindMatchIdx = 0
                            },
                            onPrevious = {
                                if (findMatches.isNotEmpty()) {
                                    val prev = if (activeFindMatchIdx <= 0) findMatches.lastIndex else activeFindMatchIdx - 1
                                    activeFindMatchIdx = prev
                                    jumpToCharOffset(findMatches[prev], findQuery.length)
                                }
                            },
                            onNext = {
                                if (findMatches.isNotEmpty()) {
                                    val next = (activeFindMatchIdx + 1) % findMatches.size
                                    activeFindMatchIdx = next
                                    jumpToCharOffset(findMatches[next], findQuery.length)
                                }
                            },
                            onClose = {
                                showFindBar = false
                                showReplaceBar = false
                                findQuery = ""
                            },
                            showReplace = showReplaceBar,
                            onToggleReplace = { showReplaceBar = !showReplaceBar },
                            replaceText = replaceQuery,
                            onReplaceTextChange = { replaceQuery = it },
                            onReplaceCurrent = replaceCurrentMatch,
                            onReplaceAll = replaceAllMatches,
                            matchCase = findMatchCase,
                            onToggleMatchCase = { findMatchCase = !findMatchCase }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Full-bleed distraction-free writing canvas (no cramped card box)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 420.dp)
                        .let { mod ->
                            if (effectiveTab == NoteEditorTab.WRITE) {
                                mod.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    runCatching { editorFocusRequester.requestFocus() }
                                }
                            } else mod
                        }
                ) {
                    AnimatedContent(
                        targetState = effectiveTab == NoteEditorTab.WRITE,
                        transitionSpec = { MotionSpec.fadeTransform(reducedMotion = reducedMotion) },
                        label = "mobile_note_write_preview_switch"
                    ) { isWriteMode ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (isWriteMode) {
                                val liveTransformation = remember(isDark, primaryColor) {
                                    MarkdownLiveVisualTransformation(isDark, primaryColor)
                                }
                                BasicTextField(
                                    value = contentValue,
                                    onValueChange = { commitContentEdit(continueMarkdownListOnNewline(contentValue.text, it), false) },
                                    visualTransformation = liveTransformation,
                                    textStyle = TextStyle(fontSize = 15.5.sp, lineHeight = 25.sp, color = MaterialTheme.colorScheme.onSurface),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 380.dp)
                                        .focusRequester(editorFocusRequester)
                                        .onFocusChanged { editorHasFocus = it.isFocused }
                                        .testTag("note_content_editor"),
                                    decorationBox = { innerTextField ->
                                        if (contentValue.text.isEmpty()) {
                                            Text(
                                                "Start writing lecture notes…\nUse [[ to link another note, - [ ] for checklists, or tap the menu for templates.",
                                                fontSize = 15.sp,
                                                lineHeight = 24.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                            )
                                        }
                                        innerTextField()
                                    }
                                )
                            } else {
                                if (checklistProgress != null) {
                                    val (done, total) = checklistProgress
                                    val ext = com.lectures.ui.LocalExtendedColors.current
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "CHECKLIST PROGRESS",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            letterSpacing = 0.5.sp
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (done == total) ext.successBg else MaterialTheme.colorScheme.primaryContainer)
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                "$done / $total done",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (done == total) ext.successText else MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onDoubleTap = {
                                                    currentTab = NoteEditorTab.WRITE
                                                }
                                            )
                                        }
                                ) {
                                    MarkdownViewer(
                                        markdown = contentValue.text,
                                        onToggleChecklist = toggleChecklistInPreview,
                                        onWikiLinkClick = handleWikiLinkRequest,
                                        onWikiLinkExists = onWikiLinkExists,
                                        onUrlClick = { rawUrl ->
                                            val safeUrl = MarkdownUtils.sanitizeWebUrl(rawUrl)
                                            if (safeUrl == null) {
                                                onAttachmentError?.invoke("Unsupported or invalid link")
                                            } else {
                                                try {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
                                                } catch (_: Exception) {
                                                    onAttachmentError?.invoke("Unable to open link")
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(48.dp))
            }
        }
        }
    }

    if (showDetailsSheet) {
        NoteDetailsBottomSheet(
            selectedCourse = selectedCourse,
            selectedFolderLabel = selectedFolderLabel,
            showFolderPickerControl = showFolderPickerControl,
            tag = tag,
            attachedClassText = attachedClassText,
            attachedLocation = attachedLocation,
            lecturer = lecturer,
            canScheduleClassAlert = canScheduleClassAlert,
            selectedAlarmMinutes = selectedAlarmMinutes,
            isCopyingAttachment = isCopyingAttachment,
            attachmentName = attachmentName,
            attachmentPath = attachmentPath,
            hasLocalAttachmentFile = hasLocalAttachmentFile,
            incomingBacklinks = incomingBacklinks,
            readingStats = readingStats,
            onPickCourse = { showCoursePickerModal = true },
            onPickFolder = { showFolderPicker = true },
            onPickTag = { showTagPicker = true },
            onPickClass = { showClassPicker = true },
            onSelectAlarmMinutes = { selectedAlarmMinutes = it },
            onOpenCustomAlarmDialog = { showCustomReminderDialog = true },
            onPickDocument = {
                documentPickerLauncher.launch(
                    arrayOf(
                        "application/pdf",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/vnd.ms-powerpoint",
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        "text/*"
                    )
                )
            },
            onPickPhoto = {
                photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onOpenAttachment = {
                val path = attachmentPath
                val uri = if (path != null) AttachmentStore.contentUriFor(context, path) else null
                if (uri == null) {
                    onAttachmentError?.invoke("Attachment file is missing")
                } else {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        onAttachmentError?.invoke("No app can open this file")
                    }
                }
            },
            onRemoveAttachment = {
                attachmentsList.clear()
                attachmentName = ""
                attachmentPath = null
            },
            attachments = attachmentsList.toList(),
            localAvailablePaths = localAvailableAttachmentPaths,
            onOpenAttachmentItem = { item ->
                if (item.isImage) {
                    lightboxAttachment = item
                } else {
                    val uri = AttachmentStore.contentUriFor(context, item.relativePath)
                    if (uri == null) {
                        onAttachmentError?.invoke("Attachment file is missing")
                    } else {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, context.contentResolver.getType(uri) ?: "*/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure { onAttachmentError?.invoke("No app can open this file") }
                    }
                }
            },
            onRemoveAttachmentItem = { item ->
                attachmentsList.removeAll { it.id == item.id || it.relativePath == item.relativePath }
                syncPrimaryAttachmentMirror()
            },
            onBacklinkClick = { source ->
                handleWikiLinkRequest(source.title?.takeIf { it.isNotBlank() } ?: source.naturalKey)
            },
            onOpenTemplates = { showTemplatesSheet = true },
            onOpenGuide = { showHelpSheet = true },
            onDismiss = { showDetailsSheet = false }
        )
    }

    lightboxAttachment?.let { item ->
        ImageLightboxDialog(
            relativePath = item.relativePath,
            caption = item.displayName,
            context = context,
            onDismiss = { lightboxAttachment = null }
        )
    }

    if (showOutlineSheet) {
        val mobileHeadings = remember(contentValue.text) { extractMarkdownHeadings(contentValue.text) }
        val mobileLinks = remember(contentValue.text) { extractWikiLinkTargets(contentValue.text) }
        NoteOutlineAndLinksSheet(
            headings = mobileHeadings,
            outgoingLinks = mobileLinks,
            incomingBacklinks = incomingBacklinks,
            unlinkedMentions = unlinkedMentions,
            readingStats = readingStats,
            onHeadingClick = { heading ->
                val offset = lineIndexToCharOffset(contentValue.text, heading.lineIndex)
                jumpToCharOffset(offset, 0)
            },
            onWikiLinkClick = handleWikiLinkRequest,
            onBacklinkClick = { source ->
                handleWikiLinkRequest(source.title?.takeIf { it.isNotBlank() } ?: source.naturalKey)
            },
            onLinkMention = if (onLinkUnlinkedMention != null) {
                { source -> onLinkUnlinkedMention(source, title.trim()) }
            } else null,
            onDismiss = { showOutlineSheet = false }
        )
    }

    if (showCustomReminderDialog) {
        CustomPreClassAlertDialog(
            initialMinutesText = selectedAlarmMinutes?.toString() ?: "45",
            onApply = { parsed -> selectedAlarmMinutes = parsed },
            onDismiss = { showCustomReminderDialog = false }
        )
    }

    if (showFlashcardsDialog) {
        NoteFlashcardDeckDialog(
            deckTitle = title.ifBlank { "Lecture Flashcards" },
            cards = noteFlashcards,
            onInsertTemplate = {
                val sep = if (contentValue.text.isBlank()) "" else "\n\n"
                val template = "${sep}> [!QUESTION] Key Question?\n> Write the concise answer here.\n"
                val nextText = contentValue.text + template
                commitContentEdit(
                    TextFieldValue(nextText, TextRange(nextText.length)),
                    true
                )
                showFlashcardsDialog = false
                currentTab = if (useDesktopSplitWorkspace) lastEditTab else NoteEditorTab.WRITE
            },
            onDismiss = { showFlashcardsDialog = false }
        )
    }
}
