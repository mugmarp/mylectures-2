package com.lectures.features.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.contrastOnColor

@Composable
internal fun CreateOrEditFolderDialog(
    existingFolder: NoteFolder?,
    initialParentId: String?,
    allFolders: List<NoteFolder>,
    onDismiss: () -> Unit,
    onConfirm: (name: String, parentId: String?, colorHex: String?) -> Unit
) {
    val ext = LocalExtendedColors.current
    var name by remember(existingFolder?.id) { mutableStateOf(existingFolder?.name ?: "") }
    var selectedParentId by remember(existingFolder?.id, initialParentId) {
        mutableStateOf(existingFolder?.parentId ?: initialParentId)
    }
    var selectedColor by remember(existingFolder?.id) {
        mutableStateOf(existingFolder?.colorHex ?: NoteFolder.PALETTE_HEX.first())
    }
    var parentMenuExpanded by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    val parentOptions = remember(allFolders, existingFolder?.id) {
        NoteFolderTreeHelper.validParentOptions(existingFolder?.id, allFolders)
    }
    val selectedParentLabel = remember(selectedParentId, parentOptions) {
        if (selectedParentId == null) "Root (top level)"
        else parentOptions.firstOrNull { it.first.id == selectedParentId }?.second
            ?: allFolders.firstOrNull { it.id == selectedParentId }?.name
            ?: "Root (top level)"
    }

    val trimmed = name.trim()
    val duplicateError = remember(trimmed, selectedParentId, allFolders, existingFolder?.id) {
        trimmed.isNotEmpty() && allFolders.any {
            !it.isDeleted &&
                it.id != existingFolder?.id &&
                it.parentId == selectedParentId &&
                it.name.equals(trimmed, ignoreCase = true)
        }
    }
    val canSubmit = trimmed.isNotEmpty() && !duplicateError

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ext.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        icon = {
            Icon(
                imageVector = if (existingFolder == null) Icons.Default.CreateNewFolder else Icons.Default.Folder,
                contentDescription = null,
                tint = NoteFolderTreeHelper.parseFolderColor(selectedColor, MaterialTheme.colorScheme.primary)
            )
        },
        title = {
            Text(
                text = if (existingFolder == null) "New Folder" else "Edit Folder",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(NoteFolder.MAX_NAME_LENGTH) },
                    label = { Text("Folder name") },
                    placeholder = { Text("e.g., OOP Labs, Exam Prep") },
                    singleLine = true,
                    isError = duplicateError,
                    supportingText = {
                        when {
                            duplicateError -> Text("A folder with this name already exists here.")
                            else -> Text("${name.length}/${NoteFolder.MAX_NAME_LENGTH}")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("folder_name_input")
                )

                if (existingFolder == null) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.surfaceElevated,
                            border = BorderStroke(1.dp, ext.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { parentMenuExpanded = true }
                                .desktopHandCursor()
                                .testTag("folder_parent_picker")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Location",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = ext.textMuted
                                    )
                                    Text(
                                        text = selectedParentLabel,
                                        fontSize = 13.5.sp,
                                        color = ext.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ExpandMore,
                                    contentDescription = "Choose location",
                                    tint = ext.textMuted
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = parentMenuExpanded,
                            onDismissRequest = { parentMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Root (top level)") },
                                onClick = {
                                    selectedParentId = null
                                    parentMenuExpanded = false
                                }
                            )
                            parentOptions.forEach { (option, path) ->
                                DropdownMenuItem(
                                    text = { Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = {
                                        selectedParentId = option.id
                                        parentMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Accent Color",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ext.textSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NoteFolder.PALETTE_HEX.forEach { hex ->
                            val swatch = NoteFolderTreeHelper.parseFolderColor(hex, MaterialTheme.colorScheme.primary)
                            val isSelected = selectedColor.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedColor = hex }
                                    .desktopHandCursor()
                                    .testTag("folder_color_${hex.removePrefix("#").lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected color",
                                            tint = contrastOnColor(swatch),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("folder_dialog_cancel")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                enabled = canSubmit,
                onClick = { onConfirm(trimmed, selectedParentId, selectedColor) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("folder_dialog_save")
            ) {
                Text(if (existingFolder == null) "Create" else "Save")
            }
        }
    )
}

@Composable
internal fun DeleteFolderConfirmDialog(
    folder: NoteFolder,
    directNoteCount: Int,
    childFolderCount: Int,
    parentName: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val destination = parentName ?: "Unfiled"
    val body = buildString {
        append("No notes will be deleted. ")
        when {
            directNoteCount > 0 && childFolderCount > 0 ->
                append("$directNoteCount note(s) and $childFolderCount subfolder(s) will move up to $destination.")
            directNoteCount > 0 ->
                append("$directNoteCount note(s) inside will move to $destination.")
            childFolderCount > 0 ->
                append("$childFolderCount subfolder(s) will move up to $destination.")
            else ->
                append("This empty folder will be removed from all synced devices.")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ext.surfaceCard,
        shape = RoundedCornerShape(20.dp),
        icon = {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text("Delete \"${folder.name}\"?", fontWeight = FontWeight.Bold) },
        text = { Text(body, color = ext.textSecondary, lineHeight = 20.sp) },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("delete_folder_cancel")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("delete_folder_confirm")
            ) {
                Text("Delete Folder")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoveToFolderSheet(
    title: String,
    currentFolderId: String?,
    allFolders: List<NoteFolder>,
    folderTree: List<FolderTreeNode>,
    movingFolderId: String? = null,
    onDismiss: () -> Unit,
    onSelectFolder: (String?) -> Unit,
    onCreateNewFolder: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    val validTargetIds = remember(allFolders, movingFolderId) {
        if (movingFolderId == null) null
        else NoteFolderTreeHelper.validParentOptions(movingFolderId, allFolders).map { it.first.id }.toSet()
    }
    val orderedRows = remember(folderTree, query, validTargetIds) {
        NoteFolderTreeHelper.flattenAllOrdered(folderTree).filter { row ->
            val allowed = validTargetIds == null || row.folder.id in validTargetIds
            allowed && NoteFolderTreeHelper.matchesFolderQuery(row.pathLabel, query)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ext.surfaceCard,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(ext.borderStrong)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.textPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).testTag("move_sheet_close")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter folders…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .testTag("move_sheet_search")
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "__root__") {
                    val isCurrent = currentFolderId == null
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectFolder(null) }
                            .desktopHandCursor()
                            .testTag("move_target_unfiled")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Inbox,
                                contentDescription = null,
                                tint = if (isCurrent) MaterialTheme.colorScheme.primary else ext.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = if (movingFolderId != null) "Root (top level)" else "Unfiled",
                                fontSize = 14.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else ext.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Current location",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                items(orderedRows, key = { it.folder.id }) { row ->
                    val isCurrent = currentFolderId == row.folder.id
                    val accent = NoteFolderTreeHelper.parseFolderColor(row.folder.colorHex, MaterialTheme.colorScheme.primary)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectFolder(row.folder.id) }
                            .desktopHandCursor()
                            .testTag("move_target_${row.folder.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(start = (12 + (row.depth - 1) * 16).dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.folder.name,
                                    fontSize = 14.sp,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else ext.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (row.depth > 1) {
                                    Text(
                                        text = row.pathLabel,
                                        fontSize = 11.5.sp,
                                        color = ext.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Current location",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (movingFolderId == null) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.borderSubtle)
                OutlinedButton(
                    onClick = onCreateNewFolder,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("move_sheet_new_folder")
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("New Folder", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileFoldersSheet(
    totalNotesCount: Int,
    pinnedCount: Int,
    alertsCount: Int,
    checklistsCount: Int,
    unfiledCount: Int,
    folderTree: List<FolderTreeNode>,
    expandedFolderIds: Set<String>,
    selectedFilter: String,
    onDismiss: () -> Unit,
    onSelectFilter: (String) -> Unit,
    onToggleExpand: (String) -> Unit,
    onCreateRootFolder: () -> Unit,
    onCreateSubfolder: (NoteFolder) -> Unit,
    onNewNoteInFolder: (NoteFolder) -> Unit,
    onRenameFolder: (NoteFolder) -> Unit,
    onMoveFolder: (NoteFolder) -> Unit,
    onDeleteFolder: (NoteFolder) -> Unit
) {
    val ext = LocalExtendedColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val visibleRows = remember(folderTree, expandedFolderIds) {
        NoteFolderTreeHelper.flattenVisible(folderTree, expandedFolderIds)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ext.surfaceCard,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(ext.borderStrong)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Folders & Views",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.textPrimary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onCreateRootFolder,
                        modifier = Modifier.size(48.dp).testTag("mobile_folders_add_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CreateNewFolder,
                            contentDescription = "New Folder",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp).testTag("mobile_folders_close_btn")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "smart_views") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        SheetSmartRow(
                            label = "All Notes",
                            count = totalNotesCount,
                            icon = Icons.Outlined.FolderOpen,
                            selected = selectedFilter == NoteFilterKeys.ALL,
                            onClick = { onSelectFilter(NoteFilterKeys.ALL); onDismiss() }
                        )
                        SheetSmartRow(
                            label = "Pinned",
                            count = pinnedCount,
                            icon = Icons.Outlined.PushPin,
                            selected = selectedFilter == NoteFilterKeys.PINNED,
                            onClick = { onSelectFilter(NoteFilterKeys.PINNED); onDismiss() }
                        )
                        SheetSmartRow(
                            label = "Alerts",
                            count = alertsCount,
                            icon = Icons.Outlined.NotificationsActive,
                            selected = selectedFilter == NoteFilterKeys.ALERTS,
                            onClick = { onSelectFilter(NoteFilterKeys.ALERTS); onDismiss() }
                        )
                        SheetSmartRow(
                            label = "Checklists",
                            count = checklistsCount,
                            icon = Icons.Outlined.TaskAlt,
                            selected = selectedFilter == NoteFilterKeys.CHECKLISTS,
                            onClick = { onSelectFilter(NoteFilterKeys.CHECKLISTS); onDismiss() }
                        )
                        SheetSmartRow(
                            label = "Unfiled",
                            count = unfiledCount,
                            icon = Icons.Outlined.Inbox,
                            selected = selectedFilter == NoteFilterKeys.UNFILED,
                            onClick = { onSelectFilter(NoteFilterKeys.UNFILED); onDismiss() }
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = ext.borderSubtle)
                    Text(
                        text = "MY FOLDERS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = ext.textMuted,
                        letterSpacing = 0.6.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                if (visibleRows.isEmpty()) {
                    item(key = "empty_folders") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ext.surfaceElevated,
                            border = BorderStroke(1.dp, ext.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Folder, contentDescription = null, tint = ext.textMuted, modifier = Modifier.size(28.dp))
                                Text(
                                    text = "No folders yet",
                                    fontWeight = FontWeight.SemiBold,
                                    color = ext.textPrimary
                                )
                                Text(
                                    text = "Organize lectures, labs, and exam prep up to 3 levels deep.",
                                    fontSize = 12.5.sp,
                                    color = ext.textSecondary
                                )
                                Button(
                                    onClick = onCreateRootFolder,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Create Folder")
                                }
                            }
                        }
                    }
                } else {
                    items(visibleRows, key = { it.folder.id }) { row ->
                        var menuOpen by remember(row.folder.id) { mutableStateOf(false) }
                        val isSelected = selectedFilter == NoteFilterKeys.forFolder(row.folder.id)
                        val accent = NoteFolderTreeHelper.parseFolderColor(row.folder.colorHex, MaterialTheme.colorScheme.primary)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelectFilter(NoteFilterKeys.forFolder(row.folder.id))
                                    onDismiss()
                                }
                                .testTag("mobile_folder_row_${row.folder.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = ((row.depth - 1) * 16).dp, end = 0.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (row.hasChildren) {
                                    IconButton(
                                        onClick = { onToggleExpand(row.folder.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (row.isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = if (row.isExpanded) "Collapse" else "Expand",
                                            tint = ext.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                                Icon(
                                    imageVector = if (row.isExpanded && row.hasChildren) Icons.Outlined.FolderOpen else Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = row.folder.name,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else ext.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = row.totalNoteCount.toString(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ext.textMuted,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                                Box {
                                    IconButton(
                                        onClick = { menuOpen = true },
                                        modifier = Modifier.size(48.dp).testTag("mobile_folder_menu_${row.folder.id}")
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Folder actions", tint = ext.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        DropdownMenuItem(
                                            text = { Text("New Note Here") },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null) },
                                            onClick = { menuOpen = false; onDismiss(); onNewNoteInFolder(row.folder) }
                                        )
                                        if (row.depth < NoteFolder.MAX_DEPTH) {
                                            DropdownMenuItem(
                                                text = { Text("New Subfolder") },
                                                leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                                                onClick = { menuOpen = false; onCreateSubfolder(row.folder) }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Rename / Color") },
                                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                            onClick = { menuOpen = false; onRenameFolder(row.folder) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Move Folder") },
                                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                                            onClick = { menuOpen = false; onMoveFolder(row.folder) }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete Folder", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                            onClick = { menuOpen = false; onDeleteFolder(row.folder) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSmartRow(
    label: String,
    count: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .desktopHandCursor()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else ext.textMuted,
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else ext.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = count.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = ext.textMuted
            )
        }
    }
}
