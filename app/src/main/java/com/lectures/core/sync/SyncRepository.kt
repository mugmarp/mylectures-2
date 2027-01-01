package com.lectures.core.sync

import android.util.Log
import androidx.room.withTransaction
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.lectures.core.database.AppDatabase
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class SyncRepository(
    private val db: AppDatabase,
    firestore: FirebaseFirestore? = null,
    private val lazyDefaultFirestore: Boolean = false
) {
    private val resolvedFirestore: FirebaseFirestore? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        firestore ?: if (lazyDefaultFirestore && !com.lectures.TimetableApplication.isUnitTestEnvironment()) {
            try {
                FirebaseFirestore.getInstance()
            } catch (e: Throwable) {
                Log.w(TAG, "Firestore initialization failed: ${e.message}")
                null
            }
        } else {
            null
        }
    }
    private val listenerLock = Any()
    private val liveTimetableMutex = Mutex()
    // Single-threaded low-priority executor keeps Firestore snapshot parsing off the main thread
    // while preserving listener callback ordering.
    private val snapshotExecutor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "lectures-firestore-sync").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY - 1
            }
        }
    }
    private val timetableListeners = mutableListOf<ListenerRegistration>()
    private val userListeners = mutableListOf<ListenerRegistration>()
    private var activeUserId: String? = null

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    var onRemoteSettingsPulled: (suspend () -> Unit)? = null
    var onUserScheduleDataSynced: (suspend () -> Unit)? = null
    var onRemoteCalendarPulled: (suspend (String) -> Unit)? = null
    var onRemoteTimetableReleasePulled: (suspend (RemoteTimetableRelease) -> Unit)? = null

    /**
     * Starts observation of the central university timetable release metadata and academic calendar.
     * By default attaches ONLY 2 lightweight document listeners (`metadata` + `calendar`, 2 reads)
     * instead of listening to all ~1,304 docs in `/timetable`. When `metadata` changes, the
     * listener callback downloads and SHA-256 verifies the single JSON bundle.
     *
     * Pass [useLegacyCollectionListener] = true only for `TimetableSyncSource.FIRESTORE_COLLECTION`.
     * Idempotent: clears prior timetable listeners before attaching new ones.
     */
    fun startTimetableSync(
        scope: CoroutineScope,
        useLegacyCollectionListener: Boolean = false
    ) {
        val store = resolvedFirestore ?: return
        stopTimetableSync()

        // Optional legacy listener (disabled by default to avoid ~1,304 reads per install on Spark tier).
        val entriesListener = if (useLegacyCollectionListener) {
            store.collection("timetable")
                .addSnapshotListener(snapshotExecutor) { snap, error ->
                    if (error != null) {
                        Log.w(TAG, "Timetable snapshot listener error: ${error.message}")
                        _lastSyncError.value = error.localizedMessage ?: error.code.name
                        return@addSnapshotListener
                    }
                    val changes = snap?.documentChanges ?: return@addSnapshotListener
                    val toUpsert = mutableListOf<TimetableEntry>()
                    val toRemove = mutableListOf<String>()

                    changes.forEach { change ->
                        if (change.document.id == "metadata" || change.document.id == "calendar") return@forEach
                        when (change.type) {
                            DocumentChange.Type.ADDED,
                            DocumentChange.Type.MODIFIED -> {
                                val entry = change.document.toTimetableEntry() ?: return@forEach
                                toUpsert.add(entry)
                            }
                            DocumentChange.Type.REMOVED -> toRemove.add(change.document.id)
                        }
                    }

                    if (toUpsert.isNotEmpty() || toRemove.isNotEmpty()) {
                        scope.launch(Dispatchers.IO) {
                            applyLiveTimetableChanges(toUpsert, toRemove)
                        }
                    }
                }
        } else {
            null
        }

        // 1. Sync dynamic Timetable Release & Version Metadata (1 read, Read-Only)
        val metadataListener = store.collection("timetable").document("metadata")
            .addSnapshotListener(snapshotExecutor) { doc, error ->
                if (error != null) {
                    Log.w(TAG, "Timetable metadata listener error: ${error.message}")
                    _lastSyncError.value = error.localizedMessage ?: error.code.name
                    return@addSnapshotListener
                }
                if (doc != null && doc.exists()) {
                    val parseStart = System.currentTimeMillis()
                    val release = doc.toRemoteTimetableRelease()
                    val parseMs = System.currentTimeMillis() - parseStart
                    Log.d(
                        TAG,
                        "StartupTrace: timetable metadata parsed release=${release.releaseId ?: release.metadata.versionLabel} legacyEntries=$useLegacyCollectionListener in ${parseMs}ms on ${Thread.currentThread().name}"
                    )
                    scope.launch(Dispatchers.IO) {
                        val callback = onRemoteTimetableReleasePulled
                        if (callback != null && !useLegacyCollectionListener) {
                            callback.invoke(release)
                        } else {
                            val meta = release.metadata
                            val localMeta = db.timetableDao().getTimetableMetadataSync()
                            val matchesExistingSchedule = localMeta != null &&
                                localMeta.versionLabel == meta.versionLabel &&
                                localMeta.draftNumber == meta.draftNumber &&
                                localMeta.isFinal == meta.isFinal &&
                                localMeta.academicYear == meta.academicYear &&
                                localMeta.semester == meta.semester &&
                                localMeta.totalSessions == meta.totalSessions
                            if (localMeta == null || (matchesExistingSchedule && meta.lastUpdated > 0L && meta.lastUpdated > localMeta.lastUpdated)) {
                                val resolvedMeta = if (meta.lastUpdated > 0L) meta else meta.copy(lastUpdated = System.currentTimeMillis())
                                db.timetableDao().upsertTimetableMetadata(resolvedMeta)
                            } else if (!matchesExistingSchedule) {
                                Log.d(
                                    TAG,
                                    "Skipping out-of-band Firestore metadata update (${meta.versionLabel} / ${meta.semester}) until matching entries sync."
                                )
                            }
                        }
                    }
                }
            }

        // 2. Sync dynamic Academic Calendar (1 read, Read-Only)
        val calendarListener = store.collection("timetable").document("calendar")
            .addSnapshotListener(snapshotExecutor) { doc, error ->
                if (error != null) {
                    Log.w(TAG, "Academic calendar listener error: ${error.message}")
                    return@addSnapshotListener
                }
                val json = doc?.takeIf { it.exists() }?.let { extractCalendarJson(it) } ?: return@addSnapshotListener
                scope.launch(Dispatchers.IO) {
                    onRemoteCalendarPulled?.invoke(json)
                }
            }

        synchronized(listenerLock) {
            entriesListener?.let { timetableListeners.add(it) }
            timetableListeners.add(metadataListener)
            timetableListeners.add(calendarListener)
        }
    }

    /**
     * Actively fetches the latest timetable release metadata envelope from Firestore (1 read).
     */
    suspend fun fetchRemoteTimetableRelease(): RemoteTimetableRelease? {
        val store = resolvedFirestore ?: return null
        return try {
            val doc = store.collection("timetable").document("metadata").get().await()
            if (doc != null && doc.exists()) doc.toRemoteTimetableRelease() else null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }

    /**
     * Actively fetches the latest timetable release metadata from Firestore on demand.
     */
    suspend fun fetchRemoteTimetableMetadata(): com.lectures.features.timetable.domain.TimetableMetadata? =
        fetchRemoteTimetableRelease()?.metadata

    /**
     * Actively fetches the published academic calendar JSON from Firestore `/timetable/calendar`.
     * Supports either a raw JSON string field (`raw_json` / `calendar_json`) or structured fields.
     */
    suspend fun fetchRemoteAcademicCalendarJson(): String? {
        val store = resolvedFirestore ?: return null
        return try {
            val doc = store.collection("timetable").document("calendar").get().await()
            if (doc != null && doc.exists()) extractCalendarJson(doc) else null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, "fetchRemoteAcademicCalendarJson skipped: ${e.message}")
            null
        }
    }

    private fun extractCalendarJson(doc: com.google.firebase.firestore.DocumentSnapshot): String? {
        val raw = doc.getString("raw_json") ?: doc.getString("calendar_json")
        if (!raw.isNullOrBlank()) return raw
        val data = doc.data ?: return null
        if (data.isEmpty()) return null
        return runCatching { mapToJsonValue(data)?.toString() }.getOrNull()
    }

    private fun mapToJsonValue(value: Any?): Any? = when (value) {
        null -> org.json.JSONObject.NULL
        is com.google.firebase.Timestamp -> value.toDate().time
        is Map<*, *> -> org.json.JSONObject().apply {
            value.forEach { (k, v) ->
                if (k != null) put(k.toString(), mapToJsonValue(v))
            }
        }
        is List<*> -> org.json.JSONArray().apply {
            value.forEach { item -> put(mapToJsonValue(item)) }
        }
        is Number, is Boolean, is String -> value
        else -> value.toString()
    }

    /**
     * Legacy fallback: actively fetches all published timetable entries from Firestore
     * (`/timetable/{entryId}`, ~1,304 reads) and atomically replaces local Room cache.
     * Prefer the single SHA-256 verified JSON bundle via [TimetableSyncWorker.syncEntriesFromHttp].
     */
    suspend fun syncRemoteTimetableEntries(): Int = withContext(Dispatchers.IO) {
        val store = resolvedFirestore ?: return@withContext 0
        try {
            val snap = store.collection("timetable").get().await()
            val entries = snap.documents
                .asSequence()
                .filter { it.id != "metadata" && it.id != "calendar" }
                .mapNotNull { it.toTimetableEntry() }
                .toList()
            val existingCount = db.timetableDao().getEntryCount()
            if (TimetableSyncWorker.isValidEntryCountForReplacement(existingCount, entries.size)) {
                db.withTransaction {
                    db.timetableDao().deleteAllEntries()
                    db.timetableDao().insertAll(entries)
                }
                entries.size
            } else {
                Log.w(
                    TAG,
                    "Rejected suspicious Firestore timetable count (${entries.size} vs existing $existingCount); keeping cached entries."
                )
                0
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "syncRemoteTimetableEntries failed: ${e.message}")
            0
        }
    }

    /**
     * Performs a full bi-directional synchronization pass for all user data:
     * - Lecture Notes
     * - Custom Events
     * - Coursework Assignments
     * - User Settings / Preferences
     *
     * Reports explicit success, partial failure, or hard failure state without silently swallowing errors.
     */
    suspend fun performFullUserSync(
        userId: String,
        settingsManager: UserSettingsSyncManager
    ): SyncMergeStats = withContext(Dispatchers.IO) {
        if (userId.isBlank()) {
            return@withContext SyncMergeStats(
                status = SyncState.ERROR,
                errorMessage = "Invalid user account ID."
            )
        }

        // 1. Promote any un-scoped local Guest data to this authenticated user account
        db.timetableDao().promoteGuestNotes(userId)
        db.noteFolderDao().promoteGuestFolders(userId)
        db.noteAttachmentDao().promoteGuestAttachments(userId)
        db.customEventDao().promoteGuestData(userId)
        db.assignmentDao().promoteGuestData(userId)

        // 2. Load strictly user-scoped records from Room SQLite
        val localNotes = db.timetableDao().getAllNotesRawSyncForUser(userId)
        val localFolders = db.noteFolderDao().getAllRawSyncForUser(userId)
        val localEvents = db.customEventDao().getAllRawSyncForUser(userId)
        val localAssignments = db.assignmentDao().getAllRawSyncForUser(userId)
        val localSettings = settingsManager.exportCurrentSettings()

        val store = resolvedFirestore ?: return@withContext SyncMergeStats(
            notesCount = localNotes.count { !it.isDeleted },
            eventsCount = localEvents.count { !it.isDeleted },
            assignmentsCount = localAssignments.count { !it.isDeleted },
            status = SyncState.ERROR,
            errorMessage = "Cloud sync service is unavailable."
        )

        val userDoc = store.collection("users").document(userId)

        try {
            // 3. Fetch Remote Notes & Folders
            val remoteFoldersSnap = userDoc.collection("folders").get().await()
            val remoteFolders = remoteFoldersSnap.documents.mapNotNull { it.toNoteFolder(userId) }

            val remoteNotesSnap = userDoc.collection("notes").get().await()
            val remoteNotes = remoteNotesSnap.documents.mapNotNull { it.toLectureNote(userId) }

            // 4. Fetch Remote Custom Events
            val remoteEventsSnap = userDoc.collection("events").get().await()
            val remoteEvents = remoteEventsSnap.documents.mapNotNull { it.toCustomEvent(userId) }

            // 5. Fetch Remote Assignments
            val remoteAssignmentsSnap = userDoc.collection("assignments").get().await()
            val remoteAssignments = remoteAssignmentsSnap.documents.mapNotNull { it.toAssignment(userId) }

            // 6. Fetch Remote Settings
            val remoteSettingsDoc = userDoc.collection("settings").document("preferences").get().await()
            val remoteSettings = if (remoteSettingsDoc.exists() && remoteSettingsDoc.data != null) {
                UserSettingsSyncPayload.fromMap(remoteSettingsDoc.data!!)
            } else null

            // 7a. Merge Folders (LWW + cycle repair)
            val folderMerge = SyncConflictResolver.mergeFolders(localFolders, remoteFolders)
            if (folderMerge.cyclesBrokenCount > 0) {
                Log.i(TAG, "Folder sync repaired ${folderMerge.cyclesBrokenCount} cycle/depth/parent anomaly(ies)")
            }
            db.noteFolderDao().upsertAll(folderMerge.mergedList.map { it.copy(ownerId = it.ownerId ?: userId) })

            var pushedSuccess = 0
            var pushFailures = 0
            var firstPushError: String? = null

            folderMerge.toPushToRemote.forEach { folder ->
                val result = pushFolderToCloud(folder.copy(ownerId = folder.ownerId ?: userId), userId)
                if (result.isSuccess) pushedSuccess++ else {
                    pushFailures++
                    if (firstPushError == null) firstPushError = result.exceptionOrNull()?.localizedMessage
                }
            }

            // 7b. Non-destructive merge Notes (keeping slot naturalKey intact with conflict drafts)
            val noteMerge = SyncConflictResolver.mergeNotes(localNotes, remoteNotes)
            db.timetableDao().upsertNotes(noteMerge.mergedList.map { it.copy(ownerId = it.ownerId ?: userId) })

            noteMerge.toPushToRemote.forEach { note ->
                val result = pushNoteToCloud(note.copy(ownerId = note.ownerId ?: userId), userId)
                if (result.isSuccess) pushedSuccess++ else {
                    pushFailures++
                    if (firstPushError == null) firstPushError = result.exceptionOrNull()?.localizedMessage
                }
            }

            // 8. Merge Events
            val eventMerge = SyncConflictResolver.mergeEvents(localEvents, remoteEvents)
            db.customEventDao().upsertAll(eventMerge.mergedList.map { it.copy(ownerId = it.ownerId ?: userId) })
            eventMerge.toPushToRemote.forEach { event ->
                val result = pushEventToCloud(event.copy(ownerId = event.ownerId ?: userId), userId)
                if (result.isSuccess) pushedSuccess++ else {
                    pushFailures++
                    if (firstPushError == null) firstPushError = result.exceptionOrNull()?.localizedMessage
                }
            }

            // 9. Merge Assignments
            val assignmentMerge = SyncConflictResolver.mergeAssignments(localAssignments, remoteAssignments)
            db.assignmentDao().upsertAll(assignmentMerge.mergedList.map { it.copy(ownerId = it.ownerId ?: userId) })
            assignmentMerge.toPushToRemote.forEach { assignment ->
                val result = pushAssignmentToCloud(assignment.copy(ownerId = assignment.ownerId ?: userId), userId)
                if (result.isSuccess) pushedSuccess++ else {
                    pushFailures++
                    if (firstPushError == null) firstPushError = result.exceptionOrNull()?.localizedMessage
                }
            }

            // 10. Merge Settings
            val (resolvedSettings, shouldPushSettings) = SyncConflictResolver.mergeSettings(localSettings, remoteSettings)
            settingsManager.applySettings(resolvedSettings)
            if (!shouldPushSettings) {
                onRemoteSettingsPulled?.invoke()
            } else {
                val result = pushSettingsToCloud(resolvedSettings, userId)
                if (result.isSuccess) pushedSuccess++ else {
                    pushFailures++
                    if (firstPushError == null) firstPushError = result.exceptionOrNull()?.localizedMessage
                }
            }
            if (remoteNotes.isNotEmpty() || remoteEvents.isNotEmpty() || remoteAssignments.isNotEmpty()) {
                onUserScheduleDataSynced?.invoke()
            }

            // 11. Vacuum old tombstones (> 30 days old) only when all pushes succeeded
            if (pushFailures == 0) {
                val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000L)
                db.timetableDao().purgeNoteTombstones(thirtyDaysAgo)
                db.noteFolderDao().purgeTombstones(thirtyDaysAgo)
                db.customEventDao().purgeTombstones(thirtyDaysAgo)
                db.assignmentDao().purgeTombstones(thirtyDaysAgo)
            }

            val totalPulled = remoteNotes.size + remoteFolders.size + remoteEvents.size + remoteAssignments.size
            val finalStatus = if (pushFailures == 0) SyncState.SUCCESS else SyncState.ERROR
            if (pushFailures > 0) {
                _lastSyncError.value = firstPushError ?: "Some items failed to upload to cloud."
            } else {
                _lastSyncError.value = null
            }

            SyncMergeStats(
                pushedCount = pushedSuccess,
                pulledCount = totalPulled,
                conflictsResolvedCount = noteMerge.conflictsForkedCount,
                notesCount = noteMerge.mergedList.count { !it.isDeleted },
                foldersCount = folderMerge.mergedList.count { !it.isDeleted },
                cyclesBrokenCount = folderMerge.cyclesBrokenCount,
                eventsCount = eventMerge.mergedList.count { !it.isDeleted },
                assignmentsCount = assignmentMerge.mergedList.count { !it.isDeleted },
                status = finalStatus,
                failedCount = pushFailures,
                errorMessage = if (pushFailures > 0) (firstPushError ?: "$pushFailures item(s) could not sync to cloud.") else null
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val errMsg = e.localizedMessage ?: "Cloud sync failed."
            _lastSyncError.value = errMsg
            Log.w(TAG, "performFullUserSync failed: $errMsg", e)
            SyncMergeStats(
                notesCount = localNotes.count { !it.isDeleted },
                foldersCount = localFolders.count { !it.isDeleted },
                eventsCount = localEvents.count { !it.isDeleted },
                assignmentsCount = localAssignments.count { !it.isDeleted },
                status = SyncState.ERROR,
                failedCount = 1,
                errorMessage = errMsg
            )
        }
    }

    /**
     * Starts continuous real-time sync for a signed-in user across devices.
     */
    fun startAllSync(
        userId: String,
        scope: CoroutineScope,
        settingsManager: UserSettingsSyncManager? = null,
        startTimetableListener: Boolean = true,
        useLegacyTimetableCollection: Boolean = false
    ) {
        val store = resolvedFirestore ?: return
        synchronized(listenerLock) {
            if (activeUserId == userId && userListeners.isNotEmpty()) return
        }
        stopUserSync()
        if (startTimetableListener && synchronized(listenerLock) { timetableListeners.isEmpty() }) {
            startTimetableSync(scope, useLegacyCollectionListener = useLegacyTimetableCollection)
        }

        val userDoc = store.collection("users").document(userId)

        // Notes Listener
        val notesListener = userDoc.collection("notes")
            .addSnapshotListener(snapshotExecutor) { snap, error ->
                if (error != null) {
                    Log.w(TAG, "User notes listener error: ${error.message}")
                    _lastSyncError.value = error.localizedMessage ?: error.code.name
                    return@addSnapshotListener
                }
                val changes = snap?.documentChanges ?: return@addSnapshotListener
                if (changes.isEmpty()) return@addSnapshotListener
                val snapshotChanges = changes.mapNotNull { change ->
                    val note = change.document.toLectureNote(userId) ?: return@mapNotNull null
                    note to (change.type == DocumentChange.Type.REMOVED)
                }
                if (snapshotChanges.isEmpty()) return@addSnapshotListener
                val stillActive = synchronized(listenerLock) { activeUserId == userId }
                if (!stillActive) return@addSnapshotListener
                scope.launch(Dispatchers.IO) {
                    applyNoteSnapshotChanges(userId, snapshotChanges)
                }
            }

        // Events Listener (resolves local primary key id in O(1) via batch map to avoid N+1 SQLite queries)
        val eventsListener = userDoc.collection("events")
            .addSnapshotListener(snapshotExecutor) { snap, error ->
                if (error != null) {
                    Log.w(TAG, "User events listener error: ${error.message}")
                    _lastSyncError.value = error.localizedMessage ?: error.code.name
                    return@addSnapshotListener
                }
                val changes = snap?.documentChanges ?: return@addSnapshotListener
                if (changes.isEmpty()) return@addSnapshotListener
                val snapshotChanges = changes.mapNotNull { change ->
                    val event = change.document.toCustomEvent(userId) ?: return@mapNotNull null
                    event to (change.type == DocumentChange.Type.REMOVED)
                }
                if (snapshotChanges.isEmpty()) return@addSnapshotListener
                val stillActive = synchronized(listenerLock) { activeUserId == userId }
                if (!stillActive) return@addSnapshotListener
                scope.launch(Dispatchers.IO) {
                    applyEventSnapshotChanges(userId, snapshotChanges)
                }
            }

        // Assignments Listener (resolves local primary key id in O(1) via batch map to avoid N+1 SQLite queries)
        val assignmentsListener = userDoc.collection("assignments")
            .addSnapshotListener(snapshotExecutor) { snap, error ->
                if (error != null) {
                    Log.w(TAG, "User assignments listener error: ${error.message}")
                    _lastSyncError.value = error.localizedMessage ?: error.code.name
                    return@addSnapshotListener
                }
                val changes = snap?.documentChanges ?: return@addSnapshotListener
                if (changes.isEmpty()) return@addSnapshotListener
                val snapshotChanges = changes.mapNotNull { change ->
                    val assignment = change.document.toAssignment(userId) ?: return@mapNotNull null
                    assignment to (change.type == DocumentChange.Type.REMOVED)
                }
                if (snapshotChanges.isEmpty()) return@addSnapshotListener
                val stillActive = synchronized(listenerLock) { activeUserId == userId }
                if (!stillActive) return@addSnapshotListener
                scope.launch(Dispatchers.IO) {
                    applyAssignmentSnapshotChanges(userId, snapshotChanges)
                }
            }

        val settingsListener = settingsManager?.let { mgr ->
            userDoc.collection("settings").document("preferences")
                .addSnapshotListener(snapshotExecutor) { doc, error ->
                    if (error != null) {
                        Log.w(TAG, "User settings listener error: ${error.message}")
                        _lastSyncError.value = error.localizedMessage ?: error.code.name
                        return@addSnapshotListener
                    }
                    if (doc == null || !doc.exists() || doc.data == null) return@addSnapshotListener
                    val remoteSettings = UserSettingsSyncPayload.fromMap(doc.data!!)
                    val stillActive = synchronized(listenerLock) { activeUserId == userId }
                    if (!stillActive) return@addSnapshotListener
                    scope.launch(Dispatchers.IO) {
                        syncSettingsSnapshotUpdate(remoteSettings, mgr)
                    }
                }
        }

        // Folders Listener
        val foldersListener = userDoc.collection("folders")
            .addSnapshotListener(snapshotExecutor) { snap, error ->
                if (error != null) {
                    Log.w(TAG, "User folders listener error: ${error.message}")
                    _lastSyncError.value = error.localizedMessage ?: error.code.name
                    return@addSnapshotListener
                }
                val changes = snap?.documentChanges ?: return@addSnapshotListener
                if (changes.isEmpty()) return@addSnapshotListener
                val snapshotChanges = changes.mapNotNull { change ->
                    val folder = change.document.toNoteFolder(userId) ?: return@mapNotNull null
                    folder to (change.type == DocumentChange.Type.REMOVED)
                }
                if (snapshotChanges.isEmpty()) return@addSnapshotListener
                val stillActive = synchronized(listenerLock) { activeUserId == userId }
                if (!stillActive) return@addSnapshotListener
                scope.launch(Dispatchers.IO) {
                    applyFolderSnapshotChanges(userId, snapshotChanges)
                }
            }

        synchronized(listenerLock) {
            activeUserId = userId
            userListeners.add(notesListener)
            userListeners.add(foldersListener)
            userListeners.add(eventsListener)
            userListeners.add(assignmentsListener)
            settingsListener?.let { userListeners.add(it) }
        }
    }

    internal suspend fun applyNoteSnapshotChanges(
        userId: String,
        changes: List<Pair<LectureNote, Boolean>>
    ) {
        val existingByKey = db.timetableDao().getAllNotesRawSyncForUser(userId).associateBy { it.naturalKey }
        val toUpsert = mutableListOf<LectureNote>()
        val toPush = mutableListOf<LectureNote>()

        changes.forEach { (remoteNote, isRemoved) ->
            val existing = existingByKey[remoteNote.naturalKey]
            if (isRemoved) {
                if (existing != null && !existing.isDeleted) {
                    toUpsert.add(
                        existing.copy(
                            isDeleted = true,
                            updatedAt = maxOf(existing.updatedAt, remoteNote.updatedAt),
                            ownerId = existing.ownerId ?: userId
                        )
                    )
                }
            } else if (existing == null) {
                toUpsert.add(remoteNote.copy(ownerId = userId))
            } else {
                val mergeResult = SyncConflictResolver.mergeNotes(listOf(existing), listOf(remoteNote))
                val resolved = mergeResult.mergedList.firstOrNull()?.let {
                    it.copy(ownerId = it.ownerId ?: userId)
                }
                if (resolved != null && resolved != existing) {
                    toUpsert.add(resolved)
                }
                mergeResult.toPushToRemote.forEach { pushItem ->
                    val normalized = pushItem.copy(ownerId = pushItem.ownerId ?: userId)
                    if (mergeResult.conflictsForkedCount > 0 || normalized.updatedAt > remoteNote.updatedAt) {
                        toPush.add(normalized)
                    }
                }
            }
        }

        if (toUpsert.isNotEmpty()) {
            db.timetableDao().upsertNotes(toUpsert)
            onUserScheduleDataSynced?.invoke()
        }
        if (toPush.isNotEmpty() && resolvedFirestore != null) {
            toPush.distinctBy { it.naturalKey }.forEach { note ->
                pushNoteToCloud(note, userId)
            }
        }
    }

    internal suspend fun applyFolderSnapshotChanges(
        userId: String,
        changes: List<Pair<NoteFolder, Boolean>>
    ) {
        val allLocal = db.noteFolderDao().getAllRawSyncForUser(userId)
        val existingById = allLocal.associateBy { it.id }.toMutableMap()
        val toPush = linkedMapOf<String, NoteFolder>()

        // Perform pure LWW comparison per incoming doc WITHOUT isolated graph repair,
        // so valid subfolders whose parent already lives in Room are never flattened to root.
        changes.forEach { (remoteFolder, isRemoved) ->
            val existing = existingById[remoteFolder.id]
            if (isRemoved) {
                if (existing != null && !existing.isDeleted) {
                    val tomb = existing.copy(
                        isDeleted = true,
                        updatedAt = maxOf(existing.updatedAt, remoteFolder.updatedAt),
                        ownerId = existing.ownerId ?: userId
                    )
                    existingById[remoteFolder.id] = tomb
                }
            } else if (existing == null) {
                existingById[remoteFolder.id] = remoteFolder.copy(ownerId = remoteFolder.ownerId ?: userId)
            } else {
                when {
                    remoteFolder.updatedAt > existing.updatedAt -> {
                        existingById[remoteFolder.id] = remoteFolder.copy(ownerId = existing.ownerId ?: userId)
                    }
                    existing.updatedAt > remoteFolder.updatedAt -> {
                        toPush[existing.id] = existing.copy(ownerId = existing.ownerId ?: userId)
                    }
                    else -> {
                        existingById[remoteFolder.id] = existing.copy(ownerId = existing.ownerId ?: userId)
                    }
                }
            }
        }

        // Run cycle, dangling-parent, and MAX_DEPTH repair once over the FULL folder graph.
        val beforeRepair = existingById.toMap()
        val finalMerge = SyncConflictResolver.mergeFolders(
            localFolders = beforeRepair.values.toList(),
            remoteFolders = emptyList()
        )
        val localBeforeById = allLocal.associateBy { it.id }
        val changed = finalMerge.mergedList.filter { resolved ->
            val prev = localBeforeById[resolved.id]
            prev == null || prev != resolved
        }
        if (changed.isNotEmpty()) {
            db.noteFolderDao().upsertAll(changed.map { it.copy(ownerId = it.ownerId ?: userId) })
        }
        if (finalMerge.cyclesBrokenCount > 0) {
            finalMerge.mergedList.forEach { resolved ->
                val prior = beforeRepair[resolved.id]
                if (prior != null && (resolved.parentId != prior.parentId || resolved.updatedAt != prior.updatedAt)) {
                    toPush[resolved.id] = resolved.copy(ownerId = resolved.ownerId ?: userId)
                }
            }
        }
        if (toPush.isNotEmpty() && resolvedFirestore != null) {
            pushFoldersBatchToCloud(toPush.values.toList(), userId)
        }
    }

    internal suspend fun applyEventSnapshotChanges(
        userId: String,
        changes: List<Pair<CustomEvent, Boolean>>
    ) {
        val existingByUuid = db.customEventDao().getAllRawSyncForUser(userId).associateBy { it.clientUuid }
        val toUpsert = mutableListOf<CustomEvent>()
        val toPush = mutableListOf<CustomEvent>()

        changes.forEach { (remoteEvent, isRemoved) ->
            val existing = existingByUuid[remoteEvent.clientUuid]
            if (isRemoved) {
                if (existing != null && !existing.isDeleted) {
                    toUpsert.add(
                        existing.copy(
                            isDeleted = true,
                            updatedAt = maxOf(existing.updatedAt, remoteEvent.updatedAt),
                            ownerId = existing.ownerId ?: userId
                        )
                    )
                }
            } else if (existing == null) {
                toUpsert.add(remoteEvent.copy(id = 0L, ownerId = userId))
            } else {
                val mergeResult = SyncConflictResolver.mergeEvents(listOf(existing), listOf(remoteEvent))
                val resolved = mergeResult.mergedList.firstOrNull()?.let {
                    it.copy(id = existing.id, ownerId = it.ownerId ?: userId)
                }
                if (resolved != null && resolved != existing) {
                    toUpsert.add(resolved)
                }
                mergeResult.toPushToRemote.forEach { pushItem ->
                    if (pushItem.updatedAt > remoteEvent.updatedAt) {
                        toPush.add(pushItem.copy(ownerId = pushItem.ownerId ?: userId))
                    }
                }
            }
        }

        if (toUpsert.isNotEmpty()) {
            db.customEventDao().upsertAll(toUpsert)
            onUserScheduleDataSynced?.invoke()
        }
        if (toPush.isNotEmpty() && resolvedFirestore != null) {
            toPush.distinctBy { it.clientUuid }.forEach { event ->
                pushEventToCloud(event, userId)
            }
        }
    }

    internal suspend fun applyAssignmentSnapshotChanges(
        userId: String,
        changes: List<Pair<Assignment, Boolean>>
    ) {
        val existingByUuid = db.assignmentDao().getAllRawSyncForUser(userId).associateBy { it.clientUuid }
        val toUpsert = mutableListOf<Assignment>()
        val toPush = mutableListOf<Assignment>()

        changes.forEach { (remoteAssignment, isRemoved) ->
            val existing = existingByUuid[remoteAssignment.clientUuid]
            if (isRemoved) {
                if (existing != null && !existing.isDeleted) {
                    toUpsert.add(
                        existing.copy(
                            isDeleted = true,
                            updatedAt = maxOf(existing.updatedAt, remoteAssignment.updatedAt),
                            ownerId = existing.ownerId ?: userId
                        )
                    )
                }
            } else if (existing == null) {
                toUpsert.add(remoteAssignment.copy(id = 0L, ownerId = userId))
            } else {
                val mergeResult = SyncConflictResolver.mergeAssignments(listOf(existing), listOf(remoteAssignment))
                val resolved = mergeResult.mergedList.firstOrNull()?.let {
                    it.copy(id = existing.id, ownerId = it.ownerId ?: userId)
                }
                if (resolved != null && resolved != existing) {
                    toUpsert.add(resolved)
                }
                mergeResult.toPushToRemote.forEach { pushItem ->
                    if (pushItem.updatedAt > remoteAssignment.updatedAt) {
                        toPush.add(pushItem.copy(ownerId = pushItem.ownerId ?: userId))
                    }
                }
            }
        }

        if (toUpsert.isNotEmpty()) {
            db.assignmentDao().upsertAll(toUpsert)
            onUserScheduleDataSynced?.invoke()
        }
        if (toPush.isNotEmpty() && resolvedFirestore != null) {
            toPush.distinctBy { it.clientUuid }.forEach { assignment ->
                pushAssignmentToCloud(assignment, userId)
            }
        }
    }

    internal suspend fun syncSettingsSnapshotUpdate(
        remoteSettings: UserSettingsSyncPayload,
        settingsManager: UserSettingsSyncManager
    ): Boolean {
        val localSettings = settingsManager.exportCurrentSettings()
        val (resolved, shouldPush) = SyncConflictResolver.mergeSettings(localSettings, remoteSettings)
        if (!shouldPush && resolved != localSettings) {
            settingsManager.applySettings(resolved)
            onRemoteSettingsPulled?.invoke()
            return true
        }
        return false
    }

    fun stopTimetableSync() {
        synchronized(listenerLock) {
            timetableListeners.forEach { it.remove() }
            timetableListeners.clear()
        }
    }

    fun stopUserSync() {
        synchronized(listenerLock) {
            userListeners.forEach { it.remove() }
            userListeners.clear()
            activeUserId = null
        }
    }

    fun stopAllSync() {
        stopTimetableSync()
        stopUserSync()
    }

    internal fun hasActiveTimetableListeners(): Boolean = synchronized(listenerLock) {
        timetableListeners.isNotEmpty()
    }

    internal fun hasActiveUserListeners(): Boolean = synchronized(listenerLock) {
        userListeners.isNotEmpty()
    }

    suspend fun pushNoteToCloud(note: LectureNote, userId: String): Result<Unit> {
        val store = resolvedFirestore ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        if (note.naturalKey.isBlank() || note.naturalKey.contains('/') || note.naturalKey.length > 256) {
            return Result.failure(IllegalArgumentException("Invalid note document key"))
        }
        return try {
            store.collection("users").document(userId)
                .collection("notes").document(note.naturalKey)
                .set(note.toFirestoreMap(userId), SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushNotesBatchToCloud(notes: List<LectureNote>, userId: String): Result<Int> {
        if (notes.isEmpty()) return Result.success(0)
        val store = resolvedFirestore ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val validNotes = notes.distinctBy { it.naturalKey }.filter {
            it.naturalKey.isNotBlank() && !it.naturalKey.contains('/') && it.naturalKey.length <= 256
        }
        if (validNotes.isEmpty()) return Result.success(0)
        return try {
            val notesRef = store.collection("users").document(userId).collection("notes")
            validNotes.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { note ->
                    batch.set(notesRef.document(note.naturalKey), note.toFirestoreMap(userId), SetOptions.merge())
                }
                batch.commit().await()
            }
            Result.success(validNotes.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushFolderToCloud(folder: NoteFolder, userId: String): Result<Unit> {
        val store = resolvedFirestore ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        if (!isValidFolderForCloud(folder)) {
            return Result.failure(IllegalArgumentException("Invalid folder document key or name"))
        }
        return try {
            store.collection("users").document(userId)
                .collection("folders").document(folder.id)
                .set(folder.toFirestoreMap(userId), SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushFoldersBatchToCloud(folders: List<NoteFolder>, userId: String): Result<Int> {
        if (folders.isEmpty()) return Result.success(0)
        val store = resolvedFirestore ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val validFolders = folders.distinctBy { it.id }.filter(::isValidFolderForCloud)
        if (validFolders.isEmpty()) return Result.success(0)
        return try {
            val foldersRef = store.collection("users").document(userId).collection("folders")
            validFolders.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { folder ->
                    batch.set(foldersRef.document(folder.id), folder.toFirestoreMap(userId), SetOptions.merge())
                }
                batch.commit().await()
            }
            Result.success(validFolders.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private fun isValidFolderForCloud(folder: NoteFolder): Boolean =
        folder.id.isNotBlank() &&
            folder.id.length <= 128 &&
            !folder.id.contains('/') &&
            folder.name.trim().isNotEmpty()

    suspend fun pushEventToCloud(event: CustomEvent, userId: String): Result<Unit> {
        val store = resolvedFirestore ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            store.collection("users").document(userId)
                .collection("events").document(event.clientUuid)
                .set(event.toFirestoreMap(userId), SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushAssignmentToCloud(assignment: Assignment, userId: String): Result<Unit> {
        val store = resolvedFirestore ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            store.collection("users").document(userId)
                .collection("assignments").document(assignment.clientUuid)
                .set(assignment.toFirestoreMap(userId), SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun pushSettingsToCloud(settings: UserSettingsSyncPayload, userId: String): Result<Unit> {
        val store = resolvedFirestore ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        return try {
            store.collection("users").document(userId)
                .collection("settings").document("preferences")
                .set(settings.toMap(), SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    /**
     * Best-effort upsert of the root `/users/{userId}` profile document matching
     * `firestore.rules` (`isValidUserProfile`) so the user document exists in Firestore.
     */
    suspend fun upsertUserProfile(
        userId: String,
        displayName: String?,
        email: String?,
        photoUrl: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid user ID"))
        val store = resolvedFirestore ?: return@withContext Result.failure(IllegalStateException("Firestore unavailable"))
        try {
            val payload = mapOf(
                "displayName" to displayName?.take(128),
                "email" to email?.take(254),
                "photoUrl" to photoUrl?.take(512),
                "updatedAt" to System.currentTimeMillis()
            ).filterValues { it != null }
            store.collection("users").document(userId)
                .set(payload, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, "Root profile upsert skipped: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Propagates a Danger Zone notes reset to Cloud Firestore by writing `is_deleted = true`
     * tombstones onto all active remote note documents so they cannot resurrect on subsequent syncs.
     */
    suspend fun resetCloudNotes(
        userId: String,
        timestamp: Long = System.currentTimeMillis()
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid user ID"))
        val store = resolvedFirestore ?: return@withContext Result.failure(IllegalStateException("Firestore unavailable"))
        try {
            val notesRef = store.collection("users").document(userId).collection("notes")
            val remoteSnap = notesRef.get().await()
            val pendingMaps = mutableListOf<Pair<String, Map<String, Any?>>>()
            val pendingDeletes = mutableListOf<com.google.firebase.firestore.DocumentReference>()

            remoteSnap.documents.forEach { doc ->
                val remote = doc.toLectureNote(userId)
                if (remote == null) {
                    pendingDeletes.add(doc.reference)
                } else if (!remote.isDeleted) {
                    val tombstone = remote.copy(
                        isDeleted = true,
                        updatedAt = maxOf(timestamp, remote.updatedAt + 1L),
                        ownerId = userId
                    )
                    pendingMaps.add(doc.id to tombstone.toFirestoreMap(userId))
                }
            }

            pendingMaps.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { (docId, data) ->
                    batch.set(notesRef.document(docId), data, SetOptions.merge())
                }
                batch.commit().await()
            }
            pendingDeletes.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }

            Result.success(pendingMaps.size + pendingDeletes.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _lastSyncError.value = e.localizedMessage ?: "Failed to reset cloud notes."
            Result.failure(e)
        }
    }

    suspend fun resetCloudFolders(
        userId: String,
        timestamp: Long = System.currentTimeMillis()
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid user ID"))
        val store = resolvedFirestore ?: return@withContext Result.failure(IllegalStateException("Firestore unavailable"))
        try {
            val foldersRef = store.collection("users").document(userId).collection("folders")
            val remoteSnap = foldersRef.get().await()
            val pendingMaps = mutableListOf<Pair<String, Map<String, Any?>>>()
            val pendingDeletes = mutableListOf<com.google.firebase.firestore.DocumentReference>()

            remoteSnap.documents.forEach { doc ->
                val remote = doc.toNoteFolder(userId)
                if (remote == null) {
                    pendingDeletes.add(doc.reference)
                } else if (!remote.isDeleted) {
                    val tombstone = remote.copy(
                        isDeleted = true,
                        updatedAt = maxOf(timestamp, remote.updatedAt + 1L),
                        ownerId = userId
                    )
                    pendingMaps.add(doc.id to tombstone.toFirestoreMap(userId))
                }
            }

            pendingMaps.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { (docId, data) ->
                    batch.set(foldersRef.document(docId), data, SetOptions.merge())
                }
                batch.commit().await()
            }
            pendingDeletes.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }

            Result.success(pendingMaps.size + pendingDeletes.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _lastSyncError.value = e.localizedMessage ?: "Failed to reset cloud folders."
            Result.failure(e)
        }
    }

    /**
     * Propagates a Danger Zone custom events reset to Cloud Firestore using tombstones.
     */
    suspend fun resetCloudEvents(
        userId: String,
        timestamp: Long = System.currentTimeMillis()
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid user ID"))
        val store = resolvedFirestore ?: return@withContext Result.failure(IllegalStateException("Firestore unavailable"))
        try {
            val eventsRef = store.collection("users").document(userId).collection("events")
            val remoteSnap = eventsRef.get().await()
            val pendingMaps = mutableListOf<Pair<String, Map<String, Any?>>>()
            val pendingDeletes = mutableListOf<com.google.firebase.firestore.DocumentReference>()

            remoteSnap.documents.forEach { doc ->
                val remote = doc.toCustomEvent(userId)
                if (remote == null) {
                    pendingDeletes.add(doc.reference)
                } else if (!remote.isDeleted) {
                    val tombstone = remote.copy(
                        isDeleted = true,
                        updatedAt = maxOf(timestamp, remote.updatedAt + 1L),
                        ownerId = userId
                    )
                    pendingMaps.add(doc.id to tombstone.toFirestoreMap(userId))
                }
            }

            pendingMaps.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { (docId, data) ->
                    batch.set(eventsRef.document(docId), data, SetOptions.merge())
                }
                batch.commit().await()
            }
            pendingDeletes.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }

            Result.success(pendingMaps.size + pendingDeletes.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _lastSyncError.value = e.localizedMessage ?: "Failed to reset cloud events."
            Result.failure(e)
        }
    }

    /**
     * Propagates a Danger Zone assignments/tasks reset to Cloud Firestore using tombstones.
     */
    suspend fun resetCloudAssignments(
        userId: String,
        timestamp: Long = System.currentTimeMillis()
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid user ID"))
        val store = resolvedFirestore ?: return@withContext Result.failure(IllegalStateException("Firestore unavailable"))
        try {
            val tasksRef = store.collection("users").document(userId).collection("assignments")
            val remoteSnap = tasksRef.get().await()
            val pendingMaps = mutableListOf<Pair<String, Map<String, Any?>>>()
            val pendingDeletes = mutableListOf<com.google.firebase.firestore.DocumentReference>()

            remoteSnap.documents.forEach { doc ->
                val remote = doc.toAssignment(userId)
                if (remote == null) {
                    pendingDeletes.add(doc.reference)
                } else if (!remote.isDeleted) {
                    val tombstone = remote.copy(
                        isDeleted = true,
                        updatedAt = maxOf(timestamp, remote.updatedAt + 1L),
                        ownerId = userId
                    )
                    pendingMaps.add(doc.id to tombstone.toFirestoreMap(userId))
                }
            }

            pendingMaps.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { (docId, data) ->
                    batch.set(tasksRef.document(docId), data, SetOptions.merge())
                }
                batch.commit().await()
            }
            pendingDeletes.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }

            Result.success(pendingMaps.size + pendingDeletes.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _lastSyncError.value = e.localizedMessage ?: "Failed to reset cloud tasks."
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes all synced documents (notes, events, assignments, preferences, and root profile doc)
     * stored in Cloud Firestore for [userId]. Returns the number of deleted cloud documents.
     */
    suspend fun deleteAllCloudUserData(userId: String): Result<Int> = withContext(NonCancellable + Dispatchers.IO) {
        if (userId.isBlank()) return@withContext Result.failure(IllegalArgumentException("Invalid user ID"))
        val store = resolvedFirestore ?: return@withContext Result.failure(IllegalStateException("Cloud sync service is unavailable."))
        try {
            val userDoc = store.collection("users").document(userId)
            val refsToDelete = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            listOf("notes", "folders", "events", "assignments", "settings").forEach { subcollection ->
                val snap = userDoc.collection(subcollection).get().await()
                snap.documents.forEach { doc -> refsToDelete.add(doc.reference) }
            }
            refsToDelete.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = store.batch()
                chunk.forEach { ref -> batch.delete(ref) }
                batch.commit().await()
            }
            runCatching { userDoc.delete().await() }
            _lastSyncError.value = null
            Result.success(refsToDelete.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val errMsg = e.localizedMessage ?: "Failed to delete cloud backup data."
            _lastSyncError.value = errMsg
            Log.w(TAG, "deleteAllCloudUserData failed: $errMsg", e)
            Result.failure(e)
        }
    }

    /**
     * Converts a signed-out user's active local rows back into un-scoped Guest rows (and purges
     * deleted tombstones for that user) after cloud backup deletion when the user keeps local data.
     */
    suspend fun demoteUserToGuestOnCloudDelete(userId: String) = withContext(NonCancellable + Dispatchers.IO) {
        stopUserSync()
        db.timetableDao().purgeUserDeletedNotes(userId)
        db.timetableDao().demoteUserNotesToGuest(userId)
        db.noteFolderDao().purgeUserDeletedFolders(userId)
        db.noteFolderDao().demoteUserFoldersToGuest(userId)
        db.noteAttachmentDao().demoteUserAttachmentsToGuest(userId)
        db.customEventDao().purgeUserDeletedTombstones(userId)
        db.customEventDao().demoteUserDataToGuest(userId)
        db.assignmentDao().purgeUserDeletedTombstones(userId)
        db.assignmentDao().demoteUserDataToGuest(userId)
    }

    /**
     * Stops user cloud listeners and cleanly purges an account's personal data from local SQLite
     * upon explicit sign-out, preventing cross-user data leakage on the same device.
     */
    suspend fun purgeUserDataOnSignOut(
        userId: String,
        context: android.content.Context? = null
    ) = withContext(NonCancellable + Dispatchers.IO) {
        stopUserSync()
        val userAttachmentPaths = if (context != null) {
            val legacyPaths = db.timetableDao().getAllNotesRawSyncForUser(userId)
                .filter { it.ownerId == userId }
                .mapNotNull { it.attachmentPath?.takeIf { path -> path.isNotBlank() } }
            val multiPaths = db.noteAttachmentDao().getPathsForUserSync(userId)
            (legacyPaths + multiPaths).toSet()
        } else {
            emptySet()
        }
        db.timetableDao().purgeUserNotes(userId)
        db.noteFolderDao().purgeUserFolders(userId)
        db.noteAttachmentDao().purgeUserAttachments(userId)
        db.customEventDao().purgeUserData(userId)
        db.assignmentDao().purgeUserData(userId)
        if (context != null) {
            com.lectures.features.notes.NoteDraftStore.clearAll(context.applicationContext)
            if (userAttachmentPaths.isNotEmpty()) {
                val remainingLegacy = db.timetableDao().getAllNotesRawSync()
                    .mapNotNull { it.attachmentPath?.takeIf { path -> path.isNotBlank() } }
                val remainingMulti = db.noteAttachmentDao().getAllPathsSync()
                val remainingPaths = (remainingLegacy + remainingMulti).toSet()
                (userAttachmentPaths - remainingPaths).forEach { orphanPath ->
                    com.lectures.core.storage.AttachmentStore.delete(context.applicationContext, orphanPath)
                }
            }
        }
    }

    internal suspend fun applyLiveTimetableChanges(
        toUpsert: List<TimetableEntry>,
        toRemove: List<String>
    ): Boolean = withContext(Dispatchers.IO) {
        liveTimetableMutex.withLock {
            val applyStart = System.currentTimeMillis()
            db.withTransaction {
                val upsertedKeys = toUpsert.map { it.naturalKey }.toSet()
                val removalCandidates = toRemove.distinct().filterNot { it in upsertedKeys }
                val existingEntries = if (toUpsert.isNotEmpty() || removalCandidates.size > 1) {
                    db.timetableDao().getAllEntriesSync()
                } else {
                    emptyList()
                }
                val existingByKey = existingEntries.associateBy { it.naturalKey }

                // Skip identical rows so Room does not invalidate the timetable table and
                // re-trigger downstream schedule matching + UI recompositions on every launch.
                val changedUpserts = if (toUpsert.isNotEmpty()) {
                    toUpsert.filter { incoming -> existingByKey[incoming.naturalKey] != incoming }
                } else {
                    emptyList()
                }
                if (changedUpserts.isNotEmpty()) {
                    db.timetableDao().upsertEntries(changedUpserts)
                }

                if (removalCandidates.isEmpty()) {
                    if (toUpsert.isNotEmpty()) {
                        Log.d(
                            TAG,
                            "StartupTrace: timetable diff applied changed=${changedUpserts.size}/${toUpsert.size} removed=0 in ${System.currentTimeMillis() - applyStart}ms"
                        )
                    }
                    return@withTransaction true
                }

                val existingRemovals = if (existingByKey.isNotEmpty() || removalCandidates.size > 1) {
                    removalCandidates.filter { key -> key in existingByKey }
                } else {
                    removalCandidates.filter { key -> db.timetableDao().getEntryByNaturalKey(key) != null }
                }
                if (existingRemovals.isEmpty()) return@withTransaction true

                val existingCount = if (existingByKey.isNotEmpty() || removalCandidates.size > 1) {
                    val distinctNewKeys = changedUpserts.asSequence()
                        .map { it.naturalKey }
                        .distinct()
                        .count { it !in existingByKey }
                    existingEntries.size + distinctNewKeys
                } else {
                    db.timetableDao().getEntryCount()
                }
                val localMetaCount = db.timetableDao().getTimetableMetadataSync()?.totalSessions ?: 0
                val baselineCount = maxOf(existingCount, localMetaCount)
                val projectedCount = (existingCount - existingRemovals.size).coerceAtLeast(0)
                if (!TimetableSyncWorker.isValidEntryCountForReplacement(baselineCount, projectedCount)) {
                    Log.w(
                        TAG,
                        "Blocking suspicious live timetable removal batch (${existingRemovals.size} of $existingCount entries; baseline=$baselineCount, projected=$projectedCount)."
                    )
                    return@withTransaction false
                }
                existingRemovals.forEach { key ->
                    db.timetableDao().deleteByNaturalKey(key)
                }
                Log.d(
                    TAG,
                    "StartupTrace: timetable diff applied changed=${changedUpserts.size}/${toUpsert.size} removed=${existingRemovals.size} in ${System.currentTimeMillis() - applyStart}ms"
                )
                true
            }
        }
    }

    companion object {
        private const val TAG = "SyncRepository"
        private const val FIRESTORE_BATCH_LIMIT = 400
    }
}

private fun LectureNote.toFirestoreMap(userId: String): Map<String, Any?> = mapOf(
    "natural_key" to naturalKey,
    "title" to title,
    "content" to content,
    "colour_tag" to colourTag,
    "alarm_minutes" to alarmMinutes,
    "tag" to tag,
    "attached_class" to attachedClass,
    "attachment_name" to attachmentName,
    "attachment_path" to attachmentPath,
    "folder_id" to folderId?.takeIf { it.isNotBlank() }?.take(128),
    "is_pinned" to isPinned,
    "is_deleted" to isDeleted,
    "owner_id" to (ownerId ?: userId),
    "updated_at" to updatedAt
)

private fun NoteFolder.toFirestoreMap(userId: String): Map<String, Any?> = mapOf(
    "id" to id,
    "name" to name.trim().take(NoteFolder.MAX_NAME_LENGTH),
    "parent_id" to parentId?.takeIf { it.isNotBlank() && it != id }?.take(128),
    "color_hex" to colorHex?.takeIf { it.isNotBlank() }?.take(16),
    "sort_order" to sortOrder.coerceIn(0, 100000),
    "is_deleted" to isDeleted,
    "owner_id" to (ownerId ?: userId),
    "updated_at" to updatedAt
)

private fun CustomEvent.toFirestoreMap(userId: String): Map<String, Any?> = mapOf(
    "client_uuid" to clientUuid,
    "title" to title,
    "day_of_week" to dayOfWeek,
    "start_time" to startTime,
    "end_time" to endTime,
    "location" to location,
    "notes" to notes,
    "repeat_weekly" to repeatWeekly,
    "alarm_minutes" to alarmMinutes,
    "category" to category,
    "color_tag" to colorTag,
    "owner_id" to (ownerId ?: userId),
    "updated_at" to updatedAt,
    "is_deleted" to isDeleted
)

private fun Assignment.toFirestoreMap(userId: String): Map<String, Any?> = mapOf(
    "client_uuid" to clientUuid,
    "title" to title,
    "course_code" to courseCode,
    "due_date" to dueDate,
    "reminder_minutes" to reminderMinutes,
    "priority" to priority,
    "notes" to notes,
    "completed" to completed,
    "owner_id" to (ownerId ?: userId),
    "updated_at" to updatedAt,
    "is_deleted" to isDeleted
)

private fun com.google.firebase.firestore.DocumentSnapshot.toRemoteTimetableRelease(): RemoteTimetableRelease {
    val versionLabel = getString("version_label") ?: getString("version") ?: "Final Timetable"
    val isFinal = getBoolean("is_final") ?: (getString("status")?.equals("FINAL", ignoreCase = true) == true)
    val acadYear = getString("academic_year") ?: com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR
    val semester = getString("semester") ?: com.lectures.features.calendar.AcademicCalendarEngine.DEFAULT_SEMESTER
    val releaseNotes = getString("release_notes")
    val totalSessions = getLong("total_sessions")?.toInt()
        ?: com.lectures.features.timetable.domain.TimetableMetadata.DEFAULT_TOTAL_SESSIONS
    val remoteUpdated = getLong("last_updated")
        ?: getLong("updated_at")
        ?: getTimestamp("updated_at")?.toDate()?.time
        ?: 0L
    val explicitDraftNumber = getLong("draft_number")?.toInt()?.takeIf { it > 0 }

    val resolved = com.lectures.features.timetable.domain.TimetableVersionResolver.resolve(
        rawVersion = versionLabel,
        isExplicitFinal = isFinal,
        academicYear = acadYear,
        semester = semester,
        releaseNotes = releaseNotes,
        totalEntries = totalSessions,
        lastUpdatedMillis = remoteUpdated
    )
    val meta = if (!resolved.isFinal && explicitDraftNumber != null) {
        resolved.copy(draftNumber = explicitDraftNumber)
    } else {
        resolved
    }
    return RemoteTimetableRelease(
        metadata = meta,
        releaseId = getString("release_id")?.trim()?.ifBlank { null },
        contentHash = getString("content_hash")?.trim()?.ifBlank { null },
        bundleSha256 = getString("bundle_sha256")?.trim()?.ifBlank { null },
        bundleUrl = getString("bundle_url")?.trim()?.ifBlank { null },
        previousReleaseId = getString("previous_release_id")?.trim()?.ifBlank { null }
    )
}

private fun com.google.firebase.firestore.DocumentSnapshot.toTimetableEntry(): TimetableEntry? {
    return try {
        val sharedWithRaw = get("shared_with") as? List<*>
        val sharedList = sharedWithRaw?.mapNotNull { it?.toString() } ?: emptyList()
        TimetableEntry(
            natural_key = id,
            program_group = getString("program_group") ?: return null,
            day = getString("day") ?: return null,
            time_slot = getString("time_slot") ?: "",
            start_time = getString("start_time") ?: "",
            end_time = getString("end_time"),
            course_code = getString("course_code") ?: return null,
            course_title = getString("course_title") ?: "",
            session_type = getString("session_type"),
            lecturer = getString("lecturer"),
            room = getString("room"),
            shared_with = sharedList,
            floor = getLong("floor")?.toInt() ?: com.lectures.features.rooms.UniversityDirectory.resolveLevel(getString("room"))?.floorNumber
        )
    } catch (e: Exception) { null }
}

private fun sanitizeRelativeAttachmentPath(raw: String?): String? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= 512 } ?: return null
    if (trimmed.contains("..") || trimmed.startsWith("/") || trimmed.startsWith("\\")) {
        return null
    }
    return trimmed
}

private fun com.google.firebase.firestore.DocumentSnapshot.toLectureNote(fallbackOwnerId: String? = null): LectureNote? {
    return try {
        LectureNote(
            naturalKey = getString("natural_key") ?: id,
            title = getString("title"),
            content = getString("content") ?: "",
            updatedAt = getLong("updated_at") ?: getTimestamp("updated_at")?.toDate()?.time ?: System.currentTimeMillis(),
            colourTag = getString("colour_tag"),
            alarmMinutes = getLong("alarm_minutes")?.toInt(),
            tag = getString("tag"),
            attachedClass = getString("attached_class"),
            attachmentName = getString("attachment_name"),
            attachmentPath = sanitizeRelativeAttachmentPath(getString("attachment_path")),
            isPinned = getBoolean("is_pinned") ?: false,
            isDeleted = getBoolean("is_deleted") ?: false,
            ownerId = getString("owner_id") ?: fallbackOwnerId,
            folderId = getString("folder_id")?.takeIf { it.isNotBlank() }
        )
    } catch (e: Exception) { null }
}

private fun com.google.firebase.firestore.DocumentSnapshot.toNoteFolder(fallbackOwnerId: String? = null): NoteFolder? {
    return try {
        val rawName = getString("name")?.trim().orEmpty()
        if (rawName.isEmpty()) return null
        val sortVal = (get("sort_order") as? Number)?.toInt() ?: 0
        NoteFolder(
            id = getString("id")?.takeIf { it.isNotBlank() } ?: id,
            name = rawName.take(NoteFolder.MAX_NAME_LENGTH),
            parentId = getString("parent_id")?.takeIf { it.isNotBlank() },
            colorHex = getString("color_hex")?.takeIf { it.isNotBlank() },
            sortOrder = sortVal.coerceIn(0, 100000),
            updatedAt = getLong("updated_at") ?: getTimestamp("updated_at")?.toDate()?.time ?: System.currentTimeMillis(),
            isDeleted = getBoolean("is_deleted") ?: false,
            ownerId = getString("owner_id") ?: fallbackOwnerId
        )
    } catch (e: Exception) { null }
}

private fun com.google.firebase.firestore.DocumentSnapshot.toCustomEvent(fallbackOwnerId: String? = null): CustomEvent? {
    return try {
        CustomEvent(
            clientUuid = getString("client_uuid") ?: id,
            title = getString("title") ?: return null,
            dayOfWeek = getString("day_of_week") ?: "Monday",
            startTime = getString("start_time") ?: "08:00",
            endTime = getString("end_time") ?: "09:00",
            location = getString("location") ?: "",
            notes = getString("notes") ?: "",
            repeatWeekly = getBoolean("repeat_weekly") ?: true,
            alarmMinutes = getLong("alarm_minutes")?.toInt(),
            category = getString("category") ?: "Study",
            colorTag = getString("color_tag") ?: "#2563EB",
            updatedAt = getLong("updated_at") ?: getTimestamp("updated_at")?.toDate()?.time ?: System.currentTimeMillis(),
            isDeleted = getBoolean("is_deleted") ?: false,
            ownerId = getString("owner_id") ?: fallbackOwnerId
        )
    } catch (e: Exception) { null }
}

private fun com.google.firebase.firestore.DocumentSnapshot.toAssignment(fallbackOwnerId: String? = null): Assignment? {
    return try {
        Assignment(
            clientUuid = getString("client_uuid") ?: id,
            title = getString("title") ?: return null,
            courseCode = getString("course_code") ?: "",
            dueDate = getString("due_date") ?: "",
            reminderMinutes = getLong("reminder_minutes")?.toInt(),
            priority = getString("priority") ?: "Medium",
            notes = getString("notes") ?: "",
            completed = getBoolean("completed") ?: false,
            updatedAt = getLong("updated_at") ?: getTimestamp("updated_at")?.toDate()?.time ?: System.currentTimeMillis(),
            isDeleted = getBoolean("is_deleted") ?: false,
            ownerId = getString("owner_id") ?: fallbackOwnerId
        )
    } catch (e: Exception) { null }
}
