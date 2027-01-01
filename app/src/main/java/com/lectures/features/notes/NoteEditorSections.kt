package com.lectures.features.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Today
import com.lectures.features.timetable.domain.NoteAttachment
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.ui.components.RoomFloorBadge
import com.lectures.ui.components.ExactAlarmPermissionNotice
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable

@Composable
internal fun MarkdownFormattingToolbar(
    isDark: Boolean,
    applyMarkdown: (prefix: String, suffix: String, placeholder: String) -> Unit,
    insertLinePrefix: (prefix: String) -> Unit,
    insertSnippet: (snippet: String) -> Unit,
    insertDateStamp: () -> Unit,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: (() -> Unit)? = null,
    onRedo: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val tonalPillBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val subtleAccent = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.45f else 0.55f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onUndo != null && onRedo != null) {
                IconButton(
                    onClick = onUndo,
                    enabled = canUndo,
                    modifier = Modifier.size(48.dp).desktopHandCursor(canUndo)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Undo,
                        contentDescription = "Undo",
                        tint = if (canUndo) onSurface else onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = canRedo,
                    modifier = Modifier.size(48.dp).desktopHandCursor(canRedo)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Redo,
                        contentDescription = "Redo",
                        tint = if (canRedo) onSurface else onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                VerticalDivider(
                    modifier = Modifier.height(22.dp).padding(horizontal = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            }

            ToolbarTextChip(label = "B", contentDesc = "Bold", fontWeight = FontWeight.Black, color = onSurface) {
                applyMarkdown("**", "**", "Bold text")
            }
            ToolbarTextChip(label = "I", contentDesc = "Italic", fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold, color = onSurface) {
                applyMarkdown("*", "*", "Italic text")
            }
            ToolbarTextChip(
                label = "S",
                contentDesc = "Strikethrough",
                fontWeight = FontWeight.SemiBold,
                textDecoration = TextDecoration.LineThrough,
                color = onSurfaceVariant
            ) {
                applyMarkdown("~~", "~~", "strikethrough")
            }
            ToolbarTextChip(
                label = "==",
                contentDesc = "Highlight text",
                fontSize = 12,
                fontWeight = FontWeight.Bold,
                color = subtleAccent,
                background = tonalPillBg
            ) {
                applyMarkdown("==", "==", "highlighted term")
            }

            ToolbarTextChip(label = "H1", contentDesc = "Heading 1", fontSize = 13, fontWeight = FontWeight.Bold, color = subtleAccent) {
                insertLinePrefix("# ")
            }
            ToolbarTextChip(label = "H2", contentDesc = "Heading 2", fontSize = 13, fontWeight = FontWeight.Bold, color = onSurface) {
                insertLinePrefix("## ")
            }

            IconButton(
                onClick = { insertLinePrefix("- [ ] ") },
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(
                    Icons.Default.Checklist,
                    contentDescription = "Checklist item",
                    tint = subtleAccent,
                    modifier = Modifier.size(19.dp)
                )
            }

            ToolbarTextChip(
                label = "Callout",
                contentDesc = "Insert callout",
                fontSize = 11,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
                background = tonalPillBg
            ) {
                insertSnippet("> [!NOTE] Key Takeaway\n> Core concept explained here\n")
            }

            ToolbarTextChip(
                label = "Table",
                contentDesc = "Insert Markdown table",
                fontSize = 11,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
                background = tonalPillBg
            ) {
                insertSnippet("\n| Topic | Key Concept | Status |\n| :--- | :--- | :---: |\n| Point 1 | Definition | Ready |\n| Point 2 | Example | Review |\n")
            }

            ToolbarTextChip(
                label = "Math",
                contentDesc = "Insert equation",
                fontSize = 11,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.SemiBold,
                color = subtleAccent,
                background = tonalPillBg
            ) {
                applyMarkdown("$$", "$$", "E = mc^2")
            }

            ToolbarTextChip(
                label = "[[Link]]",
                contentDesc = "Insert wiki link",
                fontSize = 11,
                fontWeight = FontWeight.SemiBold,
                color = subtleAccent
            ) {
                applyMarkdown("[[", "]]", "Course Note")
            }

            IconButton(
                onClick = { insertLinePrefix("- ") },
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = "Bullet List", tint = onSurface, modifier = Modifier.size(19.dp))
            }

            IconButton(
                onClick = { insertLinePrefix("1. ") },
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(Icons.Default.FormatListNumbered, contentDescription = "Numbered List", tint = onSurface, modifier = Modifier.size(19.dp))
            }

            IconButton(
                onClick = { insertLinePrefix("> ") },
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(Icons.Default.FormatQuote, contentDescription = "Quote", tint = onSurfaceVariant, modifier = Modifier.size(19.dp))
            }

            IconButton(
                onClick = { applyMarkdown("`", "`", "code") },
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(Icons.Default.Code, contentDescription = "Inline Code", tint = onSurfaceVariant, modifier = Modifier.size(18.dp))
            }

            IconButton(
                onClick = { insertSnippet("```kotlin\n// code here\n```\n") },
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(Icons.Default.DataObject, contentDescription = "Code Block", tint = onSurfaceVariant, modifier = Modifier.size(18.dp))
            }

            IconButton(
                onClick = { insertSnippet("\n---\n") },
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(Icons.Default.HorizontalRule, contentDescription = "Divider", tint = onSurfaceVariant, modifier = Modifier.size(18.dp))
            }

            IconButton(
                onClick = insertDateStamp,
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(Icons.Outlined.Today, contentDescription = "Insert Date Stamp", tint = subtleAccent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ToolbarTextChip(
    label: String,
    contentDesc: String,
    color: Color,
    fontSize: Int = 14,
    fontWeight: FontWeight = FontWeight.Bold,
    fontStyle: FontStyle = FontStyle.Normal,
    textDecoration: TextDecoration = TextDecoration.None,
    background: Color = Color.Transparent,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .desktopHandCursor()
            .desktopHoverable()
            .semantics { contentDescription = contentDesc }
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(background)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = fontSize.sp,
                fontWeight = fontWeight,
                fontStyle = fontStyle,
                textDecoration = textDecoration,
                color = color,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
internal fun AttachedTimetableClassCard(
    attachedClassText: String,
    attachedLocation: String,
    lecturer: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .desktopHandCursor()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .desktopHoverable()
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp, top = 14.dp, end = 16.dp, bottom = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "ATTACHED TIMETABLE CLASS",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (attachedLocation.isNotBlank()) {
                        val roomClean = attachedLocation.removePrefix("📍").trim()
                        if (roomClean.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    roomClean,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                RoomFloorBadge(roomName = roomClean, compact = true)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = attachedClassText.substringBefore(" · "),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val detailLine = buildString {
                    val schedulePart = attachedClassText.substringAfter(" · ", "")
                    append(schedulePart)
                    if (lecturer.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(lecturer)
                    }
                }
                if (detailLine.isNotBlank()) {
                    Text(
                        text = detailLine,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreClassAlertReminderCard(
    canScheduleClassAlert: Boolean,
    selectedAlarmMinutes: Int?,
    onOpenClassPicker: () -> Unit,
    onSelectAlarmMinutes: (Int?) -> Unit,
    onOpenCustomDialog: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "PRE-CLASS ALERT",
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        when {
                            !canScheduleClassAlert -> "Needs Class"
                            selectedAlarmMinutes != null -> "${selectedAlarmMinutes}m Alert"
                            else -> "Off"
                        },
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (!canScheduleClassAlert) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .desktopHoverable()
                        .clickable(onClick = onOpenClassPicker)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Attach a timetable class to arm pre-class alerts.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Attach",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                val reminderOptions = listOf(
                    "None" to null,
                    "15m" to 15,
                    "30m" to 30,
                    "1h" to 60,
                    (if (selectedAlarmMinutes != null && selectedAlarmMinutes !in listOf(15, 30, 60)) "${selectedAlarmMinutes}m" else "Custom") to selectedAlarmMinutes
                )
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val useSingleRow = maxWidth >= 300.dp
                    val chipContent: @Composable (Int, String, Int?, Modifier) -> Unit = { idx, label, minutes, chipModifier ->
                        val isSelected = (idx == 4 && selectedAlarmMinutes != null && selectedAlarmMinutes !in listOf(15, 30, 60)) ||
                            (idx < 4 && selectedAlarmMinutes == minutes)
                        Box(
                            modifier = chipModifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                )
                                .desktopHoverable(enabled = !isSelected)
                                .desktopHandCursor()
                                .clickable {
                                    if (idx == 4) {
                                        onOpenCustomDialog()
                                    } else {
                                        onSelectAlarmMinutes(minutes)
                                    }
                                }
                                .padding(horizontal = if (useSingleRow) 6.dp else 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = if (useSingleRow) 11.5.sp else 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (useSingleRow) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            reminderOptions.forEachIndexed { idx, (label, minutes) ->
                                chipContent(idx, label, minutes, Modifier.weight(1f))
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                reminderOptions.take(3).forEachIndexed { idx, (label, minutes) ->
                                    chipContent(idx, label, minutes, Modifier.weight(1f))
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                reminderOptions.drop(3).forEachIndexed { offset, (label, minutes) ->
                                    chipContent(3 + offset, label, minutes, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                if (selectedAlarmMinutes != null && selectedAlarmMinutes > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    ExactAlarmPermissionNotice(visible = true)
                }
            }
        }
    }
}

@Composable
internal fun NoteAttachmentsSection(
    isCopyingAttachment: Boolean,
    attachmentName: String,
    attachmentPath: String?,
    hasLocalFile: Boolean = attachmentPath != null,
    attachments: List<NoteAttachment> = emptyList(),
    localAvailablePaths: Set<String>? = null,
    onPickDocument: () -> Unit,
    onPickPhoto: () -> Unit,
    onOpenAttachment: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onOpenAttachmentItem: ((NoteAttachment) -> Unit)? = null,
    onRemoveAttachmentItem: ((NoteAttachment) -> Unit)? = null
) {
    val displayItems: List<NoteAttachment> = if (attachments.isNotEmpty()) {
        attachments
    } else if (attachmentName.isNotBlank()) {
        listOf(
            NoteAttachment(
                id = "__legacy__",
                noteKey = "",
                displayName = attachmentName,
                relativePath = attachmentPath.orEmpty()
            )
        )
    } else {
        emptyList()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "ATTACHMENTS & SLIDES",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            letterSpacing = 0.5.sp
        )
        Text(
            when {
                isCopyingAttachment -> "Saving file..."
                displayItems.size == 1 -> "1 file attached"
                displayItems.size > 1 -> "${displayItems.size} files attached"
                else -> "None"
            },
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium
        )
    }

    if (isCopyingAttachment) {
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Card(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .desktopHandCursor(!isCopyingAttachment)
                .clickable(enabled = !isCopyingAttachment, onClick = onPickDocument),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .desktopHoverable(enabled = !isCopyingAttachment)
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("Slide / Doc", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }

        Card(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .desktopHandCursor(!isCopyingAttachment)
                .clickable(enabled = !isCopyingAttachment, onClick = onPickPhoto),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .desktopHoverable(enabled = !isCopyingAttachment)
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("Whiteboard", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    if (displayItems.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            displayItems.forEach { item ->
                val isLegacyPlaceholder = item.id == "__legacy__"
                val itemHasLocal = when {
                    isLegacyPlaceholder -> hasLocalFile
                    localAvailablePaths != null -> item.relativePath in localAvailablePaths
                    else -> item.relativePath.isNotBlank()
                }
                val sizeLabel = formatAttachmentSize(item.sizeBytes)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .desktopHoverable(enabled = itemHasLocal)
                                .clickable(enabled = itemHasLocal) {
                                    if (!isLegacyPlaceholder && onOpenAttachmentItem != null) {
                                        onOpenAttachmentItem(item)
                                    } else {
                                        onOpenAttachment()
                                    }
                                }
                                .padding(horizontal = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (item.isImage) MaterialTheme.colorScheme.tertiaryContainer
                                        else MaterialTheme.colorScheme.primaryContainer
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (item.isImage) Icons.Outlined.Image else Icons.Default.Description,
                                    contentDescription = null,
                                    tint = if (item.isImage) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = item.displayName,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = when {
                                    itemHasLocal && sizeLabel.isNotBlank() ->
                                        if (item.isImage) "$sizeLabel · Tap to zoom" else "$sizeLabel · Tap to open"
                                    itemHasLocal ->
                                        if (item.isImage) "Tap to zoom" else "Tap to open"
                                    item.relativePath.isNotBlank() -> "Stored on another device"
                                    else -> "Name only — file not stored"
                                }
                                Text(
                                    text = subtitle,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                if (!isLegacyPlaceholder && onRemoveAttachmentItem != null) {
                                    onRemoveAttachmentItem(item)
                                } else {
                                    onRemoveAttachment()
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor()
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove ${item.displayName}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

