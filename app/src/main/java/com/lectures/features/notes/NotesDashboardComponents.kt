package com.lectures.features.notes

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.*
import com.lectures.features.timetable.domain.NoteFolder
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.contrastOnColor

@Composable
internal fun NotesSearchBarCard(
    searchQuery: String,
    isDark: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    focusRequester: FocusRequester? = null,
    showDesktopShortcutHint: Boolean = false,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = ext.surfaceCard),
        border = BorderStroke(1.dp, ext.borderSubtle),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = "Search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        "Search notes, tags, or courses...",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .weight(1f)
                    .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && searchQuery.isNotEmpty()) {
                            onClearSearch()
                            true
                        } else false
                    }
                    .testTag("notes_search_input"),
                singleLine = true
            )
            if (searchQuery.isNotBlank()) {
                IconButton(
                    onClick = onClearSearch,
                    modifier = Modifier
                        .size(48.dp)
                        .desktopHandCursor()
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else if (showDesktopShortcutHint) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = ext.surfaceElevated,
                    border = BorderStroke(1.dp, ext.borderSubtle)
                ) {
                    Text(
                        text = "^F",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ext.textMuted,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NotesFilterChipsStrip(
    filterChips: List<Pair<String, Int>>,
    selectedFilter: String,
    onFilterSelected: (String) -> Unit,
    isTabletOrDesktop: Boolean = false,
    sortOrder: NoteSortOrder = NoteSortOrder.PINNED_FIRST,
    onSortOrderSelected: (NoteSortOrder) -> Unit = {}
) {
    val ext = LocalExtendedColors.current
    var sortMenuExpanded by remember { mutableStateOf(false) }

    if (isTabletOrDesktop) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                filterChips.forEach { (label, count) ->
                    val selected = selectedFilter.equals(label, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterSelected(label) },
                        label = {
                            Text(
                                text = "$label ($count)",
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.desktopHandCursor()
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box {
                AssistChip(
                    onClick = { sortMenuExpanded = true },
                    leadingIcon = {
                        Icon(
                            Icons.AutoMirrored.Outlined.Sort,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = ext.textSecondary
                        )
                    },
                    label = {
                        Text(
                            text = sortOrder.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .desktopHandCursor()
                        .testTag("notes_sort_button")
                )

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    NoteSortOrder.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (option == sortOrder) FontWeight.Bold else FontWeight.Normal,
                                    color = if (option == sortOrder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                sortMenuExpanded = false
                                onSortOrderSelected(option)
                            },
                            modifier = Modifier.desktopHandCursor()
                        )
                    }
                }
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filterChips.size) { index ->
                    val (label, count) = filterChips[index]
                    val selected = selectedFilter.equals(label, ignoreCase = true)
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterSelected(label) },
                        label = {
                            Text(
                                text = "$label ($count)",
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.desktopHandCursor()
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .desktopHandCursor()
                        .testTag("notes_sort_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Sort,
                        contentDescription = "Sort notes (${sortOrder.label})",
                        tint = if (sortOrder != NoteSortOrder.PINNED_FIRST) MaterialTheme.colorScheme.primary else ext.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    NoteSortOrder.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (option == sortOrder) FontWeight.Bold else FontWeight.Normal,
                                    color = if (option == sortOrder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                sortMenuExpanded = false
                                onSortOrderSelected(option)
                            },
                            modifier = Modifier.desktopHandCursor()
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun NotesFeedbackBanners(
    errorMessage: String?,
    userMessage: String?,
    isDark: Boolean,
    undoLabel: String? = null,
    onUndo: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(visible = errorMessage != null) {
        errorMessage?.let { err ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    AnimatedVisibility(visible = userMessage != null) {
        userMessage?.let { msg ->
            val ext = com.lectures.ui.LocalExtendedColors.current
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = ext.successBg)
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        msg,
                        color = ext.successText,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (undoLabel != null && onUndo != null) {
                        TextButton(
                            onClick = onUndo,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .desktopHandCursor()
                                .testTag("notes_undo_delete_btn")
                        ) {
                            Text(
                                undoLabel,
                                color = ext.successText,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = ext.successText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun resolveFilterDisplayName(
    selectedFilter: String,
    foldersById: Map<String, NoteFolder>
): String {
    if (selectedFilter == NoteFilterKeys.UNFILED) return "Unfiled"
    val folderId = NoteFilterKeys.extractFolderId(selectedFilter)
    if (folderId != null) {
        return foldersById[folderId]?.name?.takeIf { it.isNotBlank() } ?: "this folder"
    }
    return selectedFilter
}

@Composable
internal fun NotesEmptyStateView(
    searchQuery: String,
    selectedFilter: String,
    foldersById: Map<String, NoteFolder> = emptyMap(),
    onClearFilters: () -> Unit,
    onCreateNote: () -> Unit
) {
    val isFolderFilter = NoteFilterKeys.extractFolderId(selectedFilter) != null || selectedFilter == NoteFilterKeys.UNFILED
    val isFiltered = searchQuery.isNotBlank() || selectedFilter != NoteFilterKeys.ALL
    val resolvedName = remember(selectedFilter, foldersById) {
        resolveFilterDisplayName(selectedFilter, foldersById)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    when {
                        searchQuery.isNotBlank() -> Icons.Outlined.SearchOff
                        isFolderFilter -> Icons.Outlined.FolderOpen
                        isFiltered -> Icons.Outlined.SearchOff
                        else -> Icons.AutoMirrored.Outlined.Notes
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = when {
                    searchQuery.isNotBlank() -> "No notes matching \"$searchQuery\""
                    isFolderFilter -> "No notes in $resolvedName yet"
                    selectedFilter != NoteFilterKeys.ALL -> "No notes in $resolvedName"
                    else -> "No lecture notes yet"
                },
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when {
                    searchQuery.isNotBlank() ->
                        "Try adjusting your search or clearing filters to see all notes."
                    isFolderFilter ->
                        "Create a note here or move existing notes into $resolvedName from their card menu."
                    selectedFilter != NoteFilterKeys.ALL ->
                        "No notes match this filter right now. Reset filters or add a new note."
                    else ->
                        "Write rich lecture summaries, link classes from your timetable, and set reminder alarms."
                },
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(20.dp))

            when {
                isFolderFilter && searchQuery.isBlank() -> {
                    Button(
                        onClick = onCreateNote,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("empty_folder_add_note_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedFilter == NoteFilterKeys.UNFILED) "Add Unfiled Note" else "New Note in $resolvedName",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onClearFilters,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("empty_folder_show_all_btn")
                    ) {
                        Text("Show All Notes", fontSize = 13.sp)
                    }
                }
                isFiltered -> {
                    OutlinedButton(
                        onClick = onClearFilters,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("empty_clear_filters_btn")
                    ) {
                        Text("Clear Search & Filters", fontSize = 13.sp)
                    }
                }
                else -> {
                    Button(
                        onClick = onCreateNote,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("empty_create_note_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Create Note", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun NotesCourseGroupHeader(
    courseCode: String,
    notesCount: Int,
    availableCourses: List<CourseOption>,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val courseInfo = availableCourses.find { it.code.equals(courseCode, ignoreCase = true) }
    val courseTitle = courseInfo?.title ?: "Academic Course"
    val fallbackPrimary = MaterialTheme.colorScheme.primary
    val dotColor = remember(courseInfo?.color, fallbackPrimary) {
        courseInfo?.color?.let {
            try { Color(android.graphics.Color.parseColor(it)) } catch (_: Exception) { fallbackPrimary }
        } ?: fallbackPrimary
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "$courseCode · $courseTitle",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = ext.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$notesCount note${if (notesCount > 1) "s" else ""}",
            fontSize = 12.sp,
            color = ext.textMuted
        )
    }
}
