package com.lectures.features.notes

import android.content.ClipData
import android.content.ClipDescription
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.DesktopTooltip
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.components.onDesktopMouseButtons

internal const val NOTE_DRAG_MIME_LABEL = "lecture_note_key"

@Composable
internal fun DesktopExplorerModeSwitcher(
    mode: NotesExplorerMode,
    onModeSelected: (NotesExplorerMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ext.surfaceElevated,
        border = BorderStroke(1.dp, ext.borderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            NotesExplorerMode.entries.forEach { option ->
                val active = option == mode
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) ext.surfaceCard else Color.Transparent,
                    shadowElevation = if (active) 1.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onModeSelected(option) }
                        .desktopHandCursor()
                        .testTag("explorer_mode_${option.prefValue.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(
                            text = option.label,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.primary else ext.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopBulkActionBar(
    selectedCount: Int,
    onMoveSelected: () -> Unit,
    onPinSelected: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("desktop_bulk_action_bar")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$selectedCount selected",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onMoveSelected,
                    modifier = Modifier.size(48.dp).desktopHandCursor().testTag("bulk_move_btn")
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.DriveFileMove,
                        contentDescription = "Move selected notes",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onPinSelected,
                    modifier = Modifier.size(48.dp).desktopHandCursor().testTag("bulk_pin_btn")
                ) {
                    Icon(
                        Icons.Outlined.PushPin,
                        contentDescription = "Pin selected notes",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onClearSelection,
                    modifier = Modifier.size(48.dp).desktopHandCursor().testTag("bulk_clear_btn")
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Clear selection",
                        tint = ext.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopFolderTreeSidebarBody(
    uiState: NotesUiState,
    activePreviewNote: LectureNote?,
    listState: LazyListState,
    isDark: Boolean,
    onFilterSelected: (String) -> Unit,
    onToggleFolderExpanded: (String) -> Unit,
    onSelectNote: (LectureNote) -> Unit,
    onEditNote: (LectureNote) -> Unit,
    onToggleNoteSelection: (LectureNote) -> Unit,
    onMoveNoteDropped: (noteKey: String, targetFolderId: String?) -> Unit,
    onCreateRootFolder: () -> Unit,
    onCreateSubfolder: (NoteFolder) -> Unit,
    onNewNoteInFolder: (NoteFolder?) -> Unit,
    onRenameFolder: (NoteFolder) -> Unit,
    onMoveFolder: (NoteFolder) -> Unit,
    onDeleteFolder: (NoteFolder) -> Unit,
    onRequestMoveNote: (LectureNote) -> Unit,
    onOpenNoteInNewTab: (LectureNote) -> Unit = onSelectNote,
    onTogglePinNote: ((LectureNote) -> Unit)? = null,
    onDeleteNote: ((LectureNote) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val defaultAccent = MaterialTheme.colorScheme.primary
    val visibleFolderRows = remember(uiState.folderTree, uiState.expandedFolderIds) {
        NoteFolderTreeHelper.flattenVisible(uiState.folderTree, uiState.expandedFolderIds)
    }

    val pinnedCount = remember(uiState.notes) { uiState.notes.count { it.isPinned } }
    val alertsCount = remember(uiState.notes) { uiState.notes.count { it.alarmMinutes != null } }
    val checklistsCount = remember(uiState.notes) {
        uiState.notes.count { MarkdownUtils.countChecklistProgress(it.content) != null }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("notes_desktop_grid"),
        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Smart Views
        item(key = "smart_views_section") {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                DesktopSmartViewRow(
                    label = "All Notes",
                    count = uiState.notes.size,
                    icon = Icons.Outlined.FolderOpen,
                    selected = uiState.selectedFilter == NoteFilterKeys.ALL,
                    onClick = { onFilterSelected(NoteFilterKeys.ALL) },
                    testTag = "smart_view_all"
                )
                if (pinnedCount > 0) {
                    DesktopSmartViewRow(
                        label = "Pinned",
                        count = pinnedCount,
                        icon = Icons.Outlined.PushPin,
                        selected = uiState.selectedFilter == NoteFilterKeys.PINNED,
                        onClick = { onFilterSelected(NoteFilterKeys.PINNED) },
                        testTag = "smart_view_pinned"
                    )
                }
                if (alertsCount > 0) {
                    DesktopSmartViewRow(
                        label = "Alerts",
                        count = alertsCount,
                        icon = Icons.Outlined.NotificationsActive,
                        selected = uiState.selectedFilter == NoteFilterKeys.ALERTS,
                        onClick = { onFilterSelected(NoteFilterKeys.ALERTS) },
                        testTag = "smart_view_alerts"
                    )
                }
                if (checklistsCount > 0) {
                    DesktopSmartViewRow(
                        label = "Checklists",
                        count = checklistsCount,
                        icon = Icons.Outlined.TaskAlt,
                        selected = uiState.selectedFilter == NoteFilterKeys.CHECKLISTS,
                        onClick = { onFilterSelected(NoteFilterKeys.CHECKLISTS) },
                        testTag = "smart_view_checklists"
                    )
                }
                // Unfiled acts as a drop target to move notes back to root!
                var unfiledDragOver by remember { mutableStateOf(false) }
                val unfiledDropTarget = remember(onMoveNoteDropped) {
                    object : DragAndDropTarget {
                        override fun onEntered(event: DragAndDropEvent) { unfiledDragOver = true }
                        override fun onExited(event: DragAndDropEvent) { unfiledDragOver = false }
                        override fun onEnded(event: DragAndDropEvent) { unfiledDragOver = false }
                        override fun onDrop(event: DragAndDropEvent): Boolean {
                            unfiledDragOver = false
                            val draggedKey = event.firstPlainTextOrNull()
                            if (!draggedKey.isNullOrBlank()) {
                                onMoveNoteDropped(draggedKey, null)
                                return true
                            }
                            return false
                        }
                    }
                }
                DesktopSmartViewRow(
                    label = "Unfiled",
                    count = uiState.unfiledCount,
                    icon = Icons.Outlined.Inbox,
                    selected = uiState.selectedFilter == NoteFilterKeys.UNFILED,
                    isDropHover = unfiledDragOver,
                    onClick = { onFilterSelected(NoteFilterKeys.UNFILED) },
                    modifier = Modifier.dragAndDropTarget(
                        shouldStartDragAndDrop = { event -> event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN) },
                        target = unfiledDropTarget
                    ),
                    testTag = "smart_view_unfiled"
                )
            }
        }

        item(key = "folders_header") {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "FOLDERS",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = ext.textMuted
                )
                TextButton(
                    onClick = onCreateRootFolder,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor().testTag("sidebar_new_folder_link")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(3.dp))
                    Text("New", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (visibleFolderRows.isEmpty()) {
            item(key = "no_folders_hint") {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ext.surfaceElevated.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, ext.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Organize by topic or lab",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ext.textPrimary
                        )
                        Text(
                            text = "Create folders up to 3 levels deep. Drag any note icon onto a folder to file it.",
                            fontSize = 11.sp,
                            color = ext.textMuted,
                            lineHeight = 15.sp
                        )
                        Button(
                            onClick = onCreateRootFolder,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 36.dp).desktopHandCursor()
                        ) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create Folder", fontSize = 11.5.sp)
                        }
                    }
                }
            }
        } else {
            items(visibleFolderRows, key = { "folder_node_${it.folder.id}" }) { row ->
                DesktopFolderTreeRow(
                    row = row,
                    selected = uiState.selectedFilter == NoteFilterKeys.forFolder(row.folder.id),
                    defaultAccent = defaultAccent,
                    onSelect = { onFilterSelected(NoteFilterKeys.forFolder(row.folder.id)) },
                    onToggleExpand = { onToggleFolderExpanded(row.folder.id) },
                    onNoteDropped = { noteKey -> onMoveNoteDropped(noteKey, row.folder.id) },
                    onNewNoteHere = { onNewNoteInFolder(row.folder) },
                    onNewSubfolder = { onCreateSubfolder(row.folder) },
                    onRename = { onRenameFolder(row.folder) },
                    onMove = { onMoveFolder(row.folder) },
                    onDelete = { onDeleteFolder(row.folder) }
                )
            }
        }

        // Filtered notes list below folder tree
        item(key = "filtered_notes_header") {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
            val activeLabel = when {
                uiState.selectedFilter == NoteFilterKeys.ALL -> "NOTES (${uiState.filteredNotes.size})"
                uiState.selectedFilter == NoteFilterKeys.UNFILED -> "UNFILED (${uiState.filteredNotes.size})"
                NoteFilterKeys.isFolder(uiState.selectedFilter) -> {
                    val fid = NoteFilterKeys.extractFolderId(uiState.selectedFilter)
                    val name = fid?.let { uiState.foldersById[it]?.name } ?: "FOLDER"
                    "${name.uppercase()} (${uiState.filteredNotes.size})"
                }
                else -> "${uiState.selectedFilter.uppercase()} (${uiState.filteredNotes.size})"
            }
            Text(
                text = activeLabel,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp,
                color = ext.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }

        if (uiState.filteredNotes.isEmpty()) {
            item(key = "empty_folder_notes") {
                val activeFid = NoteFilterKeys.extractFolderId(uiState.selectedFilter)
                val activeFolder = activeFid?.let { uiState.foldersById[it] }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Notes,
                        contentDescription = null,
                        tint = ext.textMuted.copy(alpha = 0.6f),
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = if (activeFolder != null) "No notes in \"${activeFolder.name}\"" else "No matching notes",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = ext.textSecondary
                    )
                    Button(
                        onClick = { onNewNoteInFolder(activeFolder) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 38.dp).desktopHandCursor()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (activeFolder != null) "New note here" else "New Note",
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        } else {
            items(uiState.filteredNotes, key = { it.naturalKey }) { note ->
                DesktopSidebarNoteRow(
                    note = note,
                    isSelected = activePreviewNote?.naturalKey == note.naturalKey,
                    isMultiSelected = note.naturalKey in uiState.selectedNoteKeys,
                    inSelectionMode = uiState.selectedNoteKeys.isNotEmpty(),
                    isDark = isDark,
                    folderLabel = if (uiState.selectedFilter == NoteFilterKeys.ALL || uiState.selectedFilter == NoteFilterKeys.PINNED) {
                        note.folderId?.let { uiState.foldersById[it]?.name }
                    } else null,
                    onClick = {
                        if (uiState.selectedNoteKeys.isNotEmpty()) {
                            onToggleNoteSelection(note)
                        } else {
                            onSelectNote(note)
                        }
                    },
                    onDoubleClick = { onEditNote(note) },
                    onMiddleClick = { onOpenNoteInNewTab(note) },
                    onOpenInNewTab = { onOpenNoteInNewTab(note) },
                    onToggleSelect = { onToggleNoteSelection(note) },
                    onMoveToFolder = { onRequestMoveNote(note) },
                    onTogglePin = onTogglePinNote?.let { cb -> { cb(note) } },
                    onDeleteNote = onDeleteNote?.let { cb -> { cb(note) } }
                )
            }
        }
    }
}

@Composable
private fun DesktopSmartViewRow(
    label: String,
    count: Int,
    icon: ImageVector,
    selected: Boolean,
    isDropHover: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val ext = LocalExtendedColors.current
    val bg by animateColorAsState(
        targetValue = when {
            isDropHover -> MaterialTheme.colorScheme.primaryContainer
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            else -> Color.Transparent
        },
        label = "smart_row_bg"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .then(
                if (isDropHover) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .desktopHoverable(enabled = !selected && !isDropHover)
            .desktopHandCursor()
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .let { if (testTag != null) it.testTag(testTag) else it },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected || isDropHover) MaterialTheme.colorScheme.primary else ext.textMuted,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected || isDropHover) MaterialTheme.colorScheme.primary else ext.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = count.toString(),
            fontSize = 11.sp,
            color = if (selected) MaterialTheme.colorScheme.primary else ext.textMuted
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopFolderTreeRow(
    row: FlatFolderRow,
    selected: Boolean,
    defaultAccent: Color,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onNoteDropped: (String) -> Unit,
    onNewNoteHere: () -> Unit,
    onNewSubfolder: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    val ext = LocalExtendedColors.current
    var menuOpen by remember(row.folder.id) { mutableStateOf(false) }
    var isDragOver by remember(row.folder.id) { mutableStateOf(false) }
    val folderAccent = NoteFolderTreeHelper.parseFolderColor(row.folder.colorHex, defaultAccent)

    val dropTarget = remember(row.folder.id, onNoteDropped) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { isDragOver = true }
            override fun onExited(event: DragAndDropEvent) { isDragOver = false }
            override fun onEnded(event: DragAndDropEvent) { isDragOver = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragOver = false
                val draggedKey = event.firstPlainTextOrNull()
                if (!draggedKey.isNullOrBlank()) {
                    onNoteDropped(draggedKey)
                    return true
                }
                return false
            }
        }
    }

    val bg by animateColorAsState(
        targetValue = when {
            isDragOver -> MaterialTheme.colorScheme.primaryContainer
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            else -> Color.Transparent
        },
        label = "folder_row_bg"
    )

    val rowInteractionSource = remember { MutableInteractionSource() }
    val isHovered by rowInteractionSource.collectIsHoveredAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN) },
                target = dropTarget
            )
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .then(
                if (isDragOver) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                else Modifier
            )
            .hoverable(rowInteractionSource)
            .onDesktopMouseButtons(
                key = row.folder.id,
                onSecondaryClick = { menuOpen = true }
            )
            .clickable(onClick = onSelect)
            .desktopHoverable(enabled = !selected && !isDragOver)
            .desktopHandCursor()
            .defaultMinSize(minHeight = 32.dp)
            .padding(start = (2 + (row.depth - 1) * 10).dp, end = 4.dp)
            .testTag("desktop_folder_row_${row.folder.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Subtle vertical indent guide rails for nested folders
        if (row.depth > 1) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(ext.borderSubtle)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }

        if (row.hasChildren) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onToggleExpand)
                    .desktopHoverable()
                    .desktopHandCursor()
            ) {
                Icon(
                    imageVector = if (row.isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (row.isExpanded) "Collapse ${row.folder.name}" else "Expand ${row.folder.name}",
                    tint = ext.textMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.width(6.dp))
        }

        Icon(
            imageVector = if (row.isExpanded && row.hasChildren) Icons.Outlined.FolderOpen else Icons.Outlined.Folder,
            contentDescription = null,
            tint = folderAccent,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = row.folder.name,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected || isDragOver) MaterialTheme.colorScheme.primary else ext.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = row.totalNoteCount.toString(),
            fontSize = 10.5.sp,
            color = if (selected) MaterialTheme.colorScheme.primary else ext.textMuted,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Box {
            val showMenuButton = isHovered || menuOpen || selected
            DesktopTooltip("Folder actions (Right-click row)") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = { menuOpen = true })
                        .desktopHoverable(enabled = showMenuButton)
                        .desktopHandCursor()
                        .testTag("desktop_folder_menu_${row.folder.id}")
                ) {
                    if (showMenuButton) {
                        Icon(
                            imageVector = Icons.Default.MoreHoriz,
                            contentDescription = "Actions for ${row.folder.name}",
                            tint = ext.textMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("New Note Here") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null) },
                    onClick = { menuOpen = false; onNewNoteHere() }
                )
                if (row.depth < NoteFolder.MAX_DEPTH) {
                    DropdownMenuItem(
                        text = { Text("New Subfolder") },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                        onClick = { menuOpen = false; onNewSubfolder() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Rename / Color") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = { menuOpen = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text("Move Folder") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                    onClick = { menuOpen = false; onMove() }
                )
                DropdownMenuItem(
                    text = { Text("Delete Folder", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { menuOpen = false; onDelete() }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopSidebarNoteRow(
    note: LectureNote,
    isSelected: Boolean,
    isMultiSelected: Boolean,
    inSelectionMode: Boolean,
    isDark: Boolean,
    folderLabel: String?,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onMoveToFolder: () -> Unit,
    onMiddleClick: (() -> Unit)? = null,
    onOpenInNewTab: (() -> Unit)? = null,
    onTogglePin: (() -> Unit)? = null,
    onDeleteNote: (() -> Unit)? = null
) {
    val ext = LocalExtendedColors.current
    var menuOpen by remember(note.naturalKey) { mutableStateOf(false) }
    val checklist = MarkdownUtils.countChecklistProgress(note.content)
    val noteTitle = note.title?.takeIf { it.isNotBlank() } ?: "Untitled Note"

    val rowInteractionSource = remember { MutableInteractionSource() }
    val isHovered by rowInteractionSource.collectIsHoveredAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(
                when {
                    isMultiSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.55f else 0.7f)
                    else -> Color.Transparent
                }
            )
            .hoverable(rowInteractionSource)
            .onDesktopMouseButtons(
                key = note.naturalKey,
                onSecondaryClick = { menuOpen = true },
                onMiddleClick = onMiddleClick
            )
            .combinedClickable(
                onClick = onClick,
                onDoubleClick = onDoubleClick
            )
            .desktopHoverable(enabled = !isSelected && !isMultiSelected)
            .desktopHandCursor()
            .defaultMinSize(minHeight = 34.dp)
            .padding(start = 3.dp, end = 4.dp, top = 3.dp, bottom = 3.dp)
            .testTag("note_card_${note.naturalKey}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Drag handle icon: drag onto any folder row or Unfiled to move!
        DesktopTooltip("Drag onto a folder to move · Click to select") {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .dragAndDropSource {
                        detectDragGestures { _, _ ->
                            startTransfer(
                                DragAndDropTransferData(
                                    clipData = ClipData.newPlainText(NOTE_DRAG_MIME_LABEL, note.naturalKey)
                                )
                            )
                        }
                    }
                    .clickable(onClick = onToggleSelect),
                contentAlignment = Alignment.Center
            ) {
            if (inSelectionMode || isMultiSelected) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isMultiSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .border(
                            1.5.dp,
                            if (isMultiSelected) MaterialTheme.colorScheme.primary else ext.borderStrong,
                            RoundedCornerShape(4.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isMultiSelected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            } else {
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = "Drag note to folder or click to select",
                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = noteTitle,
                fontSize = 12.5.sp,
                fontWeight = if (isSelected || isMultiSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isSelected || isMultiSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (checklist != null || note.alarmMinutes != null || !folderLabel.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!folderLabel.isNullOrBlank()) {
                        Text(
                            text = folderLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = ext.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (checklist != null) {
                        Text(
                            text = "${checklist.first}/${checklist.second} tasks",
                            fontSize = 10.sp,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else ext.textMuted
                        )
                    }
                    if (note.alarmMinutes != null) {
                        Text(
                            text = "${note.alarmMinutes}m alert",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        if (note.isPinned) {
            Icon(
                imageVector = Icons.Default.PushPin,
                contentDescription = "Pinned",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
        }
        Box {
            val showMenuButton = isHovered || menuOpen || isSelected
            DesktopTooltip("Note actions (Right-click row · Middle-click new tab)") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = { menuOpen = true })
                        .desktopHoverable(enabled = showMenuButton)
                        .desktopHandCursor()
                ) {
                    if (showMenuButton) {
                        Icon(
                            Icons.Default.MoreHoriz,
                            contentDescription = "Note actions",
                            tint = ext.textMuted.copy(alpha = 0.8f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (onOpenInNewTab != null) {
                    DropdownMenuItem(
                        text = { Text("Open in New Tab") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null) },
                        onClick = { menuOpen = false; onOpenInNewTab() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Edit Note") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = { menuOpen = false; onDoubleClick() }
                )
                if (onTogglePin != null) {
                    DropdownMenuItem(
                        text = { Text(if (note.isPinned) "Unpin Note" else "Pin Note") },
                        leadingIcon = {
                            Icon(
                                if (note.isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                contentDescription = null
                            )
                        },
                        onClick = { menuOpen = false; onTogglePin() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Move to Folder…") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                    onClick = { menuOpen = false; onMoveToFolder() }
                )
                DropdownMenuItem(
                    text = { Text(if (isMultiSelected) "Deselect" else "Select") },
                    leadingIcon = { Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = { menuOpen = false; onToggleSelect() }
                )
                if (onDeleteNote != null) {
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Delete Note", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = { menuOpen = false; onDeleteNote() }
                    )
                }
            }
        }
    }
}

private fun DragAndDropEvent.firstPlainTextOrNull(): String? {
    val clip = toAndroidDragEvent().clipData ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0)?.text?.toString()
}
