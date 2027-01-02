package com.lectures.features.notes

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.AdaptiveSheetOrDialog
import com.lectures.ui.components.desktopHandCursor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

internal data class ActiveWikiLinkQuery(
    val startIndex: Int,
    val endIndex: Int,
    val query: String
)

/**
 * Detects whether the caret sits inside an unclosed `[[query` token on the current line.
 */
internal fun findActiveWikiLinkQuery(text: String, cursor: Int): ActiveWikiLinkQuery? {
    val safeCursor = cursor.coerceIn(0, text.length)
    val lineStart = text.lastIndexOf('\n', (safeCursor - 1).coerceAtLeast(0))
        .let { if (safeCursor == 0 || it == -1) 0 else it + 1 }
    val beforeCursor = text.substring(lineStart, safeCursor)
    val openIdx = beforeCursor.lastIndexOf("[[")
    if (openIdx == -1) return null
    val afterOpen = beforeCursor.substring(openIdx + 2)
    if (afterOpen.contains("]]") || afterOpen.contains('\n')) return null
    return ActiveWikiLinkQuery(
        startIndex = lineStart + openIdx,
        endIndex = safeCursor,
        query = afterOpen.trimStart()
    )
}

internal fun applyWikiLinkSuggestion(
    value: TextFieldValue,
    active: ActiveWikiLinkQuery,
    targetTitle: String
): TextFieldValue {
    val text = value.text
    val safeStart = active.startIndex.coerceIn(0, text.length)
    val safeEnd = active.endIndex.coerceIn(safeStart, text.length)
    val alreadyClosed = text.startsWith("]]", safeEnd)
    val replacement = if (alreadyClosed) "[[$targetTitle" else "[[$targetTitle]]"
    val nextText = text.substring(0, safeStart) + replacement + text.substring(safeEnd)
    val nextCursor = safeStart + replacement.length + if (alreadyClosed) 2 else 0
    return TextFieldValue(
        text = nextText,
        selection = TextRange(nextCursor.coerceIn(0, nextText.length))
    )
}

internal fun lineIndexToCharOffset(text: String, targetLineIndex: Int): Int {
    if (targetLineIndex <= 0) return 0
    var currentLine = 0
    for (i in text.indices) {
        if (text[i] == '\n') {
            currentLine++
            if (currentLine == targetLineIndex) return i + 1
        }
    }
    return text.length
}

internal fun findAllQueryOffsets(
    text: String,
    query: String,
    matchCase: Boolean = false
): List<Int> {
    if (query.isBlank() || text.isEmpty()) return emptyList()
    val hay = if (matchCase) text else text.lowercase(Locale.getDefault())
    val needle = if (matchCase) query else query.lowercase(Locale.getDefault())
    val matches = mutableListOf<Int>()
    var index = hay.indexOf(needle, 0)
    while (index >= 0) {
        matches.add(index)
        index = hay.indexOf(needle, index + needle.length.coerceAtLeast(1))
    }
    return matches
}

internal fun replaceAllQueryMatches(
    text: String,
    query: String,
    replacement: String,
    matchCase: Boolean = false
): Pair<String, Int> {
    if (query.isBlank() || text.isEmpty()) return text to 0
    val offsets = findAllQueryOffsets(text, query, matchCase)
    if (offsets.isEmpty()) return text to 0
    val out = StringBuilder(text.length + offsets.size * (replacement.length - query.length).coerceAtLeast(0))
    var cursor = 0
    offsets.forEach { start ->
        out.append(text, cursor, start)
        out.append(replacement)
        cursor = start + query.length
    }
    out.append(text, cursor, text.length)
    return out.toString() to offsets.size
}

internal fun computeUnlinkedMentions(
    currentNoteKey: String?,
    currentTitle: String,
    allNotes: List<LectureNote>
): List<LectureNote> {
    val cleanTitle = currentTitle.trim()
    if (cleanTitle.length < 3) return emptyList()
    return allNotes.filter { candidate ->
        if (candidate.naturalKey == currentNoteKey) return@filter false
        MarkdownUtils.containsUnlinkedMention(candidate.content, cleanTitle)
    }
}

internal fun computeIncomingBacklinks(
    currentNoteKey: String?,
    currentTitle: String,
    allNotes: List<LectureNote>
): List<LectureNote> {
    val normalizedTitle = currentTitle.trim().lowercase(Locale.getDefault())
    if (normalizedTitle.isEmpty()) return emptyList()
    return allNotes.filter { candidate ->
        if (candidate.naturalKey == currentNoteKey) return@filter false
        extractWikiLinkTargets(candidate.content).any { target ->
            target.trim().lowercase(Locale.getDefault()) == normalizedTitle
        }
    }
}

@Composable
internal fun WikiLinkAutocompleteStrip(
    query: String,
    allNotes: List<LectureNote>,
    currentNoteKey: String?,
    onSelectNoteTitle: (String) -> Unit
) {
    val suggestions = remember(query, allNotes, currentNoteKey) {
        val needle = query.trim().lowercase(Locale.getDefault())
        allNotes.asSequence()
            .filter { it.naturalKey != currentNoteKey }
            .mapNotNull { note -> note.title?.trim()?.takeIf { it.isNotEmpty() } }
            .distinctBy { it.lowercase(Locale.getDefault()) }
            .filter { needle.isEmpty() || it.lowercase(Locale.getDefault()).contains(needle) }
            .take(8)
            .toList()
    }
    if (suggestions.isEmpty()) return

    val ext = LocalExtendedColors.current
    Surface(
        color = ext.surfaceElevated,
        border = BorderStroke(0.5.dp, ext.borderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wikilink_autocomplete_strip")
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            items(suggestions, key = { it }) { candidateTitle ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.borderSubtle),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectNoteTitle(candidateTitle) }
                        .desktopHandCursor()
                ) {
                    Text(
                        text = candidateTitle,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun InNoteFindBar(
    query: String,
    matchCount: Int,
    activeMatchIndex: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    showReplace: Boolean = false,
    onToggleReplace: (() -> Unit)? = null,
    replaceText: String = "",
    onReplaceTextChange: ((String) -> Unit)? = null,
    onReplaceCurrent: (() -> Unit)? = null,
    onReplaceAll: (() -> Unit)? = null,
    matchCase: Boolean = false,
    onToggleMatchCase: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Surface(
        color = ext.surfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ext.borderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .testTag("in_note_find_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = ext.textMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        .testTag("in_note_find_input"),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                text = "Find in note…",
                                fontSize = 14.sp,
                                color = ext.textMuted
                            )
                        }
                        inner()
                    }
                )
                if (query.isNotEmpty()) {
                    Text(
                        text = if (matchCount == 0) "0/0" else "${activeMatchIndex + 1}/$matchCount",
                        fontSize = 11.5.sp,
                        color = if (matchCount == 0) MaterialTheme.colorScheme.error else ext.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                if (onToggleMatchCase != null) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (matchCase) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onToggleMatchCase)
                            .desktopHandCursor()
                            .testTag("find_match_case_btn")
                    ) {
                        Text(
                            text = "Aa",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (matchCase) MaterialTheme.colorScheme.primary else ext.textMuted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                if (onToggleReplace != null) {
                    IconButton(
                        onClick = onToggleReplace,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                            .testTag("find_toggle_replace_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FindReplace,
                            contentDescription = "Toggle Replace",
                            tint = if (showReplace) MaterialTheme.colorScheme.primary else ext.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onPrevious,
                    enabled = matchCount > 0,
                    modifier = Modifier
                        .size(48.dp)
                        .desktopHandCursor()
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match", modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = onNext,
                    enabled = matchCount > 0,
                    modifier = Modifier
                        .size(48.dp)
                        .desktopHandCursor()
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match", modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .desktopHandCursor()
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close find", modifier = Modifier.size(18.dp))
                }
            }

            if (showReplace && onReplaceTextChange != null) {
                HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SwapHoriz,
                        contentDescription = null,
                        tint = ext.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    BasicTextField(
                        value = replaceText,
                        onValueChange = onReplaceTextChange,
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("in_note_replace_input"),
                        decorationBox = { inner ->
                            if (replaceText.isEmpty()) {
                                Text(
                                    text = "Replace with…",
                                    fontSize = 14.sp,
                                    color = ext.textMuted
                                )
                            }
                            inner()
                        }
                    )
                    TextButton(
                        onClick = { onReplaceCurrent?.invoke() },
                        enabled = matchCount > 0,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("find_replace_one_btn")
                    ) {
                        Text("Replace", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        onClick = { onReplaceAll?.invoke() },
                        enabled = matchCount > 0,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("find_replace_all_btn")
                    ) {
                        Text("All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun NoteDetailsBottomSheet(
    selectedCourse: String,
    selectedFolderLabel: String,
    showFolderPickerControl: Boolean,
    tag: String,
    attachedClassText: String,
    attachedLocation: String,
    lecturer: String,
    canScheduleClassAlert: Boolean,
    selectedAlarmMinutes: Int?,
    isCopyingAttachment: Boolean,
    attachmentName: String,
    attachmentPath: String?,
    hasLocalAttachmentFile: Boolean,
    incomingBacklinks: List<LectureNote>,
    onPickCourse: () -> Unit,
    onPickFolder: () -> Unit,
    onPickTag: () -> Unit,
    onPickClass: () -> Unit,
    onSelectAlarmMinutes: (Int?) -> Unit,
    onOpenCustomAlarmDialog: () -> Unit,
    onPickDocument: () -> Unit,
    onPickPhoto: () -> Unit,
    onOpenAttachment: () -> Unit,
    onRemoveAttachment: () -> Unit,
    attachments: List<NoteAttachment> = emptyList(),
    localAvailablePaths: Set<String>? = null,
    onOpenAttachmentItem: ((NoteAttachment) -> Unit)? = null,
    onRemoveAttachmentItem: ((NoteAttachment) -> Unit)? = null,
    readingStats: MarkdownUtils.NoteReadingStats? = null,
    onBacklinkClick: (LectureNote) -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenGuide: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    AdaptiveSheetOrDialog(
        onDismissRequest = onDismiss,
        sheetTestTag = "note_details_sheet",
        containerColor = MaterialTheme.colorScheme.surface,
        desktopMaxWidth = 540.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Note Details",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close details")
                }
            }

            if (readingStats != null) {
                NoteReadingStatsRow(stats = readingStats)
            }

            // Metadata rows
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ext.surfaceElevated,
                border = BorderStroke(1.dp, ext.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DetailsActionRow(
                        icon = Icons.Outlined.School,
                        label = "Course",
                        value = selectedCourse.ifBlank { "Select course" },
                        onClick = { onDismiss(); onPickCourse() }
                    )
                    if (showFolderPickerControl) {
                        HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                        DetailsActionRow(
                            icon = Icons.Outlined.Folder,
                            label = "Folder",
                            value = selectedFolderLabel,
                            onClick = { onDismiss(); onPickFolder() }
                        )
                    }
                    HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                    DetailsActionRow(
                        icon = Icons.AutoMirrored.Outlined.Label,
                        label = "Category",
                        value = tag,
                        onClick = { onDismiss(); onPickTag() }
                    )
                }
            }

            if (attachedClassText.isNotBlank()) {
                AttachedTimetableClassCard(
                    attachedClassText = attachedClassText,
                    attachedLocation = attachedLocation,
                    lecturer = lecturer,
                    onClick = { onDismiss(); onPickClass() }
                )
            }

            PreClassAlertReminderCard(
                canScheduleClassAlert = canScheduleClassAlert,
                selectedAlarmMinutes = selectedAlarmMinutes,
                onOpenClassPicker = { onDismiss(); onPickClass() },
                onSelectAlarmMinutes = onSelectAlarmMinutes,
                onOpenCustomDialog = { onDismiss(); onOpenCustomAlarmDialog() }
            )

            NoteAttachmentsSection(
                isCopyingAttachment = isCopyingAttachment,
                attachmentName = attachmentName,
                attachmentPath = attachmentPath,
                hasLocalFile = hasLocalAttachmentFile,
                attachments = attachments,
                localAvailablePaths = localAvailablePaths,
                onPickDocument = onPickDocument,
                onPickPhoto = onPickPhoto,
                onOpenAttachment = onOpenAttachment,
                onRemoveAttachment = onRemoveAttachment,
                onOpenAttachmentItem = onOpenAttachmentItem,
                onRemoveAttachmentItem = onRemoveAttachmentItem
            )

            // Quick writing helpers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onDismiss(); onOpenTemplates() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.DashboardCustomize, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Templates", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { onDismiss(); onOpenGuide() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Syntax", maxLines = 1)
                }
            }

            if (incomingBacklinks.isNotEmpty()) {
                HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                Text(
                    text = "LINKED FROM (${incomingBacklinks.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.textMuted,
                    letterSpacing = 0.6.sp
                )
                incomingBacklinks.forEach { source ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.surfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onDismiss()
                                onBacklinkClick(source)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Notes,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = source.title?.takeIf { it.isNotBlank() } ?: source.naturalKey,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val ext = LocalExtendedColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Text(label, fontSize = 13.5.sp, color = ext.textSecondary, modifier = Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = ext.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun NoteReadingStatsRow(
    stats: MarkdownUtils.NoteReadingStats,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ext.surfaceElevated,
        border = BorderStroke(1.dp, ext.borderSubtle),
        modifier = modifier.fillMaxWidth().testTag("note_reading_stats_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatBadge(value = "${stats.wordCount}", label = if (stats.wordCount == 1) "word" else "words")
            StatBadge(value = stats.readingTimeLabel, label = "read time")
            StatBadge(value = "${stats.headingCount}", label = if (stats.headingCount == 1) "heading" else "headings")
            if (stats.checklistTotal > 0) {
                StatBadge(value = "${stats.checklistCompleted}/${stats.checklistTotal}", label = "tasks")
            } else if (stats.equationCount > 0) {
                StatBadge(value = "${stats.equationCount}", label = if (stats.equationCount == 1) "equation" else "equations")
            } else {
                StatBadge(value = "${stats.charCount}", label = "chars")
            }
        }
    }
}

@Composable
private fun StatBadge(value: String, label: String) {
    val ext = LocalExtendedColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = ext.textMuted,
            maxLines = 1
        )
    }
}

@Composable
internal fun NoteOutlineAndLinksSheet(
    headings: List<MarkdownHeading>,
    outgoingLinks: List<String>,
    incomingBacklinks: List<LectureNote>,
    unlinkedMentions: List<LectureNote> = emptyList(),
    readingStats: MarkdownUtils.NoteReadingStats? = null,
    onHeadingClick: (MarkdownHeading) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onBacklinkClick: (LectureNote) -> Unit,
    onLinkMention: ((LectureNote) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    AdaptiveSheetOrDialog(
        onDismissRequest = onDismiss,
        sheetTestTag = "note_outline_sheet",
        containerColor = MaterialTheme.colorScheme.surface,
        desktopMaxWidth = 480.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Outline & Links", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close outline")
                }
            }

            if (readingStats != null) {
                NoteReadingStatsRow(stats = readingStats)
            }

            Text(
                text = "HEADINGS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ext.textMuted,
                letterSpacing = 0.6.sp
            )
            if (headings.isEmpty()) {
                Text(
                    text = "Add # headings in your note to jump between sections.",
                    fontSize = 13.sp,
                    color = ext.textSecondary
                )
            } else {
                headings.forEach { heading ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = androidx.compose.ui.graphics.Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onHeadingClick(heading)
                                onDismiss()
                            }
                            .desktopHandCursor()
                    ) {
                        Text(
                            text = heading.title,
                            fontSize = if (heading.level == 1) 14.5.sp else 13.5.sp,
                            fontWeight = if (heading.level == 1) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (heading.level == 1) MaterialTheme.colorScheme.onSurface else ext.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(
                                start = (8 + (heading.level - 1) * 14).dp,
                                end = 8.dp,
                                top = 11.dp,
                                bottom = 11.dp
                            )
                        )
                    }
                }
            }

            if (outgoingLinks.isNotEmpty()) {
                HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                Text(
                    text = "WIKI LINKS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.textMuted,
                    letterSpacing = 0.6.sp
                )
                outgoingLinks.forEach { link ->
                    Text(
                        text = "[[$link]]",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onDismiss()
                                onWikiLinkClick(link)
                            }
                            .padding(horizontal = 8.dp, vertical = 11.dp)
                    )
                }
            }

            if (incomingBacklinks.isNotEmpty()) {
                HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                Text(
                    text = "BACKLINKS (${incomingBacklinks.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.textMuted,
                    letterSpacing = 0.6.sp
                )
                incomingBacklinks.forEach { source ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onDismiss()
                                onBacklinkClick(source)
                            }
                            .padding(horizontal = 8.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.SubdirectoryArrowRight,
                            contentDescription = null,
                            tint = ext.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = source.title?.takeIf { it.isNotBlank() } ?: source.naturalKey,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (unlinkedMentions.isNotEmpty()) {
                HorizontalDivider(color = ext.borderSubtle.copy(alpha = 0.6f))
                Text(
                    text = "UNLINKED MENTIONS (${unlinkedMentions.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ext.textMuted,
                    letterSpacing = 0.6.sp
                )
                unlinkedMentions.forEach { source ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onDismiss()
                                onBacklinkClick(source)
                            }
                            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Link,
                            contentDescription = null,
                            tint = ext.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = source.title?.takeIf { it.isNotBlank() } ?: source.naturalKey,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (onLinkMention != null) {
                            TextButton(
                                onClick = { onLinkMention(source) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("link_unlinked_mention_btn")
                            ) {
                                Text("Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

object NoteExportHelper {

    private const val EXPORT_CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    private fun safeExportFileName(rawTitle: String, fallback: String): String {
        val cleaned = rawTitle
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.')
            .take(48)
        return cleaned.ifBlank { fallback }
    }

    private fun exportsDir(context: Context): File =
        File(context.cacheDir, "exports").apply {
            if (!exists()) {
                mkdirs()
            } else {
                val cutoff = System.currentTimeMillis() - EXPORT_CACHE_TTL_MS
                listFiles()?.forEach { file ->
                    if (file.isFile && file.lastModified() < cutoff) {
                        file.delete()
                    }
                }
            }
        }

    fun shareNoteAsMarkdown(
        context: Context,
        title: String,
        courseCode: String,
        content: String
    ): Result<Unit> = runCatching {
        val heading = title.ifBlank { "Lecture Note" }
        val fileBase = safeExportFileName(heading, "lecture_note")
        val outFile = File(exportsDir(context), "$fileBase.md")
        val body = buildString {
            if (!content.trimStart().startsWith("# ")) {
                append("# ").append(heading).append("\n")
                if (courseCode.isNotBlank()) {
                    append("**Course:** ").append(courseCode).append("\n")
                }
                append("\n")
            }
            append(content)
        }
        outFile.writeText(body, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_SUBJECT, heading)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Markdown Note"))
    }

    suspend fun exportAndShareNoteAsPdf(
        context: Context,
        title: String,
        courseCode: String,
        content: String
    ): Result<Unit> = try {
        val heading = title.ifBlank { "Lecture Note" }
        val pdfFile = withContext(Dispatchers.IO) {
            val fileBase = safeExportFileName(heading, "lecture_note")
            val outFile = File(exportsDir(context), "$fileBase.pdf")
            NotePdfExporter.renderToFile(
                context = context,
                title = heading,
                courseCode = courseCode,
                content = content,
                outFile = outFile
            )
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_SUBJECT, heading)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Note PDF"))
        Result.success(Unit)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
