package com.lectures.features.notes

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.core.storage.AttachmentStore
import com.lectures.core.util.rememberLifecycleGatedClockPulse
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.MotionSpec
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.rememberPrefersReducedMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteCardItem(
    note: LectureNote,
    courseCode: String,
    isDark: Boolean = false,
    isSelected: Boolean = false,
    enableDoubleClickEdit: Boolean = false,
    folderPathLabel: String? = null,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onEdit: () -> Unit = onOpen,
    onTogglePin: () -> Unit,
    onMoveToFolder: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val ext = LocalExtendedColors.current
    val reducedMotion = rememberPrefersReducedMotion()
    val accent = MaterialTheme.colorScheme.primary
    val context = LocalContext.current

    val categoryTag = note.tag?.takeIf { it.isNotBlank() } ?: "Lecture"
    val hasLocalAttachment = remember(note.attachmentPath, context) {
        !note.attachmentPath.isNullOrBlank() && AttachmentStore.resolveFile(context, note.attachmentPath) != null
    }
    val cleanPreview = remember(note.content) {
        MarkdownUtils.stripMarkdown(note.content).ifBlank {
            "Empty note — tap to start writing"
        }
    }
    val checklistProgress = remember(note.content) {
        MarkdownUtils.countChecklistProgress(note.content)
    }
    val clockPulse = rememberLifecycleGatedClockPulse()
    val relativeTime = remember(note.updatedAt, clockPulse) {
        val diff = System.currentTimeMillis() - note.updatedAt
        when {
            diff < 60_000L -> "Just now"
            diff < 3600_000L -> "${(diff / 60_000L).coerceAtLeast(1)}m ago"
            diff < 86400_000L -> "${diff / 3600_000L}h ago"
            diff < 172800_000L -> "Yesterday"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(note.updatedAt))
        }
    }

    val tagDotColor = when (categoryTag) {
        "Lab Prep" -> MaterialTheme.colorScheme.primary
        "Study Guide" -> ext.infoText
        "Revision", "Exam Prep" -> ext.successText
        "Assignment" -> MaterialTheme.colorScheme.tertiary
        else -> ext.textMuted
    }

    val containerBg by animateColorAsState(
        targetValue = when {
            isSelected -> if (isDark) accent.copy(alpha = 0.14f) else accent.copy(alpha = 0.06f)
            else -> ext.surfaceCard
        },
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "note_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) accent else ext.borderSubtle,
        animationSpec = MotionSpec.stateTween(MotionSpec.STATE_COLOR_MS, reducedMotion),
        label = "note_card_border"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .desktopHandCursor()
            .combinedClickable(
                onClick = onOpen,
                onDoubleClick = if (enableDoubleClickEdit) onEdit else null
            )
            .testTag("note_card_${note.naturalKey}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerBg),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = borderColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 2.dp else 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .desktopHoverable(enabled = !isSelected)
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 12.dp)
        ) {
            // Row 1: Title + subtle pin & overflow menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = note.title?.takeIf { it.isNotBlank() } ?: "Note: $courseCode",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ext.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 21.sp,
                    modifier = Modifier.weight(1f)
                )

                if (note.isPinned) {
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Default.PushPin,
                            contentDescription = "Unpin Note",
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Options",
                            tint = ext.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit Note") },
                            onClick = {
                                showMenu = false
                                onEdit()
                            },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            modifier = Modifier.desktopHandCursor()
                        )
                        DropdownMenuItem(
                            text = { Text(if (note.isPinned) "Unpin Note" else "Pin Note") },
                            onClick = {
                                showMenu = false
                                onTogglePin()
                            },
                            leadingIcon = {
                                Icon(
                                    if (note.isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier.desktopHandCursor()
                        )
                        if (onMoveToFolder != null) {
                            DropdownMenuItem(
                                text = { Text("Move to Folder…") },
                                onClick = {
                                    showMenu = false
                                    onMoveToFolder()
                                },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null)
                                },
                                modifier = Modifier.desktopHandCursor()
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete Note", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                showMenu = false
                                onDelete()
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            modifier = Modifier.desktopHandCursor()
                        )
                    }
                }
            }

            // Row 2: Clean 2-line preview
            Text(
                text = cleanPreview,
                fontSize = 13.sp,
                color = if (note.content.isBlank()) ext.textMuted else ext.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp,
                modifier = Modifier.padding(end = 10.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Row 3: Quiet single-line metadata footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(tagDotColor)
                        )
                        val metaLabel = buildString {
                            if (courseCode.isNotBlank()) {
                                append(courseCode)
                            } else {
                                append(categoryTag)
                            }
                            if (!folderPathLabel.isNullOrBlank()) {
                                append(" · ")
                                append(folderPathLabel)
                            } else if (courseCode.isNotBlank() && categoryTag != "Lecture") {
                                append(" · ")
                                append(categoryTag)
                            }
                        }
                        if (!folderPathLabel.isNullOrBlank()) {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = ext.textMuted,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = metaLabel,
                            fontSize = 11.5.sp,
                            color = ext.textSecondary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (checklistProgress != null) {
                        val (done, total) = checklistProgress
                        val isComplete = done == total
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                if (isComplete) Icons.Default.CheckCircle else Icons.Default.Checklist,
                                contentDescription = null,
                                tint = if (isComplete) ext.successIcon else accent,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "$done/$total",
                                fontSize = 11.sp,
                                color = if (isComplete) ext.successText else ext.textSecondary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (note.alarmMinutes != null) {
                        Icon(
                            Icons.Default.NotificationsActive,
                            contentDescription = "${note.alarmMinutes} minute alert",
                            tint = accent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    if (!note.attachmentName.isNullOrBlank()) {
                        Icon(
                            Icons.Default.AttachFile,
                            contentDescription = if (hasLocalAttachment) "Has attached file" else "Attachment reference",
                            tint = if (hasLocalAttachment) ext.textSecondary else ext.textMuted,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = relativeTime,
                        fontSize = 11.sp,
                        color = ext.textMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
