package com.lectures.features.timetable.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import android.util.Log
import androidx.room.withTransaction
import com.lectures.core.database.AppDatabase
import com.lectures.features.calendar.AcademicCalendarEngine
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader

class DataLoader(
    private val context: Context,
    private val db: AppDatabase,
    private val prefsName: String = "mustime_settings"
) {

    private val loadMutex = Mutex()

    suspend fun loadInitialDataIfNeeded() {
        withContext(Dispatchers.IO) {
            loadMutex.withLock {
                val dao = db.timetableDao()
                val assignmentDao = db.assignmentDao()

            val entryCount = dao.getEntryCount()
            var effectiveEntryCount = entryCount

            if (entryCount == 0) {
                val entries = loadFromAssets()
                if (entries.isNotEmpty()) {
                    db.withTransaction {
                        if (dao.getEntryCount() == 0) {
                            dao.insertAll(entries)
                        }
                    }
                    effectiveEntryCount = entries.size
                }
            }

            // Ensure dynamic timetable metadata exists in DB
            val existingMeta = dao.getTimetableMetadataSync()
            if (existingMeta == null) {
                val fallbackCount = effectiveEntryCount.takeIf { it > 0 }
                    ?: com.lectures.features.timetable.domain.TimetableMetadata.DEFAULT_TOTAL_SESSIONS
                val meta = loadMetadataFromAssets(fallbackTotalEntries = fallbackCount)
                    ?: com.lectures.features.timetable.domain.TimetableVersionResolver.resolve(
                        rawVersion = "Final Timetable",
                        isExplicitFinal = true,
                        totalEntries = fallbackCount
                    )
                dao.upsertTimetableMetadata(meta)
            }

            // Seed initial sample note and assignment ONLY on true first launch
            val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            val hasSeededSampleData = prefs.getBoolean("has_seeded_sample_data", false)

            if (!hasSeededSampleData) {
                // Seed initial note if none exist (including tombstones)
                if (dao.getAllNotesRawSync().isEmpty()) {
                    val sampleNote = LectureNote(
                        naturalKey = "GEN101|University Studies|Monday|09:00|sample1",
                        title = "Welcome to Lectures - Semester Study Guide",
                        content = "Keep track of your course schedules, lecture notes, revision tasks, and assignment deadlines all in one place.\n• Attach your notes to your scheduled timetable lectures.\n• Set customizable pre-class alerts so you never miss a lecture.\n• Use markdown formatting and attach key study files.",
                        updatedAt = System.currentTimeMillis() - 3600000L,
                        colourTag = "#2563EB",
                        alarmMinutes = null,
                        tag = "Study Guide",
                        attachedClass = "GEN101: University Studies · Monday, 09:00 – 11:00",
                        isPinned = true
                    )
                    dao.upsertNote(sampleNote)
                }

                // Seed initial assignments if none exist
                if (assignmentDao.getCount() == 0) {
                    assignmentDao.upsert(
                        Assignment(
                            id = 0,
                            title = "Semester Coursework Assignment",
                            courseCode = "GEN101",
                            dueDate = "Friday",
                            reminderMinutes = null,
                            priority = "Medium",
                            notes = "Check course outline and submit deliverables before the deadline.",
                            completed = false
                        )
                    )
                }
                prefs.edit().putBoolean("has_seeded_sample_data", true).apply()
            }
            }
        }
    }

    suspend fun ensureDataForGroup(group: String) {
        loadInitialDataIfNeeded()
    }

    suspend fun replaceTimetableEntries(entries: List<TimetableEntry>): Int {
        if (entries.isEmpty()) return 0
        return withContext(Dispatchers.IO) {
            val dao = db.timetableDao()
            db.withTransaction {
                if (dao.getEntryCount() > 0) {
                    dao.deleteAllEntries()
                }
                dao.insertAll(entries)
            }
            entries.size
        }
    }

    fun loadFromAssets(): List<TimetableEntry> {
        return try {
            context.assets.open("timetable_export.json").use { inputStream ->
                parseEntriesFromStream(inputStream)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load timetable_export.json from assets", e)
            emptyList()
        }
    }

    fun parseEntriesFromStream(inputStream: java.io.InputStream): List<TimetableEntry> {
        val list = ArrayList<TimetableEntry>(1350)
        try {
            BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 32768).use { br ->
                val reader = JsonReader(br)
                reader.beginArray()
                    while (reader.hasNext()) {
                        reader.beginObject()
                        var naturalKey = ""
                        var programGroup = ""
                        var day = ""
                        var timeSlot = ""
                        var startTime = ""
                        var endTime: String? = null
                        var courseCode = ""
                        var courseTitle = ""
                        var sessionType: String? = null
                        var lecturer: String? = null
                        var room: String? = null
                        val sharedWith = mutableListOf<String>()

                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "natural_key" -> naturalKey = reader.nextString()
                                "program_group" -> programGroup = reader.nextString()
                                "day" -> day = reader.nextString()
                                "time_slot" -> timeSlot = reader.nextString()
                                "start_time" -> startTime = reader.nextString()
                                "end_time" -> {
                                    if (reader.peek() == JsonToken.NULL) {
                                        reader.nextNull()
                                    } else {
                                        endTime = reader.nextString()
                                    }
                                }
                                "course_code" -> courseCode = reader.nextString()
                                "course_title" -> courseTitle = reader.nextString()
                                "session_type" -> {
                                    if (reader.peek() == JsonToken.NULL) {
                                        reader.nextNull()
                                    } else {
                                        sessionType = reader.nextString()
                                    }
                                }
                                "lecturer" -> {
                                    if (reader.peek() == JsonToken.NULL) {
                                        reader.nextNull()
                                    } else {
                                        lecturer = reader.nextString()
                                    }
                                }
                                "room" -> {
                                    if (reader.peek() == JsonToken.NULL) {
                                        reader.nextNull()
                                    } else {
                                        room = reader.nextString()
                                    }
                                }
                                "shared_with" -> {
                                    if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                        reader.beginArray()
                                        while (reader.hasNext()) {
                                            sharedWith.add(reader.nextString())
                                        }
                                        reader.endArray()
                                    } else {
                                        reader.skipValue()
                                    }
                                }
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()

                        if (naturalKey.isNotEmpty()) {
                            list.add(
                                TimetableEntry(
                                    natural_key = naturalKey,
                                    program_group = programGroup,
                                    day = day,
                                    time_slot = timeSlot,
                                    start_time = startTime,
                                    end_time = endTime,
                                    course_code = courseCode,
                                    course_title = courseTitle,
                                    session_type = sessionType,
                                    lecturer = lecturer,
                                    room = room,
                                    shared_with = sharedWith,
                                    floor = com.lectures.features.rooms.UniversityDirectory.resolveLevel(room)?.floorNumber
                                )
                            )
                        }
                    }
                reader.endArray()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse timetable entries stream", e)
        }
        return list
    }

    fun loadMetadataFromAssets(
        fallbackTotalEntries: Int = com.lectures.features.timetable.domain.TimetableMetadata.DEFAULT_TOTAL_SESSIONS
    ): com.lectures.features.timetable.domain.TimetableMetadata? {
        return try {
            context.assets.open("timetable_metadata.json").use { inputStream ->
                val jsonString = inputStream.bufferedReader().use { it.readText() }
                val obj = org.json.JSONObject(jsonString)
                val rawVersion = obj.optString("version_label", "Final Timetable")
                val isExplicitFinal = if (obj.has("is_final")) obj.optBoolean("is_final") else null
                val acadYear = obj.optString("academic_year", AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR)
                val semester = obj.optString("semester", AcademicCalendarEngine.DEFAULT_SEMESTER)
                val releaseNotes = if (obj.has("release_notes") && !obj.isNull("release_notes")) {
                    obj.optString("release_notes").ifBlank { null }
                } else null
                val totalSessions = obj.optInt("total_sessions", fallbackTotalEntries)
                    .takeIf { it > 0 } ?: fallbackTotalEntries
                val lastUpdated = obj.optLong("last_updated", 0L)
                val explicitDraftNumber = if (obj.has("draft_number") && !obj.isNull("draft_number")) {
                    obj.optInt("draft_number").takeIf { it > 0 }
                } else null

                val resolved = com.lectures.features.timetable.domain.TimetableVersionResolver.resolve(
                    rawVersion = rawVersion,
                    isExplicitFinal = isExplicitFinal,
                    academicYear = acadYear,
                    semester = semester,
                    releaseNotes = releaseNotes,
                    totalEntries = totalSessions,
                    lastUpdatedMillis = if (lastUpdated > 0L) lastUpdated else System.currentTimeMillis()
                )
                if (!resolved.isFinal && explicitDraftNumber != null) {
                    resolved.copy(draftNumber = explicitDraftNumber)
                } else {
                    resolved
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load timetable_metadata.json from assets; using fallback metadata", e)
            com.lectures.features.timetable.domain.TimetableVersionResolver.resolve(
                rawVersion = "Final Timetable",
                isExplicitFinal = true,
                totalEntries = fallbackTotalEntries
            )
        }
    }

    companion object {
        private const val TAG = "DataLoader"
    }
}
