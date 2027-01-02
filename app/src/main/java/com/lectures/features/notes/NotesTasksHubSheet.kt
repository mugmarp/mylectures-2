package com.lectures.features.notes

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor

internal data class NoteTaskItem(
    val note: LectureNote,
    val lineIndex: Int,
    val text: String,
    val isChecked: Boolean,
    val courseCode: String
)

private enum class TaskHubFilter(val label: String) {
    OPEN("Open"),
    DONE("Done"),
    ALL("All")
}

private val REGEX_TASK_LINE = Regex("^\\s*(?:[-*+]\\s+)?\\[([ xX])\\]\\s*(.+)$")

internal fun extractAllNoteTasks(notes: List<LectureNote>): List<NoteTaskItem> {
    val result = mutableListOf<NoteTaskItem>()
    notes.forEach { note ->
        val courseCode = note.naturalKey.split("|").firstOrNull()?.trim().orEmpty().ifBlank { "GEN" }
        var inFence = false
        note.content.lineSequence().forEachIndexed { lineIdx, line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence
                return@forEachIndexed
            }
            if (inFence) return@forEachIndexed
            val match = REGEX_TASK_LINE.matchEntire(line) ?: return@forEachIndexed
            val checked = match.groupValues[1].equals("x", ignoreCase = true)
            val label = match.groupValues[2].trim()
            if (label.isNotEmpty()) {
                result.add(
                    NoteTaskItem(
                        note = note,
                        lineIndex = lineIdx,
                        text = label,
                        isChecked = checked,
                        courseCode = courseCode
                    )
                )
            }
        }
    }
    return result
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotesTasksHubSheet(
    notes: List<LectureNote>,
    onToggleTask: (LectureNote, Int) -> Unit,
    onOpenNote: (LectureNote) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filter by remember { mutableStateOf(TaskHubFilter.OPEN) }

    val allTasks = remember(notes) { extractAllNoteTasks(notes) }
    val doneCount = remember(allTasks) { allTasks.count { it.isChecked } }
    val openCount = allTasks.size - doneCount
    val visibleTasks = remember(allTasks, filter) {
        when (filter) {
            TaskHubFilter.OPEN -> allTasks.filter { !it.isChecked }
            TaskHubFilter.DONE -> allTasks.filter { it.isChecked }
            TaskHubFilter.ALL -> allTasks
        }
    }
    val completionRatio = if (allTasks.isEmpty()) 0f else doneCount.toFloat() / allTasks.size.toFloat()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ext.surfaceCard,
        modifier = Modifier.testTag("notes_tasks_hub_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TaskAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Action Items",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = ext.textPrimary
                        )
                        Text(
                            text = "$openCount open · $doneCount done across ${notes.size} notes",
                            fontSize = 12.sp,
                            color = ext.textMuted
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp).desktopHandCursor()
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Tasks", tint = ext.textSecondary)
                }
            }

            if (allTasks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { completionRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = ext.borderSubtle
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TaskHubFilter.entries.forEach { option ->
                    val count = when (option) {
                        TaskHubFilter.OPEN -> openCount
                        TaskHubFilter.DONE -> doneCount
                        TaskHubFilter.ALL -> allTasks.size
                    }
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text("${option.label} ($count)", fontSize = 12.sp) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("tasks_filter_${option.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = ext.borderSubtle)
            Spacer(modifier = Modifier.height(8.dp))

            if (visibleTasks.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TaskAlt,
                        contentDescription = null,
                        tint = ext.textMuted,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = when {
                            allTasks.isEmpty() -> "No checklist items yet"
                            filter == TaskHubFilter.OPEN -> "All caught up!"
                            filter == TaskHubFilter.DONE -> "No completed items yet"
                            else -> "No tasks found"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ext.textPrimary
                    )
                    Text(
                        text = "Add `- [ ] task` lines in any note to track assignments and revision goals here.",
                        fontSize = 12.5.sp,
                        color = ext.textMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(
                        items = visibleTasks,
                        key = { "${it.note.naturalKey}:${it.lineIndex}" }
                    ) { task ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.surfaceElevated,
                            border = BorderStroke(0.8.dp, ext.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onDismiss()
                                    onOpenNote(task.note)
                                }
                                .desktopHandCursor()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onToggleTask(task.note, task.lineIndex) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .desktopHandCursor()
                                        .testTag("task_toggle_${task.note.naturalKey.hashCode()}_${task.lineIndex}")
                                ) {
                                    Icon(
                                        imageVector = if (task.isChecked) {
                                            Icons.Outlined.CheckBox
                                        } else {
                                            Icons.Outlined.CheckBoxOutlineBlank
                                        },
                                        contentDescription = if (task.isChecked) "Mark incomplete" else "Mark complete",
                                        tint = if (task.isChecked) MaterialTheme.colorScheme.primary else ext.textSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                    Text(
                                        text = task.text,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (task.isChecked) ext.textMuted else ext.textPrimary,
                                        textDecoration = if (task.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = task.courseCode,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "· ${task.note.title?.ifBlank { "Untitled Note" } ?: "Untitled Note"}",
                                            fontSize = 11.sp,
                                            color = ext.textMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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
