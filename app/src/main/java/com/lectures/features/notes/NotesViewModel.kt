package com.lectures.features.notes

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lectures.core.alarm.AlarmScheduler
import com.lectures.core.storage.AttachmentStore
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

enum class NoteSortOrder(val label: String) {
    PINNED_FIRST("Pinned & Recent"),
    RECENT("Newest Edited"),
    TITLE_ASC("Title A–Z"),
    COURSE("By Course")
}

data class NotesUiState(
    val isLoading: Boolean = true,
    val notes: List<LectureNote> = emptyList(),
    val filteredNotes: List<LectureNote> = emptyList(),
    val availableCourses: List<CourseOption> = emptyList(),
    val timetableClasses: List<TimetableEntry> = emptyList(),
    val searchQuery: String = "",
    val selectedFilter: String = "All Notes",
    val sortOrder: NoteSortOrder = NoteSortOrder.PINNED_FIRST,
    val userProgramme: String = "",
    val userMessage: String? = null,
    val errorMessage: String? = null
)

data class CourseOption(
    val code: String,
    val title: String,
    val color: String
)

class NotesViewModel(
    private val repository: TimetableRepository,
    private val classAlarmScheduler: AlarmScheduler? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(NotesUiState(isLoading = true))
    val uiState: StateFlow<NotesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureInitialNotesIfEmpty()
        }

        viewModelScope.launch {
            @OptIn(ExperimentalCoroutinesApi::class)
            repository.programmePref.flatMapLatest { prog ->
                val currentProg = prog?.trim() ?: repository.getInitialProgramme()?.trim() ?: ""
                val scheduleFlow = if (currentProg.isNotEmpty()) {
                    repository.getLocalSchedule(currentProg)
                } else {
                    flowOf(emptyList())
                }
                combine(
                    repository.getAllNotes(),
                    scheduleFlow
                ) { notesList, entries ->
                    Triple(notesList, entries, currentProg)
                }
            }.collect { (notesList, entries, programme) ->
                val coursesMap = mutableMapOf<String, CourseOption>()

                // Add courses found in timetable entries
                entries.forEach { entry ->
                    if (!coursesMap.containsKey(entry.courseCode)) {
                        val color = when (coursesMap.size % 5) {
                            0 -> "#2563EB"
                            1 -> "#059669"
                            2 -> "#7C3AED"
                            3 -> "#D97706"
                            else -> "#0284C7"
                        }
                        coursesMap[entry.courseCode] = CourseOption(
                            code = entry.courseCode,
                            title = entry.courseTitle,
                            color = color
                        )
                    }
                }

                // Add courses found in notes
                notesList.forEach { note ->
                    val code = note.naturalKey.split("|").firstOrNull() ?: "General"
                    if (code.isNotBlank() && !coursesMap.containsKey(code)) {
                        coursesMap[code] = CourseOption(code, note.attachedClass?.substringBefore(" · ")?.substringAfter(": ") ?: code, "#2563EB")
                    }
                }

                val currentSearch = _uiState.value.searchQuery
                val currentFilter = _uiState.value.selectedFilter
                val currentSort = _uiState.value.sortOrder
                val filtered = applyFilterAndSearch(notesList, currentSearch, currentFilter, currentSort)

                _uiState.value = _uiState.value.copy(
                    notes = notesList,
                    filteredNotes = filtered,
                    availableCourses = coursesMap.values.toList(),
                    timetableClasses = entries,
                    userProgramme = programme,
                    isLoading = false
                )
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        val state = _uiState.value
        val filtered = applyFilterAndSearch(state.notes, query, state.selectedFilter, state.sortOrder)
        _uiState.value = state.copy(
            searchQuery = query,
            filteredNotes = filtered
        )
    }

    fun onFilterSelected(filter: String) {
        val state = _uiState.value
        val filtered = applyFilterAndSearch(state.notes, state.searchQuery, filter, state.sortOrder)
        _uiState.value = state.copy(
            selectedFilter = filter,
            filteredNotes = filtered
        )
    }

    fun onSortOrderSelected(order: NoteSortOrder) {
        val state = _uiState.value
        val filtered = applyFilterAndSearch(state.notes, state.searchQuery, state.selectedFilter, order)
        _uiState.value = state.copy(
            sortOrder = order,
            filteredNotes = filtered
        )
    }

    private fun applyFilterAndSearch(
        notes: List<LectureNote>,
        query: String,
        filter: String,
        sortOrder: NoteSortOrder = NoteSortOrder.PINNED_FIRST
    ): List<LectureNote> {
        val matched = notes.filter { note ->
            val courseCode = note.naturalKey.split("|").firstOrNull() ?: ""
            val matchesFilter = when {
                filter == "All Notes" || filter.isBlank() -> true
                filter == "Pinned" -> note.isPinned
                filter == "Alerts" -> note.alarmMinutes != null
                filter == "Checklists" -> MarkdownUtils.countChecklistProgress(note.content) != null
                else -> courseCode.equals(filter, ignoreCase = true)
            }

            val q = query.trim().lowercase(java.util.Locale.ROOT)
            val matchesSearch = if (q.isEmpty()) {
                true
            } else {
                note.title?.lowercase(java.util.Locale.ROOT)?.contains(q) == true ||
                note.content.lowercase(java.util.Locale.ROOT).contains(q) ||
                courseCode.lowercase(java.util.Locale.ROOT).contains(q) ||
                note.tag?.lowercase(java.util.Locale.ROOT)?.contains(q) == true ||
                note.attachedClass?.lowercase(java.util.Locale.ROOT)?.contains(q) == true
            }

            matchesFilter && matchesSearch
        }

        return when (sortOrder) {
            NoteSortOrder.PINNED_FIRST -> matched.sortedWith(
                compareByDescending<LectureNote> { it.isPinned }.thenByDescending { it.updatedAt }
            )
            NoteSortOrder.RECENT -> matched.sortedByDescending { it.updatedAt }
            NoteSortOrder.TITLE_ASC -> matched.sortedWith(
                compareByDescending<LectureNote> { it.isPinned }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title?.ifBlank { "Untitled Note" } ?: "Academic Note" }
            )
            NoteSortOrder.COURSE -> matched.sortedWith(
                compareBy<LectureNote, String>(String.CASE_INSENSITIVE_ORDER) {
                    it.naturalKey.split("|").firstOrNull().orEmpty()
                }.thenByDescending { it.isPinned }
                    .thenByDescending { it.updatedAt }
            )
        }
    }

    fun findNoteByTitle(targetTitle: String): LectureNote? {
        val normalized = targetTitle.trim()
        if (normalized.isEmpty()) return null
        return _uiState.value.notes.firstOrNull {
            it.title?.trim()?.equals(normalized, ignoreCase = true) == true
        } ?: _uiState.value.notes.firstOrNull {
            it.title?.trim()?.contains(normalized, ignoreCase = true) == true
        }
    }

    fun toggleChecklist(naturalKey: String, lineIndex: Int) {
        viewModelScope.launch {
            try {
                val note = _uiState.value.notes.firstOrNull { it.naturalKey == naturalKey } ?: return@launch
                val updatedContent = MarkdownUtils.toggleChecklistAt(note.content, lineIndex)
                if (updatedContent == note.content) return@launch
                repository.saveNote(
                    naturalKey = note.naturalKey,
                    content = updatedContent,
                    alarmMinutes = note.alarmMinutes,
                    title = note.title,
                    tag = note.tag,
                    attachedClass = note.attachedClass,
                    attachmentName = note.attachmentName,
                    attachmentPath = note.attachmentPath,
                    colourTag = note.colourTag,
                    isPinned = note.isPinned
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Failed to update checklist: ${e.localizedMessage}"
                )
            }
        }
    }

    fun saveNote(
        naturalKey: String?,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String? = null
    ) {
        viewModelScope.launch {
            try {
                val key = if (!naturalKey.isNullOrBlank()) {
                    naturalKey
                } else {
                    "$courseCode|Note|${System.currentTimeMillis()}"
                }

                // Preserve pinned state if updating existing note
                val existingNote = if (!naturalKey.isNullOrBlank()) {
                    _uiState.value.notes.find { it.naturalKey == naturalKey }
                } else null
                val isPinned = existingNote?.isPinned ?: false

                // Pick color for course
                val courseColor = _uiState.value.availableCourses.find { it.code.equals(courseCode, ignoreCase = true) }?.color ?: "#2563EB"

                var savedAlarmMinutes = alarmMinutes
                var alarmStatusNote: String? = null

                if (alarmMinutes != null) {
                    val entry = repository.getTimetableEntryByNaturalKey(key)
                    if (!repository.etagStore.isNotificationsEnabled()) {
                        classAlarmScheduler?.cancelClassAlarm(key)
                        if (entry != null || !attachedClass.isNullOrBlank()) {
                            alarmStatusNote = "Note saved (Quiet Mode active — alert paused)"
                        } else {
                            savedAlarmMinutes = null
                            alarmStatusNote = "Note saved (attach a timetable class to arm alerts)"
                        }
                    } else if (classAlarmScheduler != null) {
                        val syntheticNote = LectureNote(
                            naturalKey = key,
                            content = content,
                            updatedAt = System.currentTimeMillis(),
                            alarmMinutes = alarmMinutes,
                            title = title,
                            attachedClass = attachedClass
                        )
                        val scheduled = if (entry != null) {
                            classAlarmScheduler.scheduleClassAlarm(entry, alarmMinutes)
                        } else {
                            classAlarmScheduler.scheduleClassAlarmFromNote(syntheticNote, alarmMinutes)
                        }
                        if (scheduled) {
                            val academicContext = com.lectures.features.calendar.AcademicCalendarEngine.getCurrentAcademicContext()
                            alarmStatusNote = if (academicContext.isLecturesPaused) {
                                "Note saved • Alarm queued (${alarmMinutes}m before, resumes ${academicContext.phase.resumePhrase})"
                            } else {
                                "Note saved • Alarm set (${alarmMinutes}m before)"
                            }
                        } else if (entry != null || classAlarmScheduler.hasSchedulableSchedule(syntheticNote)) {
                            // Valid class is linked, but no upcoming instructional day is configured yet.
                            // Preserve the user's saved alarmMinutes so it auto-arms once the next calendar loads.
                            alarmStatusNote = "Note saved • Alarm saved (awaiting next semester calendar)"
                        } else {
                            // Avoid storing an unschedulable alarm when no class day/time is linked
                            savedAlarmMinutes = null
                            classAlarmScheduler.cancelClassAlarm(key)
                            alarmStatusNote = "Note saved (attach a timetable class to arm alerts)"
                        }
                    } else {
                        alarmStatusNote = "Note saved • Alarm set (${alarmMinutes}m before)"
                    }
                } else {
                    classAlarmScheduler?.cancelClassAlarm(key)
                }

                repository.saveNote(
                    naturalKey = key,
                    content = content,
                    alarmMinutes = savedAlarmMinutes,
                    title = title.ifBlank { "Untitled Note" },
                    tag = tag,
                    attachedClass = attachedClass,
                    attachmentName = attachmentName,
                    attachmentPath = attachmentPath,
                    colourTag = courseColor,
                    isPinned = isPinned
                )

                _uiState.value = _uiState.value.copy(
                    userMessage = alarmStatusNote ?: "Note saved successfully",
                    errorMessage = null
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Failed to save note: ${e.localizedMessage}"
                )
            }
        }
    }

    fun togglePin(naturalKey: String) {
        viewModelScope.launch {
            try {
                repository.togglePinNote(naturalKey)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Failed to toggle pin: ${e.localizedMessage}"
                )
            }
        }
    }

    fun deleteNote(
        naturalKey: String,
        attachmentPath: String? = null,
        context: Context? = null
    ) {
        viewModelScope.launch {
            try {
                classAlarmScheduler?.cancelClassAlarm(naturalKey)
                val targetPath = attachmentPath
                    ?: _uiState.value.notes.firstOrNull { it.naturalKey == naturalKey }?.attachmentPath
                repository.deleteNote(naturalKey)
                if (context != null && !targetPath.isNullOrBlank()) {
                    withContext(Dispatchers.IO) {
                        AttachmentStore.delete(context, targetPath)
                    }
                }
                _uiState.value = _uiState.value.copy(
                    userMessage = "Note deleted successfully",
                    errorMessage = null
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Failed to delete note: ${e.localizedMessage}"
                )
            }
        }
    }

    fun clearFeedback() {
        _uiState.value = _uiState.value.copy(userMessage = null, errorMessage = null)
    }

    companion object {
        fun provideFactory(
            repository: TimetableRepository,
            classAlarmScheduler: AlarmScheduler? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return NotesViewModel(repository, classAlarmScheduler) as T
                }
            }
    }
}
