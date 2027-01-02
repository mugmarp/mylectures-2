package com.lectures.features.timetable.data

import com.lectures.core.database.AssignmentDao
import com.lectures.core.database.CustomEventDao
import com.lectures.core.database.NoteAttachmentDao
import com.lectures.core.database.NoteFolderDao
import com.lectures.core.database.TimetableDao
import com.lectures.features.onboarding.OnboardingDataStore
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.features.timetable.domain.TimetableEntry
import com.lectures.features.timetable.domain.TimetableMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

enum class ResetSyncStatus {
    LOCAL_ONLY,
    CLOUD_SYNCED,
    QUEUED_OFFLINE
}

class TimetableRepository(
    val dao: TimetableDao,
    private val eventDao: CustomEventDao,
    private val assignmentDao: AssignmentDao,
    val etagStore: ETagStore,
    val onboardingDataStore: OnboardingDataStore? = null,
    val syncRepository: com.lectures.core.sync.SyncRepository? = null,
    val userSettingsSyncManager: com.lectures.core.sync.UserSettingsSyncManager = com.lectures.core.sync.UserSettingsSyncManager(etagStore, onboardingDataStore),
    private val currentUserIdProvider: () -> String? = {
        runCatching { com.lectures.core.auth.AuthRepository.getInstance().currentUser.value?.uid }.getOrNull()
    },
    private val settingsAutoPushScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    val folderDao: NoteFolderDao? = null,
    val attachmentDao: NoteAttachmentDao? = null
) {
    suspend fun performFullUserSync(userId: String): com.lectures.core.sync.SyncMergeStats? {
        return syncRepository?.performFullUserSync(userId, userSettingsSyncManager)
    }

    suspend fun pushCurrentSettingsIfSignedIn(): Result<Unit>? {
        val uid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return null
        val sync = syncRepository ?: return null
        val payload = userSettingsSyncManager.exportCurrentSettings()
        return sync.pushSettingsToCloud(payload, uid)
    }

    private val notePushJobs = ConcurrentHashMap<String, Job>()
    private val folderPushJobs = ConcurrentHashMap<String, Job>()
    private val eventPushJobs = ConcurrentHashMap<Long, Job>()
    private val assignmentPushJobs = ConcurrentHashMap<Long, Job>()

    private fun scheduleSettingsAutoPush() {
        val uid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return
        if (syncRepository == null) return
        settingsAutoPushScope.launch {
            val payload = userSettingsSyncManager.exportCurrentSettings()
            syncRepository.pushSettingsToCloud(payload, uid)
        }
    }

    private fun scheduleNoteAutoPush(naturalKey: String) {
        val scheduledUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return
        val sync = syncRepository ?: return
        if (naturalKey.isBlank()) return
        val job = settingsAutoPushScope.launch {
            try {
                delay(AUTO_PUSH_DEBOUNCE_MS)
                val currentUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return@launch
                if (currentUid != scheduledUid) return@launch
                val latest = dao.getNoteRawDirect(naturalKey) ?: return@launch
                if (latest.ownerId != null && latest.ownerId != currentUid) return@launch
                sync.pushNoteToCloud(latest.copy(ownerId = currentUid), currentUid)
            } catch (e: CancellationException) {
                throw e
            }
        }
        notePushJobs.put(naturalKey, job)?.cancel()
        job.invokeOnCompletion { notePushJobs.remove(naturalKey, job) }
    }

    private fun scheduleFolderAutoPush(folderId: String) {
        val scheduledUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return
        val sync = syncRepository ?: return
        val fDao = folderDao ?: return
        if (folderId.isBlank()) return
        val job = settingsAutoPushScope.launch {
            try {
                delay(AUTO_PUSH_DEBOUNCE_MS)
                val currentUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return@launch
                if (currentUid != scheduledUid) return@launch
                val latest = fDao.getRawById(folderId) ?: return@launch
                if (latest.ownerId != null && latest.ownerId != currentUid) return@launch
                sync.pushFolderToCloud(latest.copy(ownerId = currentUid), currentUid)
            } catch (e: CancellationException) {
                throw e
            }
        }
        folderPushJobs.put(folderId, job)?.cancel()
        job.invokeOnCompletion { folderPushJobs.remove(folderId, job) }
    }

    private fun scheduleNotesBatchAutoPush(naturalKeys: List<String>) {
        if (naturalKeys.isEmpty()) return
        val scheduledUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return
        val sync = syncRepository ?: return
        settingsAutoPushScope.launch {
            try {
                delay(AUTO_PUSH_DEBOUNCE_MS + 100L)
                // Wait for any in-flight folder push (e.g. Undo restore rescheduled after delete)
                // so notes never arrive on the cloud referencing a still-tombstoned folder.
                var initialNotes = naturalKeys.distinct().mapNotNull { key ->
                    val n = dao.getNoteRawDirect(key) ?: return@mapNotNull null
                    if (n.ownerId != null && n.ownerId != scheduledUid) return@mapNotNull null
                    n
                }
                val referencedFolderIds = initialNotes.mapNotNull { it.folderId }.distinct()
                val pendingFolderJobs = referencedFolderIds.mapNotNull { folderPushJobs[it] }
                if (pendingFolderJobs.isNotEmpty()) {
                    pendingFolderJobs.forEach { it.join() }
                }
                val currentUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return@launch
                if (currentUid != scheduledUid) return@launch
                val notes = if (pendingFolderJobs.isNotEmpty()) {
                    naturalKeys.distinct().mapNotNull { key ->
                        val n = dao.getNoteRawDirect(key) ?: return@mapNotNull null
                        if (n.ownerId != null && n.ownerId != currentUid) return@mapNotNull null
                        n.copy(ownerId = currentUid)
                    }
                } else {
                    initialNotes.map { it.copy(ownerId = currentUid) }
                }
                if (notes.isNotEmpty()) {
                    sync.pushNotesBatchToCloud(notes, currentUid)
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    private fun scheduleEventAutoPush(id: Long) {
        val scheduledUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return
        val sync = syncRepository ?: return
        if (id <= 0L) return
        val job = settingsAutoPushScope.launch {
            try {
                delay(AUTO_PUSH_DEBOUNCE_MS)
                val currentUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return@launch
                if (currentUid != scheduledUid) return@launch
                val latest = eventDao.getById(id) ?: return@launch
                if (latest.ownerId != null && latest.ownerId != currentUid) return@launch
                sync.pushEventToCloud(latest.copy(ownerId = currentUid), currentUid)
            } catch (e: CancellationException) {
                throw e
            }
        }
        eventPushJobs.put(id, job)?.cancel()
        job.invokeOnCompletion { eventPushJobs.remove(id, job) }
    }

    private fun scheduleAssignmentAutoPush(id: Long) {
        val scheduledUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return
        val sync = syncRepository ?: return
        if (id <= 0L) return
        val job = settingsAutoPushScope.launch {
            try {
                delay(AUTO_PUSH_DEBOUNCE_MS)
                val currentUid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return@launch
                if (currentUid != scheduledUid) return@launch
                val latest = assignmentDao.getById(id) ?: return@launch
                if (latest.ownerId != null && latest.ownerId != currentUid) return@launch
                sync.pushAssignmentToCloud(latest.copy(ownerId = currentUid), currentUid)
            } catch (e: CancellationException) {
                throw e
            }
        }
        assignmentPushJobs.put(id, job)?.cancel()
        job.invokeOnCompletion { assignmentPushJobs.remove(id, job) }
    }

    companion object {
        private const val AUTO_PUSH_DEBOUNCE_MS = 400L
    }

    private data class ScheduleQueryParams(
        val cleanProgramme: String,
        val officialCode: String,
        val alias: String?,
        val specialization: String?
    )

    private fun resolveScheduleQueryParams(programme: String): ScheduleQueryParams? {
        val clean = programme.trim()
        if (clean.isEmpty()) return null
        val parts = clean.split(Regex("[\\s-]+")).filter { it.isNotEmpty() }
        val rawCode = parts.firstOrNull()?.uppercase(java.util.Locale.ROOT)?.replace(Regex("[^A-Z]"), "") ?: ""
        val officialCode = TimetableMatcher.CODE_ALIASES[rawCode] ?: rawCode
        val alias = if (officialCode != rawCode) rawCode else {
            TimetableMatcher.CODE_ALIASES.entries.firstOrNull { it.value == officialCode }?.key
        }

        val parsed = TimetableMatcher.parseGroupParts(clean)
        val specialization = when {
            clean.contains("Biology-Chemistry", ignoreCase = true) -> "Biology-Chemistry"
            clean.contains("Chemistry- Maths", ignoreCase = true) -> "Chemistry- Maths"
            clean.contains("Physics-Maths", ignoreCase = true) -> "Physics-Maths"
            parsed != null && parsed.subject.isNotBlank() -> {
                val s = parsed.subject
                if (s.startsWith("BIOLOG")) "BIOLOG" else s.split(" ").firstOrNull() ?: s
            }
            else -> null
        }
        return ScheduleQueryParams(clean, officialCode, alias, specialization)
    }

    fun getLocalSchedule(programme: String): Flow<List<TimetableEntry>> {
        val params = resolveScheduleQueryParams(programme) ?: return flowOf(emptyList())
        return dao.getScheduleCandidates(
            params.cleanProgramme,
            params.officialCode,
            params.alias,
            params.specialization
        ).map { candidates ->
            val matched = candidates.filter { TimetableMatcher.entryMatchesGroup(it, params.cleanProgramme) }
            TimetableMatcher.deduplicateEntries(matched, params.cleanProgramme)
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    suspend fun getLocalScheduleSync(programme: String): List<TimetableEntry> {
        val params = resolveScheduleQueryParams(programme) ?: return emptyList()
        val candidates = dao.getScheduleCandidatesSync(
            params.cleanProgramme,
            params.officialCode,
            params.alias,
            params.specialization
        )
        val matched = candidates.filter { TimetableMatcher.entryMatchesGroup(it, params.cleanProgramme) }
        return TimetableMatcher.deduplicateEntries(matched, params.cleanProgramme)
    }

    fun getInitialProgramme(): String? {
        return etagStore.getSavedProgramme()
    }

    fun isOnboardingCompleted(): Boolean {
        return etagStore.isOnboardingCompleted()
    }

    fun getAllEntries(): Flow<List<TimetableEntry>> = dao.getAllEntries()

    fun getScheduleForDay(day: String): Flow<List<TimetableEntry>> = dao.getScheduleForDay(day)

    suspend fun getScheduleForDaySync(day: String): List<TimetableEntry> = dao.getScheduleForDaySync(day)

    fun getAllProgrammeGroups(): Flow<List<String>> = dao.getAllProgrammeGroups()

    fun getAvailableCohortsForProgramme(programmeCode: String): Flow<List<String>> =
        dao.getAvailableCohortsForProgramme(programmeCode)

    suspend fun getAvailableCohortsForProgrammeSync(programmeCode: String): List<String> =
        dao.getAvailableCohortsForProgrammeSync(programmeCode)

    fun getCohortCounts(programmeCode: String): Flow<Map<String, Int>> =
        dao.getCohortCounts(programmeCode).map { list -> list.associate { it.cohort to it.count } }

    suspend fun getCohortCountsSync(programmeCode: String): Map<String, Int> =
        dao.getCohortCountsSync(programmeCode).associate { it.cohort to it.count }

    fun getAllNotes(): Flow<List<LectureNote>> = dao.getAllNotes()

    fun getActiveNotesCount(): Flow<Int> = dao.getActiveNotesCount()

    fun getNote(naturalKey: String): Flow<LectureNote?> = dao.getNoteForKey(naturalKey)

    fun getCustomEvents(): Flow<List<CustomEvent>> = eventDao.getAll()

    fun getActiveCustomEventsCount(): Flow<Int> = eventDao.getActiveCount()

    fun getActiveAssignmentsCount(): Flow<Int> = assignmentDao.getActiveCount()

    suspend fun getCustomEventsSync(): List<CustomEvent> = eventDao.getAllActiveSync()

    suspend fun getCustomEventByIdSync(id: Long): CustomEvent? = eventDao.getById(id)

    suspend fun saveCustomEvent(event: CustomEvent): Long {
        val rowId = eventDao.upsert(
            event.copy(
                updatedAt = System.currentTimeMillis(),
                ownerId = event.ownerId ?: currentUserIdProvider()
            )
        )
        val resolvedId = if (event.id > 0L) event.id else rowId
        if (resolvedId > 0L) {
            scheduleEventAutoPush(resolvedId)
        }
        return rowId
    }

    suspend fun deleteCustomEvent(id: Long) {
        eventDao.softDelete(id)
        if (id > 0L) {
            scheduleEventAutoPush(id)
        }
    }

    fun getAssignments(): Flow<List<Assignment>> = assignmentDao.getAll()

    suspend fun getAssignmentsSync(): List<Assignment> = assignmentDao.getAllActiveSync()

    suspend fun getAssignmentByIdSync(id: Long): Assignment? = assignmentDao.getById(id)

    suspend fun saveAssignment(assignment: Assignment): Long {
        val rowId = assignmentDao.upsert(
            assignment.copy(
                updatedAt = System.currentTimeMillis(),
                ownerId = assignment.ownerId ?: currentUserIdProvider()
            )
        )
        val resolvedId = if (assignment.id > 0L) assignment.id else rowId
        if (resolvedId > 0L) {
            scheduleAssignmentAutoPush(resolvedId)
        }
        return rowId
    }

    suspend fun updateAssignmentCompletion(id: Long, completed: Boolean) {
        assignmentDao.updateCompletion(id, completed, System.currentTimeMillis())
        if (id > 0L) {
            scheduleAssignmentAutoPush(id)
        }
    }

    suspend fun deleteAssignment(id: Long) {
        assignmentDao.softDelete(id)
        if (id > 0L) {
            scheduleAssignmentAutoPush(id)
        }
    }

    suspend fun resetAllNotesCloudAware(): ResetSyncStatus {
        val now = System.currentTimeMillis()
        dao.softDeleteAllNotes(now)
        folderDao?.softDeleteAll(now)
        val uid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return ResetSyncStatus.LOCAL_ONLY
        val sync = syncRepository ?: return ResetSyncStatus.QUEUED_OFFLINE
        dao.promoteGuestNotes(uid)
        folderDao?.promoteGuestFolders(uid)
        attachmentDao?.promoteGuestAttachments(uid)
        val notesRes = sync.resetCloudNotes(uid, now)
        val foldersRes = sync.resetCloudFolders(uid, now)
        return if (notesRes.isSuccess && foldersRes.isSuccess) {
            ResetSyncStatus.CLOUD_SYNCED
        } else {
            ResetSyncStatus.QUEUED_OFFLINE
        }
    }

    suspend fun deleteAllNotes() {
        resetAllNotesCloudAware()
    }

    suspend fun resetAllCustomEventsCloudAware(): ResetSyncStatus {
        val now = System.currentTimeMillis()
        eventDao.softDeleteAll(now)
        val uid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return ResetSyncStatus.LOCAL_ONLY
        val sync = syncRepository ?: return ResetSyncStatus.QUEUED_OFFLINE
        eventDao.promoteGuestData(uid)
        return if (sync.resetCloudEvents(uid, now).isSuccess) {
            ResetSyncStatus.CLOUD_SYNCED
        } else {
            ResetSyncStatus.QUEUED_OFFLINE
        }
    }

    suspend fun deleteAllCustomEvents() {
        resetAllCustomEventsCloudAware()
    }

    val programmePref: Flow<String?> = combine(
        etagStore.programmePref,
        onboardingDataStore?.programmeFlow ?: flowOf(null)
    ) { fromETag, fromDataStore ->
        fromETag?.ifBlank { null } ?: fromDataStore?.ifBlank { null }
    }.distinctUntilChanged()

    val onboardingCompletedPref: Flow<Boolean> = onboardingDataStore?.isOnboardingCompleted ?: etagStore.onboardingCompletedPref
    val themeModePref: Flow<String> = etagStore.themeModePref
    val themeDarkPref: Flow<Boolean> = etagStore.themeDarkPref
    val themeAccentPref: Flow<Int> = etagStore.themeAccentPref
    val notificationsEnabledPref: Flow<Boolean> = etagStore.notificationsEnabledPref
    val classAlarmLeadPref: Flow<Int> = etagStore.classAlarmLeadPref
    val taskReminderLeadPref: Flow<Int> = etagStore.taskReminderLeadPref
    val alarmVibrationPref: Flow<Boolean> = etagStore.alarmVibrationPref
    val dailyDigestEnabledPref: Flow<Boolean> = etagStore.dailyDigestEnabledPref
    val lastSyncPref: Flow<String?> = etagStore.lastSyncPref
    val academicYearPref: Flow<String> = etagStore.academicYearPref
    val semesterPref: Flow<String> = etagStore.semesterPref

    fun getThemeMode(): String = etagStore.getThemeMode()
    fun getClassAlarmLeadMinutes(): Int = etagStore.getClassAlarmLeadMinutes()
    fun getTaskReminderLeadHours(): Int = etagStore.getTaskReminderLeadHours()
    fun isAlarmVibrationEnabled(): Boolean = etagStore.isAlarmVibrationEnabled()
    fun isDailyDigestEnabled(): Boolean = etagStore.isDailyDigestEnabled()
    fun getAcademicYear(): String = etagStore.getAcademicYear()
    fun getSemester(): String = etagStore.getSemester()

    suspend fun setAcademicSession(year: String, semester: String) {
        etagStore.setAcademicSession(year, semester)
        scheduleSettingsAutoPush()
    }

    suspend fun setProgrammePref(programme: String) {
        etagStore.setProgrammePref(programme)
        onboardingDataStore?.setProgramme(programme)
        scheduleSettingsAutoPush()
    }

    suspend fun setThemeMode(mode: String) {
        etagStore.setThemeMode(mode)
        scheduleSettingsAutoPush()
    }

    suspend fun setThemeDark(dark: Boolean) {
        etagStore.setThemeDark(dark)
        scheduleSettingsAutoPush()
    }

    suspend fun setThemeAccent(accent: Int) {
        etagStore.setThemeAccent(accent)
        scheduleSettingsAutoPush()
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        etagStore.setNotificationsEnabled(enabled)
        scheduleSettingsAutoPush()
    }

    suspend fun setClassAlarmLeadMinutes(minutes: Int) {
        etagStore.setClassAlarmLeadMinutes(minutes)
        scheduleSettingsAutoPush()
    }

    suspend fun setTaskReminderLeadHours(hours: Int) {
        etagStore.setTaskReminderLeadHours(hours)
        scheduleSettingsAutoPush()
    }

    suspend fun setAlarmVibration(vibrate: Boolean) {
        etagStore.setAlarmVibration(vibrate)
        scheduleSettingsAutoPush()
    }

    suspend fun setDailyDigestEnabled(enabled: Boolean) {
        etagStore.setDailyDigestEnabled(enabled)
        scheduleSettingsAutoPush()
    }

    suspend fun setLastSyncTime(timeStr: String) {
        etagStore.setLastSyncTime(timeStr)
    }

    suspend fun refreshTimetable(programmeGroup: String? = null) {
        val nowStr = java.text.SimpleDateFormat("MMM dd, HH:mm", java.util.Locale.US).format(java.util.Date())
        setLastSyncTime("Synced at $nowStr")
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        onboardingDataStore?.setOnboardingCompleted(completed)
        etagStore.setOnboardingCompleted(completed)
    }

    suspend fun checkIsOnboardingCompleted(): Boolean {
        val dsCompleted = onboardingDataStore?.checkIsOnboardingCompleted()
        if (dsCompleted == true && !etagStore.isOnboardingCompleted()) {
            etagStore.setOnboardingCompleted(true)
        }
        return dsCompleted ?: etagStore.isOnboardingCompleted()
    }

    suspend fun resetAllAssignmentsCloudAware(): ResetSyncStatus {
        val now = System.currentTimeMillis()
        assignmentDao.softDeleteAll(now)
        val uid = currentUserIdProvider()?.takeIf { it.isNotBlank() } ?: return ResetSyncStatus.LOCAL_ONLY
        val sync = syncRepository ?: return ResetSyncStatus.QUEUED_OFFLINE
        assignmentDao.promoteGuestData(uid)
        return if (sync.resetCloudAssignments(uid, now).isSuccess) {
            ResetSyncStatus.CLOUD_SYNCED
        } else {
            ResetSyncStatus.QUEUED_OFFLINE
        }
    }

    suspend fun deleteAllAssignments() {
        resetAllAssignmentsCloudAware()
    }

    data class BackupImportResult(
        val notesCount: Int,
        val eventsCount: Int,
        val assignmentsCount: Int,
        val foldersCount: Int
    )

    suspend fun importBackupData(
        notes: List<LectureNote>,
        events: List<CustomEvent>,
        assignments: List<Assignment>,
        folders: List<NoteFolder> = emptyList()
    ): BackupImportResult {
        val uid = currentUserIdProvider()?.takeIf { it.isNotBlank() }
        val now = System.currentTimeMillis()

        val fDao = folderDao
        var importedFoldersCount = 0
        val activeFolderIds: Set<String> = if (fDao != null) {
            val existingActive = fDao.getAllActiveSync().associateBy { it.id }
            val incomingSanitized = if (folders.isNotEmpty()) {
                folders.distinctBy { it.id }
                    .filter { it.id.isNotBlank() && it.id.length <= 128 && !it.id.contains('/') && it.name.isNotBlank() }
                    .map { folder ->
                        val existing = fDao.getRawById(folder.id)
                        folder.copy(
                            name = folder.name.trim().take(NoteFolder.MAX_NAME_LENGTH),
                            parentId = folder.parentId?.takeIf { it.isNotBlank() && it.length <= 128 && !it.contains('/') && it != folder.id },
                            colorHex = folder.colorHex?.takeIf { it.isNotBlank() }?.take(16),
                            sortOrder = folder.sortOrder.coerceIn(0, 100000),
                            isDeleted = false,
                            updatedAt = maxOf(folder.updatedAt, now),
                            ownerId = uid ?: existing?.ownerId ?: folder.ownerId
                        )
                    }
            } else {
                emptyList()
            }

            if (incomingSanitized.isNotEmpty()) {
                val combined = linkedMapOf<String, NoteFolder>()
                existingActive.forEach { (id, f) -> combined[id] = f }
                incomingSanitized.forEach { f -> combined[f.id] = f }

                // Repair cycles, dangling parents, and MAX_DEPTH violations deterministically.
                val repaired = combined.values.toMutableList()
                val repairedMap = repaired.associateBy { it.id }.toMutableMap()
                repairedMap.keys.toList().forEach { id ->
                    val folder = repairedMap[id] ?: return@forEach
                    if (folder.isDeleted || folder.parentId == null) return@forEach
                    val visited = mutableSetOf(id)
                    var cursor = folder.parentId
                    var depth = 1
                    var broken = false
                    var maxVisitedUpdatedAt = folder.updatedAt
                    while (cursor != null) {
                        val parent = repairedMap[cursor]
                        if (parent != null) {
                            maxVisitedUpdatedAt = maxOf(maxVisitedUpdatedAt, parent.updatedAt)
                        }
                        if (parent == null || parent.isDeleted || !visited.add(cursor) || depth >= NoteFolder.MAX_DEPTH) {
                            broken = true
                            break
                        }
                        depth++
                        cursor = parent.parentId
                    }
                    if (broken) {
                        repairedMap[id] = folder.copy(
                            parentId = null,
                            updatedAt = maxVisitedUpdatedAt + 1L
                        )
                    }
                }

                // Deduplicate sibling folder names case-insensitively per parent, keeping existing names stable.
                val existingIds = existingActive.keys
                val usedNamesByParent = mutableMapOf<String?, MutableSet<String>>()
                repairedMap.values
                    .sortedWith(compareBy<NoteFolder> { if (it.id in existingIds) 0 else 1 }.thenBy { it.sortOrder }.thenBy { it.name.lowercase() })
                    .forEach { folder ->
                        val bucket = usedNamesByParent.getOrPut(folder.parentId) { mutableSetOf() }
                        var candidate = folder.name.trim().ifBlank { "Folder" }.take(NoteFolder.MAX_NAME_LENGTH)
                        if (!bucket.add(candidate.lowercase())) {
                            val base = candidate.take((NoteFolder.MAX_NAME_LENGTH - 13).coerceAtLeast(1))
                            var counter = 2
                            var renamed = "$base ($counter)"
                            while (!bucket.add(renamed.lowercase())) {
                                counter++
                                renamed = "$base ($counter)"
                            }
                            candidate = renamed.take(NoteFolder.MAX_NAME_LENGTH)
                            repairedMap[folder.id] = folder.copy(name = candidate)
                        }
                    }

                val incomingIds = incomingSanitized.map { it.id }.toSet()
                val toUpsert = repairedMap.values.filter { folder ->
                    if (folder.id in incomingIds) {
                        true
                    } else {
                        val original = existingActive[folder.id]
                        original != null && (
                            folder.parentId != original.parentId ||
                                folder.name != original.name ||
                                folder.updatedAt != original.updatedAt
                            )
                    }
                }
                fDao.upsertAll(toUpsert)
                importedFoldersCount = repairedMap.values.count { it.id in incomingIds }
                repairedMap.values.filter { !it.isDeleted }.map { it.id }.toSet()
            } else {
                existingActive.keys
            }
        } else {
            emptySet()
        }

        val resolvedNotes = notes.distinctBy { it.naturalKey }
            .filter { it.naturalKey.isNotBlank() && it.naturalKey.length <= 256 && !it.naturalKey.contains('/') }
            .map { note ->
            val existing = dao.getNoteRawDirect(note.naturalKey)
            val candidateFolderId = note.folderId ?: existing?.folderId
            val validFolderId = if (fDao == null) {
                candidateFolderId
            } else {
                candidateFolderId?.takeIf { it in activeFolderIds }
            }
            note.copy(
                isDeleted = false,
                updatedAt = maxOf(note.updatedAt, now),
                attachmentName = note.attachmentName ?: existing?.attachmentName,
                attachmentPath = note.attachmentPath ?: existing?.attachmentPath,
                folderId = validFolderId,
                ownerId = uid ?: existing?.ownerId ?: note.ownerId
            )
        }
        if (resolvedNotes.isNotEmpty()) {
            dao.upsertNotes(resolvedNotes)
        }

        val resolvedEvents = events.distinctBy { it.clientUuid }.map { event ->
            val existing = eventDao.getByUuid(event.clientUuid)
            event.copy(
                id = existing?.id ?: 0L,
                isDeleted = false,
                updatedAt = maxOf(event.updatedAt, now),
                ownerId = uid ?: existing?.ownerId ?: event.ownerId
            )
        }
        if (resolvedEvents.isNotEmpty()) {
            eventDao.upsertAll(resolvedEvents)
        }

        val resolvedAssignments = assignments.distinctBy { it.clientUuid }.map { task ->
            val existing = assignmentDao.getByUuid(task.clientUuid)
            task.copy(
                id = existing?.id ?: 0L,
                isDeleted = false,
                updatedAt = maxOf(task.updatedAt, now),
                ownerId = uid ?: existing?.ownerId ?: task.ownerId
            )
        }
        if (resolvedAssignments.isNotEmpty()) {
            assignmentDao.upsertAll(resolvedAssignments)
        }

        return BackupImportResult(
            notesCount = resolvedNotes.size,
            eventsCount = resolvedEvents.size,
            assignmentsCount = resolvedAssignments.size,
            foldersCount = importedFoldersCount
        )
    }

    suspend fun saveNote(
        naturalKey: String,
        content: String,
        alarmMinutes: Int? = null,
        title: String? = null,
        tag: String? = null,
        attachedClass: String? = null,
        attachmentName: String? = null,
        attachmentPath: String? = null,
        colourTag: String? = null,
        isPinned: Boolean = false,
        folderId: String? = null,
        preserveExistingFolder: Boolean = true
    ) {
        val existing = if (preserveExistingFolder && folderId == null) dao.getNoteRawDirect(naturalKey) else null
        val resolvedFolderId = folderId ?: if (preserveExistingFolder) existing?.folderId else null
        val note = LectureNote(
            naturalKey = naturalKey,
            content = content,
            updatedAt = System.currentTimeMillis(),
            colourTag = colourTag,
            alarmMinutes = alarmMinutes,
            title = title,
            tag = tag,
            attachedClass = attachedClass,
            attachmentName = attachmentName,
            attachmentPath = attachmentPath,
            isPinned = isPinned,
            ownerId = currentUserIdProvider(),
            folderId = resolvedFolderId
        )
        dao.upsertNote(note)
        if (alarmMinutes == null) {
            etagStore.setExplicitClassAlarm(naturalKey, false)
        }
        scheduleNoteAutoPush(naturalKey)
    }

    suspend fun saveQuickClassNote(
        naturalKey: String,
        content: String,
        alarmMinutes: Int?
    ) {
        val existing = dao.getNoteDirect(naturalKey)
        saveNote(
            naturalKey = naturalKey,
            content = content,
            alarmMinutes = alarmMinutes,
            title = existing?.title,
            tag = existing?.tag,
            attachedClass = existing?.attachedClass,
            attachmentName = existing?.attachmentName,
            attachmentPath = existing?.attachmentPath,
            colourTag = existing?.colourTag,
            isPinned = existing?.isPinned ?: false,
            folderId = existing?.folderId,
            preserveExistingFolder = true
        )
    }

    // -------------------------------------------------------------------------
    // First-class NoteFolder APIs
    // -------------------------------------------------------------------------

    data class DeletedFolderUndoSnapshot(
        val folder: NoteFolder,
        val previousNoteKeys: List<String>,
        val previousChildIds: List<String>
    )

    fun getAllFolders(): Flow<List<NoteFolder>> = folderDao?.getAllActive() ?: flowOf(emptyList())

    suspend fun getAllFoldersSync(): List<NoteFolder> = folderDao?.getAllActiveSync() ?: emptyList()

    suspend fun createFolder(
        name: String,
        parentId: String? = null,
        colorHex: String? = null,
        sortOrder: Int = 0
    ): Result<NoteFolder> {
        val fDao = folderDao ?: return Result.failure(IllegalStateException("Folder storage unavailable"))
        val trimmed = name.trim().take(NoteFolder.MAX_NAME_LENGTH)
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Folder name cannot be empty."))

        val allActive = fDao.getAllActiveSync()
        if (parentId != null) {
            val depth = computeFolderDepth(parentId, allActive)
            if (depth <= 0) return Result.failure(IllegalArgumentException("Parent folder no longer exists."))
            if (depth >= NoteFolder.MAX_DEPTH) {
                return Result.failure(IllegalArgumentException("Folders can be nested up to ${NoteFolder.MAX_DEPTH} levels."))
            }
        }
        val siblingCollision = allActive.any {
            it.parentId == parentId && it.name.equals(trimmed, ignoreCase = true)
        }
        if (siblingCollision) {
            return Result.failure(IllegalArgumentException("A folder named \"$trimmed\" already exists here."))
        }

        val folder = NoteFolder(
            name = trimmed,
            parentId = parentId,
            colorHex = colorHex,
            sortOrder = sortOrder,
            updatedAt = System.currentTimeMillis(),
            isDeleted = false,
            ownerId = currentUserIdProvider()
        )
        fDao.upsert(folder)
        scheduleFolderAutoPush(folder.id)
        return Result.success(folder)
    }

    suspend fun renameOrRecolorFolder(
        folderId: String,
        newName: String,
        newColorHex: String?
    ): Result<NoteFolder> {
        val fDao = folderDao ?: return Result.failure(IllegalStateException("Folder storage unavailable"))
        val existing = fDao.getActiveById(folderId)
            ?: return Result.failure(IllegalArgumentException("Folder not found."))
        val trimmed = newName.trim().take(NoteFolder.MAX_NAME_LENGTH)
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Folder name cannot be empty."))

        val allActive = fDao.getAllActiveSync()
        val siblingCollision = allActive.any {
            it.id != folderId && it.parentId == existing.parentId && it.name.equals(trimmed, ignoreCase = true)
        }
        if (siblingCollision) {
            return Result.failure(IllegalArgumentException("A folder named \"$trimmed\" already exists here."))
        }

        val updated = existing.copy(
            name = trimmed,
            colorHex = newColorHex,
            updatedAt = System.currentTimeMillis(),
            ownerId = existing.ownerId ?: currentUserIdProvider()
        )
        fDao.upsert(updated)
        scheduleFolderAutoPush(updated.id)
        return Result.success(updated)
    }

    suspend fun moveFolder(folderId: String, newParentId: String?): Result<NoteFolder> {
        val fDao = folderDao ?: return Result.failure(IllegalStateException("Folder storage unavailable"))
        val existing = fDao.getActiveById(folderId)
            ?: return Result.failure(IllegalArgumentException("Folder not found."))
        if (existing.parentId == newParentId) return Result.success(existing)
        if (newParentId == folderId) return Result.failure(IllegalArgumentException("A folder cannot be moved into itself."))

        val allActive = fDao.getAllActiveSync()
        if (newParentId != null) {
            if (isDescendant(folderId, newParentId, allActive)) {
                return Result.failure(IllegalArgumentException("A folder cannot be moved into its own subfolder."))
            }
            val targetDepth = computeFolderDepth(newParentId, allActive)
            if (targetDepth <= 0) return Result.failure(IllegalArgumentException("Target folder not found."))
            val subtreeHeight = computeSubtreeHeight(folderId, allActive)
            if (targetDepth + subtreeHeight > NoteFolder.MAX_DEPTH) {
                return Result.failure(IllegalArgumentException("Moving here exceeds the ${NoteFolder.MAX_DEPTH}-level folder limit."))
            }
        }
        val siblingCollision = allActive.any {
            it.id != folderId && it.parentId == newParentId && it.name.equals(existing.name, ignoreCase = true)
        }
        if (siblingCollision) {
            return Result.failure(IllegalArgumentException("A folder named \"${existing.name}\" already exists there."))
        }

        val updated = existing.copy(
            parentId = newParentId,
            updatedAt = System.currentTimeMillis(),
            ownerId = existing.ownerId ?: currentUserIdProvider()
        )
        fDao.upsert(updated)
        scheduleFolderAutoPush(updated.id)
        return Result.success(updated)
    }

    /**
     * Safely deletes a folder by promoting child folders to its parent and moving all
     * contained notes to its parent (or root Unfiled), never deleting student notes.
     */
    suspend fun deleteFolderSafely(folderId: String): DeletedFolderUndoSnapshot? {
        val fDao = folderDao ?: return null
        val target = fDao.getActiveById(folderId) ?: return null
        val now = System.currentTimeMillis()
        val affectedNoteKeys = dao.getNoteKeysInFolder(folderId)
        val affectedChildren = fDao.getAllActiveSync().filter { it.parentId == folderId }.map { it.id }

        dao.reparentNotesFromFolder(folderId, target.parentId, now)
        fDao.reparentChildren(folderId, target.parentId, now)
        fDao.softDelete(folderId, now)

        scheduleFolderAutoPush(folderId)
        affectedChildren.forEach { scheduleFolderAutoPush(it) }
        scheduleNotesBatchAutoPush(affectedNoteKeys)

        return DeletedFolderUndoSnapshot(
            folder = target,
            previousNoteKeys = affectedNoteKeys,
            previousChildIds = affectedChildren
        )
    }

    suspend fun restoreDeletedFolder(snapshot: DeletedFolderUndoSnapshot) {
        val fDao = folderDao ?: return
        val existingRawUpdatedAt = fDao.getRawById(snapshot.folder.id)?.updatedAt ?: 0L
        val now = maxOf(System.currentTimeMillis(), existingRawUpdatedAt + 1L)
        val activeFolders = fDao.getAllActiveSync().filter { it.id != snapshot.folder.id }
        val activeById = activeFolders.associateBy { it.id }

        val candidateParentId = snapshot.folder.parentId?.takeIf { parentId ->
            parentId in activeById && computeFolderDepth(parentId, activeFolders) < NoteFolder.MAX_DEPTH
        }

        val siblingNames = activeFolders
            .filter { it.parentId == candidateParentId }
            .map { it.name.trim().lowercase() }
            .toSet()
        var restoredName = snapshot.folder.name.trim().ifBlank { "Restored Folder" }
        if (restoredName.lowercase() in siblingNames) {
            val base = restoredName.take((NoteFolder.MAX_NAME_LENGTH - 14).coerceAtLeast(1))
            var suffix = "$base (Restored)"
            var counter = 2
            while (suffix.lowercase() in siblingNames) {
                suffix = "$base (Restored $counter)"
                counter++
            }
            restoredName = suffix.take(NoteFolder.MAX_NAME_LENGTH)
        }

        val restoredFolder = snapshot.folder.copy(
            name = restoredName,
            parentId = candidateParentId,
            isDeleted = false,
            updatedAt = now,
            ownerId = snapshot.folder.ownerId ?: currentUserIdProvider()
        )
        fDao.upsert(restoredFolder)
        if (snapshot.previousNoteKeys.isNotEmpty()) {
            dao.updateNotesFolderBatch(snapshot.previousNoteKeys, restoredFolder.id, now)
        }
        val graphWithRestored = activeFolders + restoredFolder
        val restoredDepth = computeFolderDepth(restoredFolder.id, graphWithRestored)
        snapshot.previousChildIds.forEach { childId ->
            val child = fDao.getActiveById(childId) ?: return@forEach
            if (child.parentId != snapshot.folder.parentId) return@forEach
            val childSubtreeHeight = computeSubtreeHeight(childId, graphWithRestored)
            if (restoredDepth + childSubtreeHeight > NoteFolder.MAX_DEPTH) return@forEach
            fDao.upsert(child.copy(parentId = restoredFolder.id, updatedAt = now))
            scheduleFolderAutoPush(childId)
        }
        scheduleFolderAutoPush(restoredFolder.id)
        scheduleNotesBatchAutoPush(snapshot.previousNoteKeys)
    }

    suspend fun moveNoteToFolder(naturalKey: String, folderId: String?): String? {
        val existing = dao.getNoteDirect(naturalKey) ?: return null
        val previousFolderId = existing.folderId
        if (previousFolderId == folderId) return previousFolderId
        dao.updateNoteFolder(naturalKey, folderId, System.currentTimeMillis())
        scheduleNoteAutoPush(naturalKey)
        return previousFolderId
    }

    suspend fun moveNotesToFolder(naturalKeys: List<String>, folderId: String?): Map<String, String?> {
        if (naturalKeys.isEmpty()) return emptyMap()
        val previous = mutableMapOf<String, String?>()
        val changed = mutableListOf<String>()
        naturalKeys.distinct().forEach { key ->
            val note = dao.getNoteDirect(key) ?: return@forEach
            previous[key] = note.folderId
            if (note.folderId != folderId) {
                changed.add(key)
            }
        }
        if (changed.isNotEmpty()) {
            dao.updateNotesFolderBatch(changed, folderId, System.currentTimeMillis())
            scheduleNotesBatchAutoPush(changed)
        }
        return previous
    }

    suspend fun restoreNotesFolderAssignments(previousAssignments: Map<String, String?>) {
        if (previousAssignments.isEmpty()) return
        val now = System.currentTimeMillis()
        previousAssignments.forEach { (key, folderId) ->
            dao.updateNoteFolder(key, folderId, now)
        }
        scheduleNotesBatchAutoPush(previousAssignments.keys.toList())
    }

    private fun computeFolderDepth(folderId: String, all: List<NoteFolder>): Int {
        val byId = all.associateBy { it.id }
        var depth = 0
        var cursor: String? = folderId
        val visited = mutableSetOf<String>()
        while (cursor != null) {
            if (!visited.add(cursor)) return 0
            val node = byId[cursor] ?: return 0
            depth++
            cursor = node.parentId
        }
        return depth
    }

    private fun computeSubtreeHeight(rootId: String, all: List<NoteFolder>): Int {
        val children = all.filter { it.parentId == rootId }
        if (children.isEmpty()) return 1
        return 1 + children.maxOf { computeSubtreeHeight(it.id, all) }
    }

    private fun isDescendant(ancestorId: String, candidateId: String, all: List<NoteFolder>): Boolean {
        val byId = all.associateBy { it.id }
        var cursor: String? = candidateId
        val visited = mutableSetOf<String>()
        while (cursor != null) {
            if (cursor == ancestorId) return true
            if (!visited.add(cursor)) return false
            cursor = byId[cursor]?.parentId
        }
        return false
    }

    suspend fun upsertNote(note: LectureNote) {
        dao.upsertNote(note.copy(ownerId = note.ownerId ?: currentUserIdProvider()))
        scheduleNoteAutoPush(note.naturalKey)
    }

    suspend fun togglePinNote(naturalKey: String) {
        val existing = dao.getNoteDirect(naturalKey)
        if (existing != null) {
            dao.upsertNote(
                existing.copy(
                    isPinned = !existing.isPinned,
                    updatedAt = System.currentTimeMillis(),
                    ownerId = existing.ownerId ?: currentUserIdProvider()
                )
            )
            scheduleNoteAutoPush(naturalKey)
        }
    }

    suspend fun ensureInitialNotesIfEmpty() {
        if (etagStore.hasSeededSampleData()) return
        val existing = dao.getAllNotesRawSync()
        if (existing.isEmpty()) {
            val sampleNotes = listOf(
                LectureNote(
                    naturalKey = "GEN101|Welcome & Orientation|Monday|09:00|sample1",
                    title = "Welcome to Lectures - Semester Study Guide",
                    content = "Keep track of your course schedules, lecture notes, revision tasks, and assignment deadlines all in one place.\n• Attach your notes to your scheduled timetable lectures.\n• Set customizable pre-class alerts so you never miss a lecture.\n• Use Markdown formatting, checklists, and attach lecture slides or whiteboard photos.",
                    updatedAt = System.currentTimeMillis() - 3600000L,
                    colourTag = "#2563EB",
                    alarmMinutes = null,
                    tag = "Study Guide",
                    attachedClass = "GEN101: University Studies · Monday, 09:00 – 11:00",
                    attachmentName = null,
                    isPinned = true
                )
            )
            sampleNotes.forEach { dao.upsertNote(it) }
        }
        etagStore.setHasSeededSampleData(true)
    }

    suspend fun deleteNote(naturalKey: String) {
        etagStore.setExplicitClassAlarm(naturalKey, false)
        dao.softDeleteNote(naturalKey)
        scheduleNoteAutoPush(naturalKey)
    }

    suspend fun rekeyNote(oldKey: String, newNote: LectureNote) {
        val owner = newNote.ownerId ?: currentUserIdProvider()
        dao.upsertNote(newNote.copy(ownerId = owner, isDeleted = false))
        if (oldKey != newNote.naturalKey) {
            attachmentDao?.rekeyForNote(oldKey, newNote.naturalKey, System.currentTimeMillis())
            val wasExplicitAlarm = etagStore.isExplicitClassAlarm(oldKey)
            etagStore.setExplicitClassAlarm(oldKey, false)
            if (wasExplicitAlarm && newNote.alarmMinutes != null) {
                etagStore.setExplicitClassAlarm(newNote.naturalKey, true)
            }
            dao.softDeleteNote(oldKey)
            scheduleNoteAutoPush(oldKey)
        } else if (newNote.alarmMinutes == null) {
            etagStore.setExplicitClassAlarm(newNote.naturalKey, false)
        }
        scheduleNoteAutoPush(newNote.naturalKey)
    }

    suspend fun restoreNote(note: LectureNote) {
        dao.upsertNote(
            note.copy(
                isDeleted = false,
                updatedAt = System.currentTimeMillis(),
                ownerId = note.ownerId ?: currentUserIdProvider()
            )
        )
        scheduleNoteAutoPush(note.naturalKey)
    }

    // -------------------------------------------------------------------------
    // Trash / Recently Deleted APIs
    // -------------------------------------------------------------------------

    fun getTrashedNotes(): Flow<List<LectureNote>> = dao.getTrashedNotes()

    fun getTrashedNotesCount(): Flow<Int> = dao.getTrashedNotesCount()

    suspend fun restoreNoteByKey(naturalKey: String) {
        dao.restoreNoteByKey(naturalKey, System.currentTimeMillis())
        scheduleNoteAutoPush(naturalKey)
    }

    /**
     * Permanently deletes a single trashed note and returns attachment paths that
     * are no longer referenced by any remaining note or attachment row so the caller
     * can safely unlink their files on disk.
     */
    suspend fun permanentlyDeleteTrashedNote(naturalKey: String): List<String> {
        val trashed = dao.getNoteRawDirect(naturalKey)
        val candidatePaths = mutableSetOf<String>()
        trashed?.attachmentPath?.takeIf { it.isNotBlank() }?.let { candidatePaths.add(it) }
        attachmentDao?.getPathsForNoteKeys(listOf(naturalKey))
            ?.filter { it.isNotBlank() }
            ?.let { candidatePaths.addAll(it) }

        attachmentDao?.deleteForNote(naturalKey)
        dao.permanentlyDeleteNote(naturalKey)
        etagStore.setExplicitClassAlarm(naturalKey, false)

        return filterUnreferencedAttachmentPaths(candidatePaths)
    }

    /**
     * Permanently deletes all trashed notes and returns unreferenced attachment paths
     * safe to remove from internal storage.
     */
    suspend fun emptyTrash(): List<String> {
        val trashedNotes = dao.getTrashedNotesSync()
        if (trashedNotes.isEmpty()) return emptyList()
        val trashedKeys = trashedNotes.map { it.naturalKey }
        val candidatePaths = mutableSetOf<String>()
        trashedNotes.forEach { n ->
            n.attachmentPath?.takeIf { it.isNotBlank() }?.let { candidatePaths.add(it) }
        }
        attachmentDao?.getPathsForNoteKeys(trashedKeys)
            ?.filter { it.isNotBlank() }
            ?.let { candidatePaths.addAll(it) }

        trashedKeys.forEach { key ->
            attachmentDao?.deleteForNote(key)
            etagStore.setExplicitClassAlarm(key, false)
        }
        dao.permanentlyDeleteAllTrashed()

        return filterUnreferencedAttachmentPaths(candidatePaths)
    }

    /**
     * Permanently deletes trashed notes whose last deletion/update timestamp is older
     * than [retentionDays], returning the number purged and any unreferenced attachment
     * paths safe to delete from internal storage.
     */
    suspend fun purgeExpiredTrashedNotes(
        retentionDays: Int = 30,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<Int, List<String>> {
        val cutoffMs = nowMs - (retentionDays.toLong() * 24L * 60L * 60L * 1000L)
        val expired = dao.getTrashedNotesSync().filter { it.updatedAt <= cutoffMs }
        if (expired.isEmpty()) return 0 to emptyList()

        val expiredKeys = expired.map { it.naturalKey }
        val candidatePaths = mutableSetOf<String>()
        expired.forEach { n ->
            n.attachmentPath?.takeIf { it.isNotBlank() }?.let { candidatePaths.add(it) }
        }
        attachmentDao?.getPathsForNoteKeys(expiredKeys)
            ?.filter { it.isNotBlank() }
            ?.let { candidatePaths.addAll(it) }

        expiredKeys.forEach { key ->
            attachmentDao?.deleteForNote(key)
            dao.permanentlyDeleteNote(key)
            etagStore.setExplicitClassAlarm(key, false)
        }

        return expired.size to filterUnreferencedAttachmentPaths(candidatePaths)
    }

    // -------------------------------------------------------------------------
    // 1:N NoteAttachment APIs
    // -------------------------------------------------------------------------

    fun getAttachmentsForNote(noteKey: String): Flow<List<NoteAttachment>> =
        attachmentDao?.getForNote(noteKey) ?: flowOf(emptyList())

    suspend fun getAttachmentsForNoteSync(noteKey: String): List<NoteAttachment> {
        val aDao = attachmentDao ?: return emptyList()
        val rows = aDao.getForNoteSync(noteKey)
        if (rows.isNotEmpty()) return rows
        // Defensive fallback: backfill single legacy attachment if not yet mirrored
        val note = dao.getNoteRawDirect(noteKey) ?: return emptyList()
        val legacyPath = note.attachmentPath?.takeIf { it.isNotBlank() } ?: return emptyList()
        val synthesized = NoteAttachment(
            noteKey = noteKey,
            displayName = note.attachmentName?.takeIf { it.isNotBlank() } ?: legacyPath.substringAfterLast('/'),
            relativePath = legacyPath,
            createdAt = note.updatedAt,
            updatedAt = note.updatedAt,
            ownerId = note.ownerId ?: currentUserIdProvider()
        )
        aDao.upsert(synthesized)
        return listOf(synthesized)
    }

    /**
     * Replaces the persisted attachment list for [noteKey] with [attachments] and returns
     * any removed relative paths that are no longer referenced by any note or attachment row.
     */
    suspend fun replaceAttachmentsForNote(
        noteKey: String,
        attachments: List<NoteAttachment>
    ): List<String> {
        val aDao = attachmentDao ?: return emptyList()
        val existing = aDao.getForNoteSync(noteKey)
        val owner = currentUserIdProvider()
        val now = System.currentTimeMillis()
        val normalized = attachments
            .filter { it.relativePath.isNotBlank() }
            .distinctBy { it.relativePath }
            .map { att ->
                att.copy(
                    noteKey = noteKey,
                    ownerId = att.ownerId ?: owner,
                    updatedAt = now
                )
            }
        val keepPaths = normalized.map { it.relativePath }.toSet()
        val removedPaths = existing.map { it.relativePath }.filterNot { it in keepPaths }.toSet()
        aDao.deleteForNote(noteKey)
        if (normalized.isNotEmpty()) {
            aDao.upsertAll(normalized)
        }
        return filterUnreferencedAttachmentPaths(removedPaths)
    }

    private suspend fun filterUnreferencedAttachmentPaths(candidates: Set<String>): List<String> {
        if (candidates.isEmpty()) return emptyList()
        val remainingLegacy = dao.getAllNotesRawSync()
            .mapNotNull { it.attachmentPath?.takeIf { path -> path.isNotBlank() } }
            .toSet()
        val remainingMulti = attachmentDao?.getAllPathsSync()?.toSet().orEmpty()
        val referenced = remainingLegacy + remainingMulti
        return candidates.filterNot { it in referenced }
    }

    // -------------------------------------------------------------------------
    // WikiLink rename propagation
    // -------------------------------------------------------------------------

    /**
     * Rewrites `[[oldTitle]]` / `[[oldTitle|alias]]` references in other active notes
     * to point to [newTitle]. Returns the count of notes updated.
     */
    suspend fun propagateWikiLinkRename(
        excludeNoteKey: String,
        oldTitle: String,
        newTitle: String
    ): Int {
        val cleanOld = oldTitle.trim()
        val cleanNew = newTitle.trim()
        if (cleanOld.isBlank() || cleanNew.isBlank() || cleanOld.equals(cleanNew, ignoreCase = true)) {
            return 0
        }
        val allActive = dao.getAllNotesSync()
        val now = System.currentTimeMillis()
        val updatedNotes = mutableListOf<LectureNote>()
        for (note in allActive) {
            if (note.naturalKey == excludeNoteKey) continue
            val rewritten = com.lectures.features.notes.MarkdownUtils.replaceWikiLinkTarget(
                markdown = note.content,
                oldTitle = cleanOld,
                newTitle = cleanNew
            )
            if (rewritten != note.content) {
                updatedNotes.add(
                    note.copy(
                        content = rewritten,
                        updatedAt = now,
                        ownerId = note.ownerId ?: currentUserIdProvider()
                    )
                )
            }
        }
        if (updatedNotes.isNotEmpty()) {
            dao.upsertNotes(updatedNotes)
            updatedNotes.forEach { scheduleNoteAutoPush(it.naturalKey) }
        }
        return updatedNotes.size
    }

    suspend fun getTimetableEntryByNaturalKey(naturalKey: String): TimetableEntry? {
        return dao.getEntryByNaturalKey(naturalKey)
    }

    suspend fun getNotesWithAlarms(): List<LectureNote> {
        return dao.getNotesWithAlarms()
    }

    val timetableMetadata: Flow<com.lectures.features.timetable.domain.TimetableMetadata?> = dao.getTimetableMetadata()

    val timetableVersion: Flow<String> = dao.getTimetableMetadata().map { meta ->
        meta?.versionLabel ?: etagStore.getTimetableVersion()
    }

    val timetableStatus: Flow<String> = dao.getTimetableMetadata().map { meta ->
        meta?.status ?: etagStore.getTimetableStatus()
    }

    suspend fun getTimetableMetadata(): com.lectures.features.timetable.domain.TimetableMetadata? {
        return dao.getTimetableMetadataSync()
    }

    suspend fun updateTimetableMetadata(metadata: com.lectures.features.timetable.domain.TimetableMetadata) {
        dao.upsertTimetableMetadata(metadata)
        etagStore.setTimetableVersion(metadata.versionLabel, metadata.status)
    }

    fun getSavedProgramme(): String? = getInitialProgramme()

    fun getTimetableVersion(): String = etagStore.getTimetableVersion()
    fun getTimetableStatus(): String = etagStore.getTimetableStatus()

    suspend fun updateTimetableVersion(
        version: String,
        status: String = "Active Draft",
        isFinal: Boolean = false,
        releaseNotes: String? = null
    ) {
        val currentMeta = dao.getTimetableMetadataSync()
        val updated = (currentMeta ?: com.lectures.features.timetable.domain.TimetableMetadata(
            id = 1,
            versionLabel = version,
            status = status,
            isFinal = isFinal,
            lastUpdated = System.currentTimeMillis()
        )).copy(
            versionLabel = version,
            status = status,
            isFinal = isFinal,
            releaseNotes = releaseNotes ?: currentMeta?.releaseNotes,
            lastUpdated = System.currentTimeMillis()
        )
        dao.upsertTimetableMetadata(updated)
        etagStore.setTimetableVersion(version, status)
    }
}

