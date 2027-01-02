package com.lectures.features.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.core.storage.AttachmentStore
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.rememberPrefersReducedMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class MarkdownHeading(
    val level: Int,
    val title: String,
    val lineIndex: Int
)

private val HEADING_LINE_REGEX = Regex("^(#{1,3})\\s+(.+?)\\s*$")
private val WIKI_LINK_REGEX = Regex("\\[\\[([^\\]|]+)(?:\\|[^\\]]+)?\\]\\]")

internal fun extractMarkdownHeadings(markdown: String): List<MarkdownHeading> {
    if (markdown.isBlank()) return emptyList()
    var inCodeFence = false
    val result = mutableListOf<MarkdownHeading>()
    markdown.lineSequence().forEachIndexed { index, line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            inCodeFence = !inCodeFence
            return@forEachIndexed
        }
        if (inCodeFence) return@forEachIndexed
        val match = HEADING_LINE_REGEX.matchEntire(trimmed) ?: return@forEachIndexed
        result.add(
            MarkdownHeading(
                level = match.groupValues[1].length,
                title = match.groupValues[2].trim(),
                lineIndex = index
            )
        )
    }
    return result
}

internal fun extractWikiLinkTargets(markdown: String): List<String> {
    if (markdown.isBlank()) return emptyList()
    return WIKI_LINK_REGEX.findAll(markdown)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .toList()
}

private fun parseCourseColorSafe(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: IllegalArgumentException) {
        fallback
    }
}

/**
 * Obsidian-inspired 3-pane desktop Notes workspace:
 * - Left collapsible Course/File Explorer tree (replaces sparse card grid + floating FAB overlap)
 * - Center calm reading canvas with breadcrumb header and one-click Edit
 * - Optional collapsible right Outline / Backlinks sidebar (collapsed by default)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DesktopIconTooltip(
    text: String,
    content: @Composable () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(text, fontSize = 11.5.sp) } },
        state = rememberTooltipState(),
        content = content
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NotesDesktopWorkspace(
    uiState: NotesUiState,
    grouped: Map<String, List<LectureNote>>,
    filterChips: List<Pair<String, Int>>,
    activePreviewNote: LectureNote?,
    previewDismissed: Boolean,
    listState: LazyListState,
    searchFocusRequester: FocusRequester,
    isDark: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onFilterSelected: (String) -> Unit,
    onSortOrderSelected: (NoteSortOrder) -> Unit,
    onCreateNote: () -> Unit,
    onSelectNote: (LectureNote) -> Unit,
    onOpenNoteInNewTab: (LectureNote) -> Unit = onSelectNote,
    onEditNote: (LectureNote) -> Unit,
    onTogglePin: (LectureNote) -> Unit,
    onDeleteNote: (LectureNote) -> Unit,
    onToggleChecklist: (LectureNote, Int) -> Unit,
    onClearSelection: () -> Unit,
    onRestoreSelection: () -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onClearFilters: () -> Unit,
    onClearFeedback: () -> Unit,
    onUndoDelete: (() -> Unit)?,
    onExplorerModeSelected: (NotesExplorerMode) -> Unit = {},
    onToggleFolderExpanded: (String) -> Unit = {},
    onExpandAllFolders: () -> Unit = {},
    onCollapseAllFolders: () -> Unit = {},
    onCreateRootFolder: () -> Unit = {},
    onCreateSubfolder: (NoteFolder) -> Unit = {},
    onNewNoteInFolder: (NoteFolder?) -> Unit = { onCreateNote() },
    onRenameFolder: (NoteFolder) -> Unit = {},
    onMoveFolder: (NoteFolder) -> Unit = {},
    onDeleteFolder: (NoteFolder) -> Unit = {},
    onMoveNoteDropped: (String, String?) -> Unit = { _, _ -> },
    onRequestMoveNote: (LectureNote) -> Unit = {},
    onRequestBulkMove: () -> Unit = {},
    onToggleNoteMultiSelect: (LectureNote) -> Unit = {},
    onBulkPinSelected: () -> Unit = {},
    onClearMultiSelect: () -> Unit = {},
    onSearchFocusChanged: (Boolean) -> Unit = {},
    onOpenShortcuts: () -> Unit = {},
    showSidebar: Boolean = true,
    onToggleSidebar: () -> Unit = {},
    pendingSearchFocus: Boolean = false,
    onSearchFocusConsumed: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    openTasksCount: Int = 0,
    flashcardCount: Int = 0,
    isExportingVault: Boolean = false,
    onOpenGraph: () -> Unit = {},
    onOpenTasksHub: () -> Unit = {},
    onOpenFlashcards: () -> Unit = {},
    onExportVault: () -> Unit = {},
    tabsState: DesktopTabsState = DesktopTabsState(),
    onActivateTab: (String) -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onCloseOtherTabs: (String) -> Unit = {},
    onTogglePinTab: (String) -> Unit = {},
    onNewTab: () -> Unit = onCreateNote,
    onGoBack: () -> Unit = {},
    onGoForward: () -> Unit = {},
    inlineEditorMode: DesktopEditorMode = DesktopEditorMode.PREVIEW,
    onInlineEditorModeChanged: (DesktopEditorMode) -> Unit = {},
    showInspector: Boolean = false,
    onToggleInspector: () -> Unit = {},
    inspectorTab: DesktopInspectorTab = DesktopInspectorTab.OUTLINE,
    onInspectorTabSelected: (DesktopInspectorTab) -> Unit = {},
    onSaveInlineUpdate: suspend (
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
    ) -> String? = { _, _, _, _, _, _, _, _, _, _ -> null },
    onFlushInlineUpdate: (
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
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onNoteRekeyed: (oldKey: String, newKey: String) -> Unit = { _, _ -> },
    onInlineDirtyChanged: (String, Boolean) -> Unit = { _, _ -> },
    onInlineEditorFocusChanged: (Boolean) -> Unit = {},
    onOpenCommandPalette: () -> Unit = onOpenShortcuts,
    noteExistsByTitle: (String) -> Boolean = { false },
    onOpenNoteFromGraph: (LectureNote, NoteEditorTab) -> Unit = { note, _ -> onSelectNote(note) },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val reducedMotion = rememberPrefersReducedMotion()
    val coroutineScope = rememberCoroutineScope()
    val readingScrollState = rememberScrollState()
    val writeScrollState = rememberScrollState()
    val previewScrollState = rememberScrollState()
    var readingHeaderHeightPx by remember { mutableIntStateOf(0) }

    // Resizable pane widths persisted across recompositions
    var leftSidebarWidthDp by rememberSaveable { mutableStateOf(272f) }
    var rightInspectorWidthDp by rememberSaveable { mutableStateOf(248f) }

    // Status telemetry reported from the inline editor when editing in place
    var inlineSaveStatus by remember(activePreviewNote?.naturalKey) { mutableStateOf(NoteAutoSaveStatus.CLEAN) }
    var inlineSizeStatus by remember(activePreviewNote?.naturalKey) {
        mutableStateOf(computeNoteSizeStatus(activePreviewNote?.content.orEmpty()))
    }
    var inlineWords by remember(activePreviewNote?.naturalKey) { mutableIntStateOf(0) }
    var inlineChars by remember(activePreviewNote?.naturalKey) { mutableIntStateOf(0) }

    val notesByKey = remember(uiState.notes) { uiState.notes.associateBy { it.naturalKey } }
    val activeTab = tabsState.activeTab
    val isGraphTabActive = activeTab?.kind is DesktopTabKind.GraphTab
    val isEditingInPlace = !isGraphTabActive && activePreviewNote != null && inlineEditorMode != DesktopEditorMode.PREVIEW

    LaunchedEffect(activePreviewNote?.naturalKey) {
        readingScrollState.scrollTo(0)
        writeScrollState.scrollTo(0)
        previewScrollState.scrollTo(0)
        readingHeaderHeightPx = 0
    }
    LaunchedEffect(pendingSearchFocus, showSidebar) {
        if (pendingSearchFocus && showSidebar) {
            delay(60L)
            try {
                searchFocusRequester.requestFocus()
            } catch (_: Exception) {
            } finally {
                onSearchFocusConsumed()
            }
        }
    }

    var sortMenuExpanded by remember { mutableStateOf(false) }
    val collapsedCourses = remember { mutableStateMapOf<String, Boolean>() }

    val allCourseKeys = remember(grouped) { grouped.keys.toList() }
    val allCollapsed = allCourseKeys.isNotEmpty() && allCourseKeys.all { collapsedCourses[it] == true }

    val activeCourseCode = remember(activePreviewNote) {
        activePreviewNote?.naturalKey?.split("|")?.firstOrNull()?.ifBlank { "General" } ?: "Notes"
    }
    val activeFolderSegments = remember(activePreviewNote?.folderId, uiState.foldersById) {
        NoteFolderTreeHelper.folderPathSegments(activePreviewNote?.folderId, uiState.foldersById)
    }
    val activeHeadings = remember(activePreviewNote?.content) {
        extractMarkdownHeadings(activePreviewNote?.content.orEmpty())
    }
    val outgoingLinks = remember(activePreviewNote?.content) {
        extractWikiLinkTargets(activePreviewNote?.content.orEmpty())
    }
    val backlinks = remember(activePreviewNote?.title, uiState.notes) {
        val targetTitle = activePreviewNote?.title?.trim().orEmpty()
        if (targetTitle.isBlank()) {
            emptyList()
        } else {
            uiState.notes.filter { candidate ->
                candidate.naturalKey != activePreviewNote?.naturalKey &&
                    extractWikiLinkTargets(candidate.content).any { it.equals(targetTitle, ignoreCase = true) }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. LEFT COLLAPSIBLE COURSE & FILE EXPLORER
        AnimatedVisibility(
            visible = showSidebar,
            enter = if (reducedMotion) fadeIn() else expandHorizontally() + fadeIn(),
            exit = if (reducedMotion) fadeOut() else shrinkHorizontally() + fadeOut()
        ) {
            Surface(
                color = ext.surfaceCard,
                modifier = Modifier
                    .width(leftSidebarWidthDp.dp)
                    .fillMaxHeight()
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Compact desktop explorer header toolbar (38.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .padding(start = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Notes",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = "${uiState.filteredNotes.size}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            DesktopIconTooltip("New note (Ctrl+T)") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onCreateNote)
                                        .desktopHoverable()
                                        .desktopHandCursor()
                                        .testTag("add_note_fab")
                                ) {
                                    Icon(
                                        Icons.Default.Add,
                                        contentDescription = "New Note",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            DesktopIconTooltip("New folder (Ctrl+Shift+N)") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onCreateRootFolder)
                                        .desktopHoverable()
                                        .desktopHandCursor()
                                        .testTag("create_folder_btn")
                                ) {
                                    Icon(
                                        Icons.Default.CreateNewFolder,
                                        contentDescription = "New Folder",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            val foldersAllCollapsed = uiState.folders.isNotEmpty() && uiState.expandedFolderIds.isEmpty()
                            val showExpandIcon = if (uiState.explorerMode == NotesExplorerMode.FOLDERS) foldersAllCollapsed else allCollapsed
                            DesktopIconTooltip(if (showExpandIcon) "Expand all" else "Collapse all") {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            if (uiState.explorerMode == NotesExplorerMode.FOLDERS) {
                                                if (foldersAllCollapsed) onExpandAllFolders() else onCollapseAllFolders()
                                            } else {
                                                val nextState = !allCollapsed
                                                allCourseKeys.forEach { collapsedCourses[it] = nextState }
                                            }
                                        }
                                        .desktopHoverable()
                                        .desktopHandCursor()
                                ) {
                                    Icon(
                                        imageVector = if (showExpandIcon) Icons.Outlined.UnfoldMore else Icons.Outlined.UnfoldLess,
                                        contentDescription = if (showExpandIcon) "Expand all" else "Collapse all",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Box {
                                DesktopIconTooltip("Sort notes") {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { sortMenuExpanded = true }
                                            .desktopHoverable()
                                            .desktopHandCursor()
                                            .testTag("notes_sort_button")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.Sort,
                                            contentDescription = "Sort notes",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = sortMenuExpanded,
                                    onDismissRequest = { sortMenuExpanded = false }
                                ) {
                                    NoteSortOrder.entries.forEach { order ->
                                        val isActive = uiState.sortOrder == order
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = order.label,
                                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (isActive) {
                                                        Icon(
                                                            Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            onClick = {
                                                onSortOrderSelected(order)
                                                sortMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Slim desktop search input (36.dp)
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, ext.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .padding(start = 9.dp, end = 3.dp)
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Search notes",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (uiState.searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search notes...",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = uiState.searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                        .onFocusChanged { onSearchFocusChanged(it.isFocused) }
                                        .onPreviewKeyEvent { event ->
                                            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && uiState.searchQuery.isNotEmpty()) {
                                                onClearSearch()
                                                true
                                            } else false
                                        }
                                        .testTag("notes_search_input")
                                )
                            }
                            if (uiState.searchQuery.isNotBlank()) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .clickable(onClick = onClearSearch)
                                        .desktopHoverable()
                                        .desktopHandCursor()
                                        .testTag("notes_search_clear_btn")
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Clear search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "^F",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ext.textMuted
                                    )
                                }
                            }
                        }
                    }

                    // Folders | Courses segmented mode switcher
                    DesktopExplorerModeSwitcher(
                        mode = uiState.explorerMode,
                        onModeSelected = onExplorerModeSelected,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )

                    if (uiState.selectedNoteKeys.isNotEmpty()) {
                        DesktopBulkActionBar(
                            selectedCount = uiState.selectedNoteKeys.size,
                            onMoveSelected = onRequestBulkMove,
                            onPinSelected = onBulkPinSelected,
                            onClearSelection = onClearMultiSelect,
                            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp)
                        )
                    }

                    // Compact quick filter strip (shown in Courses mode; Folders mode uses smart view rows)
                    if (uiState.explorerMode == NotesExplorerMode.COURSES && filterChips.size > 1) {
                        val chipScrollState = rememberScrollState()
                        val fadeColor = ext.surfaceCard
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(chipScrollState)
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                filterChips.take(6).forEach { (label, count) ->
                                    val selected = uiState.selectedFilter.equals(label, ignoreCase = true)
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onFilterSelected(label) },
                                        label = {
                                            Text(
                                                text = if (label == "All Notes") "All ($count)" else "$label ($count)",
                                                fontSize = 11.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.desktopHandCursor()
                                    )
                                }
                            }
                            if (chipScrollState.canScrollBackward || chipScrollState.canScrollForward) {
                                Box(modifier = Modifier.matchParentSize()) {
                                    if (chipScrollState.canScrollBackward) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterStart)
                                                .width(20.dp)
                                                .fillMaxHeight()
                                                .background(
                                                    Brush.horizontalGradient(
                                                        colors = listOf(fadeColor, fadeColor.copy(alpha = 0f))
                                                    )
                                                )
                                        )
                                    }
                                    if (chipScrollState.canScrollForward) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterEnd)
                                                .width(28.dp)
                                                .fillMaxHeight()
                                                .background(
                                                    Brush.horizontalGradient(
                                                        colors = listOf(fadeColor.copy(alpha = 0f), fadeColor)
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = ext.borderSubtle)

                    // Explorer body: Loading indicator, First-Class Folder Tree, OR Automatic Course Tree
                    if (uiState.isLoading) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                                strokeWidth = 2.5.dp
                            )
                        }
                    } else if (uiState.explorerMode == NotesExplorerMode.FOLDERS) {
                        DesktopFolderTreeSidebarBody(
                            uiState = uiState,
                            activePreviewNote = activePreviewNote,
                            listState = listState,
                            isDark = isDark,
                            onFilterSelected = onFilterSelected,
                            onToggleFolderExpanded = onToggleFolderExpanded,
                            onSelectNote = onSelectNote,
                            onEditNote = onEditNote,
                            onToggleNoteSelection = onToggleNoteMultiSelect,
                            onMoveNoteDropped = onMoveNoteDropped,
                            onCreateRootFolder = onCreateRootFolder,
                            onCreateSubfolder = onCreateSubfolder,
                            onNewNoteInFolder = onNewNoteInFolder,
                            onRenameFolder = onRenameFolder,
                            onMoveFolder = onMoveFolder,
                            onDeleteFolder = onDeleteFolder,
                            onRequestMoveNote = onRequestMoveNote,
                            onOpenNoteInNewTab = onOpenNoteInNewTab,
                            onTogglePinNote = onTogglePin,
                            onDeleteNote = onDeleteNote,
                            modifier = Modifier.weight(1f)
                        )
                    } else if (uiState.filteredNotes.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Notes,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (uiState.searchQuery.isNotBlank() || uiState.selectedFilter != "All Notes") {
                                    "No matching notes"
                                } else {
                                    "No notes yet"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (uiState.searchQuery.isNotBlank() || uiState.selectedFilter != "All Notes") {
                                OutlinedButton(
                                    onClick = onClearFilters,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                                ) {
                                    Text("Clear filters", fontSize = 12.sp)
                                }
                            } else {
                                Button(
                                    onClick = onCreateNote,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                                ) {
                                    Text("New Note", fontSize = 12.sp)
                                }
                            }
                        }
                    } else {
                        val defaultCourseColor = MaterialTheme.colorScheme.primary
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("notes_courses_sidebar_list"),
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            grouped.forEach { (courseCode, notes) ->
                                val isCollapsed = collapsedCourses[courseCode] == true
                                val courseOption = uiState.availableCourses.firstOrNull { it.code.equals(courseCode, ignoreCase = true) }
                                val dotColor = parseCourseColorSafe(courseOption?.color, defaultCourseColor)

                                item(key = "folder_$courseCode") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { collapsedCourses[courseCode] = !isCollapsed }
                                            .desktopHoverable()
                                            .desktopHandCursor()
                                            .defaultMinSize(minHeight = 32.dp)
                                            .padding(horizontal = 6.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (isCollapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                            contentDescription = if (isCollapsed) "Expand $courseCode" else "Collapse $courseCode",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (isCollapsed) Icons.Outlined.Folder else Icons.Outlined.FolderOpen,
                                            contentDescription = null,
                                            tint = dotColor,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = courseCode,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${notes.size}",
                                            fontSize = 11.sp,
                                            color = ext.textMuted
                                        )
                                    }
                                }

                                if (!isCollapsed) {
                                    items(notes, key = { it.naturalKey }) { note ->
                                        val isSelected = activePreviewNote?.naturalKey == note.naturalKey
                                        val isMultiSelected = note.naturalKey in uiState.selectedNoteKeys
                                        val folderLabel = remember(note.folderId, uiState.foldersById) {
                                            note.folderId?.let { uiState.foldersById[it]?.name }
                                        }
                                        Box(modifier = Modifier.padding(start = 10.dp)) {
                                            DesktopSidebarNoteRow(
                                                note = note,
                                                isSelected = isSelected,
                                                isMultiSelected = isMultiSelected,
                                                inSelectionMode = uiState.selectedNoteKeys.isNotEmpty(),
                                                isDark = isDark,
                                                folderLabel = folderLabel,
                                                onClick = { onSelectNote(note) },
                                                onDoubleClick = { onEditNote(note) },
                                                onMiddleClick = { onOpenNoteInNewTab(note) },
                                                onOpenInNewTab = { onOpenNoteInNewTab(note) },
                                                onToggleSelect = { onToggleNoteMultiSelect(note) },
                                                onMoveToFolder = { onRequestMoveNote(note) },
                                                onTogglePin = { onTogglePin(note) },
                                                onDeleteNote = { onDeleteNote(note) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Slim single sidebar footer strip (42.dp — replaces 144.dp triple-stacked footer)
                    HorizontalDivider(color = ext.borderSubtle)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DesktopIconTooltip("Knowledge Graph (Ctrl+Shift+G)") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isGraphTabActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable(onClick = onOpenGraph)
                                    .desktopHoverable()
                                    .desktopHandCursor()
                                    .testTag("desktop_graph_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Hub,
                                    contentDescription = "Knowledge Graph",
                                    tint = if (isGraphTabActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        DesktopIconTooltip(if (openTasksCount > 0) "Tasks Inspector ($openTasksCount open)" else "Tasks Inspector") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (showInspector && inspectorTab == DesktopInspectorTab.TASKS) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        } else Color.Transparent
                                    )
                                    .clickable(onClick = onOpenTasksHub)
                                    .desktopHoverable()
                                    .desktopHandCursor()
                                    .testTag("desktop_tasks_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.TaskAlt,
                                    contentDescription = "Tasks",
                                    tint = if (openTasksCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (openTasksCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 4.dp, end = 4.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        }
                        DesktopIconTooltip(if (flashcardCount > 0) "Flashcards ($flashcardCount)" else "Flashcards") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onOpenFlashcards)
                                    .desktopHoverable()
                                    .desktopHandCursor()
                                    .testTag("desktop_flashcards_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Style,
                                    contentDescription = "Study Flashcards",
                                    tint = if (flashcardCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        DesktopIconTooltip("Export Vault (.zip)") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = !isExportingVault, onClick = onExportVault)
                                    .desktopHoverable()
                                    .desktopHandCursor()
                                    .testTag("desktop_export_vault_btn")
                            ) {
                                if (isExportingVault) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Archive,
                                        contentDescription = "Export Vault ZIP",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        DesktopIconTooltip(if (uiState.trashedCount > 0) "Trash (${uiState.trashedCount})" else "Trash") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onOpenTrash)
                                    .desktopHoverable()
                                    .desktopHandCursor()
                                    .testTag("desktop_trash_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Recently Deleted",
                                    tint = if (uiState.trashedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (uiState.trashedCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 4.dp, end = 4.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            DesktopResizeHandle(
                onDragDeltaDp = { delta ->
                    leftSidebarWidthDp = (leftSidebarWidthDp + delta.value).coerceIn(220f, 420f)
                },
                onResetWidth = { leftSidebarWidthDp = 272f }
            )
        }

        // 2. CENTER DOCUMENT READING CANVAS (Obsidian-style breadcrumb + calm reading column)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.background)
                .testTag("notes_quick_preview_pane")
        ) {
            // 2a. Obsidian-style Tab Bar (desktop-only)
            if (tabsState.tabs.isNotEmpty()) {
                DesktopTabBar(
                    tabsState = tabsState,
                    notesByKey = notesByKey,
                    onActivateTab = onActivateTab,
                    onCloseTab = onCloseTab,
                    onCloseOtherTabs = onCloseOtherTabs,
                    onTogglePinTab = onTogglePinTab,
                    onNewTab = onNewTab
                )
            }

            // 2b. Compact Navigation & Breadcrumb bar (38.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    DesktopIconTooltip(
                        text = if (showSidebar) "Hide notes sidebar (Ctrl+\\)" else "Show notes sidebar (Ctrl+\\)"
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onToggleSidebar)
                                .desktopHoverable()
                                .desktopHandCursor()
                                .testTag("desktop_sidebar_toggle_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.MenuOpen,
                                contentDescription = if (showSidebar) "Hide notes sidebar" else "Show notes sidebar",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    // History Back / Forward arrows
                    DesktopIconTooltip("Navigate back (Alt+←)") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = tabsState.canGoBack, onClick = onGoBack)
                                .desktopHoverable()
                                .desktopHandCursor()
                                .testTag("desktop_history_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = if (tabsState.canGoBack) ext.textSecondary else ext.textMuted.copy(alpha = 0.35f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    DesktopIconTooltip("Navigate forward (Alt+→)") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = tabsState.canGoForward, onClick = onGoForward)
                                .desktopHoverable()
                                .desktopHandCursor()
                                .testTag("desktop_history_forward_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (tabsState.canGoForward) ext.textSecondary else ext.textMuted.copy(alpha = 0.35f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    if (isGraphTabActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Hub,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Knowledge Graph",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else if (activePreviewNote != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            if (activeFolderSegments.isNotEmpty()) {
                                activeFolderSegments.forEach { seg ->
                                    val segColor = NoteFolderTreeHelper.parseFolderColor(seg.colorHex, ext.textSecondary)
                                    Text(
                                        text = seg.name,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = segColor,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable { onFilterSelected(NoteFilterKeys.forFolder(seg.id)) }
                                            .desktopHoverable()
                                            .desktopHandCursor()
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                    Text(text = "/", fontSize = 11.5.sp, color = ext.textMuted)
                                }
                            } else {
                                Text(
                                    text = activeCourseCode,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = ext.textSecondary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 3.dp)
                                )
                                Text(text = "/", fontSize = 11.5.sp, color = ext.textMuted)
                            }
                            Text(
                                text = activePreviewNote.title?.takeIf { it.isNotBlank() } ?: "Untitled Note",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "Notes",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ext.textSecondary
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (!isGraphTabActive && activePreviewNote != null) {
                        val inEdit = inlineEditorMode != DesktopEditorMode.PREVIEW
                        DesktopIconTooltip(
                            if (inEdit) "Reading view (Ctrl+E)" else "Edit note (Ctrl+E · Double-click body)"
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (inEdit) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else ext.surfaceElevated,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        onInlineEditorModeChanged(
                                            if (inEdit) DesktopEditorMode.PREVIEW else DesktopEditorMode.WRITE
                                        )
                                    }
                                    .desktopHandCursor()
                                    .testTag("notes_preview_edit_btn")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (inEdit) Icons.Default.Check else Icons.Default.Edit,
                                        contentDescription = null,
                                        tint = if (inEdit) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (inEdit) "Done" else "Edit",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (inEdit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        DesktopIconTooltip("Move to folder (Ctrl+Shift+M)") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onRequestMoveNote(activePreviewNote) }
                                    .desktopHoverable()
                                    .desktopHandCursor()
                                    .testTag("notes_preview_move_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.DriveFileMove,
                                    contentDescription = "Move to folder",
                                    tint = ext.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        DesktopIconTooltip(if (activePreviewNote.isPinned) "Unpin note" else "Pin note") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onTogglePin(activePreviewNote) }
                                    .desktopHoverable()
                                    .desktopHandCursor()
                            ) {
                                Icon(
                                    imageVector = if (activePreviewNote.isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = if (activePreviewNote.isPinned) "Unpin note" else "Pin note",
                                    tint = if (activePreviewNote.isPinned) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        DesktopIconTooltip("Delete note (Delete)") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onDeleteNote(activePreviewNote) }
                                    .desktopHoverable()
                                    .desktopHandCursor()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete note",
                                    tint = ext.textSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    DesktopIconTooltip(if (showInspector) "Hide inspector (Ctrl+Shift+I)" else "Show inspector (Ctrl+Shift+I)") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (showInspector) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                                .clickable(onClick = onToggleInspector)
                                .desktopHoverable()
                                .desktopHandCursor()
                                .testTag("notes_outline_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                                contentDescription = if (showInspector) "Hide inspector" else "Show inspector",
                                tint = if (showInspector) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = ext.borderSubtle)

            // Feedback banner (if any)
            NotesFeedbackBanners(
                errorMessage = uiState.errorMessage,
                userMessage = uiState.userMessage,
                isDark = isDark,
                undoLabel = if (onUndoDelete != null) "Undo" else null,
                onUndo = onUndoDelete,
                onDismiss = onClearFeedback
            )

            // Active tab body: Graph Tab | Inline Editor | Calm Reading View
            if (isGraphTabActive) {
                NotesGraphCanvasPane(
                    notes = uiState.notes,
                    showResetButton = true,
                    onOpenNote = onOpenNoteFromGraph,
                    modifier = Modifier.weight(1f)
                )
            } else if (uiState.isLoading && activePreviewNote == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (activePreviewNote == null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Notes,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (previewDismissed) "No note open" else "Select a note or create a new one",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (previewDismissed && uiState.filteredNotes.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onRestoreSelection,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                                ) {
                                    Text("Show Top Note")
                                }
                            }
                            Button(
                                onClick = onCreateNote,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New Note")
                            }
                        }
                    }
                }
            } else if (isEditingInPlace) {
                NotesDesktopInlineEditor(
                    note = activePreviewNote,
                    editorMode = inlineEditorMode,
                    allNotes = uiState.notes,
                    availableCourses = uiState.availableCourses,
                    foldersById = uiState.foldersById,
                    onSaveUpdate = onSaveInlineUpdate,
                    onFlushUpdate = onFlushInlineUpdate,
                    onNoteRekeyed = onNoteRekeyed,
                    onToggleChecklist = onToggleChecklist,
                    onWikiLinkClick = onWikiLinkClick,
                    onRequestMoveFolder = { onRequestMoveNote(activePreviewNote) },
                    onOpenFlashcards = onOpenFlashcards,
                    onStatusChanged = { saveStatus, sizeStatus, dirty, words, chars ->
                        inlineSaveStatus = saveStatus
                        inlineSizeStatus = sizeStatus
                        inlineWords = words
                        inlineChars = chars
                        onInlineDirtyChanged(activePreviewNote.naturalKey, dirty)
                    },
                    onModeChanged = onInlineEditorModeChanged,
                    onEditorFocusedChanged = onInlineEditorFocusChanged,
                    writeScrollState = writeScrollState,
                    previewScrollState = previewScrollState,
                    modifier = Modifier.weight(1f)
                )
            } else {
                val updatedLabel = remember(activePreviewNote.updatedAt) {
                    if (activePreviewNote.updatedAt > 0L) {
                        SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(Date(activePreviewNote.updatedAt))
                    } else null
                }
                val checklist = remember(activePreviewNote.content) {
                    MarkdownUtils.countChecklistProgress(activePreviewNote.content)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .pointerInput(activePreviewNote.naturalKey) {
                            detectTapGestures(
                                onDoubleTap = { onInlineEditorModeChanged(DesktopEditorMode.WRITE) }
                            )
                        },
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .verticalScroll(readingScrollState)
                            .padding(horizontal = 36.dp, vertical = 28.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { readingHeaderHeightPx = it.height }
                        ) {
                        Text(
                            text = activePreviewNote.title?.takeIf { it.isNotBlank() } ?: "Untitled Note",
                            fontSize = 26.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Subtle inline metadata row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = activeCourseCode,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            activePreviewNote.tag?.takeIf { it.isNotBlank() }?.let { tag ->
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
                            activePreviewNote.alarmMinutes?.let { mins ->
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
                                        tint = MaterialTheme.colorScheme.primary,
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

                        if (!activePreviewNote.attachedClass.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Linked: ${activePreviewNote.attachedClass}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!activePreviewNote.attachmentName.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ext.surfaceCard,
                                border = BorderStroke(1.dp, ext.borderSubtle),
                                modifier = Modifier
                                    .clickable {
                                        val path = activePreviewNote.attachmentPath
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
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = activePreviewNote.attachmentName.orEmpty(),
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
                        }

                        if (activePreviewNote.content.isBlank()) {
                            Text(
                                text = "This note is empty. Click Edit above (or double-click in the sidebar) to start writing.",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            MarkdownViewer(
                                markdown = activePreviewNote.content,
                                onToggleChecklist = { lineIdx -> onToggleChecklist(activePreviewNote, lineIdx) },
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = { url ->
                                    val safeUrl = MarkdownUtils.sanitizeWebUrl(url)
                                    if (safeUrl == null) {
                                        Toast.makeText(context, "Unsupported or invalid link", Toast.LENGTH_SHORT).show()
                                    } else {
                                        try {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                        Spacer(modifier = Modifier.height(48.dp))
                    }
                }
            }

            // Slim 28.dp Obsidian-style bottom status bar
            HorizontalDivider(color = ext.borderSubtle)
            val previewWordCount = remember(activePreviewNote?.content) {
                activePreviewNote?.content?.trim()?.takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0
            }
            val displayWords = if (isEditingInPlace) inlineWords else previewWordCount
            val displayChars = if (isEditingInPlace) inlineChars else (activePreviewNote?.content?.length ?: 0)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(ext.surfaceCard)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    DesktopIconTooltip("Click to open Command Palette (Ctrl+P)") {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenCommandPalette)
                                .desktopHoverable()
                                .desktopHandCursor()
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                .testTag("desktop_status_command_hint")
                        ) {
                            Text(
                                text = "Ctrl+P Commands · Ctrl+T New Tab · Alt+←/→ History · Ctrl+E Edit",
                                fontSize = 10.5.sp,
                                color = ext.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    DesktopIconTooltip("Keyboard shortcuts (Ctrl+/)") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(onClick = onOpenShortcuts)
                                .desktopHoverable()
                                .desktopHandCursor()
                                .testTag("desktop_status_shortcuts_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Keyboard,
                                contentDescription = "Keyboard shortcuts",
                                tint = ext.textMuted,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isEditingInPlace) {
                        NoteSaveAndSizeStatusBadge(
                            autoSaveStatus = inlineSaveStatus,
                            sizeStatus = inlineSizeStatus,
                            compact = true,
                            forceText = true
                        )
                    }
                    if (!isGraphTabActive && activePreviewNote != null) {
                        Text(
                            text = "${backlinks.size} backlinks · $displayWords words · $displayChars chars",
                            fontSize = 10.5.sp,
                            color = ext.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 3. RESIZABLE DOCKED RIGHT INSPECTOR (Outline | Links | Tasks)
        AnimatedVisibility(
            visible = showInspector,
            enter = if (reducedMotion) fadeIn() else expandHorizontally() + fadeIn(),
            exit = if (reducedMotion) fadeOut() else shrinkHorizontally() + fadeOut()
        ) {
            Row(modifier = Modifier.fillMaxHeight()) {
                DesktopResizeHandle(
                    onDragDeltaDp = { delta ->
                        rightInspectorWidthDp = (rightInspectorWidthDp - delta.value).coerceIn(210f, 360f)
                    },
                    onResetWidth = { rightInspectorWidthDp = 248f }
                )
                val totalLines = remember(activePreviewNote?.content) {
                    activePreviewNote?.content?.lineSequence()?.count()?.coerceAtLeast(1) ?: 1
                }
                DesktopInspectorPane(
                    activeTab = inspectorTab,
                    onTabSelected = onInspectorTabSelected,
                    activeNote = if (isGraphTabActive) null else activePreviewNote,
                    allNotes = uiState.notes,
                    headings = activeHeadings,
                    outgoingLinks = outgoingLinks,
                    backlinks = backlinks,
                    noteExistsByTitle = noteExistsByTitle,
                    onHeadingClick = { heading ->
                        val fraction = (heading.lineIndex.toFloat() / totalLines.toFloat()).coerceIn(0f, 1f)
                        coroutineScope.launch {
                            when {
                                !isEditingInPlace -> {
                                    val bodyScrollRange = (readingScrollState.maxValue - readingHeaderHeightPx).coerceAtLeast(0)
                                    val targetPx = (readingHeaderHeightPx + (bodyScrollRange * fraction).toInt())
                                        .coerceIn(0, readingScrollState.maxValue)
                                    readingScrollState.animateScrollTo(targetPx)
                                }
                                inlineEditorMode == DesktopEditorMode.WRITE -> {
                                    val targetPx = (writeScrollState.maxValue * fraction).toInt()
                                        .coerceIn(0, writeScrollState.maxValue)
                                    writeScrollState.animateScrollTo(targetPx)
                                }
                                inlineEditorMode == DesktopEditorMode.SPLIT -> {
                                    val writeTarget = (writeScrollState.maxValue * fraction).toInt()
                                        .coerceIn(0, writeScrollState.maxValue)
                                    val previewTarget = (previewScrollState.maxValue * fraction).toInt()
                                        .coerceIn(0, previewScrollState.maxValue)
                                    launch { writeScrollState.animateScrollTo(writeTarget) }
                                    launch { previewScrollState.animateScrollTo(previewTarget) }
                                }
                                else -> Unit
                            }
                        }
                    },
                    onWikiLinkClick = onWikiLinkClick,
                    onSelectNote = onSelectNote,
                    onToggleTask = onToggleChecklist,
                    onCloseInspector = onToggleInspector,
                    modifier = Modifier.width(rightInspectorWidthDp.dp)
                )
            }
        }
    }
}

private fun Modifier.heightInAtLeast(minHeight: androidx.compose.ui.unit.Dp): Modifier =
    this.defaultMinSize(minHeight = minHeight)
