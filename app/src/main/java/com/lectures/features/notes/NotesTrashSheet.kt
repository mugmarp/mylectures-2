package com.lectures.features.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.AdaptiveSheetOrDialog
import com.lectures.ui.components.desktopHandCursor
import kotlin.math.ceil

private const val TRASH_RETENTION_DAYS = 30
private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

internal fun computeTrashDaysRemaining(deletedAtMs: Long, nowMs: Long = System.currentTimeMillis()): Int {
    val ageMs = (nowMs - deletedAtMs).coerceAtLeast(0L)
    val remainingMs = (TRASH_RETENTION_DAYS * MILLIS_PER_DAY) - ageMs
    if (remainingMs <= 0L) return 0
    return ceil(remainingMs.toDouble() / MILLIS_PER_DAY.toDouble()).toInt().coerceIn(1, TRASH_RETENTION_DAYS)
}

@Composable
internal fun NotesTrashSheet(
    trashedNotes: List<LectureNote>,
    onRestore: (LectureNote) -> Unit,
    onDeleteForever: (LectureNote) -> Unit,
    onEmptyTrash: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    var pendingDeleteForever by remember { mutableStateOf<LectureNote?>(null) }
    var showEmptyConfirm by remember { mutableStateOf(false) }

    AdaptiveSheetOrDialog(
        onDismissRequest = onDismiss,
        sheetTestTag = "notes_trash_sheet",
        containerColor = MaterialTheme.colorScheme.surface,
        desktopMaxWidth = 520.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Recently Deleted",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Items are kept for 30 days before auto-removal",
                        fontSize = 12.sp,
                        color = ext.textMuted
                    )
                }
                if (trashedNotes.isNotEmpty()) {
                    TextButton(
                        onClick = { showEmptyConfirm = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.desktopHandCursor().testTag("trash_empty_all_btn")
                    ) {
                        Text("Empty", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (trashedNotes.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ext.surfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Trash is empty",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Deleted notes appear here so you can restore them anytime within 30 days.",
                            fontSize = 12.5.sp,
                            color = ext.textMuted
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(trashedNotes, key = { it.naturalKey }) { note ->
                        val courseCode = note.naturalKey.substringBefore("|").ifBlank { "GEN" }
                        val daysLeft = computeTrashDaysRemaining(note.updatedAt)
                        val snippet = note.content.lineSequence()
                            .map { it.trim() }
                            .firstOrNull { it.isNotBlank() }
                            ?.take(90)
                            .orEmpty()

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ext.surfaceCard,
                            border = BorderStroke(1.dp, ext.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = courseCode,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Text(
                                            text = if (daysLeft == 0) "Expires soon" else "${daysLeft}d left",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (daysLeft <= 3) MaterialTheme.colorScheme.error else ext.textMuted
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = note.title?.takeIf { it.isNotBlank() } ?: "Untitled Note",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (snippet.isNotBlank()) {
                                        Text(
                                            text = snippet,
                                            fontSize = 12.sp,
                                            color = ext.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                IconButton(
                                    onClick = { onRestore(note) },
                                    modifier = Modifier.size(48.dp).desktopHandCursor().testTag("trash_restore_btn")
                                ) {
                                    Icon(
                                        Icons.Outlined.RestoreFromTrash,
                                        contentDescription = "Restore note",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { pendingDeleteForever = note },
                                    modifier = Modifier.size(48.dp).desktopHandCursor().testTag("trash_delete_forever_btn")
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteForever,
                                        contentDescription = "Delete permanently",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.desktopHandCursor()
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    pendingDeleteForever?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteForever = null },
            title = { Text("Delete permanently?") },
            text = {
                Text("\"${target.title?.takeIf { it.isNotBlank() } ?: "Untitled Note"}\" and its unshared attachments will be permanently removed. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteForever = null
                        onDeleteForever(target)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete forever", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteForever = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Trash?") },
            text = {
                val countLabel = if (trashedNotes.size == 1) "1 deleted note" else "${trashedNotes.size} deleted notes"
                Text("Permanently remove $countLabel and their unshared attachments? This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEmptyConfirm = false
                        onEmptyTrash()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Empty Trash", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
