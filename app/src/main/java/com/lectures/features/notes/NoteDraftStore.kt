package com.lectures.features.notes

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Stores in-progress note editor drafts in app-private files (`files/note_drafts/`).
 *
 * Keeping raw note bodies out of `rememberSaveable` avoids Android Binder's ~1 MB
 * `TransactionTooLargeException` on long lecture notes while preserving unsaved edits
 * across process death, crashes, or configuration changes.
 */
data class NoteDraft(
    val courseCode: String,
    val title: String,
    val content: String,
    val tag: String,
    val attachedClass: String,
    val alarmMinutes: Int?,
    val attachmentName: String,
    val attachmentPath: String?,
    val savedAt: Long,
    val folderId: String? = null,
    val hasFolderOverride: Boolean = false
)

object NoteDraftStore {
    private const val TAG = "NoteDraftStore"
    private const val DIR_NAME = "note_drafts"

    private fun draftDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun draftFile(context: Context, noteKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(noteKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(draftDir(context), "draft_$digest.json")
    }

    fun save(context: Context, noteKey: String, draft: NoteDraft) {
        try {
            val json = JSONObject().apply {
                put("courseCode", draft.courseCode)
                put("title", draft.title)
                put("content", draft.content)
                put("tag", draft.tag)
                put("attachedClass", draft.attachedClass)
                if (draft.alarmMinutes != null) put("alarmMinutes", draft.alarmMinutes)
                put("attachmentName", draft.attachmentName)
                if (draft.attachmentPath != null) put("attachmentPath", draft.attachmentPath)
                put("savedAt", draft.savedAt)
                put("hasFolderOverride", draft.hasFolderOverride)
                if (draft.hasFolderOverride) {
                    put("folderId", draft.folderId ?: JSONObject.NULL)
                }
            }
            val file = draftFile(context, noteKey)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(json.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to persist note draft", e)
        }
    }

    fun load(context: Context, noteKey: String): NoteDraft? {
        return try {
            val file = draftFile(context, noteKey)
            if (!file.exists()) return null
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val hasFolderOverride = json.optBoolean("hasFolderOverride", false)
            val folderId = if (hasFolderOverride && json.has("folderId") && !json.isNull("folderId")) {
                json.optString("folderId").takeIf { it.isNotBlank() }
            } else null
            NoteDraft(
                courseCode = json.optString("courseCode", ""),
                title = json.optString("title", ""),
                content = json.optString("content", ""),
                tag = json.optString("tag", "Lecture"),
                attachedClass = json.optString("attachedClass", ""),
                alarmMinutes = if (json.has("alarmMinutes") && !json.isNull("alarmMinutes")) {
                    json.optInt("alarmMinutes")
                } else null,
                attachmentName = json.optString("attachmentName", ""),
                attachmentPath = if (json.has("attachmentPath") && !json.isNull("attachmentPath")) {
                    json.optString("attachmentPath").takeIf { it.isNotBlank() }
                } else null,
                savedAt = json.optLong("savedAt", 0L),
                folderId = folderId,
                hasFolderOverride = hasFolderOverride
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load note draft", e)
            null
        }
    }

    fun clear(context: Context, noteKey: String) {
        try {
            val file = draftFile(context, noteKey)
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear note draft", e)
        }
    }

    fun clearAll(context: Context) {
        try {
            val dir = File(context.filesDir, DIR_NAME)
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile) file.delete()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to clear all note drafts", e)
        }
    }
}
