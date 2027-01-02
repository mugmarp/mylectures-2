package com.lectures.features.notes

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.DesktopTooltip
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.components.onDesktopMouseButtons
import kotlinx.coroutines.delay

/**
 * Crisp horizontal resize divider between Obsidian-style desktop panes.
 * Subtle hairline at rest; highlights smoothly on hover or drag.
 */
@Composable
internal fun DesktopResizeHandle(
    onDragDeltaDp: (Dp) -> Unit,
    onResetWidth: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var isDragging by remember { mutableStateOf(false) }

    val resizeCursor = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PointerIcon(
                android.view.PointerIcon.getSystemIcon(
                    context,
                    android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
                )
            )
        } else {
            PointerIcon.Default
        }
    }

    val lineColor by animateColorAsState(
        targetValue = when {
            isDragging -> MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
            isHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            else -> ext.borderSubtle
        },
        label = "resize_handle_color"
    )
    val lineWidth = if (isDragging || isHovered) 2.dp else 1.dp

    DesktopTooltip(
        text = if (onResetWidth != null) "Drag to resize · Double-click to reset" else "Drag to resize"
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .width(6.dp)
                .fillMaxHeight()
                .hoverable(interactionSource)
                .pointerHoverIcon(resizeCursor)
                .pointerInput(onResetWidth != null) {
                    if (onResetWidth != null) {
                        detectTapGestures(onDoubleTap = { onResetWidth() })
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val dpDelta = with(density) { dragAmount.toDp() }
                            onDragDeltaDp(dpDelta)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .width(lineWidth)
                    .fillMaxHeight()
                    .background(lineColor)
            )
        }
    }
}

/**
 * Compact Obsidian-style desktop tab bar (`38.dp` tall).
 * Strictly desktop-only (`windowInfo.isWideWorkspace`).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopTabBar(
    tabsState: DesktopTabsState,
    notesByKey: Map<String, LectureNote>,
    onActivateTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseOtherTabs: (String) -> Unit,
    onTogglePinTab: (String) -> Unit,
    onNewTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val surfaceBg = MaterialTheme.colorScheme.background

    Surface(
        color = ext.surfaceCard,
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .testTag("desktop_tab_bar")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Base divider drawn behind tabs so the active tab seamlessly covers its own bottom seam
            HorizontalDivider(
                color = ext.borderSubtle,
                thickness = 1.dp,
                modifier = Modifier.align(Alignment.BottomStart)
            )
            Row(
                modifier = Modifier
                    .fillMaxSize(),
                verticalAlignment = Alignment.Bottom
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 6.dp, top = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    tabsState.tabs.forEach { tab ->
                        val isActive = tab.id == tabsState.activeTabId
                        val note = (tab.kind as? DesktopTabKind.NoteTab)?.let { notesByKey[it.noteKey] }
                        val isDirty = (tab.kind as? DesktopTabKind.NoteTab)?.let { it.noteKey in tabsState.dirtyNoteKeys } == true
                        val tabTitle = when (tab.kind) {
                            DesktopTabKind.GraphTab -> "Graph"
                            is DesktopTabKind.NoteTab -> note?.title?.takeIf { it.isNotBlank() } ?: "Untitled"
                        }
                        var menuExpanded by remember(tab.id) { mutableStateOf(false) }

                        val tabTooltip = if (tab.isPinned) {
                            "$tabTitle (pinned) · Right-click options"
                        } else {
                            "$tabTitle · Middle-click close · Right-click options"
                        }

                        Box(modifier = Modifier.fillMaxHeight()) {
                            val tabShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
                            val borderColor = ext.borderSubtle
                            DesktopTooltip(tabTooltip) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .widthIn(min = 96.dp, max = 196.dp)
                                        .fillMaxHeight()
                                        .clip(tabShape)
                                        .background(if (isActive) surfaceBg else Color.Transparent)
                                        .then(
                                            if (isActive) {
                                                // Open-bottom seam: continuous rounded-top hairline on left, top, and right only
                                                Modifier.drawBehind {
                                                    val stroke = 1.dp.toPx()
                                                    val half = stroke / 2f
                                                    val r = 8.dp.toPx()
                                                    val path = Path().apply {
                                                        moveTo(half, size.height)
                                                        lineTo(half, r)
                                                        quadraticTo(half, half, r, half)
                                                        lineTo(size.width - r, half)
                                                        quadraticTo(size.width - half, half, size.width - half, r)
                                                        lineTo(size.width - half, size.height)
                                                    }
                                                    drawPath(
                                                        path = path,
                                                        color = borderColor,
                                                        style = Stroke(width = stroke)
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .onDesktopMouseButtons(
                                            key = tab.id to tab.isPinned,
                                            onSecondaryClick = { menuExpanded = true },
                                            onMiddleClick = if (!tab.isPinned) {
                                                { onCloseTab(tab.id) }
                                            } else null
                                        )
                                        .combinedClickable(
                                            onClick = { onActivateTab(tab.id) },
                                            onLongClick = { menuExpanded = true }
                                        )
                                        .desktopHoverable(enabled = !isActive)
                                        .desktopHandCursor()
                                        .padding(start = 10.dp, end = if (tab.isPinned) 10.dp else 4.dp)
                                        .testTag("desktop_tab_${tab.id}")
                                ) {
                                if (tab.isPinned) {
                                    Icon(
                                        imageVector = Icons.Default.PushPin,
                                        contentDescription = "Pinned tab",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (tab.kind is DesktopTabKind.GraphTab) {
                                            Icons.Outlined.Hub
                                        } else {
                                            Icons.Default.Description
                                        },
                                        contentDescription = null,
                                        tint = if (isActive) MaterialTheme.colorScheme.primary else ext.textMuted,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }

                                Text(
                                    text = tabTitle,
                                    fontSize = 12.sp,
                                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isActive) MaterialTheme.colorScheme.onSurface else ext.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )

                                if (isDirty) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }

                                if (!tab.isPinned) {
                                    DesktopTooltip("Close tab (Ctrl+W)") {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .clickable { onCloseTab(tab.id) }
                                                .desktopHoverable()
                                                .desktopHandCursor()
                                                .testTag("desktop_tab_close_${tab.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Close $tabTitle",
                                                tint = if (isActive) ext.textSecondary else ext.textMuted,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                    }
                                }
                                }
                            }

                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (tab.isPinned) "Unpin tab" else "Pin tab") },
                                    onClick = {
                                        menuExpanded = false
                                        onTogglePinTab(tab.id)
                                    }
                                )
                                if (!tab.isPinned) {
                                    DropdownMenuItem(
                                        text = { Text("Close tab") },
                                        onClick = {
                                            menuExpanded = false
                                            onCloseTab(tab.id)
                                        }
                                    )
                                }
                                if (tabsState.tabs.size > 1) {
                                    DropdownMenuItem(
                                        text = { Text("Close other tabs") },
                                        onClick = {
                                            menuExpanded = false
                                            onCloseOtherTabs(tab.id)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Compact "+" New Note tab button
                    DesktopTooltip("New note tab (Ctrl+T)") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(30.dp)
                                .padding(bottom = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onNewTab)
                                .desktopHoverable()
                                .desktopHandCursor()
                                .testTag("desktop_new_tab_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "New note tab",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Docked right Inspector panel with underline tabs: Outline | Links | Tasks.
 * Strictly desktop-only (`windowInfo.isWideWorkspace`).
 */
@Composable
internal fun DesktopInspectorPane(
    activeTab: DesktopInspectorTab,
    onTabSelected: (DesktopInspectorTab) -> Unit,
    activeNote: LectureNote?,
    allNotes: List<LectureNote>,
    headings: List<MarkdownHeading>,
    outgoingLinks: List<String>,
    backlinks: List<LectureNote>,
    noteExistsByTitle: (String) -> Boolean,
    onHeadingClick: (MarkdownHeading) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onSelectNote: (LectureNote) -> Unit,
    onToggleTask: (LectureNote, Int) -> Unit,
    onCloseInspector: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val allTasks = remember(allNotes) { extractAllNoteTasks(allNotes) }
    val activeNoteTasks = remember(activeNote?.naturalKey, allTasks) {
        val key = activeNote?.naturalKey ?: return@remember emptyList()
        allTasks.filter { it.note.naturalKey == key }
    }
    val openVaultTasks = remember(allTasks, activeNote?.naturalKey) {
        allTasks.filter { !it.isChecked && it.note.naturalKey != activeNote?.naturalKey }.take(25)
    }

    Surface(
        color = ext.surfaceCard,
        modifier = modifier
            .fillMaxHeight()
            .testTag("desktop_inspector_pane")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Underline tab strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DesktopInspectorTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        val tabHint = when (tab) {
                            DesktopInspectorTab.OUTLINE -> "Jump to headings in this note"
                            DesktopInspectorTab.BACKLINKS -> "Outgoing links & backlinks"
                            DesktopInspectorTab.TASKS -> "Checklists in this note & vault"
                        }
                        DesktopTooltip(tabHint) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onTabSelected(tab) }
                                    .desktopHoverable()
                                    .desktopHandCursor()
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("inspector_tab_${tab.name.lowercase()}")
                            ) {
                                Text(
                                    text = tab.label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height(2.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                )
                            }
                        }
                    }
                }
                DesktopTooltip("Hide inspector (Ctrl+Shift+I)") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onCloseInspector)
                            .desktopHoverable()
                            .desktopHandCursor()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Hide inspector",
                            tint = ext.textMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = ext.borderSubtle)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (activeTab) {
                    DesktopInspectorTab.OUTLINE -> {
                        if (activeNote == null) {
                            Text(
                                text = "Open a note to see its heading outline.",
                                fontSize = 12.sp,
                                color = ext.textMuted
                            )
                        } else if (headings.isEmpty()) {
                            Text(
                                text = "Add # headings to build a live outline.",
                                fontSize = 12.sp,
                                color = ext.textMuted
                            )
                        } else {
                            headings.forEach { heading ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onHeadingClick(heading) }
                                        .desktopHoverable()
                                        .desktopHandCursor()
                                        .padding(
                                            start = (4 + (heading.level - 1) * 10).dp,
                                            end = 6.dp,
                                            top = 5.dp,
                                            bottom = 5.dp
                                        )
                                ) {
                                    Text(
                                        text = heading.title,
                                        fontSize = if (heading.level == 1) 12.5.sp else 12.sp,
                                        fontWeight = if (heading.level == 1) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (heading.level == 1) MaterialTheme.colorScheme.onSurface else ext.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    DesktopInspectorTab.BACKLINKS -> {
                        if (activeNote == null) {
                            Text(
                                text = "Open a note to inspect links and backlinks.",
                                fontSize = 12.sp,
                                color = ext.textMuted
                            )
                        } else {
                            Text(
                                text = "OUTGOING (${outgoingLinks.size})",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = ext.textMuted
                            )
                            if (outgoingLinks.isEmpty()) {
                                Text(
                                    text = "Type [[Note Title]] to connect lectures.",
                                    fontSize = 12.sp,
                                    color = ext.textMuted
                                )
                            } else {
                                outgoingLinks.forEach { linkTitle ->
                                    val exists = noteExistsByTitle(linkTitle)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onWikiLinkClick(linkTitle) }
                                            .desktopHoverable()
                                            .desktopHandCursor()
                                            .padding(horizontal = 6.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Link,
                                            contentDescription = null,
                                            tint = if (exists) MaterialTheme.colorScheme.primary else ext.textMuted,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (exists) linkTitle else "$linkTitle (create)",
                                            fontSize = 12.sp,
                                            color = if (exists) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(2.dp))

                            Text(
                                text = "BACKLINKS (${backlinks.size})",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = ext.textMuted
                            )
                            if (backlinks.isEmpty()) {
                                Text(
                                    text = "No other notes link here yet.",
                                    fontSize = 12.sp,
                                    color = ext.textMuted
                                )
                            } else {
                                backlinks.forEach { src ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onSelectNote(src) }
                                            .desktopHoverable()
                                            .desktopHandCursor()
                                            .padding(horizontal = 6.dp, vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = ext.textSecondary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = src.title?.takeIf { it.isNotBlank() } ?: "Untitled",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    DesktopInspectorTab.TASKS -> {
                        if (activeNote != null) {
                            Text(
                                text = "THIS NOTE (${activeNoteTasks.count { !it.isChecked }} open)",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = ext.textMuted
                            )
                            if (activeNoteTasks.isEmpty()) {
                                Text(
                                    text = "No checklists in this note yet.",
                                    fontSize = 12.sp,
                                    color = ext.textMuted
                                )
                            } else {
                                activeNoteTasks.forEach { task ->
                                    InspectorTaskRow(
                                        text = task.text,
                                        isDone = task.isChecked,
                                        subtitle = null,
                                        onToggle = { onToggleTask(task.note, task.lineIndex) },
                                        onOpenNote = null
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                            Spacer(modifier = Modifier.height(2.dp))
                        }

                        Text(
                            text = "OPEN IN VAULT (${openVaultTasks.size})",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = ext.textMuted
                        )
                        if (openVaultTasks.isEmpty()) {
                            Text(
                                text = "All caught up across your notes.",
                                fontSize = 12.sp,
                                color = ext.textMuted
                            )
                        } else {
                            openVaultTasks.forEach { task ->
                                InspectorTaskRow(
                                    text = task.text,
                                    isDone = task.isChecked,
                                    subtitle = task.note.title?.takeIf { it.isNotBlank() } ?: "Untitled",
                                    onToggle = { onToggleTask(task.note, task.lineIndex) },
                                    onOpenNote = { onSelectNote(task.note) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorTaskRow(
    text: String,
    isDone: Boolean,
    subtitle: String?,
    onToggle: () -> Unit,
    onOpenNote: (() -> Unit)?
) {
    val ext = LocalExtendedColors.current
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { onToggle() }
            .desktopHoverable()
            .desktopHandCursor()
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = if (isDone) Icons.Default.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
            contentDescription = if (isDone) "Mark incomplete" else "Mark done",
            tint = if (isDone) MaterialTheme.colorScheme.primary else ext.textMuted,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(15.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                fontSize = 12.sp,
                color = if (isDone) ext.textMuted else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (onOpenNote != null) {
                        Modifier
                            .clickable(onClick = onOpenNote)
                            .desktopHandCursor()
                    } else Modifier
                )
            }
        }
    }
}

internal data class DesktopCommandItem(
    val id: String,
    val label: String,
    val shortcut: String? = null,
    val icon: ImageVector,
    val keywords: String = "",
    val action: () -> Unit
)

private sealed interface PaletteRow {
    data class CommandRow(val command: DesktopCommandItem) : PaletteRow
    data class NoteRow(val note: LectureNote, val folderLabel: String?) : PaletteRow
}

/**
 * Unified Obsidian-style Command Palette + Quick Switcher (`Ctrl+P` / `Ctrl+K` / `Ctrl+O`).
 * Strictly desktop-only (`windowInfo.isWideWorkspace`). NEVER rendered on mobile.
 */
@Composable
internal fun DesktopCommandPaletteDialog(
    commands: List<DesktopCommandItem>,
    notes: List<LectureNote>,
    foldersById: Map<String, NoteFolder>,
    onSelectNote: (LectureNote, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var highlightedIndex by remember { mutableIntStateOf(0) }

    val rows = remember(query, commands, notes, foldersById) {
        val q = query.trim().lowercase()
        val matchedCommands = commands.filter { cmd ->
            q.isEmpty() ||
                cmd.label.lowercase().contains(q) ||
                cmd.keywords.lowercase().contains(q) ||
                (cmd.shortcut?.lowercase()?.contains(q) == true)
        }
        val matchedNotes = if (q.isEmpty()) {
            notes.sortedByDescending { it.updatedAt }.take(8)
        } else {
            notes.filter { note ->
                val title = note.title.orEmpty().lowercase()
                val course = note.naturalKey.substringBefore("|").lowercase()
                val tag = note.tag.orEmpty().lowercase()
                val folder = note.folderId?.let { foldersById[it]?.name.orEmpty().lowercase() }.orEmpty()
                title.contains(q) || course.contains(q) || tag.contains(q) || folder.contains(q)
            }.take(16)
        }
        buildList {
            matchedCommands.forEach { add(PaletteRow.CommandRow(it)) }
            matchedNotes.forEach { note ->
                val folderName = note.folderId?.let { foldersById[it]?.name }
                add(PaletteRow.NoteRow(note, folderName))
            }
        }
    }

    LaunchedEffect(rows.size) {
        highlightedIndex = highlightedIndex.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    }
    LaunchedEffect(Unit) {
        delay(40L)
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(highlightedIndex) {
        if (rows.isNotEmpty() && highlightedIndex in rows.indices) {
            listState.animateScrollToItem(highlightedIndex)
        }
    }

    val activateRow: (PaletteRow, Boolean) -> Unit = { row, openInNewTab ->
        onDismiss()
        when (row) {
            is PaletteRow.CommandRow -> row.command.action()
            is PaletteRow.NoteRow -> onSelectNote(row.note, openInNewTab)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ext.surfaceCard,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, ext.borderSubtle),
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .fillMaxWidth(0.6f)
                .padding(horizontal = 24.dp)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.DirectionDown -> {
                                if (rows.isNotEmpty()) {
                                    highlightedIndex = (highlightedIndex + 1).coerceAtMost(rows.lastIndex)
                                }
                                true
                            }
                            Key.DirectionUp -> {
                                if (rows.isNotEmpty()) {
                                    highlightedIndex = (highlightedIndex - 1).coerceAtLeast(0)
                                }
                                true
                            }
                            Key.Enter -> {
                                val openInNewTab = event.isShiftPressed || event.isCtrlPressed || event.isMetaPressed
                                rows.getOrNull(highlightedIndex)?.let { activateRow(it, openInNewTab) }
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                .testTag("desktop_command_palette_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Search header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Run a command or jump to a note…",
                                fontSize = 14.sp,
                                color = ext.textMuted
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                highlightedIndex = 0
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
                                .testTag("command_palette_input")
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = ext.surfaceElevated
                    ) {
                        Text(
                            text = "ESC",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ext.textMuted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                HorizontalDivider(color = ext.borderSubtle)

                if (rows.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp)
                    ) {
                        Text(
                            text = "No matching commands or notes.",
                            fontSize = 13.sp,
                            color = ext.textMuted
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp)
                            .padding(vertical = 6.dp)
                    ) {
                        itemsIndexed(rows) { idx, row ->
                            val isSelected = idx == highlightedIndex
                            val rowInteractionSource = remember(idx) { MutableInteractionSource() }
                            val isRowHovered by rowInteractionSource.collectIsHoveredAsState()
                            LaunchedEffect(isRowHovered) {
                                if (isRowHovered && highlightedIndex != idx) {
                                    highlightedIndex = idx
                                }
                            }
                            val rowBg = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            } else {
                                Color.Transparent
                            }
                            when (row) {
                                is PaletteRow.CommandRow -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 1.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(rowBg)
                                            .hoverable(rowInteractionSource)
                                            .clickable { activateRow(row, false) }
                                            .desktopHandCursor()
                                            .padding(horizontal = 10.dp, vertical = 9.dp)
                                    ) {
                                        Icon(
                                            imageVector = row.command.icon,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = row.command.label,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        row.command.shortcut?.let { sc ->
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = ext.surfaceElevated
                                            ) {
                                                Text(
                                                    text = sc,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = ext.textMuted,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                is PaletteRow.NoteRow -> {
                                    val course = row.note.naturalKey.substringBefore("|")
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 1.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(rowBg)
                                            .hoverable(rowInteractionSource)
                                            .onDesktopMouseButtons(
                                                key = row.note.naturalKey,
                                                onMiddleClick = { activateRow(row, true) }
                                            )
                                            .clickable { activateRow(row, false) }
                                            .desktopHandCursor()
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Description,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary else ext.textMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = row.note.title?.takeIf { it.isNotBlank() } ?: "Untitled Note",
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val meta = listOfNotNull(course.takeIf { it.isNotBlank() }, row.folderLabel)
                                                .joinToString(" · ")
                                            if (meta.isNotBlank()) {
                                                Text(
                                                    text = meta,
                                                    fontSize = 11.sp,
                                                    color = ext.textMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Note",
                                            fontSize = 10.5.sp,
                                            color = ext.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = ext.borderSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.surfaceElevated.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "↑↓ navigate  ·  Enter open  ·  Shift+Enter new tab  ·  Esc close",
                        fontSize = 10.5.sp,
                        color = ext.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
