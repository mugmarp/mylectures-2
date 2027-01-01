package com.lectures.features.timetable.domain

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * First-class attachment record for a [LectureNote], supporting 1:N files and
 * inline whiteboard images without overwriting previous attachments on the note.
 *
 * The primary (most recent / first) attachment continues to mirror into
 * [LectureNote.attachmentName] and [LectureNote.attachmentPath] for backward
 * compatibility with existing Firestore note documents and card previews.
 */
@Entity(
    tableName = "note_attachments",
    indices = [
        Index(value = ["noteKey"]),
        Index(value = ["updatedAt"]),
        Index(value = ["ownerId"])
    ]
)
data class NoteAttachment(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val noteKey: String,
    val displayName: String,
    val relativePath: String,
    val mimeType: String? = null,
    val sizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val ownerId: String? = null
) {
    val isImage: Boolean
        get() {
            val mime = mimeType?.lowercase().orEmpty()
            if (mime.startsWith("image/")) return true
            val ext = (displayName.ifBlank { relativePath }).substringAfterLast('.', "").lowercase()
            return ext in IMAGE_EXTENSIONS
        }

    companion object {
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    }
}
