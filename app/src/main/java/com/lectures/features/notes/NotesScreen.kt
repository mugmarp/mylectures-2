package com.lectures.features.notes

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lectures.TimetableApplication
import com.lectures.core.alarm.AlarmScheduler
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.ui.Chrome
import com.lectures.ui.LocalAppTheme
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.AcademicProfileSheet
import com.lectures.ui.components.FloatingIslandTopBar
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.onEscapeKey
import com.lectures.ui.contrastOnColor
import com.lectures.ui.rememberLecturesWindow
import com.lectures.ui.rememberPrefersReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun NotesScreen(
    onBack: (() -> Unit)? = null,
    onSettingsClick: () -> Unit = {},
    onReconfigureAcademicProfile: () -> Unit = {},
    onNavigateToTimetable: () -> Unit = {},
    onPeekProgramme: (String) -> Unit = {},
    onResetToEnrolled: () -> Unit = {},
    onSetOfficialProgramme: (String) -> Unit = {},
    activeProgrammeOverride: String? = null,
    enrolledProgrammeOverride: String? = null,
    isPeeking: Boolean = false,
    onEditingChanged: (Boolean) -> Unit = {},
    onDirtyEditingChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as? TimetableApplication
    val repository = app?.repository

    if (repository == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val isDark = LocalAppTheme.current.isDark
    val ext = LocalExtendedColors.current
    val reducedMotion = rememberPrefersReducedMotion()
    val windowInfo = rememberLecturesWindow()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val classAlarmScheduler = remember(context) { AlarmScheduler(context) }
    val viewModel: NotesViewModel = viewModel(
        factory = NotesViewModel.provideFactory(repository, classAlarmScheduler)
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var isEditing by rememberSaveable { mutableStateOf(false) }
    var editingNoteKey by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteNoteKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }

    // Folder management modal states
    var showFolderDialog by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<NoteFolder?>(null) }
    var newFolderParentId by remember { mutableStateOf<String?>(null) }
    var folderToDelete by remember { mutableStateOf<NoteFolder?>(null) }
    var moveNoteKeys by remember { mutableStateOf<List<String>?>(null) }
    var movingFolder by remember { mutableStateOf<NoteFolder?>(null) }
    var showMobileFoldersSheet by rememberSaveable { mutableStateOf(false) }
    var showTrashSheet by rememberSaveable { mutableStateOf(false) }
    var showGraphDialog by rememberSaveable { mutableStateOf(false) }
    var showTasksHubSheet by rememberSaveable { mutableStateOf(false) }
    var showFlashcardsDialog by rememberSaveable { mutableStateOf(false) }
    var showMobileOverflowMenu by remember { mutableStateOf(false) }
    var showMobileSortMenu by remember { mutableStateOf(false) }
    var isExportingVault by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        viewModel.purgeExpiredTrash(context)
    }
    val coroutineScope = rememberCoroutineScope()
    val openTasksCount = remember(uiState.notes) {
        uiState.notes.sumOf { note ->
            val p = MarkdownUtils.countChecklistProgress(note.content)
            if (p != null) (p.second - p.first).coerceAtLeast(0) else 0
        }
    }
    val allFlashcards = remember(uiState.notes) {
        NoteFlashcardEngine.extractFromNotes(uiState.notes)
    }
    val exportVaultAction: () -> Unit = {
        if (!isExportingVault) {
            if (uiState.notes.isEmpty()) {
                Toast.makeText(context, "No notes to export yet", Toast.LENGTH_SHORT).show()
            } else {
                isExportingVault = true
                coroutineScope.launch {
                    val attachmentsByKey = withContext(Dispatchers.IO) {
                        repository.attachmentDao?.getAllSync()?.groupBy { it.noteKey }.orEmpty()
                    }
                    val result = NoteVaultExporter.exportAndShareVault(
                        context = context,
                        notes = uiState.notes,
                        folders = uiState.folders,
                        attachmentsByNoteKey = attachmentsByKey
                    )
                    isExportingVault = false
                    result.onSuccess { summary ->
                        Toast.makeText(
                            context,
                            "Exported ${summary.noteCount} notes" +
                                if (summary.attachmentCount > 0) " & ${summary.attachmentCount} files" else "",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            "Vault export failed: ${err.localizedMessage}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }
    var pendingCreateNoteFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var assignCreatedFolderToNotes by remember { mutableStateOf<List<String>?>(null) }
    var showQuickSwitcher by remember { mutableStateOf(false) }
    var showCommandPalette by remember { mutableStateOf(false) }
    var showShortcutsDialog by remember { mutableStateOf(false) }
    var isDesktopSearchFocused by remember { mutableStateOf(false) }
    var isDesktopInlineFocused by remember { mutableStateOf(false) }
    var showDesktopSidebar by rememberSaveable { mutableStateOf(true) }
    var showDesktopInspector by rememberSaveable { mutableStateOf(false) }
    var desktopInspectorTab by rememberSaveable { mutableStateOf(DesktopInspectorTab.OUTLINE) }
    var desktopTabsState by remember { mutableStateOf(DesktopTabsState()) }
    val activeDesktopMode = desktopTabsState.activeTab?.mode ?: DesktopEditorMode.PREVIEW
    var pendingCreateWikiLinkTitle by remember { mutableStateOf<String?>(null) }
    var pendingSearchFocus by remember { mutableStateOf(false) }
    var editorIsDirty by remember { mutableStateOf(false) }
    var pendingQuickSwitchNote by remember { mutableStateOf<LectureNote?>(null) }
    var discardedDraftKeyToClear by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(discardedDraftKeyToClear) {
        val keyToClear = discardedDraftKeyToClear ?: return@LaunchedEffect
        NoteDraftStore.clear(context, keyToClear)
        discardedDraftKeyToClear = null
    }

    val noteToEdit = remember(editingNoteKey, uiState.filteredNotes, uiState.notes) {
        val targetKey = editingNoteKey ?: return@remember null
        uiState.notes.firstOrNull { it.naturalKey == targetKey }
            ?: uiState.filteredNotes.firstOrNull { it.naturalKey == targetKey }
    }
    val noteToDelete = remember(deleteNoteKey, uiState.filteredNotes, uiState.notes) {
        val targetKey = deleteNoteKey ?: return@remember null
        uiState.notes.firstOrNull { it.naturalKey == targetKey }
            ?: uiState.filteredNotes.firstOrNull { it.naturalKey == targetKey }
    }

    var editingInitialTab by rememberSaveable { mutableStateOf(NoteEditorTab.WRITE) }

    val hasUndoAction = uiState.lastDeletedNote != null || uiState.lastDeletedFolder != null || uiState.lastMoveUndo != null
    val performUndo: (() -> Unit)? = remember(uiState.lastDeletedNote, uiState.lastDeletedFolder, uiState.lastMoveUndo) {
        when {
            uiState.lastDeletedNote != null -> { { viewModel.undoDeleteNote() } }
            uiState.lastDeletedFolder != null -> { { viewModel.undoDeleteFolder() } }
            uiState.lastMoveUndo != null -> { { viewModel.undoLastMove() } }
            else -> null
        }
    }

    LaunchedEffect(uiState.userMessage, hasUndoAction) {
        if (uiState.userMessage != null) {
            delay(if (hasUndoAction) 6000L else 4000L)
            viewModel.clearFeedback()
        }
    }

    LaunchedEffect(isEditing) {
        onEditingChanged(isEditing)
        if (!isEditing) onDirtyEditingChanged(false)
    }
    DisposableEffect(Unit) {
        onDispose {
            onEditingChanged(false)
            onDirtyEditingChanged(false)
        }
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = Chrome.listBottomPadding(navBarBottom, windowInfo.useNavigationRail)
    val listState = rememberLazyListState()
    val tabletGridState = rememberLazyGridState()
    val searchFocusRequester = remember { FocusRequester() }
    val workspaceFocusRequester = remember { FocusRequester() }
    var desktopPreviewKey by rememberSaveable { mutableStateOf<String?>(null) }
    var desktopPreviewDismissed by rememberSaveable { mutableStateOf(false) }
    var isImportingMarkdown by remember { mutableStateOf(false) }
    val importMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty() && !isImportingMarkdown) {
            isImportingMarkdown = true
            coroutineScope.launch {
                val result = NoteMarkdownImporter.loadFromUris(context, uris)
                isImportingMarkdown = false
                val targetFolderId = viewModel.activeFolderIdForNewNote()
                val fallbackCourse = uiState.availableCourses.firstOrNull()?.code ?: "GEN101"
                viewModel.importMarkdownNotes(
                    items = result.imported,
                    fallbackCourseCode = fallbackCourse,
                    folderId = targetFolderId,
                    skippedCount = result.skippedCount,
                    failureReason = result.failureReason
                ) { createdKeys ->
                    val firstKey = createdKeys.firstOrNull()
                    if (firstKey != null && windowInfo.isWideWorkspace) {
                        desktopTabsState = DesktopTabManager.openNote(
                            state = desktopTabsState,
                            noteKey = firstKey,
                            inNewTab = true,
                            mode = DesktopEditorMode.PREVIEW
                        )
                        desktopPreviewKey = firstKey
                        desktopPreviewDismissed = false
                    }
                }
            }
        }
    }
    val importMarkdownAction: () -> Unit = {
        if (!isImportingMarkdown) {
            runCatching {
                importMarkdownLauncher.launch(
                    arrayOf("text/markdown", "text/plain", "application/octet-stream", "*/*")
                )
            }.onFailure {
                Toast.makeText(context, "Unable to open file picker", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Reconcile desktop tabs whenever notes change so deleted notes close cleanly and initial note opens
    LaunchedEffect(windowInfo.isWideWorkspace, uiState.notes, uiState.filteredNotes) {
        if (!windowInfo.isWideWorkspace) return@LaunchedEffect
        val validKeys = uiState.notes.mapTo(mutableSetOf()) { it.naturalKey }
        val fallbackKey = uiState.filteredNotes.firstOrNull()?.naturalKey ?: uiState.notes.firstOrNull()?.naturalKey
        val next = DesktopTabManager.reconcileWithNotes(desktopTabsState, validKeys, fallbackKey)
        if (next != desktopTabsState) {
            desktopTabsState = next
            desktopPreviewKey = next.activeNoteKey
        }
    }

    LaunchedEffect(windowInfo.isWideWorkspace, desktopTabsState.dirtyNoteKeys) {
        if (windowInfo.isWideWorkspace && !isEditing) {
            onDirtyEditingChanged(desktopTabsState.dirtyNoteKeys.isNotEmpty())
        }
    }

    val createDesktopNoteAndOpenTab: (String?, String?, Boolean) -> Unit = { folderId, customTitle, inNewTab ->
        val course = uiState.availableCourses.firstOrNull()?.code ?: "GEN101"
        val newKey = "$course|Note|${System.currentTimeMillis()}"
        val resolvedTitle = customTitle?.trim()?.ifBlank { "Untitled Note" } ?: "Untitled Note"
        val resolvedFolder = folderId ?: viewModel.activeFolderIdForNewNote()
        val withPending = DesktopTabManager.markPendingCreate(desktopTabsState, newKey)
        desktopTabsState = DesktopTabManager.openNote(
            state = withPending,
            noteKey = newKey,
            inNewTab = inNewTab,
            mode = DesktopEditorMode.WRITE
        )
        desktopPreviewKey = newKey
        desktopPreviewDismissed = false
        coroutineScope.launch {
            val savedKey = viewModel.saveInlineNoteUpdate(
                naturalKey = newKey,
                courseCode = course,
                title = resolvedTitle,
                content = "",
                alarmMinutes = null,
                tag = "Lecture",
                attachedClass = null,
                attachmentName = null,
                attachmentPath = null,
                folderId = resolvedFolder,
                folderExplicitlySet = true,
                attachments = null,
                allowRekey = false,
                isInitialCreate = true
            )
            if (savedKey == null) {
                desktopTabsState = DesktopTabManager.clearPendingCreate(desktopTabsState, newKey)
                Toast.makeText(context, "Could not create note", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val startCreateNoteInFolder: (String?) -> Unit = { folderId ->
        focusManager.clearFocus()
        keyboardController?.hide()
        if (windowInfo.isWideWorkspace) {
            createDesktopNoteAndOpenTab(folderId, null, true)
        } else {
            editingNoteKey = null
            pendingCreateNoteFolderId = folderId
            editingInitialTab = NoteEditorTab.WRITE
            isEditing = true
        }
    }

    val startCreateNote: () -> Unit = {
        startCreateNoteInFolder(viewModel.activeFolderIdForNewNote())
    }

    val openNoteInEditor: (LectureNote, NoteEditorTab?) -> Unit = { target, tabOverride ->
        focusManager.clearFocus()
        keyboardController?.hide()
        if (windowInfo.isWideWorkspace) {
            val desiredMode = when (tabOverride) {
                NoteEditorTab.PREVIEW -> DesktopEditorMode.PREVIEW
                NoteEditorTab.SPLIT -> DesktopEditorMode.SPLIT
                else -> DesktopEditorMode.WRITE
            }
            desktopTabsState = DesktopTabManager.openNote(
                state = desktopTabsState,
                noteKey = target.naturalKey,
                inNewTab = false,
                mode = desiredMode
            )
            desktopPreviewKey = target.naturalKey
            desktopPreviewDismissed = false
        } else {
            editingNoteKey = target.naturalKey
            editingInitialTab = tabOverride ?: if (target.content.isNotBlank()) {
                NoteEditorTab.PREVIEW
            } else {
                NoteEditorTab.WRITE
            }
            isEditing = true
        }
    }

    val activePreviewNote = remember(
        windowInfo.isWideWorkspace,
        desktopTabsState.activeTab,
        desktopPreviewKey,
        desktopPreviewDismissed,
        uiState.filteredNotes,
        uiState.notes
    ) {
        if (windowInfo.isWideWorkspace) {
            val tabKey = desktopTabsState.activeNoteKey
            if (tabKey != null) {
                uiState.notes.firstOrNull { it.naturalKey == tabKey }
                    ?: uiState.filteredNotes.firstOrNull { it.naturalKey == tabKey }
            } else {
                null
            }
        } else if (desktopPreviewDismissed) {
            null
        } else {
            val target = desktopPreviewKey
            if (target != null) {
                uiState.filteredNotes.firstOrNull { it.naturalKey == target }
                    ?: uiState.notes.firstOrNull { it.naturalKey == target }
                    ?: uiState.filteredNotes.firstOrNull()
            } else {
                uiState.filteredNotes.firstOrNull()
            }
        }
    }

    AnimatedContent(
        targetState = isEditing,
        transitionSpec = {
            MotionSpec.directionalSlideTransform(
                forward = targetState,
                reducedMotion = reducedMotion,
                useFadeOnly = windowInfo.useNavigationRail
            )
        },
        contentKey = { it },
        label = "notes_editor_transition"
    ) { editing ->
        if (editing) {
            var editorSelectedFolderId by remember(editingNoteKey, pendingCreateNoteFolderId) {
                mutableStateOf(if (noteToEdit != null) noteToEdit.folderId else pendingCreateNoteFolderId)
            }
            var editorFolderExplicitlyPicked by remember(editingNoteKey, pendingCreateNoteFolderId) {
                mutableStateOf(noteToEdit == null)
            }
            var pendingEditorAttachments by remember(editingNoteKey, pendingCreateNoteFolderId) {
                mutableStateOf<List<NoteAttachment>?>(null)
            }
            NoteEditorScreen(
                initialNote = noteToEdit,
                initialTab = editingInitialTab,
                availableCourses = uiState.availableCourses,
                timetableClasses = uiState.timetableClasses,
                allNotes = uiState.notes,
                initialFolderId = editorSelectedFolderId,
                availableFolders = uiState.folders,
                foldersById = uiState.foldersById,
                folderTree = uiState.folderTree,
                onFolderChanged = { chosenFolderId ->
                    val changedFromInitial = chosenFolderId != (noteToEdit?.folderId ?: pendingCreateNoteFolderId)
                    editorSelectedFolderId = chosenFolderId
                    if (noteToEdit == null || changedFromInitial) {
                        editorFolderExplicitlyPicked = true
                    }
                },
                onCreateFolderQuick = { name, parentId, colorHex ->
                    viewModel.createFolder(name, parentId, colorHex) { res ->
                        res.onSuccess { created ->
                            editorSelectedFolderId = created.id
                            editorFolderExplicitlyPicked = true
                        }
                    }
                },
                onAttachmentError = { message ->
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                },
                onWikiLinkExists = { linkTitle -> viewModel.findNoteByTitle(linkTitle) != null },
                onOpenQuickSwitcher = if (windowInfo.isWideWorkspace) {
                    { showQuickSwitcher = true }
                } else null,
                onWikiLinkClick = { linkTitle ->
                    val target = viewModel.findNoteByTitle(linkTitle)
                    if (target != null) {
                        editingNoteKey = target.naturalKey
                        editingInitialTab = if (windowInfo.isWideWorkspace) {
                            NoteEditorTab.WRITE
                        } else if (target.content.isNotBlank()) {
                            NoteEditorTab.PREVIEW
                        } else {
                            NoteEditorTab.WRITE
                        }
                        isEditing = true
                    } else {
                        Toast.makeText(context, "Linked note \"$linkTitle\" not found", Toast.LENGTH_SHORT).show()
                    }
                },
                onLoadAttachments = { key -> viewModel.loadAttachmentsForNote(key) },
                onAutoSave = { key, course, title, content, alarm, tag, attachedClass, attachment, attachmentPath, folderId, folderExplicitlySet, atts, allowRekey, isInitialCreate ->
                    viewModel.autoSaveExistingNote(
                        naturalKey = key,
                        courseCode = course,
                        title = title,
                        content = content,
                        alarmMinutes = alarm,
                        tag = tag,
                        attachedClass = attachedClass,
                        attachmentName = attachment,
                        attachmentPath = attachmentPath,
                        folderId = folderId,
                        folderExplicitlySet = folderExplicitlySet,
                        attachments = atts,
                        allowRekey = allowRekey,
                        isInitialCreate = isInitialCreate
                    )
                },
                onFlushAutoSave = { key, course, title, content, alarm, tag, attachedClass, attachment, attachmentPath, folderId, folderExplicitlySet, atts, allowRekey, isInitialCreate, onComplete ->
                    viewModel.flushInlineNoteUpdate(
                        naturalKey = key,
                        courseCode = course,
                        title = title,
                        content = content,
                        alarmMinutes = alarm,
                        tag = tag,
                        attachedClass = attachedClass,
                        attachmentName = attachment,
                        attachmentPath = attachmentPath,
                        folderId = folderId,
                        folderExplicitlySet = folderExplicitlySet,
                        attachments = atts,
                        allowRekey = allowRekey,
                        isInitialCreate = isInitialCreate,
                        onComplete = onComplete
                    )
                },
                onSaveAttachmentsChanged = { atts ->
                    pendingEditorAttachments = atts
                },
                onLinkUnlinkedMention = { source, targetTitle ->
                    viewModel.linkUnlinkedMention(source.naturalKey, targetTitle)
                },
                onSave = { key, course, title, content, alarm, tag, attachedClass, attachment, attachmentPath ->
                    viewModel.saveNote(
                        naturalKey = key,
                        courseCode = course,
                        title = title,
                        content = content,
                        alarmMinutes = alarm,
                        tag = tag,
                        attachedClass = attachedClass,
                        attachmentName = attachment,
                        attachmentPath = attachmentPath,
                        folderId = if (editorFolderExplicitlyPicked) editorSelectedFolderId else null,
                        folderExplicitlySet = editorFolderExplicitlyPicked,
                        attachments = pendingEditorAttachments,
                        context = context
                    )
                    pendingEditorAttachments = null
                    isEditing = false
                    editingNoteKey = null
                    pendingCreateNoteFolderId = null
                },
                onCancel = {
                    pendingEditorAttachments = null
                    isEditing = false
                    editingNoteKey = null
                    pendingCreateNoteFolderId = null
                },
                onDirtyChanged = { dirty ->
                    editorIsDirty = dirty
                    onDirtyEditingChanged(dirty)
                }
            )
        } else {
        val hasOverlayOpen = deleteNoteKey != null || showProfileSheet || showFolderDialog || folderToDelete != null || moveNoteKeys != null || movingFolder != null || showMobileFoldersSheet || showTrashSheet || showGraphDialog || showTasksHubSheet || showFlashcardsDialog || showQuickSwitcher || showCommandPalette || pendingCreateWikiLinkTitle != null || showShortcutsDialog
        LaunchedEffect(windowInfo.isWideWorkspace, hasOverlayOpen, isDesktopSearchFocused, isDesktopInlineFocused) {
            if (windowInfo.isWideWorkspace && !hasOverlayOpen && !isDesktopSearchFocused && !isDesktopInlineFocused) {
                runCatching { workspaceFocusRequester.requestFocus() }
            }
        }
        Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .focusRequester(workspaceFocusRequester)
            .focusable(enabled = windowInfo.isWideWorkspace)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val cmd = (event.isCtrlPressed || event.isMetaPressed) && !event.isAltPressed
                    val alt = event.isAltPressed && !event.isCtrlPressed && !event.isMetaPressed
                    val shift = event.isShiftPressed
                    when {
                        event.key == Key.Escape && hasOverlayOpen -> {
                            deleteNoteKey = null
                            showProfileSheet = false
                            showFolderDialog = false
                            folderToDelete = null
                            moveNoteKeys = null
                            movingFolder = null
                            showMobileFoldersSheet = false
                            showTrashSheet = false
                            showGraphDialog = false
                            showTasksHubSheet = false
                            showFlashcardsDialog = false
                            showQuickSwitcher = false
                            showCommandPalette = false
                            pendingCreateWikiLinkTitle = null
                            showShortcutsDialog = false
                            true
                        }
                        event.key == Key.Escape && uiState.selectedNoteKeys.isNotEmpty() -> {
                            viewModel.clearSelection()
                            true
                        }
                        // Desktop-only Obsidian Command Palette & Quick Switcher
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && !shift &&
                            (event.key == Key.P || event.key == Key.O || (event.key == Key.K && !isDesktopInlineFocused)) -> {
                            showCommandPalette = true
                            true
                        }
                        // Desktop-only Tab management shortcuts
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && !shift && event.key == Key.T -> {
                            startCreateNote()
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && shift && event.key == Key.T -> {
                            desktopTabsState = DesktopTabManager.reopenClosedTab(desktopTabsState)
                            desktopPreviewKey = desktopTabsState.activeNoteKey
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && !shift && event.key == Key.W -> {
                            desktopTabsState.activeTabId?.let { id ->
                                desktopTabsState = DesktopTabManager.closeTab(desktopTabsState, id)
                                desktopPreviewKey = desktopTabsState.activeNoteKey
                            }
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && event.key == Key.Tab -> {
                            desktopTabsState = DesktopTabManager.cycleTab(desktopTabsState, if (shift) -1 else 1)
                            desktopPreviewKey = desktopTabsState.activeNoteKey
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && alt && event.key == Key.DirectionLeft -> {
                            desktopTabsState = DesktopTabManager.goBack(desktopTabsState)
                            desktopPreviewKey = desktopTabsState.activeNoteKey
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && alt && event.key == Key.DirectionRight -> {
                            desktopTabsState = DesktopTabManager.goForward(desktopTabsState)
                            desktopPreviewKey = desktopTabsState.activeNoteKey
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && !shift && event.key == Key.Backslash -> {
                            showDesktopSidebar = !showDesktopSidebar
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && shift && event.key == Key.I -> {
                            showDesktopInspector = !showDesktopInspector
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && shift && event.key == Key.G -> {
                            desktopTabsState = DesktopTabManager.openGraphTab(desktopTabsState, inNewTab = true)
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && alt && !shift &&
                            event.key in listOf(
                                Key.One, Key.Two, Key.Three, Key.Four, Key.Five,
                                Key.Six, Key.Seven, Key.Eight, Key.Nine
                            ) -> {
                            val tabs = desktopTabsState.tabs
                            if (tabs.isNotEmpty()) {
                                val index = when (event.key) {
                                    Key.One -> 0
                                    Key.Two -> 1
                                    Key.Three -> 2
                                    Key.Four -> 3
                                    Key.Five -> 4
                                    Key.Six -> 5
                                    Key.Seven -> 6
                                    Key.Eight -> 7
                                    else -> tabs.lastIndex
                                }
                                tabs.getOrNull(index.coerceAtMost(tabs.lastIndex))?.let { target ->
                                    desktopTabsState = DesktopTabManager.activateTab(desktopTabsState, target.id)
                                    desktopPreviewKey = desktopTabsState.activeNoteKey
                                    desktopPreviewDismissed = false
                                }
                                true
                            } else false
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && !shift && event.key == Key.Slash -> {
                            showShortcutsDialog = true
                            true
                        }
                        !hasOverlayOpen && cmd && shift && event.key == Key.N -> {
                            editingFolder = null
                            newFolderParentId = viewModel.activeFolderIdForNewNote()
                            showFolderDialog = true
                            true
                        }
                        !hasOverlayOpen && cmd && shift && event.key == Key.M && (uiState.selectedNoteKeys.isNotEmpty() || activePreviewNote != null) -> {
                            moveNoteKeys = if (uiState.selectedNoteKeys.isNotEmpty()) {
                                uiState.selectedNoteKeys.toList()
                            } else {
                                listOf(activePreviewNote!!.naturalKey)
                            }
                            true
                        }
                        !hasOverlayOpen && cmd && !shift && event.key == Key.N -> {
                            startCreateNote()
                            true
                        }
                        !hasOverlayOpen && cmd && !shift && event.key == Key.F && !isDesktopInlineFocused -> {
                            if (windowInfo.isWideWorkspace && !showDesktopSidebar) {
                                showDesktopSidebar = true
                                pendingSearchFocus = true
                            } else {
                                try {
                                    searchFocusRequester.requestFocus()
                                } catch (e: Exception) {
                                    if (com.lectures.BuildConfig.DEBUG) {
                                        android.util.Log.d("NotesScreen", "Search focus request ignored: ${e.message}")
                                    }
                                }
                            }
                            true
                        }
                        !hasOverlayOpen && windowInfo.isWideWorkspace && cmd && shift && event.key == Key.E && activePreviewNote != null -> {
                            desktopTabsState.activeTabId?.let { tabId ->
                                val nextMode = if (activeDesktopMode == DesktopEditorMode.SPLIT) {
                                    DesktopEditorMode.WRITE
                                } else {
                                    DesktopEditorMode.SPLIT
                                }
                                desktopTabsState = DesktopTabManager.setTabMode(desktopTabsState, tabId, nextMode)
                            }
                            true
                        }
                        !hasOverlayOpen && cmd && !shift && event.key == Key.E && activePreviewNote != null -> {
                            if (windowInfo.isWideWorkspace) {
                                desktopTabsState.activeTabId?.let { tabId ->
                                    val nextMode = if (activeDesktopMode == DesktopEditorMode.PREVIEW) {
                                        DesktopEditorMode.WRITE
                                    } else {
                                        DesktopEditorMode.PREVIEW
                                    }
                                    desktopTabsState = DesktopTabManager.setTabMode(desktopTabsState, tabId, nextMode)
                                }
                            } else {
                                openNoteInEditor(activePreviewNote, NoteEditorTab.WRITE)
                            }
                            true
                        }
                        !hasOverlayOpen && event.key == Key.Escape && uiState.searchQuery.isNotEmpty() && !isDesktopInlineFocused -> {
                            viewModel.onSearchQueryChanged("")
                            focusManager.clearFocus()
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .onKeyEvent { event ->
                // Bubble phase: only handle list/canvas navigation when no focused button, menu, or text input consumed the key.
                if (event.type == KeyEventType.KeyDown &&
                    !hasOverlayOpen &&
                    windowInfo.isWideWorkspace &&
                    !isDesktopSearchFocused &&
                    !isDesktopInlineFocused
                ) {
                    val cmd = event.isCtrlPressed || event.isMetaPressed
                    when {
                        !cmd && event.key == Key.DirectionDown -> {
                            val visible = uiState.filteredNotes
                            if (visible.isNotEmpty()) {
                                val idx = visible.indexOfFirst { it.naturalKey == activePreviewNote?.naturalKey }
                                val nextIdx = if (idx == -1) 0 else (idx + 1).coerceAtMost(visible.lastIndex)
                                val nextKey = visible[nextIdx].naturalKey
                                desktopTabsState = DesktopTabManager.openNote(desktopTabsState, nextKey, inNewTab = false)
                                desktopPreviewKey = desktopTabsState.activeNoteKey
                                desktopPreviewDismissed = false
                                true
                            } else false
                        }
                        !cmd && event.key == Key.DirectionUp -> {
                            val visible = uiState.filteredNotes
                            if (visible.isNotEmpty()) {
                                val idx = visible.indexOfFirst { it.naturalKey == activePreviewNote?.naturalKey }
                                val prevIdx = if (idx <= 0) 0 else idx - 1
                                val prevKey = visible[prevIdx].naturalKey
                                desktopTabsState = DesktopTabManager.openNote(desktopTabsState, prevKey, inNewTab = false)
                                desktopPreviewKey = desktopTabsState.activeNoteKey
                                desktopPreviewDismissed = false
                                true
                            } else false
                        }
                        !cmd && event.key == Key.Enter && activePreviewNote != null -> {
                            openNoteInEditor(activePreviewNote, NoteEditorTab.WRITE)
                            true
                        }
                        !cmd && event.key == Key.Delete && activePreviewNote != null -> {
                            deleteNoteKey = activePreviewNote.naturalKey
                            true
                        }
                        else -> false
                    }
                } else false
            },
        floatingActionButton = {
            if (windowInfo.isWideWorkspace) {
                // Desktop uses the quiet + button in the explorer sidebar header instead of an overlapping FAB
            } else if (windowInfo.collapseFab) {
                FloatingActionButton(
                    onClick = startCreateNote,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = Chrome.fabBottomPadding(windowInfo.useNavigationRail))
                        .desktopHandCursor()
                        .testTag("add_note_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Note", modifier = Modifier.size(24.dp))
                }
            } else {
                ExtendedFloatingActionButton(
                    onClick = startCreateNote,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = Chrome.fabBottomPadding(windowInfo.useNavigationRail))
                        .desktopHandCursor()
                        .testTag("add_note_fab")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Note", modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Note", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        },
        topBar = {
            if (!windowInfo.isWideWorkspace) {
                FloatingIslandTopBar {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.School,
                                    contentDescription = null,
                                    tint = contrastOnColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "Notes",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(7.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                            .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                    ) {
                                        Text(
                                            "${uiState.filteredNotes.size}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (uiState.userProgramme.isNotBlank()) {
                                    Text(
                                        uiState.userProgramme,
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Tasks Hub action with open-count badge
                            Box(contentAlignment = Alignment.Center) {
                                IconButton(
                                    onClick = { showTasksHubSheet = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .desktopHandCursor()
                                        .testTag("mobile_tasks_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.TaskAlt,
                                        contentDescription = "Action Items",
                                        tint = if (openTasksCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                if (openTasksCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 7.dp, end = 6.dp)
                                            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (openTasksCount > 99) "99+" else "$openTasksCount",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }

                            // Knowledge Graph action
                            IconButton(
                                onClick = { showGraphDialog = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .desktopHandCursor()
                                    .testTag("mobile_graph_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Hub,
                                    contentDescription = "Knowledge Graph",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }

                            // Overflow menu for secondary Notes actions & Academic Profile
                            Box {
                                IconButton(
                                    onClick = { showMobileOverflowMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .desktopHandCursor()
                                        .testTag("mobile_notes_more_menu")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MoreVert,
                                        contentDescription = "More options",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showMobileOverflowMenu,
                                    onDismissRequest = { showMobileOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (allFlashcards.isNotEmpty()) "Study flashcards (${allFlashcards.size})"
                                                else "Study flashcards"
                                            )
                                        },
                                        leadingIcon = { Icon(Icons.Outlined.Style, contentDescription = null) },
                                        onClick = {
                                            showMobileOverflowMenu = false
                                            showFlashcardsDialog = true
                                        },
                                        modifier = Modifier.testTag("mobile_flashcards_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (isImportingMarkdown) "Importing Markdown…" else "Import Markdown (.md)") },
                                        leadingIcon = {
                                            if (isImportingMarkdown) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Outlined.UploadFile, contentDescription = null)
                                            }
                                        },
                                        enabled = !isImportingMarkdown,
                                        onClick = {
                                            showMobileOverflowMenu = false
                                            importMarkdownAction()
                                        },
                                        modifier = Modifier.testTag("mobile_import_md_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (isExportingVault) "Exporting vault…" else "Export vault (.zip)") },
                                        leadingIcon = {
                                            if (isExportingVault) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Outlined.Archive, contentDescription = null)
                                            }
                                        },
                                        enabled = !isExportingVault,
                                        onClick = {
                                            showMobileOverflowMenu = false
                                            exportVaultAction()
                                        },
                                        modifier = Modifier.testTag("mobile_export_vault_btn")
                                    )
                                    DropdownMenuItem(
                                        text = { Text("New folder") },
                                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                                        onClick = {
                                            showMobileOverflowMenu = false
                                            editingFolder = null
                                            newFolderParentId = viewModel.activeFolderIdForNewNote()
                                            showFolderDialog = true
                                        },
                                        modifier = Modifier.testTag("mobile_quick_new_folder_btn")
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (uiState.trashedCount > 0) "Trash (${uiState.trashedCount})"
                                                else "Trash",
                                                color = if (uiState.trashedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Outlined.DeleteOutline,
                                                contentDescription = null,
                                                tint = if (uiState.trashedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        onClick = {
                                            showMobileOverflowMenu = false
                                            showTrashSheet = true
                                        },
                                        modifier = Modifier.testTag("mobile_trash_btn")
                                    )
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text("Academic profile") },
                                        leadingIcon = { Icon(Icons.Outlined.School, contentDescription = null) },
                                        onClick = {
                                            showMobileOverflowMenu = false
                                            showProfileSheet = true
                                        },
                                        modifier = Modifier.testTag("topbar_academic_info_btn")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ext.surfaceBase)
                .padding(top = innerPadding.calculateTopPadding()),
            contentAlignment = Alignment.TopCenter
        ) {
            val filterChips = remember(
                uiState.notes,
                uiState.availableCourses,
                uiState.availableInlineTags,
                uiState.checklistCount,
                uiState.inlineTagCounts
            ) {
                val base = mutableListOf("All Notes" to uiState.notes.size)
                val pinnedCount = uiState.notes.count { it.isPinned }
                if (pinnedCount > 0) base.add("Pinned" to pinnedCount)
                if (uiState.checklistCount > 0) base.add("Checklists" to uiState.checklistCount)
                val alertCount = uiState.notes.count { it.alarmMinutes != null }
                if (alertCount > 0) base.add("Alerts" to alertCount)

                val notesByCourse = uiState.notes.groupingBy {
                    it.naturalKey.split("|").firstOrNull()?.trim().orEmpty()
                }.eachCount()
                uiState.availableCourses.forEach { course ->
                    val count = notesByCourse[course.code] ?: 0
                    if (count > 0) {
                        base.add(course.code to count)
                    }
                }

                uiState.availableInlineTags.forEach { inlineTag ->
                    val tagCount = uiState.inlineTagCounts[inlineTag] ?: 0
                    if (tagCount > 0) {
                        base.add(inlineTag to tagCount)
                    }
                }
                base
            }

            val grouped = remember(uiState.filteredNotes) {
                uiState.filteredNotes.groupBy { note ->
                    note.naturalKey.split("|").firstOrNull()?.ifBlank { "General" } ?: "General"
                }
            }

            if (windowInfo.isWideWorkspace) {
                NotesDesktopWorkspace(
                    uiState = uiState,
                    grouped = grouped,
                    filterChips = filterChips,
                    activePreviewNote = activePreviewNote,
                    previewDismissed = desktopPreviewDismissed,
                    listState = listState,
                    searchFocusRequester = searchFocusRequester,
                    isDark = isDark,
                    onSearchQueryChange = { viewModel.onSearchQueryChanged(it) },
                    onClearSearch = {
                        viewModel.onSearchQueryChanged("")
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    onFilterSelected = { viewModel.onFilterSelected(it) },
                    onSortOrderSelected = { viewModel.onSortOrderSelected(it) },
                    onCreateNote = startCreateNote,
                    onSelectNote = { note ->
                        desktopTabsState = DesktopTabManager.openNote(desktopTabsState, note.naturalKey, inNewTab = false)
                        desktopPreviewKey = note.naturalKey
                        desktopPreviewDismissed = false
                    },
                    onOpenNoteInNewTab = { note ->
                        desktopTabsState = DesktopTabManager.openNote(desktopTabsState, note.naturalKey, inNewTab = true)
                        desktopPreviewKey = note.naturalKey
                        desktopPreviewDismissed = false
                    },
                    onEditNote = { note ->
                        desktopTabsState = DesktopTabManager.openNote(
                            state = desktopTabsState,
                            noteKey = note.naturalKey,
                            inNewTab = false,
                            mode = DesktopEditorMode.WRITE
                        )
                        desktopPreviewKey = note.naturalKey
                        desktopPreviewDismissed = false
                    },
                    onTogglePin = { note -> viewModel.togglePin(note.naturalKey) },
                    onDeleteNote = { note -> deleteNoteKey = note.naturalKey },
                    onToggleChecklist = { note, lineIndex -> viewModel.toggleChecklist(note.naturalKey, lineIndex) },
                    onClearSelection = {
                        desktopTabsState.activeTabId?.let { id ->
                            desktopTabsState = DesktopTabManager.closeTab(desktopTabsState, id)
                            desktopPreviewKey = desktopTabsState.activeNoteKey
                        }
                    },
                    onRestoreSelection = {
                        val fallback = uiState.filteredNotes.firstOrNull()
                        if (fallback != null) {
                            desktopTabsState = DesktopTabManager.openNote(desktopTabsState, fallback.naturalKey, inNewTab = true)
                            desktopPreviewKey = fallback.naturalKey
                            desktopPreviewDismissed = false
                        }
                    },
                    onWikiLinkClick = { linkTitle ->
                        val target = viewModel.findNoteByTitle(linkTitle)
                        if (target != null) {
                            desktopTabsState = DesktopTabManager.openNote(desktopTabsState, target.naturalKey, inNewTab = false)
                            desktopPreviewKey = target.naturalKey
                            desktopPreviewDismissed = false
                        } else {
                            pendingCreateWikiLinkTitle = linkTitle
                        }
                    },
                    onClearFilters = {
                        viewModel.onSearchQueryChanged("")
                        viewModel.onFilterSelected("All Notes")
                    },
                    onClearFeedback = { viewModel.clearFeedback() },
                    onUndoDelete = performUndo,
                    onExplorerModeSelected = { viewModel.onExplorerModeSelected(it) },
                    onToggleFolderExpanded = { viewModel.toggleFolderExpanded(it) },
                    onExpandAllFolders = { viewModel.expandAllFolders() },
                    onCollapseAllFolders = { viewModel.collapseAllFolders() },
                    onCreateRootFolder = {
                        editingFolder = null
                        newFolderParentId = null
                        showFolderDialog = true
                    },
                    onCreateSubfolder = { parent ->
                        editingFolder = null
                        newFolderParentId = parent.id
                        showFolderDialog = true
                    },
                    onNewNoteInFolder = { folder ->
                        startCreateNoteInFolder(folder?.id)
                    },
                    onRenameFolder = { folder ->
                        editingFolder = folder
                        newFolderParentId = folder.parentId
                        showFolderDialog = true
                    },
                    onMoveFolder = { folder -> movingFolder = folder },
                    onDeleteFolder = { folder -> folderToDelete = folder },
                    onMoveNoteDropped = { noteKey, targetFolderId ->
                        viewModel.moveNoteToFolder(noteKey, targetFolderId)
                    },
                    onRequestMoveNote = { note ->
                        moveNoteKeys = listOf(note.naturalKey)
                    },
                    onRequestBulkMove = {
                        moveNoteKeys = uiState.selectedNoteKeys.toList()
                    },
                    onToggleNoteMultiSelect = { note ->
                        viewModel.toggleNoteSelection(note.naturalKey)
                    },
                    onBulkPinSelected = {
                        val allPinned = uiState.selectedNoteKeys.all { key ->
                            uiState.notes.firstOrNull { it.naturalKey == key }?.isPinned == true
                        }
                        viewModel.bulkPinSelected(!allPinned)
                    },
                    onClearMultiSelect = { viewModel.clearSelection() },
                    onSearchFocusChanged = { isDesktopSearchFocused = it },
                    onOpenShortcuts = { showShortcutsDialog = true },
                    showSidebar = showDesktopSidebar,
                    onToggleSidebar = { showDesktopSidebar = !showDesktopSidebar },
                    pendingSearchFocus = pendingSearchFocus,
                    onSearchFocusConsumed = { pendingSearchFocus = false },
                    onOpenTrash = { showTrashSheet = true },
                    openTasksCount = openTasksCount,
                    flashcardCount = allFlashcards.size,
                    isExportingVault = isExportingVault,
                    onOpenGraph = {
                        desktopTabsState = DesktopTabManager.openGraphTab(desktopTabsState, inNewTab = true)
                    },
                    onOpenTasksHub = {
                        desktopInspectorTab = DesktopInspectorTab.TASKS
                        showDesktopInspector = true
                    },
                    onOpenFlashcards = { showFlashcardsDialog = true },
                    onExportVault = exportVaultAction,
                    onImportMarkdown = importMarkdownAction,
                    tabsState = desktopTabsState,
                    onActivateTab = { tabId ->
                        desktopTabsState = DesktopTabManager.activateTab(desktopTabsState, tabId)
                        desktopPreviewKey = desktopTabsState.activeNoteKey
                    },
                    onCloseTab = { tabId ->
                        desktopTabsState = DesktopTabManager.closeTab(desktopTabsState, tabId)
                        desktopPreviewKey = desktopTabsState.activeNoteKey
                    },
                    onCloseOtherTabs = { tabId ->
                        desktopTabsState = DesktopTabManager.closeOtherTabs(desktopTabsState, tabId)
                        desktopPreviewKey = desktopTabsState.activeNoteKey
                    },
                    onTogglePinTab = { tabId ->
                        desktopTabsState = DesktopTabManager.togglePinTab(desktopTabsState, tabId)
                    },
                    onNewTab = startCreateNote,
                    onGoBack = {
                        desktopTabsState = DesktopTabManager.goBack(desktopTabsState)
                        desktopPreviewKey = desktopTabsState.activeNoteKey
                    },
                    onGoForward = {
                        desktopTabsState = DesktopTabManager.goForward(desktopTabsState)
                        desktopPreviewKey = desktopTabsState.activeNoteKey
                    },
                    inlineEditorMode = activeDesktopMode,
                    onInlineEditorModeChanged = { mode ->
                        desktopTabsState.activeTabId?.let { id ->
                            desktopTabsState = DesktopTabManager.setTabMode(desktopTabsState, id, mode)
                        }
                    },
                    showInspector = showDesktopInspector,
                    onToggleInspector = { showDesktopInspector = !showDesktopInspector },
                    inspectorTab = desktopInspectorTab,
                    onInspectorTabSelected = { desktopInspectorTab = it },
                    onSaveInlineUpdate = { key, course, title, content, alarm, tag, attachedClass, attachment, attachmentPath, folderId ->
                        viewModel.saveInlineNoteUpdate(
                            naturalKey = key,
                            courseCode = course,
                            title = title,
                            content = content,
                            alarmMinutes = alarm,
                            tag = tag,
                            attachedClass = attachedClass,
                            attachmentName = attachment,
                            attachmentPath = attachmentPath,
                            folderId = folderId,
                            folderExplicitlySet = false,
                            attachments = null
                        )
                    },
                    onFlushInlineUpdate = { key, course, title, content, alarm, tag, attachedClass, attachment, attachmentPath, folderId ->
                        viewModel.flushInlineNoteUpdate(
                            naturalKey = key,
                            courseCode = course,
                            title = title,
                            content = content,
                            alarmMinutes = alarm,
                            tag = tag,
                            attachedClass = attachedClass,
                            attachmentName = attachment,
                            attachmentPath = attachmentPath,
                            folderId = folderId,
                            folderExplicitlySet = false,
                            onComplete = { savedKey ->
                                if (savedKey != null) {
                                    if (savedKey != key) {
                                        desktopTabsState = DesktopTabManager.replaceNoteKey(desktopTabsState, key, savedKey)
                                        if (desktopPreviewKey == key) desktopPreviewKey = savedKey
                                    }
                                    desktopTabsState = DesktopTabManager.setDirty(desktopTabsState, savedKey, false)
                                } else {
                                    Toast.makeText(context, "Could not save changes to note", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    },
                    onNoteRekeyed = { oldKey, newKey ->
                        desktopTabsState = DesktopTabManager.replaceNoteKey(desktopTabsState, oldKey, newKey)
                        if (desktopPreviewKey == oldKey) desktopPreviewKey = newKey
                    },
                    onInlineDirtyChanged = { noteKey, dirty ->
                        desktopTabsState = DesktopTabManager.setDirty(desktopTabsState, noteKey, dirty)
                    },
                    onInlineEditorFocusChanged = { isDesktopInlineFocused = it },
                    onOpenCommandPalette = { showCommandPalette = true },
                    noteExistsByTitle = { title -> viewModel.findNoteByTitle(title) != null },
                    onOpenNoteFromGraph = { note, tab ->
                        val mode = if (tab == NoteEditorTab.WRITE) DesktopEditorMode.WRITE else DesktopEditorMode.PREVIEW
                        desktopTabsState = DesktopTabManager.openNote(
                            state = desktopTabsState,
                            noteKey = note.naturalKey,
                            inNewTab = true,
                            mode = mode
                        )
                        desktopPreviewKey = note.naturalKey
                        desktopPreviewDismissed = false
                    }
                )
            } else {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .let {
                        when {
                            windowInfo.isMedium -> it.widthIn(max = 840.dp)
                            windowInfo.isTablet -> it.widthIn(max = windowInfo.maxReadingWidth)
                            else -> it
                        }
                    }
                    .fillMaxWidth()
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                NotesSearchBarCard(
                    searchQuery = uiState.searchQuery,
                    isDark = isDark,
                    focusRequester = searchFocusRequester,
                    showDesktopShortcutHint = windowInfo.isWideWorkspace,
                    onSearchQueryChange = { viewModel.onSearchQueryChanged(it) },
                    onClearSearch = {
                        viewModel.onSearchQueryChanged("")
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Unified single-row filter strip: Folders picker + optional ancestor crumbs + smart/course chips + sort
                val activeFolderSegs = remember(uiState.selectedFilter, uiState.foldersById) {
                    val fid = NoteFilterKeys.extractFolderId(uiState.selectedFilter)
                    NoteFolderTreeHelper.folderPathSegments(fid, uiState.foldersById)
                }
                val isFolderOrUnfiled = activeFolderSegs.isNotEmpty() || uiState.selectedFilter == NoteFilterKeys.UNFILED

                if (windowInfo.isTablet) {
                    // Keep tablet chip strip intact until the dedicated tablet/desktop redesign pass
                    if (filterChips.size > 1 || uiState.notes.isNotEmpty()) {
                        NotesFilterChipsStrip(
                            filterChips = filterChips,
                            selectedFilter = uiState.selectedFilter,
                            onFilterSelected = { viewModel.onFilterSelected(it) },
                            isTabletOrDesktop = true,
                            sortOrder = uiState.sortOrder,
                            onSortOrderSelected = { viewModel.onSortOrderSelected(it) }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Folder picker chip (no misleading total-folders count on active folder!)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isFolderOrUnfiled) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                } else {
                                    ext.surfaceCard
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (isFolderOrUnfiled) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else ext.borderSubtle
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showMobileFoldersSheet = true }
                                    .testTag("mobile_folders_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Folder,
                                        contentDescription = "Browse folders",
                                        tint = if (isFolderOrUnfiled) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = when {
                                            activeFolderSegs.isNotEmpty() -> activeFolderSegs.last().name
                                            uiState.selectedFilter == NoteFilterKeys.UNFILED -> "Unfiled"
                                            else -> "Folders"
                                        },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isFolderOrUnfiled) MaterialTheme.colorScheme.primary else ext.textPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (isFolderOrUnfiled) {
                                IconButton(
                                    onClick = { viewModel.onFilterSelected(NoteFilterKeys.ALL) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .desktopHandCursor()
                                        .testTag("mobile_clear_folder_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear folder filter",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Only show ancestor crumbs when nested 2+ levels deep (never duplicate active folder)
                            if (activeFolderSegs.size > 1) {
                                activeFolderSegs.dropLast(1).forEach { seg ->
                                    Text(text = "↑", color = ext.textMuted, fontSize = 11.sp)
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ext.surfaceElevated,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { viewModel.onFilterSelected(NoteFilterKeys.forFolder(seg.id)) }
                                    ) {
                                        Text(
                                            text = seg.name,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = ext.textSecondary,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }

                            // Smart & course filter chips on the same single row
                            if (filterChips.size > 1) {
                                filterChips.forEach { (label, count) ->
                                    val selected = uiState.selectedFilter.equals(label, ignoreCase = true)
                                    FilterChip(
                                        selected = selected,
                                        onClick = { viewModel.onFilterSelected(label) },
                                        label = {
                                            Text(
                                                text = "$label ($count)",
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.desktopHandCursor()
                                    )
                                }
                            }
                        }

                        // Compact Sort icon pinned right
                        Box {
                            IconButton(
                                onClick = { showMobileSortMenu = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .desktopHandCursor()
                                    .testTag("notes_sort_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Sort,
                                    contentDescription = "Sort notes (${uiState.sortOrder.label})",
                                    tint = if (uiState.sortOrder != NoteSortOrder.PINNED_FIRST) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        ext.textSecondary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showMobileSortMenu,
                                onDismissRequest = { showMobileSortMenu = false }
                            ) {
                                NoteSortOrder.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = option.label,
                                                fontWeight = if (option == uiState.sortOrder) FontWeight.Bold else FontWeight.Normal,
                                                color = if (option == uiState.sortOrder) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                        },
                                        onClick = {
                                            showMobileSortMenu = false
                                            viewModel.onSortOrderSelected(option)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }

                NotesFeedbackBanners(
                    errorMessage = uiState.errorMessage,
                    userMessage = uiState.userMessage,
                    isDark = isDark,
                    undoLabel = if (performUndo != null) "Undo" else null,
                    onUndo = performUndo,
                    onDismiss = { viewModel.clearFeedback() }
                )

                if (uiState.isLoading) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (uiState.filteredNotes.isEmpty()) {
                    NotesEmptyStateView(
                        searchQuery = uiState.searchQuery,
                        selectedFilter = uiState.selectedFilter,
                        foldersById = uiState.foldersById,
                        onClearFilters = {
                            viewModel.onSearchQueryChanged("")
                            viewModel.onFilterSelected("All Notes")
                        },
                        onCreateNote = startCreateNote
                    )
                } else if (windowInfo.isTablet) {
                    LazyVerticalGrid(
                        state = tabletGridState,
                        columns = GridCells.Adaptive(minSize = 270.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = listBottomPadding),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        grouped.forEach { (courseCode, notes) ->
                            item(key = "grid_header_$courseCode", span = { GridItemSpan(maxLineSpan) }) {
                                NotesCourseGroupHeader(
                                    courseCode = courseCode,
                                    notesCount = notes.size,
                                    availableCourses = uiState.availableCourses,
                                    isDark = isDark,
                                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                                )
                            }

                            items(notes, key = { it.naturalKey }) { note ->
                                val folderLabel = remember(note.folderId, uiState.foldersById) {
                                    note.folderId?.let { uiState.foldersById[it]?.name }
                                }
                                NoteCardItem(
                                    note = note,
                                    courseCode = courseCode,
                                    isDark = isDark,
                                    folderPathLabel = folderLabel,
                                    modifier = Modifier.animateItem(),
                                    onOpen = { openNoteInEditor(note, null) },
                                    onEdit = { openNoteInEditor(note, NoteEditorTab.WRITE) },
                                    onTogglePin = { viewModel.togglePin(note.naturalKey) },
                                    onMoveToFolder = { moveNoteKeys = listOf(note.naturalKey) },
                                    onDelete = { deleteNoteKey = note.naturalKey }
                                )
                            }
                        }
                    }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = listBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    grouped.forEach { (courseCode, notes) ->
                        item(key = "header_$courseCode") {
                            NotesCourseGroupHeader(
                                courseCode = courseCode,
                                notesCount = notes.size,
                                availableCourses = uiState.availableCourses,
                                isDark = isDark,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }

                        items(notes, key = { it.naturalKey }) { note ->
                            val folderLabel = remember(note.folderId, uiState.foldersById) {
                                note.folderId?.let { uiState.foldersById[it]?.name }
                            }
                            NoteCardItem(
                                note = note,
                                courseCode = courseCode,
                                isDark = isDark,
                                folderPathLabel = folderLabel,
                                modifier = Modifier.animateItem(),
                                onOpen = { openNoteInEditor(note, null) },
                                onEdit = { openNoteInEditor(note, NoteEditorTab.WRITE) },
                                onTogglePin = { viewModel.togglePin(note.naturalKey) },
                                onMoveToFolder = { moveNoteKeys = listOf(note.naturalKey) },
                                onDelete = { deleteNoteKey = note.naturalKey }
                            )
                        }
                    }
                }
            }
        }
        }
        }
    }

    if (noteToDelete != null) {
        val target = noteToDelete
        AlertDialog(
            onDismissRequest = { deleteNoteKey = null },
            properties = DialogProperties(usePlatformDefaultWidth = !windowInfo.preferDesktopDialogs),
            modifier = Modifier
                .widthIn(min = 340.dp, max = 460.dp)
                .onEscapeKey { deleteNoteKey = null },
            icon = {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Delete this note?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Are you sure you want to delete \"${target.title ?: "Untitled Note"}\"? You can undo right after deleting.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteNote(
                            naturalKey = target.naturalKey,
                            attachmentPath = target.attachmentPath,
                            context = context
                        )
                        if (desktopPreviewKey == target.naturalKey) {
                            desktopPreviewKey = null
                        }
                        deleteNoteKey = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteNoteKey = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showProfileSheet) {
        val enrolledProg = enrolledProgrammeOverride?.takeIf { it.isNotBlank() }
            ?: (repository.getInitialProgramme() ?: "")
        val activeProg = activeProgrammeOverride?.takeIf { it.isNotBlank() }
            ?: uiState.userProgramme
        AcademicProfileSheet(
            programme = activeProg,
            enrolledProgramme = enrolledProg,
            isPeeking = isPeeking,
            onDismiss = { showProfileSheet = false },
            onPeekProgramme = { peekGroup ->
                showProfileSheet = false
                onPeekProgramme(peekGroup)
                onNavigateToTimetable()
            },
            onResetToEnrolled = {
                showProfileSheet = false
                onResetToEnrolled()
                onNavigateToTimetable()
            },
            onSetOfficialProgramme = { newGroup ->
                showProfileSheet = false
                onSetOfficialProgramme(newGroup)
                onNavigateToTimetable()
            },
            onReconfigureProfile = {
                showProfileSheet = false
                onReconfigureAcademicProfile()
            },
            onOpenSettings = {
                showProfileSheet = false
                onSettingsClick()
            },
            onNavigateToTimetable = {
                showProfileSheet = false
                onNavigateToTimetable()
            }
        )
    }

    if (showFolderDialog) {
        CreateOrEditFolderDialog(
            existingFolder = editingFolder,
            initialParentId = newFolderParentId,
            allFolders = uiState.folders,
            onDismiss = {
                showFolderDialog = false
                editingFolder = null
                assignCreatedFolderToNotes = null
            },
            onConfirm = { name, parentId, colorHex ->
                val targetEdit = editingFolder
                val pendingAssign = assignCreatedFolderToNotes
                showFolderDialog = false
                editingFolder = null
                assignCreatedFolderToNotes = null
                if (targetEdit != null) {
                    viewModel.renameOrRecolorFolder(targetEdit.id, name, colorHex)
                } else {
                    viewModel.createFolder(name, parentId, colorHex) { res ->
                        res.onSuccess { created ->
                            if (!pendingAssign.isNullOrEmpty()) {
                                viewModel.moveNotesToFolder(pendingAssign, created.id)
                            }
                        }
                    }
                }
            }
        )
    }

    folderToDelete?.let { target ->
        val directNotesCount = uiState.notes.count { it.folderId == target.id }
        val childCount = uiState.folders.count { !it.isDeleted && it.parentId == target.id }
        val parentName = target.parentId?.let { uiState.foldersById[it]?.name }
        DeleteFolderConfirmDialog(
            folder = target,
            directNoteCount = directNotesCount,
            childFolderCount = childCount,
            parentName = parentName,
            onDismiss = { folderToDelete = null },
            onConfirm = {
                viewModel.deleteFolder(target.id)
                folderToDelete = null
            }
        )
    }

    moveNoteKeys?.let { keys ->
        val currentFid = if (keys.size == 1) {
            uiState.notes.firstOrNull { it.naturalKey == keys.first() }?.folderId
        } else null
        MoveToFolderSheet(
            title = if (keys.size == 1) "Move Note to Folder" else "Move ${keys.size} Notes",
            currentFolderId = currentFid,
            allFolders = uiState.folders,
            folderTree = uiState.folderTree,
            onDismiss = { moveNoteKeys = null },
            onSelectFolder = { destFolderId ->
                viewModel.moveNotesToFolder(keys, destFolderId)
                moveNoteKeys = null
            },
            onCreateNewFolder = {
                assignCreatedFolderToNotes = keys
                moveNoteKeys = null
                editingFolder = null
                newFolderParentId = null
                showFolderDialog = true
            }
        )
    }

    movingFolder?.let { target ->
        MoveToFolderSheet(
            title = "Move \"${target.name}\"",
            currentFolderId = target.parentId,
            allFolders = uiState.folders,
            folderTree = uiState.folderTree,
            movingFolderId = target.id,
            onDismiss = { movingFolder = null },
            onSelectFolder = { destParentId ->
                viewModel.moveFolder(target.id, destParentId)
                movingFolder = null
            },
            onCreateNewFolder = {}
        )
    }

    if (showMobileFoldersSheet) {
        MobileFoldersSheet(
            totalNotesCount = uiState.notes.size,
            pinnedCount = uiState.notes.count { it.isPinned },
            alertsCount = uiState.notes.count { it.alarmMinutes != null },
            checklistsCount = uiState.notes.count { MarkdownUtils.countChecklistProgress(it.content) != null },
            unfiledCount = uiState.unfiledCount,
            folderTree = uiState.folderTree,
            expandedFolderIds = uiState.expandedFolderIds,
            selectedFilter = uiState.selectedFilter,
            onDismiss = { showMobileFoldersSheet = false },
            onSelectFilter = { viewModel.onFilterSelected(it) },
            onToggleExpand = { viewModel.toggleFolderExpanded(it) },
            onCreateRootFolder = {
                showMobileFoldersSheet = false
                editingFolder = null
                newFolderParentId = null
                showFolderDialog = true
            },
            onCreateSubfolder = { parent ->
                showMobileFoldersSheet = false
                editingFolder = null
                newFolderParentId = parent.id
                showFolderDialog = true
            },
            onNewNoteInFolder = { folder ->
                startCreateNoteInFolder(folder.id)
            },
            onRenameFolder = { folder ->
                showMobileFoldersSheet = false
                editingFolder = folder
                newFolderParentId = folder.parentId
                showFolderDialog = true
            },
            onMoveFolder = { folder ->
                showMobileFoldersSheet = false
                movingFolder = folder
            },
            onDeleteFolder = { folder ->
                showMobileFoldersSheet = false
                folderToDelete = folder
            }
        )
    }

    if (showTrashSheet) {
        NotesTrashSheet(
            trashedNotes = uiState.trashedNotes,
            onRestore = { note -> viewModel.restoreTrashedNote(note.naturalKey) },
            onDeleteForever = { note -> viewModel.permanentlyDeleteTrashedNote(note.naturalKey, context) },
            onEmptyTrash = { viewModel.emptyTrash(context) },
            onDismiss = { showTrashSheet = false }
        )
    }

    if (showGraphDialog) {
        NotesGraphDialog(
            notes = uiState.notes,
            onOpenNote = { note, tab -> openNoteInEditor(note, tab) },
            onDismiss = { showGraphDialog = false }
        )
    }

    if (showTasksHubSheet) {
        NotesTasksHubSheet(
            notes = uiState.notes,
            onToggleTask = { note, lineIndex -> viewModel.toggleChecklist(note.naturalKey, lineIndex) },
            onOpenNote = { note -> openNoteInEditor(note, NoteEditorTab.WRITE) },
            onDismiss = { showTasksHubSheet = false }
        )
    }

    if (showFlashcardsDialog) {
        NoteFlashcardDeckDialog(
            deckTitle = "All Notes Deck",
            cards = allFlashcards,
            onDismiss = { showFlashcardsDialog = false }
        )
    }

    if (showShortcutsDialog) {
        NotesShortcutsDialog(onDismiss = { showShortcutsDialog = false })
    }
        }
    }

    // Desktop-only unified Command Palette (strictly NEVER rendered on mobile)
    if (windowInfo.isWideWorkspace && showCommandPalette) {
        val desktopCommands = remember(
            showDesktopSidebar,
            showDesktopInspector,
            activeDesktopMode,
            desktopTabsState.activeTabId,
            desktopTabsState.closedStack.size
        ) {
            listOf(
                DesktopCommandItem(
                    id = "new_note",
                    label = "New note tab",
                    shortcut = "Ctrl+T",
                    icon = Icons.Default.Add,
                    keywords = "create blank",
                    action = startCreateNote
                ),
                DesktopCommandItem(
                    id = "new_folder",
                    label = "New folder",
                    shortcut = "Ctrl+Shift+N",
                    icon = Icons.Default.CreateNewFolder,
                    keywords = "directory",
                    action = {
                        editingFolder = null
                        newFolderParentId = viewModel.activeFolderIdForNewNote()
                        showFolderDialog = true
                    }
                ),
                DesktopCommandItem(
                    id = "toggle_edit",
                    label = if (activeDesktopMode == DesktopEditorMode.PREVIEW) "Edit current note" else "Switch to reading view",
                    shortcut = "Ctrl+E",
                    icon = Icons.Default.Edit,
                    keywords = "write read preview",
                    action = {
                        desktopTabsState.activeTabId?.let { id ->
                            val nextMode = if (activeDesktopMode == DesktopEditorMode.PREVIEW) {
                                DesktopEditorMode.WRITE
                            } else {
                                DesktopEditorMode.PREVIEW
                            }
                            desktopTabsState = DesktopTabManager.setTabMode(desktopTabsState, id, nextMode)
                        }
                    }
                ),
                DesktopCommandItem(
                    id = "toggle_split",
                    label = "Toggle split editor view",
                    shortcut = "Ctrl+Shift+E",
                    icon = Icons.Outlined.VerticalSplit,
                    keywords = "side by side preview",
                    action = {
                        desktopTabsState.activeTabId?.let { id ->
                            val nextMode = if (activeDesktopMode == DesktopEditorMode.SPLIT) {
                                DesktopEditorMode.WRITE
                            } else {
                                DesktopEditorMode.SPLIT
                            }
                            desktopTabsState = DesktopTabManager.setTabMode(desktopTabsState, id, nextMode)
                        }
                    }
                ),
                DesktopCommandItem(
                    id = "open_graph",
                    label = "Open knowledge graph tab",
                    shortcut = "Ctrl+Shift+G",
                    icon = Icons.Outlined.Hub,
                    keywords = "links network map",
                    action = {
                        desktopTabsState = DesktopTabManager.openGraphTab(desktopTabsState, inNewTab = true)
                    }
                ),
                DesktopCommandItem(
                    id = "open_tasks_inspector",
                    label = "Open tasks inspector",
                    icon = Icons.Outlined.TaskAlt,
                    keywords = "checklist todo",
                    action = {
                        desktopInspectorTab = DesktopInspectorTab.TASKS
                        showDesktopInspector = true
                    }
                ),
                DesktopCommandItem(
                    id = "open_flashcards",
                    label = "Study flashcards",
                    icon = Icons.Outlined.Style,
                    keywords = "active recall deck",
                    action = { showFlashcardsDialog = true }
                ),
                DesktopCommandItem(
                    id = "import_md",
                    label = "Import Markdown (.md)",
                    icon = Icons.Outlined.UploadFile,
                    keywords = "import upload obsidian markdown file",
                    action = importMarkdownAction
                ),
                DesktopCommandItem(
                    id = "export_vault",
                    label = "Export vault (.zip)",
                    icon = Icons.Outlined.Archive,
                    keywords = "backup markdown",
                    action = exportVaultAction
                ),
                DesktopCommandItem(
                    id = "toggle_left_sidebar",
                    label = if (showDesktopSidebar) "Hide notes sidebar" else "Show notes sidebar",
                    shortcut = "Ctrl+\\",
                    icon = Icons.Outlined.Folder,
                    keywords = "explorer tree",
                    action = { showDesktopSidebar = !showDesktopSidebar }
                ),
                DesktopCommandItem(
                    id = "toggle_right_inspector",
                    label = if (showDesktopInspector) "Hide right inspector" else "Show right inspector",
                    shortcut = "Ctrl+Shift+I",
                    icon = Icons.Outlined.TaskAlt,
                    keywords = "outline backlinks",
                    action = { showDesktopInspector = !showDesktopInspector }
                ),
                DesktopCommandItem(
                    id = "close_tab",
                    label = "Close active tab",
                    shortcut = "Ctrl+W",
                    icon = Icons.Default.Close,
                    keywords = "dismiss",
                    action = {
                        desktopTabsState.activeTabId?.let { id ->
                            desktopTabsState = DesktopTabManager.closeTab(desktopTabsState, id)
                            desktopPreviewKey = desktopTabsState.activeNoteKey
                        }
                    }
                ),
                DesktopCommandItem(
                    id = "reopen_tab",
                    label = "Reopen closed tab",
                    shortcut = "Ctrl+Shift+T",
                    icon = Icons.Outlined.Folder,
                    keywords = "restore undo tab",
                    action = {
                        desktopTabsState = DesktopTabManager.reopenClosedTab(desktopTabsState)
                        desktopPreviewKey = desktopTabsState.activeNoteKey
                    }
                ),
                DesktopCommandItem(
                    id = "open_trash",
                    label = "Open trash",
                    icon = Icons.Outlined.DeleteOutline,
                    keywords = "deleted restore",
                    action = { showTrashSheet = true }
                ),
                DesktopCommandItem(
                    id = "shortcuts",
                    label = "Keyboard shortcuts",
                    shortcut = "Ctrl+/",
                    icon = Icons.Outlined.Keyboard,
                    keywords = "help hotkeys",
                    action = { showShortcutsDialog = true }
                )
            )
        }
        DesktopCommandPaletteDialog(
            commands = desktopCommands,
            notes = uiState.notes,
            foldersById = uiState.foldersById,
            onSelectNote = { selected, inNewTab ->
                desktopTabsState = DesktopTabManager.openNote(desktopTabsState, selected.naturalKey, inNewTab = inNewTab)
                desktopPreviewKey = selected.naturalKey
                desktopPreviewDismissed = false
            },
            onDismiss = { showCommandPalette = false }
        )
    }

    pendingCreateWikiLinkTitle?.let { missingTitle ->
        AlertDialog(
            onDismissRequest = { pendingCreateWikiLinkTitle = null },
            title = { Text("Create linked note?") },
            text = { Text("No note titled \"$missingTitle\" exists yet. Create it now and open it in a tab?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val titleToCreate = missingTitle
                        pendingCreateWikiLinkTitle = null
                        createDesktopNoteAndOpenTab(
                            activePreviewNote?.folderId ?: viewModel.activeFolderIdForNewNote(),
                            titleToCreate,
                            true
                        )
                    }
                ) {
                    Text("Create & Open", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingCreateWikiLinkTitle = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showQuickSwitcher) {
        NotesQuickSwitcherDialog(
            notes = uiState.notes,
            foldersById = uiState.foldersById,
            onDismiss = { showQuickSwitcher = false },
            onSelectNote = { selected ->
                showQuickSwitcher = false
                if (isEditing) {
                    if (selected.naturalKey != editingNoteKey) {
                        if (editorIsDirty) {
                            pendingQuickSwitchNote = selected
                        } else {
                            openNoteInEditor(selected, NoteEditorTab.WRITE)
                        }
                    }
                } else {
                    desktopTabsState = DesktopTabManager.openNote(desktopTabsState, selected.naturalKey, inNewTab = false)
                    desktopPreviewKey = selected.naturalKey
                    desktopPreviewDismissed = false
                }
            }
        )
    }

    pendingQuickSwitchNote?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingQuickSwitchNote = null },
            title = { Text("Unsaved changes") },
            text = { Text("Discard unsaved edits and switch to \"${target.title?.ifBlank { "Untitled Note" } ?: "Untitled Note"}\"?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingQuickSwitchNote = null
                        val oldKey = editingNoteKey ?: "__new__"
                        openNoteInEditor(target, NoteEditorTab.WRITE)
                        discardedDraftKeyToClear = oldKey
                    }
                ) {
                    Text("Discard & Switch", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingQuickSwitchNote = null }) {
                    Text("Keep Editing")
                }
            }
        )
    }
}
