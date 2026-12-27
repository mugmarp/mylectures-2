package com.lectures.features.settings

import com.lectures.BuildConfig
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

internal data class ParsedBackupData(
    val appVersion: String,
    val exportedAt: Long,
    val programme: String,
    val notes: List<LectureNote>,
    val events: List<CustomEvent>,
    val assignments: List<Assignment>,
    val folders: List<NoteFolder> = emptyList()
)

internal object SettingsBackupExporter {

    fun buildBackupJson(
        programme: String,
        notes: List<LectureNote>,
        events: List<CustomEvent>,
        tasks: List<Assignment>,
        folders: List<NoteFolder> = emptyList(),
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val root = JSONObject().apply {
            put("appVersion", BuildConfig.VERSION_NAME)
            put("exportedAt", exportedAtMillis)
            put("programme", programme)
            put("folders", JSONArray().apply {
                folders.forEach { f ->
                    put(JSONObject().apply {
                        put("id", f.id)
                        put("name", f.name)
                        put("parentId", f.parentId ?: JSONObject.NULL)
                        put("colorHex", f.colorHex ?: JSONObject.NULL)
                        put("sortOrder", f.sortOrder)
                        put("updatedAt", f.updatedAt)
                    })
                }
            })
            put("notes", JSONArray().apply {
                notes.forEach { n ->
                    put(JSONObject().apply {
                        put("naturalKey", n.naturalKey)
                        put("title", n.title ?: "")
                        put("content", n.content)
                        put("tag", n.tag ?: "")
                        put("attachedClass", n.attachedClass ?: "")
                        put("colourTag", n.colourTag ?: "")
                        put("alarmMinutes", n.alarmMinutes ?: JSONObject.NULL)
                        put("isPinned", n.isPinned)
                        put("folderId", n.folderId ?: JSONObject.NULL)
                        put("updatedAt", n.updatedAt)
                    })
                }
            })
            put("customEvents", JSONArray().apply {
                events.forEach { e ->
                    put(JSONObject().apply {
                        put("id", e.id)
                        put("clientUuid", e.clientUuid)
                        put("title", e.title)
                        put("category", e.category)
                        put("dayOfWeek", e.dayOfWeek)
                        put("startTime", e.startTime)
                        put("endTime", e.endTime)
                        put("location", e.location)
                        put("notes", e.notes)
                        put("repeatWeekly", e.repeatWeekly)
                        put("alarmMinutes", e.alarmMinutes ?: JSONObject.NULL)
                        put("colorTag", e.colorTag)
                        put("updatedAt", e.updatedAt)
                    })
                }
            })
            put("assignments", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("clientUuid", t.clientUuid)
                        put("title", t.title)
                        put("courseCode", t.courseCode)
                        put("dueDate", t.dueDate)
                        put("priority", t.priority)
                        put("notes", t.notes)
                        put("reminderMinutes", t.reminderMinutes ?: JSONObject.NULL)
                        put("completed", t.completed)
                        put("updatedAt", t.updatedAt)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun parseBackupJson(rawJson: String): Result<ParsedBackupData> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Backup file is empty."))
        }
        return try {
            val root = JSONObject(trimmed)
            val hasNotes = root.has("notes") && root.optJSONArray("notes") != null
            val hasEvents = root.has("customEvents") && root.optJSONArray("customEvents") != null
            val hasAssignments = root.has("assignments") && root.optJSONArray("assignments") != null
            val hasFolders = root.has("folders") && root.optJSONArray("folders") != null
            if (!hasNotes && !hasEvents && !hasAssignments && !hasFolders) {
                return Result.failure(
                    IllegalArgumentException("Unrecognized backup file format. Expected Lectures JSON backup data.")
                )
            }

            val fallbackTime = root.optLong("exportedAt", System.currentTimeMillis())
                .takeIf { it > 0L } ?: System.currentTimeMillis()
            val appVersion = root.optString("appVersion", "")
            val programme = root.optString("programme", "")

            val folders = mutableListOf<NoteFolder>()
            val foldersArray = root.optJSONArray("folders")
            if (foldersArray != null) {
                for (i in 0 until foldersArray.length()) {
                    val obj = foldersArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val name = obj.optString("name", "").trim()
                    if (id.isBlank() || id.length > 128 || id.contains('/') || name.isBlank()) continue
                    val parentId = if (obj.isNull("parentId") || !obj.has("parentId")) null
                    else obj.optString("parentId", "").trim()
                        .takeIf { it.isNotBlank() && it.length <= 128 && !it.contains('/') && it != id }
                    val colorHex = if (obj.isNull("colorHex") || !obj.has("colorHex")) null
                    else obj.optString("colorHex", "").trim()
                        .takeIf { it.isNotBlank() && it.length <= 16 }
                    folders.add(
                        NoteFolder(
                            id = id,
                            name = name.take(NoteFolder.MAX_NAME_LENGTH),
                            parentId = parentId,
                            colorHex = colorHex,
                            sortOrder = obj.optInt("sortOrder", 0).coerceIn(0, 100000),
                            updatedAt = obj.optLong("updatedAt", fallbackTime).takeIf { it > 0L } ?: fallbackTime,
                            isDeleted = false
                        )
                    )
                }
            }

            val notes = mutableListOf<LectureNote>()
            val notesArray = root.optJSONArray("notes")
            if (notesArray != null) {
                for (i in 0 until notesArray.length()) {
                    val obj = notesArray.optJSONObject(i) ?: continue
                    val key = obj.optString("naturalKey", "").trim()
                    if (key.isBlank() || key.length > 256 || key.contains('/')) continue
                    val alarmMinutes = if (obj.isNull("alarmMinutes") || !obj.has("alarmMinutes")) {
                        null
                    } else {
                        obj.optInt("alarmMinutes", -1).takeIf { it >= 0 }
                    }
                    val folderId = if (obj.isNull("folderId") || !obj.has("folderId")) {
                        null
                    } else {
                        obj.optString("folderId", "").trim()
                            .takeIf { it.isNotBlank() && it.length <= 128 && !it.contains('/') }
                    }
                    notes.add(
                        LectureNote(
                            naturalKey = key,
                            title = obj.optString("title", "").take(300).ifBlank { null },
                            content = obj.optString("content", "").take(100_000),
                            updatedAt = obj.optLong("updatedAt", fallbackTime).takeIf { it > 0L } ?: fallbackTime,
                            colourTag = obj.optString("colourTag", "").take(32).ifBlank { null },
                            alarmMinutes = alarmMinutes,
                            tag = obj.optString("tag", "").take(64).ifBlank { null },
                            attachedClass = obj.optString("attachedClass", "").take(256).ifBlank { null },
                            isPinned = obj.optBoolean("isPinned", false),
                            folderId = folderId,
                            isDeleted = false
                        )
                    )
                }
            }

            val events = mutableListOf<CustomEvent>()
            val eventsArray = root.optJSONArray("customEvents")
            if (eventsArray != null) {
                for (i in 0 until eventsArray.length()) {
                    val obj = eventsArray.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim().take(300)
                    if (title.isBlank()) continue
                    val dayOfWeek = obj.optString("dayOfWeek", "Monday").ifBlank { "Monday" }.take(32)
                    val startTime = obj.optString("startTime", "08:00").ifBlank { "08:00" }.take(32)
                    val endTime = obj.optString("endTime", "09:00").ifBlank { "09:00" }.take(32)
                    val rawUuid = obj.optString("clientUuid", "").trim()
                    val resolvedUuid = rawUuid
                        .takeIf { it.isNotBlank() && it.length <= 128 && !it.contains('/') }
                        ?: UUID.nameUUIDFromBytes(
                            "event|$title|$dayOfWeek|$startTime|$endTime".toByteArray(StandardCharsets.UTF_8)
                        ).toString()
                    val alarmMinutes = if (obj.isNull("alarmMinutes") || !obj.has("alarmMinutes")) {
                        null
                    } else {
                        obj.optInt("alarmMinutes", -1).takeIf { it >= 0 }
                    }
                    events.add(
                        CustomEvent(
                            id = 0L,
                            clientUuid = resolvedUuid,
                            title = title,
                            dayOfWeek = dayOfWeek,
                            startTime = startTime,
                            endTime = endTime,
                            location = obj.optString("location", "").take(200),
                            notes = obj.optString("notes", "").take(10_000),
                            repeatWeekly = obj.optBoolean("repeatWeekly", true),
                            alarmMinutes = alarmMinutes,
                            category = obj.optString("category", "Study").ifBlank { "Study" }.take(64),
                            colorTag = obj.optString("colorTag", "#2563EB").ifBlank { "#2563EB" }.take(32),
                            updatedAt = obj.optLong("updatedAt", fallbackTime).takeIf { it > 0L } ?: fallbackTime,
                            isDeleted = false
                        )
                    )
                }
            }

            val assignments = mutableListOf<Assignment>()
            val tasksArray = root.optJSONArray("assignments")
            if (tasksArray != null) {
                for (i in 0 until tasksArray.length()) {
                    val obj = tasksArray.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim().take(300)
                    if (title.isBlank()) continue
                    val courseCode = obj.optString("courseCode", "").take(64)
                    val dueDate = obj.optString("dueDate", "").take(64)
                    val rawUuid = obj.optString("clientUuid", "").trim()
                    val resolvedUuid = rawUuid
                        .takeIf { it.isNotBlank() && it.length <= 128 && !it.contains('/') }
                        ?: UUID.nameUUIDFromBytes(
                            "assignment|$title|$courseCode|$dueDate".toByteArray(StandardCharsets.UTF_8)
                        ).toString()
                    val reminderMinutes = if (obj.isNull("reminderMinutes") || !obj.has("reminderMinutes")) {
                        null
                    } else {
                        obj.optInt("reminderMinutes", -1).takeIf { it >= 0 }
                    }
                    assignments.add(
                        Assignment(
                            id = 0L,
                            clientUuid = resolvedUuid,
                            title = title,
                            courseCode = courseCode,
                            dueDate = dueDate,
                            reminderMinutes = reminderMinutes,
                            priority = obj.optString("priority", "Medium").ifBlank { "Medium" }.take(32),
                            notes = obj.optString("notes", "").take(10_000),
                            completed = obj.optBoolean("completed", false),
                            updatedAt = obj.optLong("updatedAt", fallbackTime).takeIf { it > 0L } ?: fallbackTime,
                            isDeleted = false
                        )
                    )
                }
            }

            Result.success(
                ParsedBackupData(
                    appVersion = appVersion,
                    exportedAt = fallbackTime,
                    programme = programme,
                    notes = notes,
                    events = events,
                    assignments = assignments,
                    folders = folders
                )
            )
        } catch (e: Exception) {
            Result.failure(
                IllegalArgumentException("Invalid JSON backup file: ${e.localizedMessage ?: "Parse error"}")
            )
        }
    }
}
