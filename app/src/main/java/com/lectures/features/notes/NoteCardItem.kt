package com.lectures.features.notes

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

    val categoryTag = note.tag ?: "Lecture"

    val scheduleMeta = remember(note.naturalKey, note.attachedClass) {
        val classText = note.attachedClass.orEmpty()
        val combined = "${note.naturalKey}|$classText"
        val dayMatch = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
            .firstOrNull { combined.contains(it, ignoreCase = true) }
        when {
            dayMatch != null -> true to dayMatch
            classText.isNotBlank() -> true to "Attached Class"
            else -> false to "Course Note"
        }
    }
    val hasScheduleIcon = scheduleMeta.first
    val scheduleLabel = scheduleMeta.second
    val context = LocalContext.current
    val hasLocalAttachment = remember(note.attachmentPath, context) {
        !note.attachmentPath.isNullOrBlank() && AttachmentStore.resolveFile(context, note.attachmentPath) != null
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
            .clip(RoundedCornerShape(16.dp))
            .desktopHandCursor()
            .combinedClickable(
                onClick = onOpen,
                onDoubleClick = if (enableDoubleClickEdit) onEdit else null
            )
            .testTag("note_card_${note.naturalKey}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerBg),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = borderColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 3.dp else 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .desktopHoverable(enabled = !isSelected)
                .padding(16.dp)
        ) {
            // Tag Row with Pins and Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    val tagBg = when (categoryTag) {
                        "Lab Prep" -> if (isDark) Color(0xFF312E81) else Color(0xFFEEF2FF)
                        "Study Guide" -> if (isDark) Color(0xFF1E3A8A) else Color(0xFFEFF6FF)
                        "Revision", "Exam Prep" -> if (isDark) Color(0xFF064E3B) else Color(0xFFECFDF5)
                        "Assignment" -> if (isDark) Color(0xFF581C87) else Color(0xFFF3E8FF)
                        else -> ext.surfaceElevated
                    }
                    val tagText = when (categoryTag) {
                        "Lab Prep" -> if (isDark) Color(0xFFA5B4FC) else Color(0xFF4338CA)
                        "Study Guide" -> if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
                        "Revision", "Exam Prep" -> if (isDark) Color(0xFF6EE7B7) else Color(0xFF047857)
                        "Assignment" -> if (isDark) Color(0xFFD8B4FE) else Color(0xFF7E22CE)
                        else -> ext.textSecondary
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(tagBg)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            categoryTag,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = tagText,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(8.dp))
                            .background(ext.surfaceElevated)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(
                                imageVector = if (hasScheduleIcon) Icons.Outlined.CalendarToday else Icons.Outlined.Description,
                                contentDescription = null,
                                tint = ext.textSecondary,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                scheduleLabel,
                                fontSize = 11.sp,
                                color = ext.textSecondary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!folderPathLabel.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = if (isDark) 0.16f else 0.08f))
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = folderPathLabel,
                                    fontSize = 10.5.sp,
                                    color = accent,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier
                            .size(48.dp)
                            .desktopHandCursor()
                    ) {
                        Icon(
                            if (note.isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (note.isPinned) "Unpin Note" else "Pin Note",
                            tint = if (note.isPinned) accent else ext.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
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
                                        Icon(Icons.Outlined.DriveFileMove, contentDescription = null)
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
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Note Title
            Text(
                text = note.title ?: "Academic Note: $courseCode",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = ext.textPrimary,
                lineHeight = 22.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Note Content Preview (2 lines, stripped of raw markdown symbols)
            val cleanPreview = remember(note.content) {
                MarkdownUtils.stripMarkdown(note.content).ifBlank { "Tap to add lecture notes, checklist items, or study formulas..." }
            }
            Text(
                text = cleanPreview,
                fontSize = 13.sp,
                color = ext.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp
            )

            val checklistProgress = remember(note.content) {
                MarkdownUtils.countChecklistProgress(note.content)
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Bottom Bar: Reminder Pill / Checklist Progress & Timestamp/Attachment
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    val accentColor = MaterialTheme.colorScheme.primary
                    if (note.alarmMinutes != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accentColor.copy(alpha = if (isDark) 0.22f else 0.1f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "${note.alarmMinutes}m alert",
                                    fontSize = 11.sp,
                                    color = accentColor,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (checklistProgress != null) {
                        val (done, total) = checklistProgress
                        val isComplete = done == total
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isComplete) ext.successBg
                                    else accentColor.copy(alpha = if (isDark) 0.22f else 0.1f)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (isComplete) Icons.Default.CheckCircle else Icons.Default.Checklist,
                                    contentDescription = null,
                                    tint = if (isComplete) ext.successIcon else accentColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "$done/$total tasks",
                                    fontSize = 11.sp,
                                    color = if (isComplete) ext.successText else accentColor,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!note.attachmentName.isNullOrBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.AttachFile,
                                contentDescription = null,
                                tint = if (hasLocalAttachment) ext.textSecondary else ext.textMuted,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                when {
                                    hasLocalAttachment -> "1 File"
                                    note.attachmentPath != null -> "Other device"
                                    else -> "Name only"
                                },
                                fontSize = 11.sp,
                                color = ext.textMuted,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    val clockPulse = rememberLifecycleGatedClockPulse()
                    val relativeTime = remember(note.updatedAt, clockPulse) {
                        val diff = System.currentTimeMillis() - note.updatedAt
                        when {
                            diff < 0 -> "Just now"
                            diff < 60_000L -> "Just now"
                            diff < 3600_000L -> "${(diff / 60_000L).coerceAtLeast(1)}m ago"
                            diff < 86400_000L -> "${diff / 3600_000L}h ago"
                            diff < 172800_000L -> "Yesterday"
                            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(note.updatedAt))
                        }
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
