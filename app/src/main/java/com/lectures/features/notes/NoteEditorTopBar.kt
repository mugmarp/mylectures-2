package com.lectures.features.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.ui.LecturesWindow
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.desktopHandCursor

@Composable
internal fun NoteEditorTopBar(
    context: Context,
    isNewNote: Boolean,
    title: String,
    selectedCourse: String,
    selectedFolderLabel: String,
    showFolderPickerControl: Boolean,
    selectedFolderId: String?,
    contentText: String,
    autoSaveStatus: NoteAutoSaveStatus,
    sizeStatus: NoteSizeStatus,
    effectiveTab: NoteEditorTab,
    useDesktopSplitWorkspace: Boolean,
    windowInfo: LecturesWindow,
    reducedMotion: Boolean,
    showFindBar: Boolean,
    showDesktopInspector: Boolean,
    showMoreMenu: Boolean,
    isExportingPdf: Boolean,
    isCopyingAttachment: Boolean,
    onBack: () -> Unit,
    onOpenFolderPicker: () -> Unit,
    onSelectTab: (NoteEditorTab) -> Unit,
    onToggleFindBar: () -> Unit,
    onToggleInspector: () -> Unit,
    onSetShowMoreMenu: (Boolean) -> Unit,
    onOpenOutline: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenTemplates: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportPdf: () -> Unit,
    flashcardCount: Int = 0,
    onStudyFlashcards: () -> Unit = {},
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: (() -> Unit)? = null,
    onRedo: (() -> Unit)? = null,
    onSave: () -> Unit,
    onClearFocusForWrite: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = com.lectures.ui.Chrome.TopBarGlassAlpha),
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (windowInfo.isNarrow) 8.dp else 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp).desktopHandCursor()
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (useDesktopSplitWorkspace) {
                        val rootCrumb = if (selectedFolderId != null) selectedFolderLabel else (selectedCourse.ifBlank { "Notes" })
                        if (showFolderPickerControl) {
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .desktopHandCursor()
                                    .clickable(onClick = onOpenFolderPicker)
                                    .padding(horizontal = 6.dp)
                                    .testTag("editor_breadcrumb_folder_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = rootCrumb,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = rootCrumb,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = " / ",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        )
                        Text(
                            text = title.ifBlank { if (isNewNote) "Untitled Note" else "Edit Note" },
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        NoteSaveAndSizeStatusBadge(
                            autoSaveStatus = autoSaveStatus,
                            sizeStatus = sizeStatus,
                            compact = !windowInfo.isTablet
                        )
                    } else if (onUndo != null && onRedo != null) {
                        // Mobile: hoist Undo / Redo straight into the calm top bar (never scrolls away)
                        IconButton(
                            onClick = onUndo,
                            enabled = canUndo,
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor(canUndo)
                                .testTag("note_editor_undo_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Undo",
                                tint = if (canUndo) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onRedo,
                            enabled = canRedo,
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor(canRedo)
                                .testTag("note_editor_redo_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Redo,
                                contentDescription = "Redo",
                                tint = if (canRedo) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (useDesktopSplitWorkspace) 8.dp else 2.dp)
                ) {
                    if (useDesktopSplitWorkspace) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                EditorModeSegment(
                                    label = "Split",
                                    icon = null,
                                    selected = effectiveTab == NoteEditorTab.SPLIT,
                                    compact = false,
                                    reducedMotion = reducedMotion,
                                    testTag = "note_editor_split_tab",
                                    onClick = { onSelectTab(NoteEditorTab.SPLIT) }
                                )
                                EditorModeSegment(
                                    label = "Write",
                                    icon = Icons.Default.Edit,
                                    selected = effectiveTab == NoteEditorTab.WRITE,
                                    compact = false,
                                    reducedMotion = reducedMotion,
                                    testTag = "note_editor_write_tab",
                                    onClick = { onSelectTab(NoteEditorTab.WRITE) }
                                )
                                EditorModeSegment(
                                    label = "Preview",
                                    icon = Icons.Default.Visibility,
                                    selected = effectiveTab == NoteEditorTab.PREVIEW,
                                    compact = false,
                                    reducedMotion = reducedMotion,
                                    testTag = "note_editor_preview_tab",
                                    onClick = {
                                        onClearFocusForWrite()
                                        onSelectTab(NoteEditorTab.PREVIEW)
                                    }
                                )
                            }
                        }
                    } else {
                        // Single boolean toggle for Write <-> Preview (no wasted dual segmented buttons!)
                        val isPreview = effectiveTab == NoteEditorTab.PREVIEW
                        val toggleBg by animateColorAsState(
                            targetValue = if (isPreview) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                            label = "mobile_mode_toggle_bg"
                        )
                        val toggleTint by animateColorAsState(
                            targetValue = if (isPreview) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                            label = "mobile_mode_toggle_tint"
                        )
                        IconButton(
                            onClick = {
                                if (isPreview) {
                                    onSelectTab(NoteEditorTab.WRITE)
                                } else {
                                    onClearFocusForWrite()
                                    onSelectTab(NoteEditorTab.PREVIEW)
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor()
                                .testTag("note_editor_mode_toggle_btn")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(toggleBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPreview) Icons.Default.Edit else Icons.Default.Visibility,
                                    contentDescription = if (isPreview) "Switch to Write mode" else "Switch to Preview mode",
                                    tint = toggleTint,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    if (windowInfo.isTablet) {
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                if (clipboard != null) {
                                    clipboard.setPrimaryClip(ClipData.newPlainText(title.ifBlank { selectedCourse }, contentText))
                                    Toast.makeText(context, "Markdown copied to clipboard", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.size(48.dp).desktopHandCursor().testTag("note_editor_copy_md_btn")
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = "Copy Markdown",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (useDesktopSplitWorkspace) {
                        IconButton(
                            onClick = onToggleFindBar,
                            modifier = Modifier.size(48.dp).desktopHandCursor().testTag("note_editor_find_toggle")
                        ) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = "Find in note",
                                tint = if (showFindBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onToggleInspector,
                            modifier = Modifier.size(48.dp).desktopHandCursor().testTag("note_editor_inspector_toggle")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.MenuOpen,
                                contentDescription = if (showDesktopInspector) "Hide Inspector" else "Show Inspector",
                                tint = if (showDesktopInspector) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { onSetShowMoreMenu(true) },
                            modifier = Modifier.size(48.dp).desktopHandCursor().testTag("note_editor_more_menu")
                        ) {
                            Icon(
                                Icons.Outlined.MoreVert,
                                contentDescription = "Note tools",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { onSetShowMoreMenu(false) }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Find in note") },
                                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                onClick = {
                                    onSetShowMoreMenu(false)
                                    onToggleFindBar()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (flashcardCount > 0) "Study flashcards ($flashcardCount)" else "Study flashcards"
                                    )
                                },
                                leadingIcon = { Icon(Icons.Outlined.Style, contentDescription = null) },
                                onClick = {
                                    onSetShowMoreMenu(false)
                                    onStudyFlashcards()
                                }
                            )
                            if (!useDesktopSplitWorkspace) {
                                DropdownMenuItem(
                                    text = { Text("Outline & links") },
                                    leadingIcon = { Icon(Icons.Outlined.ViewList, contentDescription = null) },
                                    onClick = {
                                        onSetShowMoreMenu(false)
                                        onOpenOutline()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Note details & files") },
                                    leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                                    onClick = {
                                        onSetShowMoreMenu(false)
                                        onOpenDetails()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Templates") },
                                    leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                    onClick = {
                                        onSetShowMoreMenu(false)
                                        onOpenTemplates()
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Share Markdown") },
                                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                onClick = {
                                    onSetShowMoreMenu(false)
                                    onExportMarkdown()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (isExportingPdf) "Exporting PDF…" else "Export PDF") },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                                enabled = !isExportingPdf,
                                onClick = {
                                    onSetShowMoreMenu(false)
                                    onExportPdf()
                                }
                            )
                        }
                    }

                    if (useDesktopSplitWorkspace) {
                        Button(
                            onClick = onSave,
                            enabled = !isCopyingAttachment,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .desktopHandCursor()
                                .testTag("note_save_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    } else {
                        // Mobile: compact checkmark icon button (strong primary circle when unsaved, calm once auto-saved)
                        val isDirty = autoSaveStatus == NoteAutoSaveStatus.UNSAVED
                        val saveBg by animateColorAsState(
                            targetValue = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                            label = "mobile_save_btn_bg"
                        )
                        val saveFg by animateColorAsState(
                            targetValue = if (isDirty) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
                            label = "mobile_save_btn_fg"
                        )
                        IconButton(
                            onClick = onSave,
                            enabled = !isCopyingAttachment,
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor(!isCopyingAttachment)
                                .testTag("note_save_button")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(saveBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = if (isDirty) "Save changes" else "Saved",
                                    tint = saveFg,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 1.dp)
        }
    }
}

@Composable
private fun EditorModeSegment(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    selected: Boolean,
    compact: Boolean,
    reducedMotion: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "ne_tab_${label}_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "ne_tab_${label}_fg"
    )
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .desktopHandCursor()
            .clickable(onClick = onClick)
            .padding(3.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(bg)
                .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(13.dp))
                    if (!compact) Spacer(modifier = Modifier.width(4.dp))
                }
                if (!compact || icon == null) {
                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg)
                }
            }
        }
    }
}

@Composable
internal fun NoteSaveAndSizeStatusBadge(
    autoSaveStatus: NoteAutoSaveStatus,
    sizeStatus: NoteSizeStatus,
    compact: Boolean,
    forceText: Boolean = false
) {
    val ext = LocalExtendedColors.current

    if (sizeStatus.showPill) {
        val isOver = sizeStatus.level == NoteSizeLevel.OVER_LIMIT || sizeStatus.level == NoteSizeLevel.CRITICAL
        val bg = if (isOver) MaterialTheme.colorScheme.errorContainer else ext.warningBg
        val fg = if (isOver) MaterialTheme.colorScheme.onErrorContainer else ext.warningText
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = bg,
            modifier = Modifier.testTag("note_size_warning_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = if (sizeStatus.level == NoteSizeLevel.OVER_LIMIT) Icons.Outlined.CloudOff else Icons.Outlined.WarningAmber,
                    contentDescription = "Cloud sync size status",
                    tint = fg,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (compact) "${sizeStatus.kbUsed} KB" else "${sizeStatus.kbUsed}/${sizeStatus.maxKb} KB",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        return
    }

    val showText = forceText || !compact
    when (autoSaveStatus) {
        NoteAutoSaveStatus.CLEAN -> Unit
        NoteAutoSaveStatus.UNSAVED -> {
            if (!showText) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .testTag("note_unsaved_badge")
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.testTag("note_unsaved_badge")
                ) {
                    Text(
                        text = "Unsaved",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        NoteAutoSaveStatus.SAVING -> {
            if (showText) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    modifier = Modifier.testTag("note_autosave_badge")
                ) {
                    Text(
                        text = "Saving…",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        NoteAutoSaveStatus.SAVED -> {
            if (showText) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = ext.successBg,
                    modifier = Modifier.testTag("note_autosave_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Outlined.CloudDone,
                            contentDescription = "Auto-saved",
                            tint = ext.successText,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Saved",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ext.successText,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
