package com.lectures.features.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.lectures.features.timetable.domain.ActivityCategory
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.RoomFloorBadge
import com.lectures.ui.components.desktopHandCursor
import com.lectures.ui.components.desktopHoverable
import com.lectures.ui.components.onEscapeKey
import com.lectures.ui.rememberLecturesWindow
import java.util.Locale

@Composable
internal fun calendarMilestoneColor(milestone: AcademicMilestone): Color {
    val ext = LocalExtendedColors.current
    return when {
        milestone.category == MilestoneCategory.HOLIDAY || milestone.isHoliday -> ext.dangerIcon
        milestone.category == MilestoneCategory.DEADLINE -> ext.warningIcon
        milestone.category == MilestoneCategory.CEREMONY -> ext.successIcon
        milestone.phase == AcademicPhase.EXAMINATIONS -> ext.dangerIcon
        milestone.phase == AcademicPhase.MID_SEM_TESTS -> ext.warningIcon
        milestone.phase == AcademicPhase.REVISION -> MaterialTheme.colorScheme.tertiary
        milestone.phase == AcademicPhase.ORIENTATION -> ext.successIcon
        milestone.category == MilestoneCategory.BREAK -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.tertiary
    }
}

/**
 * Compact Calendar-native agenda row shell:
 * Left time rail + category accent bar + concise title/subtitle.
 */
@Composable
private fun AgendaTimelineRowShell(
    timeLabel: String,
    endOrSubLabel: String?,
    accentColor: Color,
    isMuted: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalExtendedColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .desktopHoverable()
            .desktopHandCursor()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (isMuted) ext.surfaceCard.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ext.borderSubtle.copy(alpha = if (isMuted) 0.55f else 0.9f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left time rail
            Column(
                modifier = Modifier.width(56.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = timeLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isMuted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
                if (!endOrSubLabel.isNullOrBlank()) {
                    Text(
                        text = endOrSubLabel,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Vertical category stripe
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(99.dp))
                    .background(accentColor.copy(alpha = if (isMuted) 0.45f else 0.95f))
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content
            )

            if (trailing != null) {
                Spacer(modifier = Modifier.width(6.dp))
                trailing()
            }
        }
    }
}

@Composable
internal fun CalendarLectureAgendaRow(
    entry: TimetableEntry,
    isInstructionalDay: Boolean,
    hasNote: Boolean,
    hasAlarm: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    AgendaTimelineRowShell(
        timeLabel = entry.startTime,
        endOrSubLabel = entry.endTime,
        accentColor = accent,
        isMuted = !isInstructionalDay,
        modifier = modifier.testTag("calendar_agenda_lecture_${entry.naturalKey}"),
        onClick = onClick,
        trailing = {
            if (hasAlarm || hasNote) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasAlarm) {
                        Icon(
                            Icons.Outlined.NotificationsActive,
                            contentDescription = "Reminder active",
                            tint = accent,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (hasNote) {
                        Icon(
                            Icons.Outlined.StickyNote2,
                            contentDescription = "Has note",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = entry.courseCode.ifBlank { "Class" },
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                softWrap = false
            )
            val sessionType = entry.sessionType
            if (!sessionType.isNullOrBlank() && !sessionType.equals("THEORY", ignoreCase = true)) {
                Text(
                    text = sessionType.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (!isInstructionalDay) {
                Text(
                    text = "• Paused",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = entry.courseTitle.ifBlank { entry.courseCode },
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val meta = buildString {
            val room = entry.room
            val lecturer = entry.lecturer
            if (!room.isNullOrBlank()) append(room)
            if (!lecturer.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append(lecturer)
            }
        }
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CalendarActivityAgendaRow(
    event: CustomEvent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val category = ActivityCategory.fromName(event.category)
    AgendaTimelineRowShell(
        timeLabel = event.startTime,
        endOrSubLabel = event.endTime,
        accentColor = ext.successIcon,
        modifier = modifier.testTag("calendar_agenda_activity_${event.id}"),
        onClick = onClick,
        trailing = if (event.alarmMinutes != null) {
            {
                Icon(
                    Icons.Outlined.NotificationsActive,
                    contentDescription = "Reminder set",
                    tint = ext.successIcon,
                    modifier = Modifier.size(15.dp)
                )
            }
        } else null
    ) {
        Text(
            text = category.displayName,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = ext.successText,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = event.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val meta = buildString {
            if (event.location.isNotBlank()) append(event.location)
            if (event.notes.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(event.notes.lineSequence().firstOrNull().orEmpty())
            }
        }
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CalendarTaskAgendaRow(
    task: Assignment,
    selectedDateLabel: String,
    onToggleComplete: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val accent = when {
        task.completed -> ext.successIcon
        task.priority.equals("HIGH", ignoreCase = true) -> ext.dangerIcon
        else -> ext.dangerIcon.copy(alpha = 0.85f)
    }
    val dueTimePart = Regex("(\\d{1,2}:\\d{2}\\s*(?:AM|PM)?)", RegexOption.IGNORE_CASE)
        .find(task.dueDate)?.value?.trim()
    AgendaTimelineRowShell(
        timeLabel = dueTimePart ?: "Due",
        endOrSubLabel = if (dueTimePart != null) "Due" else selectedDateLabel,
        accentColor = accent,
        isMuted = task.completed,
        modifier = modifier.testTag("calendar_agenda_task_${task.id}"),
        onClick = onClick,
        trailing = {
            IconButton(
                onClick = onToggleComplete,
                modifier = Modifier.size(48.dp).desktopHandCursor()
            ) {
                Icon(
                    imageVector = if (task.completed) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = if (task.completed) "Mark incomplete" else "Mark complete",
                    tint = if (task.completed) ext.successIcon else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (task.courseCode.isNotBlank()) "Task · ${task.courseCode}" else "Deadline",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (task.completed) ext.successText else ext.dangerText,
                maxLines = 1,
                softWrap = false
            )
            if (task.priority.isNotBlank() && !task.completed) {
                Text(
                    text = "• ${task.priority.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }}",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Text(
            text = task.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (task.notes.isNotBlank()) {
            Text(
                text = task.notes.lineSequence().firstOrNull().orEmpty(),
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CalendarMilestoneAgendaRow(
    milestone: AcademicMilestone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val accent = calendarMilestoneColor(milestone)
    val isSingleDay = milestone.startYmd == milestone.endYmd
    AgendaTimelineRowShell(
        timeLabel = if (isSingleDay) "All day" else "Period",
        endOrSubLabel = milestone.displayBadgeLabel,
        accentColor = accent,
        modifier = modifier.testTag("calendar_agenda_milestone_${milestone.id}"),
        onClick = onClick,
        trailing = if (milestone.status != MilestoneStatus.CONFIRMED) {
            {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = ext.warningBg
                ) {
                    Text(
                        text = milestone.status.badgeLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = ext.warningText,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        } else null
    ) {
        Text(
            text = "University · ${milestone.displayBadgeLabel}",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = milestone.title,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = milestone.dateDisplay,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Calendar-native detail dialog for a scheduled class on a specific date.
 * Keeps Calendar lighter than Timetable while offering quick navigation to Timetable.
 */
@Composable
internal fun CalendarLectureQuickDetailDialog(
    entry: TimetableEntry,
    selectedDateLabel: String,
    isInstructionalDay: Boolean,
    phaseName: String,
    note: LectureNote?,
    onOpenInTimetable: () -> Unit,
    onEditFullDetails: () -> Unit,
    onDismiss: () -> Unit
) {
    val windowInfo = rememberLecturesWindow()
    val useWideDialogs = windowInfo.preferDesktopDialogs
    val ext = LocalExtendedColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = !useWideDialogs),
        modifier = Modifier
            .then(if (useWideDialogs) Modifier.widthIn(min = 360.dp, max = 480.dp) else Modifier)
            .onEscapeKey(onDismiss),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = entry.courseCode.ifBlank { "CLASS" },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = selectedDateLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = entry.courseTitle.ifBlank { entry.courseCode },
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isInstructionalDay) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.warningBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Paused on this date — $phaseName.",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ext.warningText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                DetailMetaLine(Icons.Outlined.Schedule, "${entry.dayOfWeek} · ${entry.startTime} – ${entry.endTime}")
                val roomName = entry.room
                if (!roomName.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(roomName, style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.width(6.dp))
                        RoomFloorBadge(roomName = roomName, compact = true)
                    }
                }
                val lecturerName = entry.lecturer
                if (!lecturerName.isNullOrBlank()) {
                    DetailMetaLine(Icons.Outlined.Person, lecturerName)
                }
                if (note?.alarmMinutes != null) {
                    DetailMetaLine(Icons.Outlined.NotificationsActive, "Reminder set ${note.alarmMinutes}m before class")
                }
                if (note != null && note.content.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = note.content.trim(),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenInTimetable()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Timetable")
                }
                TextButton(
                    onClick = onEditFullDetails,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                ) {
                    Text("Note / Alert", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
internal fun CalendarTaskQuickDetailDialog(
    task: Assignment,
    selectedDateLabel: String,
    onToggleComplete: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val windowInfo = rememberLecturesWindow()
    val useWideDialogs = windowInfo.preferDesktopDialogs
    val ext = LocalExtendedColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = !useWideDialogs),
        modifier = Modifier
            .then(if (useWideDialogs) Modifier.widthIn(min = 360.dp, max = 480.dp) else Modifier)
            .onEscapeKey(onDismiss),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (task.courseCode.isNotBlank()) "Deadline · ${task.courseCode}" else "Deadline",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (task.completed) ext.successText else ext.dangerIcon
                )
                Text(
                    text = task.title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailMetaLine(Icons.Outlined.Event, "Due date: $selectedDateLabel")
                if (task.priority.isNotBlank()) {
                    DetailMetaLine(Icons.Outlined.Flag, "Priority: ${task.priority.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }}")
                }
                if (task.reminderMinutes != null) {
                    DetailMetaLine(Icons.Outlined.NotificationsActive, "Reminder: ${task.reminderMinutes}m before due")
                }
                if (task.notes.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = task.notes,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        onToggleComplete()
                        onDismiss()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                ) {
                    Text(if (task.completed) "Reopen" else "Complete", fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onEdit()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
                ) {
                    Text("Edit")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onDelete()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
            ) {
                Text("Delete")
            }
        }
    )
}

@Composable
internal fun CalendarMilestoneDetailDialog(
    milestone: AcademicMilestone,
    onDismiss: () -> Unit
) {
    val windowInfo = rememberLecturesWindow()
    val useWideDialogs = windowInfo.preferDesktopDialogs
    val ext = LocalExtendedColors.current
    val accent = calendarMilestoneColor(milestone)
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = !useWideDialogs),
        modifier = Modifier
            .then(if (useWideDialogs) Modifier.widthIn(min = 360.dp, max = 480.dp) else Modifier)
            .onEscapeKey(onDismiss),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = milestone.displayBadgeLabel.uppercase(Locale.ROOT),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    if (milestone.status != MilestoneStatus.CONFIRMED) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = ext.warningBg
                        ) {
                            Text(
                                text = milestone.status.badgeLabel,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = ext.warningText,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Text(
                    text = milestone.title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailMetaLine(Icons.Outlined.Event, milestone.dateDisplay)
                Text(
                    text = milestone.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!milestone.sourceRef.isNullOrBlank()) {
                    DetailMetaLine(Icons.Outlined.Verified, "Source: ${milestone.sourceRef}")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).desktopHandCursor()
            ) {
                Text("Close", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun DetailMetaLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun CalendarLegendRowItem(
    color: Color,
    label: String,
    isActive: Boolean = false,
    isSquare: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(99.dp),
        color = if (isActive) color.copy(alpha = 0.14f) else Color.Transparent,
        border = if (isActive) BorderStroke(1.dp, color.copy(alpha = 0.45f)) else null,
        modifier = if (onClick != null) {
            Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(99.dp))
                .desktopHandCursor()
                .clickable(onClick = onClick)
        } else Modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (onClick != null) 8.dp else 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(color, if (isSquare) RoundedCornerShape(2.dp) else CircleShape)
            )
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = if (isActive) color else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
