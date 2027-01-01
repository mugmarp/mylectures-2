package com.lectures.features.notes

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.lectures.features.timetable.domain.NoteAttachment

/**
 * Matches Firestore's `firestore.rules` limit (`d.content.size() <= 100000`)
 * so users see an early, honest indicator before cloud sync rejects a very large note.
 */
internal const val FIRESTORE_NOTE_CONTENT_MAX_BYTES = 100_000
internal const val FIRESTORE_NOTE_WARN_THRESHOLD_BYTES = 70_000
internal const val FIRESTORE_NOTE_CRITICAL_THRESHOLD_BYTES = 95_000

internal enum class NoteSizeLevel {
    NORMAL,
    WARNING,
    CRITICAL,
    OVER_LIMIT
}

internal data class NoteSizeStatus(
    val bytesUsed: Int,
    val maxBytes: Int = FIRESTORE_NOTE_CONTENT_MAX_BYTES,
    val level: NoteSizeLevel
) {
    val kbUsed: Int get() = (bytesUsed + 1023) / 1024
    val maxKb: Int get() = maxBytes / 1000
    val showPill: Boolean get() = level != NoteSizeLevel.NORMAL
}

internal fun computeNoteSizeStatus(content: String): NoteSizeStatus {
    // Firestore counts UTF-8 byte size for string `.size()`.
    val utf8Bytes = content.toByteArray(Charsets.UTF_8).size
    val level = when {
        utf8Bytes > FIRESTORE_NOTE_CONTENT_MAX_BYTES -> NoteSizeLevel.OVER_LIMIT
        utf8Bytes >= FIRESTORE_NOTE_CRITICAL_THRESHOLD_BYTES -> NoteSizeLevel.CRITICAL
        utf8Bytes >= FIRESTORE_NOTE_WARN_THRESHOLD_BYTES -> NoteSizeLevel.WARNING
        else -> NoteSizeLevel.NORMAL
    }
    return NoteSizeStatus(bytesUsed = utf8Bytes, level = level)
}

internal enum class NoteAutoSaveStatus {
    CLEAN,
    UNSAVED,
    SAVING,
    SAVED
}

internal fun continueMarkdownListOnNewline(oldText: String, newVal: TextFieldValue): TextFieldValue {
    val newText = newVal.text
    if (newText.length == oldText.length + 1 && newVal.selection.collapsed) {
        val cursor = newVal.selection.start
        if (cursor > 0 && newText[cursor - 1] == '\n') {
            val prevText = newText.substring(0, cursor - 1)
            val lastLine = prevText.substringAfterLast('\n')
            val trimmed = lastLine.trimStart()

            when {
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") -> {
                    if (trimmed.length <= 6) {
                        val prefixStart = cursor - 1 - lastLine.length
                        val cleanedText = newText.substring(0, prefixStart) + "\n" + newText.substring(cursor)
                        return TextFieldValue(cleanedText, TextRange(prefixStart + 1))
                    } else {
                        val indent = lastLine.takeWhile { it == ' ' || it == '\t' }
                        val continuation = "$indent- [ ] "
                        val autoText = newText.substring(0, cursor) + continuation + newText.substring(cursor)
                        return TextFieldValue(autoText, TextRange(cursor + continuation.length))
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    if (trimmed.length <= 2) {
                        val prefixStart = cursor - 1 - lastLine.length
                        val cleanedText = newText.substring(0, prefixStart) + "\n" + newText.substring(cursor)
                        return TextFieldValue(cleanedText, TextRange(prefixStart + 1))
                    } else {
                        val indent = lastLine.takeWhile { it == ' ' || it == '\t' }
                        val bulletChar = trimmed.first()
                        val continuation = "$indent$bulletChar "
                        val autoText = newText.substring(0, cursor) + continuation + newText.substring(cursor)
                        return TextFieldValue(autoText, TextRange(cursor + continuation.length))
                    }
                }
                trimmed.matches(Regex("^\\d+\\.\\s.*")) -> {
                    val numStr = trimmed.substringBefore(".")
                    val num = numStr.toIntOrNull()
                    val body = trimmed.substringAfter(". ", "")
                    if (body.isEmpty() && trimmed.endsWith(". ")) {
                        val prefixStart = cursor - 1 - lastLine.length
                        val cleanedText = newText.substring(0, prefixStart) + "\n" + newText.substring(cursor)
                        return TextFieldValue(cleanedText, TextRange(prefixStart + 1))
                    } else if (num != null) {
                        val indent = lastLine.takeWhile { it == ' ' || it == '\t' }
                        val continuation = "$indent${num + 1}. "
                        val autoText = newText.substring(0, cursor) + continuation + newText.substring(cursor)
                        return TextFieldValue(autoText, TextRange(cursor + continuation.length))
                    }
                }
                lastLine.startsWith("> ") || lastLine.startsWith(">") -> {
                    val continuation = "> "
                    val autoText = newText.substring(0, cursor) + continuation + newText.substring(cursor)
                    return TextFieldValue(autoText, TextRange(cursor + continuation.length))
                }
            }
        }
    }
    return newVal
}

internal fun NoteAttachmentDraft.toEntity(noteKey: String): NoteAttachment = NoteAttachment(
    id = id,
    noteKey = noteKey,
    displayName = displayName,
    relativePath = relativePath,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    createdAt = createdAt,
    updatedAt = System.currentTimeMillis()
)

internal fun NoteAttachment.toDraft(): NoteAttachmentDraft = NoteAttachmentDraft(
    id = id,
    displayName = displayName,
    relativePath = relativePath,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    createdAt = createdAt
)

internal fun formatAttachmentSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${(bytes + 512L) / 1024L} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
