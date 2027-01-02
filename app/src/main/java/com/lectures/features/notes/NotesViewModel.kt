package com.lectures.features.notes

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lectures.core.alarm.AlarmScheduler
import com.lectures.core.storage.AttachmentStore
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ParsedNoteSearchQuery(
    val folderTokens: List<String>,
    val cleanTextQuery: String
)

private val FOLDER_TOKEN_REGEX = Regex("""(?i)\bfolder:(?:"([^"]*)"|'([^']*)'|([^\s]+))""")

internal fun parseNoteSearchQuery(rawQuery: String): ParsedNoteSearchQuery {
    val trimmed = rawQuery.trim()
    if (trimmed.isEmpty()) return ParsedNoteSearchQuery(emptyList(), "")
    val tokens = mutableListOf<String>()
    val remaining = StringBuilder()
    var cursor = 0
    FOLDER_TOKEN_REGEX.findAll(trimmed).forEach { match ->
        remaining.append(trimmed, cursor, match.range.first)
        val rawToken = (match.groupValues[1].ifEmpty { match.groupValues[2] }.ifEmpty { match.groupValues[3] }).trim()
        if (rawToken.isNotEmpty()) {
            tokens.add(rawToken)
        }
        cursor = match.range.last + 1
    }
    remaining.append(trimmed, cursor, trimmed.length)
    val cleanText = remaining.toString().replace(Regex("\\s+"), " ").trim().lowercase(java.util.Locale.ROOT)
    return ParsedNoteSearchQuery(folderTokens = tokens, cleanTextQuery = cleanText)
}

enum class NoteSortOrder(val label: String) {
    PINNED_FIRST("Pinned & Recent"),
    RECENT("Newest Edited"),
    TITLE_ASC("Title A–Z"),
    COURSE("By Course")
}

data class MoveNotesUndoSnapshot(
    val previousFolderByNoteKey: Map<String, String?>,
    val targetLabel: String
)

data class NotesUiState(
    val isLoading: Boolean = true,
    val notes: List<LectureNote> = emptyList(),
    val filteredNotes: List<LectureNote> = emptyList(),
    val folders: List<NoteFolder> = emptyList(),
    val folderTree: List<FolderTreeNode> = emptyList(),
    val foldersById: Map<String, NoteFolder> = emptyMap(),
    val unfiledCount: Int = 0,
    val explorerMode: NotesExplorerMode = NotesExplorerMode.FOLDERS,
    val expandedFolderIds: Set<String> = emptySet(),
    val selectedNoteKeys: Set<String> = emptySet(),
    val availableCourses: List<CourseOption> = emptyList(),
    val availableInlineTags: List<String> = emptyList(),
    val checklistCount: Int = 0,
    val inlineTagCounts: Map<String, Int> = emptyMap(),
    val timetableClasses: List<TimetableEntry> = emptyList(),
    val searchQuery: String = "",
    val selectedFilter: String = "All Notes",
    val sortOrder: NoteSortOrder = NoteSortOrder.PINNED_FIRST,
    val userProgramme: String = "",
    val lastDeletedNote: LectureNote? = null,
    val lastDeletedFolder: TimetableRepository.DeletedFolderUndoSnapshot? = null,
    val lastMoveUndo: MoveNotesUndoSnapshot? = null,
    val trashedNotes: List<LectureNote> = emptyList(),
    val trashedCount: Int = 0,
    val userMessage: String? = null,
    val errorMessage: String? = null
)

data class CourseOption(
    val code: String,
    val title: String,
    val color: String
)

private data class NoteDerivedMeta(
    val content: String,
    val courseCode: String,
    val inlineTags: List<String>,
    val inlineTagsLower: List<String>,
    val hasChecklist: Boolean
)

class NotesViewModel(
    private val repository: TimetableRepository,
    private val classAlarmScheduler: AlarmScheduler? = null,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private val _uiState = MutableStateFlow(NotesUiState(isLoading = true))
    val uiState: StateFlow<NotesUiState> = _uiState.asStateFlow()

    private var pendingDeleteAttachmentPath: String? = null
    private var pendingDeleteAppContext: Context? = null
    private var lastDeletedWasExplicitAlarm: Boolean = false
    private var filterJob: Job? = null
    private var derivedMetaCache: Map<String, NoteDerivedMeta> = emptyMap()
    private var hasRestoredFolderFilter = false
    private var pendingRestoredFilter: String? = null

    init {
        viewModelScope.launch {
            repository.ensureInitialNotesIfEmpty()
        }

        viewModelScope.launch {
            repository.getTrashedNotes().collect { trashed ->
                _uiState.update {
                    it.copy(
                        trashedNotes = trashed,
                        trashedCount = trashed.size
                    )
                }
            }
        }

        viewModelScope.launch {
            repository.onboardingDataStore?.notesExplorerModeFlow?.collect { modeStr ->
                val mode = NotesExplorerMode.fromPref(modeStr)
                if (_uiState.value.explorerMode != mode) {
                    _uiState.update { it.copy(explorerMode = mode) }
                }
            }
        }

        viewModelScope.launch {
            repository.onboardingDataStore?.expandedFolderIdsFlow?.collect { ids ->
                if (_uiState.value.expandedFolderIds != ids) {
                    _uiState.update { it.copy(expandedFolderIds = ids) }
                }
            }
        }

        viewModelScope.launch {
            val store = repository.onboardingDataStore ?: return@launch
            val savedFilter = try {
                store.activeFolderFilterFlow.first()
            } catch (_: Exception) {
                null
            }
            if (!hasRestoredFolderFilter && !savedFilter.isNullOrBlank()) {
                hasRestoredFolderFilter = true
                val state = _uiState.value
                if (!state.isLoading) {
                    val resolved = resolvePersistedFilter(savedFilter, state.foldersById)
                    if (resolved != state.selectedFilter) {
                        _uiState.update { it.copy(selectedFilter = resolved) }
                        scheduleFilterAndSort(
                            notes = state.notes,
                            folders = state.folders,
                            foldersById = state.foldersById,
                            query = state.searchQuery,
                            filter = resolved,
                            sortOrder = state.sortOrder
                        )
                    }
                    if (resolved == NoteFilterKeys.ALL && savedFilter != NoteFilterKeys.ALL) {
                        store.setActiveFolderFilter(null)
                    }
                } else {
                    pendingRestoredFilter = savedFilter
                }
            }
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
                    repository.getAllFolders(),
                    scheduleFlow
                ) { notesList, foldersList, entries ->
                    Triple(notesList, foldersList, entries) to currentProg
                }
            }.collect { (data, programme) ->
                val (notesList, foldersList, entries) = data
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

                val nextMetaCache = withContext(computeDispatcher) {
                    buildDerivedMetaCache(notesList, derivedMetaCache)
                }
                derivedMetaCache = nextMetaCache

                val inlineTagCounts = nextMetaCache.values
                    .flatMap { it.inlineTags }
                    .groupingBy { it }
                    .eachCount()
                val inlineTags = inlineTagCounts.entries
                    .sortedByDescending { it.value }
                    .take(8)
                    .map { it.key }
                val checklistCount = nextMetaCache.values.count { it.hasChecklist }

                val activeFoldersById = NoteFolderTreeHelper.buildFoldersById(foldersList)
                val folderTree = NoteFolderTreeHelper.buildTree(foldersList, notesList)
                val unfiledCount = notesList.count { NoteFolderTreeHelper.effectiveFolderId(it, activeFoldersById) == null }

                // Restore persisted folder filter once initial folder list is ready, or self-heal if deleted
                var currentFilter = pendingRestoredFilter ?: _uiState.value.selectedFilter
                val hadPendingRestore = pendingRestoredFilter != null
                pendingRestoredFilter = null
                val resolvedFilter = resolvePersistedFilter(currentFilter, activeFoldersById)
                val filterHealed = resolvedFilter != currentFilter
                currentFilter = resolvedFilter
                if (filterHealed || (hadPendingRestore && currentFilter == NoteFilterKeys.ALL)) {
                    viewModelScope.launch {
                        repository.onboardingDataStore?.setActiveFolderFilter(null)
                    }
                }

                val currentSearch = _uiState.value.searchQuery
                val currentSort = _uiState.value.sortOrder
                val validSelection = _uiState.value.selectedNoteKeys.intersect(notesList.map { it.naturalKey }.toSet())
                val filtered = withContext(computeDispatcher) {
                    applyFilterAndSearch(
                        notes = notesList,
                        folders = foldersList,
                        foldersById = activeFoldersById,
                        query = currentSearch,
                        filter = currentFilter,
                        sortOrder = currentSort,
                        metaCache = nextMetaCache
                    )
                }

                _uiState.update {
                    it.copy(
                        notes = notesList,
                        filteredNotes = filtered,
                        folders = foldersList,
                        folderTree = folderTree,
                        foldersById = activeFoldersById,
                        unfiledCount = unfiledCount,
                        selectedFilter = currentFilter,
                        selectedNoteKeys = validSelection,
                        availableCourses = coursesMap.values.toList(),
                        availableInlineTags = inlineTags,
                        checklistCount = checklistCount,
                        inlineTagCounts = inlineTagCounts,
                        timetableClasses = entries,
                        userProgramme = programme,
                        isLoading = false
                    )
                }
            }
        }
    }

    private fun resolvePersistedFilter(filter: String, foldersById: Map<String, NoteFolder>): String {
        val activeFid = NoteFilterKeys.extractFolderId(filter)
        return if (activeFid != null && !foldersById.containsKey(activeFid)) {
            NoteFilterKeys.ALL
        } else {
            filter
        }
    }

    private fun persistActiveFolderFilter(filter: String) {
        val toPersist = if (filter == NoteFilterKeys.UNFILED || NoteFilterKeys.extractFolderId(filter) != null) {
            filter
        } else {
            null
        }
        viewModelScope.launch {
            repository.onboardingDataStore?.setActiveFolderFilter(toPersist)
        }
    }

    private fun buildDerivedMetaCache(
        notes: List<LectureNote>,
        previous: Map<String, NoteDerivedMeta>
    ): Map<String, NoteDerivedMeta> {
        val result = HashMap<String, NoteDerivedMeta>(notes.size)
        notes.forEach { note ->
            val cached = previous[note.naturalKey]
            if (cached != null && cached.content == note.content) {
                result[note.naturalKey] = cached
            } else {
                val tags = MarkdownUtils.extractInlineTags(note.content)
                result[note.naturalKey] = NoteDerivedMeta(
                    content = note.content,
                    courseCode = note.naturalKey.split("|").firstOrNull().orEmpty(),
                    inlineTags = tags,
                    inlineTagsLower = tags.map { it.lowercase(java.util.Locale.ROOT) },
                    hasChecklist = MarkdownUtils.countChecklistProgress(note.content) != null
                )
            }
        }
        return result
    }

    private fun scheduleFilterAndSort(
        notes: List<LectureNote>,
        folders: List<NoteFolder>,
        foldersById: Map<String, NoteFolder>,
        query: String,
        filter: String,
        sortOrder: NoteSortOrder
    ) {
        val metaSnapshot = derivedMetaCache
        filterJob?.cancel()
        if (notes.size <= 100) {
            val filtered = applyFilterAndSearch(
                notes = notes,
                folders = folders,
                foldersById = foldersById,
                query = query,
                filter = filter,
                sortOrder = sortOrder,
                metaCache = metaSnapshot
            )
            _uiState.update { latest ->
                if (latest.searchQuery == query && latest.selectedFilter == filter && latest.sortOrder == sortOrder) {
                    latest.copy(filteredNotes = filtered)
                } else latest
            }
            return
        }
        filterJob = viewModelScope.launch {
            val filtered = withContext(computeDispatcher) {
                applyFilterAndSearch(
                    notes = notes,
                    folders = folders,
                    foldersById = foldersById,
                    query = query,
                    filter = filter,
                    sortOrder = sortOrder,
                    metaCache = metaSnapshot
                )
            }
            _uiState.update { latest ->
                if (latest.searchQuery == query && latest.selectedFilter == filter && latest.sortOrder == sortOrder) {
                    latest.copy(filteredNotes = filtered)
                } else latest
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        val state = _uiState.value
        _uiState.update { it.copy(searchQuery = query) }
        scheduleFilterAndSort(state.notes, state.folders, state.foldersById, query, state.selectedFilter, state.sortOrder)
    }

    fun onFilterSelected(filter: String) {
        hasRestoredFolderFilter = true
        pendingRestoredFilter = null
        val state = _uiState.value
        _uiState.update { it.copy(selectedFilter = filter) }
        persistActiveFolderFilter(filter)
        scheduleFilterAndSort(state.notes, state.folders, state.foldersById, state.searchQuery, filter, state.sortOrder)
    }

    fun onSortOrderSelected(order: NoteSortOrder) {
        val state = _uiState.value
        _uiState.update { it.copy(sortOrder = order) }
        scheduleFilterAndSort(state.notes, state.folders, state.foldersById, state.searchQuery, state.selectedFilter, order)
    }

    fun onExplorerModeSelected(mode: NotesExplorerMode) {
        _uiState.update { it.copy(explorerMode = mode) }
        viewModelScope.launch {
            repository.onboardingDataStore?.setNotesExplorerMode(mode.prefValue)
        }
    }

    fun toggleFolderExpanded(folderId: String) {
        var nextIds: Set<String> = emptySet()
        _uiState.update { state ->
            val next = if (folderId in state.expandedFolderIds) state.expandedFolderIds - folderId else state.expandedFolderIds + folderId
            nextIds = next
            state.copy(expandedFolderIds = next)
        }
        viewModelScope.launch {
            repository.onboardingDataStore?.setExpandedFolderIds(nextIds)
        }
    }

    fun setFolderExpanded(folderId: String, expanded: Boolean) {
        val current = _uiState.value.expandedFolderIds
        val next = if (expanded) current + folderId else current - folderId
        if (next == current) return
        _uiState.update { it.copy(expandedFolderIds = next) }
        viewModelScope.launch {
            repository.onboardingDataStore?.setExpandedFolderIds(next)
        }
    }

    fun expandAllFolders() {
        val allIds = _uiState.value.folders.map { it.id }.toSet()
        _uiState.update { it.copy(expandedFolderIds = allIds) }
        viewModelScope.launch {
            repository.onboardingDataStore?.setExpandedFolderIds(allIds)
        }
    }

    fun collapseAllFolders() {
        _uiState.update { it.copy(expandedFolderIds = emptySet()) }
        viewModelScope.launch {
            repository.onboardingDataStore?.setExpandedFolderIds(emptySet())
        }
    }

    fun activeFolderIdForNewNote(): String? {
        val fid = NoteFilterKeys.extractFolderId(_uiState.value.selectedFilter) ?: return null
        return if (_uiState.value.foldersById.containsKey(fid)) fid else null
    }

    private fun applyFilterAndSearch(
        notes: List<LectureNote>,
        folders: List<NoteFolder>,
        foldersById: Map<String, NoteFolder>,
        query: String,
        filter: String,
        sortOrder: NoteSortOrder = NoteSortOrder.PINNED_FIRST,
        metaCache: Map<String, NoteDerivedMeta> = derivedMetaCache
    ): List<LectureNote> {
        val filterFolderId = NoteFilterKeys.extractFolderId(filter)
        val allowedFolderIds = if (filterFolderId != null) {
            NoteFolderTreeHelper.descendantIdsIncludingSelf(filterFolderId, folders)
        } else {
            emptySet()
        }

        val parsed = parseNoteSearchQuery(query)
        val cleanTextQuery = parsed.cleanTextQuery
        val folderTokensLower = parsed.folderTokens.map { it.lowercase(java.util.Locale.ROOT) }

        val matched = notes.filter { note ->
            val meta = metaCache[note.naturalKey]?.takeIf { it.content == note.content }
            val courseCode = meta?.courseCode ?: (note.naturalKey.split("|").firstOrNull().orEmpty())
            val noteFolderId = NoteFolderTreeHelper.effectiveFolderId(note, foldersById)
            val noteFolderPath = NoteFolderTreeHelper.folderPathString(noteFolderId, foldersById)
            val noteFolderPathLower = noteFolderPath.lowercase(java.util.Locale.ROOT)

            val matchesFilter = when {
                filter == NoteFilterKeys.ALL || filter.isBlank() -> true
                filter == NoteFilterKeys.PINNED -> note.isPinned
                filter == NoteFilterKeys.ALERTS -> note.alarmMinutes != null
                filter == NoteFilterKeys.CHECKLISTS -> meta?.hasChecklist ?: (MarkdownUtils.countChecklistProgress(note.content) != null)
                filter == NoteFilterKeys.UNFILED -> noteFolderId == null
                filterFolderId != null -> noteFolderId != null && noteFolderId in allowedFolderIds
                filter.startsWith("#") -> {
                    val tags = meta?.inlineTags ?: MarkdownUtils.extractInlineTags(note.content)
                    tags.any { it.equals(filter, ignoreCase = true) }
                }
                else -> courseCode.equals(filter, ignoreCase = true)
            }

            val matchesFolderToken = if (folderTokensLower.isEmpty()) {
                true
            } else {
                folderTokensLower.any { token ->
                    if (token == "unfiled") noteFolderId == null
                    else noteFolderPathLower.contains(token)
                }
            }

            val matchesSearch = if (cleanTextQuery.isEmpty()) {
                true
            } else {
                val tagsLower = meta?.inlineTagsLower
                    ?: MarkdownUtils.extractInlineTags(note.content).map { it.lowercase(java.util.Locale.ROOT) }
                note.title?.lowercase(java.util.Locale.ROOT)?.contains(cleanTextQuery) == true ||
                    note.content.lowercase(java.util.Locale.ROOT).contains(cleanTextQuery) ||
                    courseCode.lowercase(java.util.Locale.ROOT).contains(cleanTextQuery) ||
                    note.tag?.lowercase(java.util.Locale.ROOT)?.contains(cleanTextQuery) == true ||
                    note.attachedClass?.lowercase(java.util.Locale.ROOT)?.contains(cleanTextQuery) == true ||
                    note.attachmentName?.lowercase(java.util.Locale.ROOT)?.contains(cleanTextQuery) == true ||
                    noteFolderPathLower.contains(cleanTextQuery) ||
                    tagsLower.any { it.contains(cleanTextQuery) }
            }

            matchesFilter && matchesFolderToken && matchesSearch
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

    fun linkUnlinkedMention(sourceNoteKey: String, targetTitle: String) {
        viewModelScope.launch {
            try {
                val note = _uiState.value.notes.firstOrNull { it.naturalKey == sourceNoteKey }
                    ?: repository.dao.getNoteDirect(sourceNoteKey)
                    ?: return@launch
                val updatedContent = MarkdownUtils.linkFirstUnlinkedMention(note.content, targetTitle) ?: return@launch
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
                    isPinned = note.isPinned,
                    folderId = note.folderId,
                    preserveExistingFolder = true
                )
                _uiState.update {
                    it.copy(userMessage = "Linked \"${targetTitle.trim()}\" in ${note.title?.ifBlank { "note" } ?: "note"}")
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = "Failed to link mention: ${e.localizedMessage}")
                }
            }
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
                _uiState.update {
                    it.copy(
                        errorMessage = "Failed to update checklist: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    suspend fun loadAttachmentsForNote(noteKey: String): List<NoteAttachment> {
        return withContext(Dispatchers.IO) {
            repository.getAttachmentsForNoteSync(noteKey)
        }
    }

    /**
     * Quietly persists edits (or creates a new standalone note) in Room without closing the editor
     * or emitting a snackbar toast. Shares full alarm, folder, course-rekey, and WikiLink rename
     * parity with [saveInlineNoteUpdate]. Returns the resolved `naturalKey` on success, or `null`.
     */
    suspend fun autoSaveExistingNote(
        naturalKey: String,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?,
        folderId: String?,
        folderExplicitlySet: Boolean,
        attachments: List<NoteAttachment>? = null,
        allowRekey: Boolean = true,
        isInitialCreate: Boolean = false
    ): String? {
        return saveInlineNoteUpdate(
            naturalKey = naturalKey,
            courseCode = courseCode,
            title = title,
            content = content,
            alarmMinutes = alarmMinutes,
            tag = tag,
            attachedClass = attachedClass,
            attachmentName = attachmentName,
            attachmentPath = attachmentPath,
            folderId = folderId,
            folderExplicitlySet = folderExplicitlySet,
            attachments = attachments,
            allowRekey = allowRekey,
            isInitialCreate = isInitialCreate
        )
    }

    /**
     * Persists desktop inline editor edits with full course rekeying and [[WikiLink]] rename propagation.
     * Returns the resolved (possibly rekeyed) `naturalKey` on success, or `null` if persistence failed.
     */
    suspend fun saveInlineNoteUpdate(
        naturalKey: String,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?,
        folderId: String?,
        folderExplicitlySet: Boolean = false,
        attachments: List<NoteAttachment>? = null,
        allowRekey: Boolean = true,
        isInitialCreate: Boolean = false
    ): String? {
        return try {
            val normalizedCourse = courseCode.trim().ifBlank { "GEN101" }
            val existingNote = _uiState.value.notes.find { it.naturalKey == naturalKey }
                ?: repository.dao.getNoteDirect(naturalKey)
            val isStandaloneKey = isStandaloneNoteKey(naturalKey)
            val courseChangedOnStandalone = allowRekey &&
                existingNote != null &&
                isStandaloneKey &&
                !naturalKey.substringBefore("|").equals(normalizedCourse, ignoreCase = true)

            val targetKey = if (courseChangedOnStandalone) {
                "$normalizedCourse|Note|${System.currentTimeMillis()}"
            } else {
                naturalKey
            }

            val previousTitle = existingNote?.title?.trim().orEmpty()
            val resolvedTitle = title.trim().ifBlank { "Untitled Note" }
            val isPinned = existingNote?.isPinned ?: false
            val courseColor = _uiState.value.availableCourses
                .find { it.code.equals(normalizedCourse, ignoreCase = true) }?.color
                ?: existingNote?.colourTag
                ?: "#2563EB"
            val resolvedFolderId = if (folderExplicitlySet) folderId else (folderId ?: existingNote?.folderId)
            val resolvedPrimaryName = attachments?.firstOrNull()?.displayName ?: attachmentName
            val resolvedPrimaryPath = attachments?.firstOrNull()?.relativePath ?: attachmentPath

            var savedAlarm = alarmMinutes
            if (courseChangedOnStandalone) {
                classAlarmScheduler?.cancelClassAlarm(naturalKey)
            }
            if (alarmMinutes != null) {
                val entry = repository.getTimetableEntryByNaturalKey(targetKey)
                val schedulable = entry != null || !attachedClass.isNullOrBlank()
                if (!repository.etagStore.isNotificationsEnabled()) {
                    classAlarmScheduler?.cancelClassAlarm(targetKey)
                    if (!schedulable) {
                        savedAlarm = existingNote?.alarmMinutes
                    }
                } else if (classAlarmScheduler != null) {
                    val syntheticNote = LectureNote(
                        naturalKey = targetKey,
                        content = content,
                        updatedAt = System.currentTimeMillis(),
                        alarmMinutes = alarmMinutes,
                        title = resolvedTitle,
                        attachedClass = attachedClass
                    )
                    val optInSourceKey = if (courseChangedOnStandalone) naturalKey else targetKey
                    val isExplicitAlarm = repository.etagStore.isExplicitClassAlarm(optInSourceKey)
                    val scheduled = if (entry != null) {
                        classAlarmScheduler.scheduleClassAlarm(entry, alarmMinutes, isAlarm = isExplicitAlarm)
                    } else {
                        classAlarmScheduler.scheduleClassAlarmFromNote(syntheticNote, alarmMinutes, isAlarm = isExplicitAlarm)
                    }
                    if (!scheduled && entry == null && !classAlarmScheduler.hasSchedulableSchedule(syntheticNote)) {
                        savedAlarm = null
                        repository.etagStore.setExplicitClassAlarm(naturalKey, false)
                        repository.etagStore.setExplicitClassAlarm(targetKey, false)
                        classAlarmScheduler.cancelClassAlarm(targetKey)
                    } else if (courseChangedOnStandalone) {
                        repository.etagStore.setExplicitClassAlarm(targetKey, isExplicitAlarm)
                    }
                }
            } else {
                repository.etagStore.setExplicitClassAlarm(naturalKey, false)
                repository.etagStore.setExplicitClassAlarm(targetKey, false)
                classAlarmScheduler?.cancelClassAlarm(targetKey)
            }

            if (courseChangedOnStandalone) {
                val movedNote = LectureNote(
                    naturalKey = targetKey,
                    content = content,
                    updatedAt = System.currentTimeMillis(),
                    colourTag = courseColor,
                    alarmMinutes = savedAlarm,
                    title = resolvedTitle,
                    tag = tag,
                    attachedClass = attachedClass,
                    attachmentName = resolvedPrimaryName,
                    attachmentPath = resolvedPrimaryPath,
                    isPinned = isPinned,
                    isDeleted = false,
                    ownerId = existingNote?.ownerId,
                    folderId = resolvedFolderId
                )
                repository.rekeyNote(naturalKey, movedNote)
            } else {
                repository.saveNote(
                    naturalKey = targetKey,
                    content = content,
                    alarmMinutes = savedAlarm,
                    title = resolvedTitle,
                    tag = tag,
                    attachedClass = attachedClass,
                    attachmentName = resolvedPrimaryName,
                    attachmentPath = resolvedPrimaryPath,
                    colourTag = courseColor,
                    isPinned = isPinned,
                    folderId = resolvedFolderId,
                    preserveExistingFolder = !folderExplicitlySet
                )
            }

            if (attachments != null) {
                repository.replaceAttachmentsForNote(targetKey, attachments)
            }

            if (!isInitialCreate &&
                existingNote != null &&
                previousTitle.isNotBlank() &&
                !previousTitle.equals(resolvedTitle, ignoreCase = true)
            ) {
                repository.propagateWikiLinkRename(
                    excludeNoteKey = targetKey,
                    oldTitle = previousTitle,
                    newTitle = resolvedTitle
                )
            }

            targetKey
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Non-cancellable flush backed by [viewModelScope] so closing/switching tabs never loses unsaved edits.
     */
    fun flushInlineNoteUpdate(
        naturalKey: String,
        courseCode: String,
        title: String,
        content: String,
        alarmMinutes: Int?,
        tag: String?,
        attachedClass: String?,
        attachmentName: String?,
        attachmentPath: String?,
        folderId: String?,
        folderExplicitlySet: Boolean = false,
        attachments: List<NoteAttachment>? = null,
        allowRekey: Boolean = true,
        isInitialCreate: Boolean = false,
        onComplete: ((String?) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val savedKey = saveInlineNoteUpdate(
                naturalKey = naturalKey,
                courseCode = courseCode,
                title = title,
                content = content,
                alarmMinutes = alarmMinutes,
                tag = tag,
                attachedClass = attachedClass,
                attachmentName = attachmentName,
                attachmentPath = attachmentPath,
                folderId = folderId,
                folderExplicitlySet = folderExplicitlySet,
                attachments = attachments,
                allowRekey = allowRekey,
                isInitialCreate = isInitialCreate
            )
            onComplete?.invoke(savedKey)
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
        attachmentPath: String? = null,
        folderId: String? = null,
        folderExplicitlySet: Boolean = false,
        attachments: List<NoteAttachment>? = null,
        context: Context? = null
    ) {
        viewModelScope.launch {
            try {
                val normalizedCourse = courseCode.trim().ifBlank { "GEN101" }
                val isStandaloneKey = !naturalKey.isNullOrBlank() && isStandaloneNoteKey(naturalKey)
                val courseChangedOnStandalone = isStandaloneKey &&
                    !naturalKey!!.substringBefore("|").equals(normalizedCourse, ignoreCase = true)

                val key = when {
                    naturalKey.isNullOrBlank() -> "$normalizedCourse|Note|${System.currentTimeMillis()}"
                    courseChangedOnStandalone -> "$normalizedCourse|Note|${System.currentTimeMillis()}"
                    else -> naturalKey
                }

                // Preserve pinned state and capture old title for WikiLink rename propagation
                val existingNote = if (!naturalKey.isNullOrBlank()) {
                    _uiState.value.notes.find { it.naturalKey == naturalKey }
                } else null
                val previousTitle = existingNote?.title?.trim().orEmpty()
                val resolvedTitle = title.trim().ifBlank { "Untitled Note" }
                val isPinned = existingNote?.isPinned ?: false

                // Pick color for course
                val courseColor = _uiState.value.availableCourses.find { it.code.equals(normalizedCourse, ignoreCase = true) }?.color ?: "#2563EB"
                val resolvedPrimaryName = attachments?.firstOrNull()?.displayName ?: attachmentName
                val resolvedPrimaryPath = attachments?.firstOrNull()?.relativePath ?: attachmentPath

                var savedAlarmMinutes = alarmMinutes
                var alarmStatusNote: String? = null

                if (courseChangedOnStandalone) {
                    classAlarmScheduler?.cancelClassAlarm(naturalKey)
                }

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
                            title = resolvedTitle,
                            attachedClass = attachedClass
                        )
                        val optInSourceKey = if (courseChangedOnStandalone) naturalKey else key
                        val isExplicitAlarm = repository.etagStore.isExplicitClassAlarm(optInSourceKey)
                        val kind = if (isExplicitAlarm) "Alarm" else "Reminder"
                        val scheduled = if (entry != null) {
                            classAlarmScheduler.scheduleClassAlarm(entry, alarmMinutes, isAlarm = isExplicitAlarm)
                        } else {
                            classAlarmScheduler.scheduleClassAlarmFromNote(syntheticNote, alarmMinutes, isAlarm = isExplicitAlarm)
                        }
                        if (scheduled) {
                            val academicContext = com.lectures.features.calendar.AcademicCalendarEngine.getCurrentAcademicContext()
                            alarmStatusNote = if (academicContext.isLecturesPaused) {
                                "Note saved • $kind queued (${alarmMinutes}m before, resumes ${academicContext.phase.resumePhrase})"
                            } else {
                                "Note saved • $kind set (${alarmMinutes}m before)"
                            }
                        } else if (entry != null || classAlarmScheduler.hasSchedulableSchedule(syntheticNote)) {
                            alarmStatusNote = "Note saved • $kind saved (awaiting next semester calendar)"
                        } else {
                            savedAlarmMinutes = null
                            naturalKey?.let { repository.etagStore.setExplicitClassAlarm(it, false) }
                            repository.etagStore.setExplicitClassAlarm(key, false)
                            classAlarmScheduler.cancelClassAlarm(key)
                            alarmStatusNote = "Note saved (attach a timetable class to arm reminders)"
                        }
                    } else {
                        val optInSourceKey = if (courseChangedOnStandalone) naturalKey ?: key else key
                        val isExplicitAlarm = repository.etagStore.isExplicitClassAlarm(optInSourceKey)
                        val kind = if (isExplicitAlarm) "Alarm" else "Reminder"
                        alarmStatusNote = "Note saved • $kind set (${alarmMinutes}m before)"
                    }
                } else {
                    naturalKey?.let { repository.etagStore.setExplicitClassAlarm(it, false) }
                    repository.etagStore.setExplicitClassAlarm(key, false)
                    classAlarmScheduler?.cancelClassAlarm(key)
                }

                val resolvedFolderId = if (folderExplicitlySet) folderId else (folderId ?: existingNote?.folderId)

                if (courseChangedOnStandalone) {
                    val movedNote = LectureNote(
                        naturalKey = key,
                        content = content,
                        updatedAt = System.currentTimeMillis(),
                        colourTag = courseColor,
                        alarmMinutes = savedAlarmMinutes,
                        title = resolvedTitle,
                        tag = tag,
                        attachedClass = attachedClass,
                        attachmentName = resolvedPrimaryName,
                        attachmentPath = resolvedPrimaryPath,
                        isPinned = isPinned,
                        isDeleted = false,
                        ownerId = existingNote?.ownerId,
                        folderId = resolvedFolderId
                    )
                    repository.rekeyNote(naturalKey, movedNote)
                } else {
                    repository.saveNote(
                        naturalKey = key,
                        content = content,
                        alarmMinutes = savedAlarmMinutes,
                        title = resolvedTitle,
                        tag = tag,
                        attachedClass = attachedClass,
                        attachmentName = resolvedPrimaryName,
                        attachmentPath = resolvedPrimaryPath,
                        colourTag = courseColor,
                        isPinned = isPinned,
                        folderId = resolvedFolderId,
                        preserveExistingFolder = !folderExplicitlySet
                    )
                }

                if (attachments != null) {
                    val unreferencedPaths = repository.replaceAttachmentsForNote(key, attachments)
                    if (context != null && unreferencedPaths.isNotEmpty()) {
                        val appCtx = context.applicationContext
                        withContext(Dispatchers.IO) {
                            unreferencedPaths.forEach { AttachmentStore.delete(appCtx, it) }
                        }
                    }
                }

                val updatedLinkCount = if (existingNote != null &&
                    previousTitle.isNotBlank() &&
                    !previousTitle.equals(resolvedTitle, ignoreCase = true)
                ) {
                    repository.propagateWikiLinkRename(
                        excludeNoteKey = key,
                        oldTitle = previousTitle,
                        newTitle = resolvedTitle
                    )
                } else 0

                val baseMessage = alarmStatusNote
                    ?: if (courseChangedOnStandalone) "Note moved to $normalizedCourse" else "Note saved successfully"
                val finalMessage = if (updatedLinkCount > 0) {
                    val suffix = if (updatedLinkCount == 1) "1 linked note" else "$updatedLinkCount linked notes"
                    "$baseMessage • Updated $suffix"
                } else {
                    baseMessage
                }

                _uiState.update {
                    it.copy(
                        userMessage = finalMessage,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Failed to save note: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    internal fun importMarkdownNotes(
        items: List<ParsedMarkdownImport>,
        fallbackCourseCode: String,
        folderId: String?,
        skippedCount: Int = 0,
        failureReason: String? = null,
        onComplete: (createdKeys: List<String>) -> Unit = {}
    ) {
        if (items.isEmpty()) {
            if (skippedCount > 0) {
                _uiState.update {
                    it.copy(errorMessage = failureReason ?: "No compatible Markdown files were imported")
                }
            }
            return
        }
        viewModelScope.launch {
            val createdKeys = mutableListOf<String>()
            val baseTime = System.currentTimeMillis()
            val validCourses = _uiState.value.availableCourses
            val defaultCourse = fallbackCourseCode.trim().ifBlank {
                validCourses.firstOrNull()?.code ?: "GEN101"
            }
            items.forEachIndexed { idx, parsed ->
                val resolvedCourse = parsed.courseCode
                    ?.takeIf { code -> validCourses.any { it.code.equals(code, ignoreCase = true) } }
                    ?: parsed.courseCode
                    ?: defaultCourse
                val courseColor = validCourses
                    .find { it.code.equals(resolvedCourse, ignoreCase = true) }?.color
                    ?: "#2563EB"
                val key = "$resolvedCourse|Note|${baseTime + idx}"
                runCatching {
                    repository.saveNote(
                        naturalKey = key,
                        content = parsed.content,
                        alarmMinutes = null,
                        title = parsed.title.ifBlank { "Untitled Note" },
                        tag = parsed.tag?.ifBlank { "Lecture" } ?: "Lecture",
                        attachedClass = null,
                        attachmentName = null,
                        attachmentPath = null,
                        colourTag = courseColor,
                        isPinned = parsed.isPinned,
                        folderId = folderId,
                        preserveExistingFolder = false
                    )
                    createdKeys.add(key)
                }
            }
            if (createdKeys.isNotEmpty()) {
                val baseMsg = if (createdKeys.size == 1) {
                    "Imported \"${items.first().title}\""
                } else {
                    "Imported ${createdKeys.size} Markdown notes"
                }
                val finalMsg = if (skippedCount > 0) "$baseMsg ($skippedCount skipped)" else baseMsg
                _uiState.update { it.copy(userMessage = finalMsg, errorMessage = null) }
            } else {
                _uiState.update { it.copy(errorMessage = "Could not import Markdown file(s)") }
            }
            onComplete(createdKeys)
        }
    }

    fun togglePin(naturalKey: String) {
        viewModelScope.launch {
            try {
                repository.togglePinNote(naturalKey)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Failed to toggle pin: ${e.localizedMessage}"
                    )
                }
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
                val snapshot = _uiState.value.notes.firstOrNull { it.naturalKey == naturalKey }
                val wasExplicitAlarm = snapshot?.alarmMinutes != null &&
                    repository.etagStore.isExplicitClassAlarm(naturalKey)
                lastDeletedWasExplicitAlarm = wasExplicitAlarm
                classAlarmScheduler?.cancelClassAlarm(naturalKey)
                // Soft-delete preserves backing attachment files so notes stay 100% restorable from Trash.
                repository.deleteNote(naturalKey)
                pendingDeleteAttachmentPath = null
                pendingDeleteAppContext = null

                _uiState.update {
                    it.copy(
                        lastDeletedNote = snapshot,
                        userMessage = "Moved to Trash (kept for 30 days)",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Failed to delete note: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    fun restoreTrashedNote(naturalKey: String) {
        viewModelScope.launch {
            try {
                repository.restoreNoteByKey(naturalKey)
                _uiState.update {
                    it.copy(
                        userMessage = "Note restored from Trash",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = "Failed to restore note: ${e.localizedMessage}")
                }
            }
        }
    }

    fun permanentlyDeleteTrashedNote(naturalKey: String, context: Context) {
        viewModelScope.launch {
            try {
                val appCtx = context.applicationContext
                val orphanPaths = withContext(Dispatchers.IO) {
                    repository.permanentlyDeleteTrashedNote(naturalKey)
                }
                if (orphanPaths.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        orphanPaths.forEach { AttachmentStore.delete(appCtx, it) }
                    }
                }
                _uiState.update {
                    it.copy(
                        userMessage = "Note permanently deleted",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = "Failed to delete note: ${e.localizedMessage}")
                }
            }
        }
    }

    fun emptyTrash(context: Context) {
        viewModelScope.launch {
            try {
                val appCtx = context.applicationContext
                val orphanPaths = withContext(Dispatchers.IO) {
                    repository.emptyTrash()
                }
                if (orphanPaths.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        orphanPaths.forEach { AttachmentStore.delete(appCtx, it) }
                    }
                }
                _uiState.update {
                    it.copy(
                        userMessage = "Trash emptied",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(errorMessage = "Failed to empty Trash: ${e.localizedMessage}")
                }
            }
        }
    }

    fun purgeExpiredTrash(context: Context) {
        viewModelScope.launch {
            try {
                val appCtx = context.applicationContext
                val (_, orphanPaths) = withContext(Dispatchers.IO) {
                    repository.purgeExpiredTrashedNotes()
                }
                if (orphanPaths.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        orphanPaths.forEach { AttachmentStore.delete(appCtx, it) }
                    }
                }
            } catch (_: Exception) {
                // Non-critical housekeeping; retry on next Notes visit.
            }
        }
    }

    fun undoDeleteNote() {
        val target = _uiState.value.lastDeletedNote ?: return
        val restoreAsExplicitAlarm = lastDeletedWasExplicitAlarm
        viewModelScope.launch {
            try {
                pendingDeleteAttachmentPath = null
                pendingDeleteAppContext = null
                lastDeletedWasExplicitAlarm = false
                repository.restoreNote(target)
                if (target.alarmMinutes != null) {
                    if (restoreAsExplicitAlarm) {
                        repository.etagStore.setExplicitClassAlarm(target.naturalKey, true)
                    }
                    if (repository.etagStore.isNotificationsEnabled()) {
                        val isExplicitAlarm = repository.etagStore.isExplicitClassAlarm(target.naturalKey)
                        val entry = repository.getTimetableEntryByNaturalKey(target.naturalKey)
                        if (entry != null) {
                            classAlarmScheduler?.scheduleClassAlarm(entry, target.alarmMinutes, isAlarm = isExplicitAlarm)
                        } else {
                            classAlarmScheduler?.scheduleClassAlarmFromNote(target, target.alarmMinutes, isAlarm = isExplicitAlarm)
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        lastDeletedNote = null,
                        userMessage = "Note restored",
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Failed to restore note: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    private suspend fun flushPendingDeletedAttachment() {
        val path = pendingDeleteAttachmentPath
        val ctx = pendingDeleteAppContext
        pendingDeleteAttachmentPath = null
        pendingDeleteAppContext = null
        if (ctx != null && !path.isNullOrBlank()) {
            val stillReferenced = _uiState.value.notes.any { it.attachmentPath == path }
            if (!stillReferenced) {
                withContext(Dispatchers.IO) {
                    AttachmentStore.delete(ctx, path)
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // First-class Folder CRUD, Safe Delete & Bulk Selection Actions
    // -------------------------------------------------------------------------

    fun createFolder(
        name: String,
        parentId: String? = null,
        colorHex: String? = null,
        onResult: ((Result<NoteFolder>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val result = repository.createFolder(name = name, parentId = parentId, colorHex = colorHex)
            result.onSuccess { created ->
                if (parentId != null) {
                    setFolderExpanded(parentId, true)
                }
                _uiState.update {
                    it.copy(
                        userMessage = "Created folder \"${created.name}\"",
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        errorMessage = err.message ?: "Could not create folder."
                    )
                }
            }
            onResult?.invoke(result)
        }
    }

    fun renameOrRecolorFolder(
        folderId: String,
        newName: String,
        newColorHex: String?,
        onResult: ((Result<NoteFolder>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val result = repository.renameOrRecolorFolder(folderId, newName, newColorHex)
            result.onSuccess { updated ->
                _uiState.update {
                    it.copy(
                        userMessage = "Updated folder \"${updated.name}\"",
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        errorMessage = err.message ?: "Could not update folder."
                    )
                }
            }
            onResult?.invoke(result)
        }
    }

    fun moveFolder(
        folderId: String,
        newParentId: String?,
        onResult: ((Result<NoteFolder>) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val result = repository.moveFolder(folderId, newParentId)
            result.onSuccess { moved ->
                if (newParentId != null) {
                    setFolderExpanded(newParentId, true)
                }
                val dest = if (newParentId != null) _uiState.value.foldersById[newParentId]?.name ?: "folder" else "Root"
                _uiState.update {
                    it.copy(
                        userMessage = "Moved \"${moved.name}\" to $dest",
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        errorMessage = err.message ?: "Could not move folder."
                    )
                }
            }
            onResult?.invoke(result)
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            val snapshot = repository.deleteFolderSafely(folderId)
            if (snapshot != null) {
                val activeFid = NoteFilterKeys.extractFolderId(_uiState.value.selectedFilter)
                val nextFilter = if (activeFid == folderId) {
                    snapshot.folder.parentId?.let { NoteFilterKeys.forFolder(it) } ?: NoteFilterKeys.ALL
                } else {
                    _uiState.value.selectedFilter
                }
                val noteCount = snapshot.previousNoteKeys.size
                val noteLabel = when (noteCount) {
                    0 -> ""
                    1 -> " · 1 note moved safely"
                    else -> " · $noteCount notes moved safely"
                }
                if (activeFid == folderId) {
                    persistActiveFolderFilter(nextFilter)
                }
                flushPendingDeletedAttachment()
                _uiState.update {
                    it.copy(
                        selectedFilter = nextFilter,
                        lastDeletedNote = null,
                        lastMoveUndo = null,
                        lastDeletedFolder = snapshot,
                        userMessage = "Deleted \"${snapshot.folder.name}\"$noteLabel",
                        errorMessage = null
                    )
                }
            }
        }
    }

    fun undoDeleteFolder() {
        val snapshot = _uiState.value.lastDeletedFolder ?: return
        viewModelScope.launch {
            repository.restoreDeletedFolder(snapshot)
            _uiState.update {
                it.copy(
                    lastDeletedFolder = null,
                    userMessage = "Restored folder \"${snapshot.folder.name}\"",
                    errorMessage = null
                )
            }
        }
    }

    fun moveNoteToFolder(naturalKey: String, folderId: String?) {
        moveNotesToFolder(listOf(naturalKey), folderId)
    }

    fun moveNotesToFolder(naturalKeys: List<String>, folderId: String?) {
        if (naturalKeys.isEmpty()) return
        viewModelScope.launch {
            val previous = repository.moveNotesToFolder(naturalKeys, folderId)
            if (previous.isEmpty()) return@launch
            val changedCount = previous.count { (_, oldFid) -> oldFid != folderId }
            if (changedCount == 0) {
                _uiState.update { it.copy(selectedNoteKeys = emptySet()) }
                return@launch
            }
            val destLabel = if (folderId != null) {
                _uiState.value.foldersById[folderId]?.name ?: "folder"
            } else {
                "Unfiled"
            }
            if (folderId != null) {
                setFolderExpanded(folderId, true)
            }
            flushPendingDeletedAttachment()
            val msg = if (changedCount == 1) "Moved note to $destLabel" else "Moved $changedCount notes to $destLabel"
            _uiState.update {
                it.copy(
                    selectedNoteKeys = emptySet(),
                    lastDeletedNote = null,
                    lastDeletedFolder = null,
                    lastMoveUndo = MoveNotesUndoSnapshot(previous, destLabel),
                    userMessage = msg,
                    errorMessage = null
                )
            }
        }
    }

    fun undoLastMove() {
        val snapshot = _uiState.value.lastMoveUndo ?: return
        viewModelScope.launch {
            repository.restoreNotesFolderAssignments(snapshot.previousFolderByNoteKey)
            _uiState.update {
                it.copy(
                    lastMoveUndo = null,
                    userMessage = "Move undone",
                    errorMessage = null
                )
            }
        }
    }

    fun toggleNoteSelection(naturalKey: String) {
        _uiState.update { state ->
            val current = state.selectedNoteKeys
            val next = if (naturalKey in current) current - naturalKey else current + naturalKey
            state.copy(selectedNoteKeys = next)
        }
    }

    fun selectNoteRange(targetKey: String) {
        _uiState.update { state ->
            val visibleKeys = state.filteredNotes.map { it.naturalKey }
            val current = state.selectedNoteKeys
            val anchorKey = current.lastOrNull()
            if (anchorKey == null) {
                state.copy(selectedNoteKeys = setOf(targetKey))
            } else {
                val a = visibleKeys.indexOf(anchorKey)
                val b = visibleKeys.indexOf(targetKey)
                if (a == -1 || b == -1) {
                    val next = if (targetKey in current) current - targetKey else current + targetKey
                    state.copy(selectedNoteKeys = next)
                } else {
                    val range = visibleKeys.subList(minOf(a, b), maxOf(a, b) + 1)
                    state.copy(selectedNoteKeys = current + range)
                }
            }
        }
    }

    fun clearSelection() {
        _uiState.update { state ->
            if (state.selectedNoteKeys.isNotEmpty()) state.copy(selectedNoteKeys = emptySet()) else state
        }
    }

    fun bulkPinSelected(pinned: Boolean) {
        val keys = _uiState.value.selectedNoteKeys.toList()
        if (keys.isEmpty()) return
        viewModelScope.launch {
            val snapshotByKey = _uiState.value.notes.associateBy { it.naturalKey }
            val keysToToggle = keys.filter { key ->
                val note = snapshotByKey[key]
                note != null && note.isPinned != pinned
            }
            keysToToggle.forEach { key ->
                repository.togglePinNote(key)
            }
            val changedCount = keysToToggle.size
            val msg = when {
                changedCount == 0 && pinned -> "Selected notes are already pinned"
                changedCount == 0 -> "Selected notes are already unpinned"
                pinned -> "Pinned $changedCount note(s)"
                else -> "Unpinned $changedCount note(s)"
            }
            _uiState.update {
                it.copy(
                    selectedNoteKeys = emptySet(),
                    userMessage = msg
                )
            }
        }
    }

    fun clearFeedback() {
        val hadPendingDelete = pendingDeleteAttachmentPath != null
        _uiState.update {
            it.copy(
                userMessage = null,
                errorMessage = null,
                lastDeletedNote = null,
                lastDeletedFolder = null,
                lastMoveUndo = null
            )
        }
        if (hadPendingDelete) {
            viewModelScope.launch { flushPendingDeletedAttachment() }
        }
    }

    override fun onCleared() {
        val path = pendingDeleteAttachmentPath
        val ctx = pendingDeleteAppContext
        pendingDeleteAttachmentPath = null
        pendingDeleteAppContext = null
        if (ctx != null && !path.isNullOrBlank()) {
            AttachmentStore.delete(ctx, path)
        }
        super.onCleared()
    }

    companion object {
        internal const val AUTO_SAVE_INTERVAL_MS = 2000L

        internal fun isStandaloneNoteKey(naturalKey: String): Boolean {
            val parts = naturalKey.split("|")
            return parts.size == 3 && parts[1] == "Note"
        }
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
