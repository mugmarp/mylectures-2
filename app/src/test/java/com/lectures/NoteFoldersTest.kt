package com.lectures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.features.timetable.data.ETagStore
import com.lectures.core.sync.SyncConflictResolver
import com.lectures.core.sync.SyncRepository
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.lectures.core.sync.SyncMergeStats
import com.lectures.features.notes.NoteDraft
import com.lectures.features.notes.NoteDraftStore
import com.lectures.features.notes.NoteFilterKeys
import com.lectures.features.notes.NoteFolderTreeHelper
import com.lectures.features.notes.NotesViewModel
import com.lectures.features.notes.extractMarkdownHeadings
import com.lectures.features.notes.parseNoteSearchQuery
import com.lectures.features.onboarding.OnboardingDataStore
import com.lectures.features.settings.SettingsBackupExporter
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NoteFoldersTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: TimetableRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val prefs = "note_folders_test_${System.nanoTime()}"
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TimetableRepository(
            dao = db.timetableDao(),
            eventDao = db.customEventDao(),
            assignmentDao = db.assignmentDao(),
            etagStore = ETagStore(context, prefs),
            folderDao = db.noteFolderDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun treeHelperHandlesNestingOrphansBreadcrumbsAndValidParents() {
        val root = NoteFolder(id = "f1", name = "OOP", parentId = null, sortOrder = 0)
        val child = NoteFolder(id = "f2", name = "Labs", parentId = "f1", sortOrder = 0)
        val grandchild = NoteFolder(id = "f3", name = "Week 4", parentId = "f2", sortOrder = 0)
        val orphan = NoteFolder(id = "f4", name = "Recovered", parentId = "missing_parent", sortOrder = 1)
        val folders = listOf(root, child, grandchild, orphan)

        val notes = listOf(
            LectureNote(naturalKey = "CSC101|a", content = "note1", updatedAt = 100L, folderId = "f3"),
            LectureNote(naturalKey = "CSC101|b", content = "note2", updatedAt = 100L, folderId = "f1"),
            LectureNote(naturalKey = "CSC101|c", content = "note3", updatedAt = 100L, folderId = "deleted_folder")
        )

        val tree = NoteFolderTreeHelper.buildTree(folders, notes)
        assertEquals(2, tree.size)
        val oopNode = tree.first { it.folder.id == "f1" }
        assertEquals(1, oopNode.directNoteCount)
        assertEquals(2, oopNode.totalNoteCount)
        assertEquals("OOP / Labs / Week 4", NoteFolderTreeHelper.folderPathString("f3", NoteFolderTreeHelper.buildFoldersById(folders)))
        assertEquals(setOf("f2", "f3"), NoteFolderTreeHelper.descendantIdsIncludingSelf("f2", folders))

        val orphanNode = tree.first { it.folder.id == "f4" }
        assertEquals(1, orphanNode.depth)

        // Note pointing to a missing folder treats effectiveFolderId as null (Unfiled)
        val byId = NoteFolderTreeHelper.buildFoldersById(folders)
        assertNull(NoteFolderTreeHelper.effectiveFolderId(notes[2], byId))

        // Valid parents for a new folder exclude depth-3 folders
        val newFolderParents = NoteFolderTreeHelper.validParentOptions(null, folders).map { it.first.id }
        assertTrue("f1" in newFolderParents)
        assertTrue("f2" in newFolderParents)
        assertFalse("f3" in newFolderParents)

        // Moving f2 cannot target itself, its descendant f3, or produce depth > 3
        val moveF2Parents = NoteFolderTreeHelper.validParentOptions("f2", folders).map { it.first.id }
        assertFalse("f2" in moveF2Parents)
        assertFalse("f3" in moveF2Parents)
        assertTrue("f1" in moveF2Parents)
        assertTrue("f4" in moveF2Parents)
    }

    @Test
    fun syncConflictResolverMergesFoldersWithLwwAndBreaksCycles() {
        val local = listOf(
            NoteFolder(id = "a", name = "Old A", parentId = "b", updatedAt = 100L),
            NoteFolder(id = "b", name = "Local B", parentId = "a", updatedAt = 300L),
            NoteFolder(id = "c", name = "Deleted C", parentId = null, updatedAt = 500L, isDeleted = true)
        )
        val remote = listOf(
            NoteFolder(id = "a", name = "New A", parentId = "b", updatedAt = 200L),
            NoteFolder(id = "b", name = "Old B", parentId = "a", updatedAt = 100L),
            NoteFolder(id = "c", name = "Stale C", parentId = null, updatedAt = 200L, isDeleted = false),
            NoteFolder(id = "d", name = "Orphan D", parentId = "c", updatedAt = 400L)
        )

        val result = SyncConflictResolver.mergeFolders(local, remote)
        val byId = result.mergedList.associateBy { it.id }

        assertEquals("New A", byId["a"]?.name)
        assertEquals("Local B", byId["b"]?.name)
        assertTrue(byId["c"]?.isDeleted == true)
        assertTrue("Expected cycle repair to promote at least one folder", result.cyclesBrokenCount >= 1)
        assertNull("Orphan referencing deleted folder must be promoted to root", byId["d"]?.parentId)
        assertFalse(byId["a"]?.parentId == "b" && byId["b"]?.parentId == "a")
    }

    @Test
    fun syncConflictResolverPreservesFolderIdOnNoteConflictMerge() {
        val local = LectureNote(
            naturalKey = "CSC2101|Mon|09:00",
            content = "Local offline draft",
            updatedAt = 200L,
            folderId = "folder_local"
        )
        val remote = LectureNote(
            naturalKey = "CSC2101|Mon|09:00",
            content = "Remote phone edit",
            updatedAt = 300L,
            folderId = null
        )

        val result = SyncConflictResolver.mergeNotes(listOf(local), listOf(remote))
        assertEquals(1, result.conflictsForkedCount)
        assertEquals("folder_local", result.mergedList.single().folderId)
    }

    @Test
    fun repositoryFolderCrudSafeDeleteUndoAndQuickSavePreserveFolderId() = runBlocking {
        val root = repo.createFolder("DSA", colorHex = "#2563EB").getOrThrow()
        val sub = repo.createFolder("Graphs", parentId = root.id).getOrThrow()
        val tooDeep = repo.createFolder("Level 3", parentId = sub.id).getOrThrow()
        assertTrue(repo.createFolder("Level 4", parentId = tooDeep.id).isFailure)

        // Duplicate sibling name blocked case-insensitively
        assertTrue(repo.createFolder("graphs", parentId = root.id).isFailure)

        // Cycle move blocked
        assertTrue(repo.moveFolder(root.id, sub.id).isFailure)

        val noteKey = "CSC2101|Mon|08:00"
        repo.saveNote(
            naturalKey = noteKey,
            content = "BFS & DFS notes",
            title = "Graphs Lecture",
            folderId = sub.id,
            preserveExistingFolder = false
        )

        // Updating content via preserveExistingFolder=true keeps the folder intact
        repo.saveNote(
            naturalKey = noteKey,
            content = "BFS & DFS updated",
            title = "Graphs Lecture"
        )
        assertEquals(sub.id, repo.dao.getNoteDirect(noteKey)?.folderId)

        // Quick class note save also preserves folder assignment
        repo.saveQuickClassNote(noteKey, "Updated from sheet", alarmMinutes = null)
        assertEquals(sub.id, repo.dao.getNoteDirect(noteKey)?.folderId)

        // Safe delete promotes child folder & note to parent (root), never deleting the note
        val snapshot = repo.deleteFolderSafely(sub.id)
        assertNotNull(snapshot)
        assertNull(db.noteFolderDao().getActiveById(sub.id))
        assertEquals(root.id, db.noteFolderDao().getActiveById(tooDeep.id)?.parentId)
        assertEquals(root.id, repo.dao.getNoteDirect(noteKey)?.folderId)

        // Undo restores folder, child parent, and note placement
        repo.restoreDeletedFolder(snapshot!!)
        assertNotNull(db.noteFolderDao().getActiveById(sub.id))
        assertEquals(sub.id, db.noteFolderDao().getActiveById(tooDeep.id)?.parentId)
        assertEquals(sub.id, repo.dao.getNoteDirect(noteKey)?.folderId)
    }

    @Test
    fun backupExporterRoundTripsFoldersAndParsesLegacyJsonWithoutFolders() {
        val folders = listOf(
            NoteFolder(id = "f_root", name = "Semester 1", parentId = null, colorHex = "#0EA5E9", sortOrder = 0, updatedAt = 1000L),
            NoteFolder(id = "f_sub", name = "OOP", parentId = "f_root", colorHex = "#10B981", sortOrder = 1, updatedAt = 2000L)
        )
        val notes = listOf(
            LectureNote(
                naturalKey = "CSC1101|Note|1",
                title = "Polymorphism",
                content = "Virtual dispatch",
                folderId = "f_sub",
                updatedAt = 3000L
            )
        )
        val events = listOf(
            CustomEvent(clientUuid = "ev1", title = "Lab", dayOfWeek = "Monday", startTime = "10:00", endTime = "12:00")
        )
        val tasks = listOf(
            Assignment(clientUuid = "as1", title = "Quiz 1", courseCode = "CSC1101", dueDate = "Friday")
        )

        val json = SettingsBackupExporter.buildBackupJson("BCS II", notes, events, tasks, folders, exportedAtMillis = 4000L)
        val parsed = SettingsBackupExporter.parseBackupJson(json).getOrThrow()

        assertEquals(2, parsed.folders.size)
        assertEquals("f_root", parsed.folders[1].parentId)
        assertEquals("f_sub", parsed.notes.single().folderId)

        // Legacy JSON backup without folders or folderId parses cleanly
        val legacyJson = """
            {
              "appVersion": "1.0.0",
              "exportedAt": 1700000000000,
              "programme": "BCS I",
              "notes": [
                { "naturalKey": "GEN101|Legacy", "title": "Old Note", "content": "Hello", "updatedAt": 1700000000000 }
              ]
            }
        """.trimIndent()
        val legacyParsed = SettingsBackupExporter.parseBackupJson(legacyJson).getOrThrow()
        assertTrue(legacyParsed.folders.isEmpty())
        assertEquals(1, legacyParsed.notes.size)
        assertNull(legacyParsed.notes.single().folderId)
    }

    @Test
    fun syncRepositoryIsolatesFoldersOnSignOutAndCloudDelete() = runBlocking {
        val syncRepo = SyncRepository(db)
        db.noteFolderDao().upsertAll(
            listOf(
                NoteFolder(id = "fa_active", name = "UserA Active", updatedAt = 100L, ownerId = "userA"),
                NoteFolder(id = "fa_deleted", name = "UserA Deleted", updatedAt = 200L, isDeleted = true, ownerId = "userA"),
                NoteFolder(id = "fb_active", name = "UserB Active", updatedAt = 300L, ownerId = "userB")
            )
        )

        syncRepo.demoteUserToGuestOnCloudDelete("userA")
        assertNull(db.noteFolderDao().getActiveById("fa_active")?.ownerId)
        assertNull(db.noteFolderDao().getRawById("fa_deleted"))
        assertEquals("userB", db.noteFolderDao().getActiveById("fb_active")?.ownerId)

        // Re-seed userA folder and verify explicit sign-out purges only userA
        db.noteFolderDao().upsert(
            NoteFolder(id = "fa_signout", name = "UserA Private", updatedAt = 400L, ownerId = "userA")
        )
        syncRepo.purgeUserDataOnSignOut("userA")
        assertNull(db.noteFolderDao().getRawById("fa_signout"))
        assertNotNull(db.noteFolderDao().getActiveById("fb_active"))
    }

    @Test
    fun resetAllNotesSoftDeletesFoldersAndFolderMovesSkipDeletedNotes() = runBlocking {
        val folder = repo.createFolder("Algorithms").getOrThrow()
        repo.saveNote(
            naturalKey = "CSC2101|Active",
            content = "Active note",
            title = "Active",
            folderId = folder.id,
            preserveExistingFolder = false
        )
        repo.saveNote(
            naturalKey = "CSC2101|Deleted",
            content = "Deleted note",
            title = "Deleted",
            folderId = null,
            preserveExistingFolder = false
        )
        db.timetableDao().softDeleteNote("CSC2101|Deleted", 500L)

        // Moving a deleted note must not mutate it
        db.timetableDao().updateNoteFolder("CSC2101|Deleted", folder.id, 600L)
        assertNull(db.timetableDao().getNoteRawDirect("CSC2101|Deleted")?.folderId)
        assertEquals(500L, db.timetableDao().getNoteRawDirect("CSC2101|Deleted")?.updatedAt)

        // Batch update must also ignore soft-deleted notes
        db.timetableDao().updateNotesFolderBatch(listOf("CSC2101|Active", "CSC2101|Deleted"), folder.id, 700L)
        assertNull(db.timetableDao().getNoteRawDirect("CSC2101|Deleted")?.folderId)

        // Reset all notes also soft-deletes folders
        repo.resetAllNotesCloudAware()
        assertTrue(db.timetableDao().getAllNotesSync().isEmpty())
        assertTrue(db.noteFolderDao().getAllActiveSync().isEmpty())
        assertTrue(db.noteFolderDao().getRawById(folder.id)?.isDeleted == true)
    }

    @Test
    fun cycleRepairUsesMaxVisitedUpdatedAtAndRestoreHandlesDeletedParentAndDuplicateName() = runBlocking {
        val cycleMerge = SyncConflictResolver.mergeFolders(
            localFolders = listOf(
                NoteFolder(id = "n1", name = "A", parentId = "n2", updatedAt = 100L),
                NoteFolder(id = "n2", name = "B", parentId = "n1", updatedAt = 900L)
            ),
            remoteFolders = emptyList()
        )
        assertTrue(cycleMerge.cyclesBrokenCount >= 1)
        val repaired = cycleMerge.toPushToRemote.first()
        assertNull(repaired.parentId)
        assertEquals(901L, repaired.updatedAt)

        // Delete parent + child, create conflicting root folder with same name, then restore child
        val parent = repo.createFolder("Parent").getOrThrow()
        val child = repo.createFolder("Labs", parentId = parent.id).getOrThrow()
        val childSnap = repo.deleteFolderSafely(child.id)!!
        repo.deleteFolderSafely(parent.id)
        repo.createFolder("Labs", parentId = null).getOrThrow()

        repo.restoreDeletedFolder(childSnap)
        val restored = db.noteFolderDao().getActiveById(child.id)
        assertNotNull(restored)
        assertNull("Deleted parent must fall back to root", restored?.parentId)
        assertEquals("Labs (Restored)", restored?.name)
    }

    @Test
    fun backupParserEnforcesBoundsAndImportRepairsGraphAndReturnsFolderCount() = runBlocking {
        val rawJson = """
            {
              "appVersion": "1.0.0",
              "exportedAt": 1700000000000,
              "folders": [
                { "id": "bad/id", "name": "Bad Slash", "sortOrder": 0 },
                { "id": "f_self", "name": "Self Parent", "parentId": "f_self", "colorHex": "#12345678901234567890", "sortOrder": -5 },
                { "id": "f_dup1", "name": "Notes", "sortOrder": 0 },
                { "id": "f_dup2", "name": "notes", "sortOrder": 1 },
                { "id": "f_cycA", "name": "Cycle A", "parentId": "f_cycB", "updatedAt": 100 },
                { "id": "f_cycB", "name": "Cycle B", "parentId": "f_cycA", "updatedAt": 500 }
              ],
              "notes": [
                { "naturalKey": "bad/key", "content": "Rejected", "updatedAt": 100 },
                { "naturalKey": "CSC101|Valid", "content": "Kept", "folderId": "missing_folder", "updatedAt": 100 }
              ]
            }
        """.trimIndent()
        val parsed = SettingsBackupExporter.parseBackupJson(rawJson).getOrThrow()
        assertEquals(5, parsed.folders.size)
        assertEquals(1, parsed.notes.size)
        val selfFolder = parsed.folders.first { it.id == "f_self" }
        assertNull(selfFolder.parentId)
        assertNull(selfFolder.colorHex)
        assertEquals(0, selfFolder.sortOrder)

        val result = repo.importBackupData(parsed.notes, parsed.events, parsed.assignments, parsed.folders)
        assertEquals(1, result.notesCount)
        assertEquals(5, result.foldersCount)

        val activeFolders = db.noteFolderDao().getAllActiveSync().associateBy { it.id }
        assertFalse(activeFolders["f_cycA"]?.parentId == "f_cycB" && activeFolders["f_cycB"]?.parentId == "f_cycA")
        assertTrue(activeFolders["f_dup1"]?.name != activeFolders["f_dup2"]?.name)
        assertNull(db.timetableDao().getNoteDirect("CSC101|Valid")?.folderId)
    }

    @Test
    fun noteDraftStoreRoundTripsFolderOverrideIncludingUnfiled() {
        val movedDraft = NoteDraft(
            courseCode = "CSC101",
            title = "Draft",
            content = "Body",
            tag = "Lecture",
            attachedClass = "",
            alarmMinutes = null,
            attachmentName = "",
            attachmentPath = null,
            savedAt = 1234L,
            folderId = "folder_abc",
            hasFolderOverride = true
        )
        NoteDraftStore.save(context, "draft_key_1", movedDraft)
        val loadedMoved = NoteDraftStore.load(context, "draft_key_1")
        assertNotNull(loadedMoved)
        assertTrue(loadedMoved!!.hasFolderOverride)
        assertEquals("folder_abc", loadedMoved.folderId)

        val unfiledDraft = movedDraft.copy(folderId = null, hasFolderOverride = true)
        NoteDraftStore.save(context, "draft_key_2", unfiledDraft)
        val loadedUnfiled = NoteDraftStore.load(context, "draft_key_2")
        assertNotNull(loadedUnfiled)
        assertTrue(loadedUnfiled!!.hasFolderOverride)
        assertNull(loadedUnfiled.folderId)
    }

    @Test
    fun applyFolderSnapshotChangesPreservesSubfolderWhoseParentLivesInRoom() = runBlocking {
        val syncRepo = SyncRepository(db)
        val parent = NoteFolder(id = "parent_1", name = "OOP", parentId = null, updatedAt = 100L, ownerId = "userA")
        val existingChild = NoteFolder(id = "child_1", name = "Old Labs", parentId = "parent_1", updatedAt = 150L, ownerId = "userA")
        db.noteFolderDao().upsertAll(listOf(parent, existingChild))

        // Remote updates child_1 only (parent_1 is NOT in this snapshot change batch).
        val remoteChildUpdate = existingChild.copy(name = "New Labs", updatedAt = 200L)
        syncRepo.applyFolderSnapshotChanges("userA", listOf(remoteChildUpdate to false))

        val savedChild = db.noteFolderDao().getActiveById("child_1")
        assertNotNull(savedChild)
        assertEquals("New Labs", savedChild?.name)
        assertEquals("Valid subfolder must NOT be flattened to root", "parent_1", savedChild?.parentId)
        assertEquals(200L, savedChild?.updatedAt)

        // New remote subfolder referencing existing Room parent must also retain parentId.
        val remoteNewChild = NoteFolder(id = "child_2", name = "Exams", parentId = "parent_1", updatedAt = 250L, ownerId = "userA")
        syncRepo.applyFolderSnapshotChanges("userA", listOf(remoteNewChild to false))
        assertEquals("parent_1", db.noteFolderDao().getActiveById("child_2")?.parentId)
    }

    @Test
    fun signOutClearsDraftsAndImportPersistsExistingRepairsAndRestoreBeatsTombstone() = runBlocking {
        val syncRepo = SyncRepository(db)
        NoteDraftStore.save(
            context,
            "__new__",
            NoteDraft("CSC101", "Secret", "Private text", "Lecture", "", null, "", null, 1000L, folderId = "f1", hasFolderOverride = true)
        )
        assertNotNull(NoteDraftStore.load(context, "__new__"))
        syncRepo.purgeUserDataOnSignOut("userA", context)
        assertNull("Sign-out must clear unsaved drafts to avoid cross-account leak", NoteDraftStore.load(context, "__new__"))

        // Existing folder subtree depth becomes > MAX_DEPTH when backup reparents its parent -> must persist repair
        val p = NoteFolder(id = "p", name = "P", parentId = null, updatedAt = 100L)
        val c1 = NoteFolder(id = "c1", name = "C1", parentId = "p", updatedAt = 100L)
        val c2 = NoteFolder(id = "c2", name = "C2", parentId = "c1", updatedAt = 100L)
        db.noteFolderDao().upsertAll(listOf(p, c1, c2))

        val incomingParent = NoteFolder(id = "new_root", name = "NewRoot", parentId = null, updatedAt = 200L)
        val incomingMovedP = p.copy(parentId = "new_root", updatedAt = 300L)
        val result = repo.importBackupData(
            notes = listOf(
                LectureNote(naturalKey = "bad/key", content = "Drop me", updatedAt = 100L),
                LectureNote(naturalKey = "CSC101|Good", content = "Keep me", updatedAt = 100L)
            ),
            events = emptyList(),
            assignments = emptyList(),
            folders = listOf(incomingParent, incomingMovedP)
        )
        assertEquals(1, result.notesCount)
        assertEquals(2, result.foldersCount)
        // c2 would have become depth 4 (new_root -> p -> c1 -> c2), so c2 must be promoted and persisted to Room!
        assertNull("Existing folder repaired for MAX_DEPTH must be persisted to Room", db.noteFolderDao().getActiveById("c2")?.parentId)

        // Restore must strictly exceed tombstone updatedAt even inside the same millisecond
        val snap = repo.deleteFolderSafely("new_root")!!
        val tombUpdatedAt = db.noteFolderDao().getRawById("new_root")!!.updatedAt
        repo.restoreDeletedFolder(snap)
        val restoredUpdatedAt = db.noteFolderDao().getActiveById("new_root")!!.updatedAt
        assertTrue("Restored folder updatedAt must strictly exceed tombstone updatedAt", restoredUpdatedAt > tombUpdatedAt)
    }

    @Test
    fun parseNoteSearchQuerySupportsQuotedAndMultipleFolderTokens() {
        val parsed = parseNoteSearchQuery("""  folder:"OOP Labs"   recursion  folder:unfiled  folder:'DSA Notes'  """)
        assertEquals(listOf("OOP Labs", "unfiled", "DSA Notes"), parsed.folderTokens)
        assertEquals("recursion", parsed.cleanTextQuery)

        val single = parseNoteSearchQuery("folder:Exams midterm")
        assertEquals(listOf("Exams"), single.folderTokens)
        assertEquals("midterm", single.cleanTextQuery)

        val plain = parseNoteSearchQuery("  binary   search ")
        assertTrue(plain.folderTokens.isEmpty())
        assertEquals("binary search", plain.cleanTextQuery)
    }

    @Test
    fun extractMarkdownHeadingsTracksLineIndicesAndSkipsCodeFences() {
        val md = """
            # Intro
            Some paragraph
            ```md
            # Not a heading
            ```
            ## Trees
            body
            ### AVL
        """.trimIndent()

        val headings = extractMarkdownHeadings(md)
        assertEquals(3, headings.size)
        assertEquals(0, headings[0].lineIndex)
        assertEquals("Intro", headings[0].title)
        assertEquals(5, headings[1].lineIndex)
        assertEquals("Trees", headings[1].title)
        assertEquals(7, headings[2].lineIndex)
        assertEquals("AVL", headings[2].title)
    }

    @Test
    fun syncMergeStatsCarriesFolderAndCycleMetrics() {
        val stats = SyncMergeStats(
            pushedCount = 2,
            pulledCount = 3,
            notesCount = 10,
            foldersCount = 4,
            cyclesBrokenCount = 1
        )
        assertEquals(4, stats.foldersCount)
        assertEquals(1, stats.cyclesBrokenCount)
        assertEquals(0, SyncMergeStats().foldersCount)
        assertEquals(0, SyncMergeStats().cyclesBrokenCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun viewModelPersistsActiveFolderFilterFallsBackWhenMissingAndCountsBulkPinChanges() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val dsFile = java.io.File(context.cacheDir, "test_active_folder_${System.nanoTime()}.preferences_pb")
        val vmDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        val dataStoreScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = dataStoreScope) { dsFile }
            val onboarding = OnboardingDataStore(context, customDataStore = dataStore)
            val localRepo = TimetableRepository(
                dao = vmDb.timetableDao(),
                eventDao = vmDb.customEventDao(),
                assignmentDao = vmDb.assignmentDao(),
                etagStore = ETagStore(context, "vm_prefs_${System.nanoTime()}"),
                onboardingDataStore = onboarding,
                folderDao = vmDb.noteFolderDao()
            )

            // Seed two notes: one already pinned, one unpinned
            val folder = localRepo.createFolder("OOP Labs").getOrThrow()
            localRepo.saveNote(
                naturalKey = "CSC101|Note|1",
                content = "First note",
                title = "Note 1",
                isPinned = true,
                folderId = folder.id,
                preserveExistingFolder = false
            )
            localRepo.saveNote(
                naturalKey = "CSC101|Note|2",
                content = "Second note",
                title = "Note 2",
                isPinned = false,
                folderId = null,
                preserveExistingFolder = false
            )

            // Persist a valid folder filter, then boot ViewModel and confirm it restores
            onboarding.setActiveFolderFilter(NoteFilterKeys.forFolder(folder.id))
            val vm = NotesViewModel(localRepo, computeDispatcher = dispatcher)
            awaitCondition(testScheduler) {
                !vm.uiState.value.isLoading && vm.uiState.value.selectedFilter == NoteFilterKeys.forFolder(folder.id)
            }
            assertEquals(NoteFilterKeys.forFolder(folder.id), vm.uiState.value.selectedFilter)

            // Quoted multi-word folder search matches the OOP Labs note
            vm.onFilterSelected(NoteFilterKeys.ALL)
            vm.onSearchQueryChanged("""folder:"OOP Labs"""")
            awaitCondition(testScheduler) {
                vm.uiState.value.filteredNotes.map { it.naturalKey } == listOf("CSC101|Note|1")
            }
            assertEquals(listOf("CSC101|Note|1"), vm.uiState.value.filteredNotes.map { it.naturalKey })
            vm.onSearchQueryChanged("")
            awaitCondition(testScheduler) { vm.uiState.value.filteredNotes.size == 2 }

            // Bulk pin when 1 of 2 is already pinned must report only 1 changed note
            vm.toggleNoteSelection("CSC101|Note|1")
            vm.toggleNoteSelection("CSC101|Note|2")
            vm.bulkPinSelected(pinned = true)
            awaitCondition(testScheduler) { vm.uiState.value.userMessage == "Pinned 1 note(s)" }
            assertEquals("Pinned 1 note(s)", vm.uiState.value.userMessage)
            assertTrue(vm.uiState.value.selectedNoteKeys.isEmpty())

            // Calling bulk pin again when all are pinned reports already pinned
            awaitCondition(testScheduler) {
                vm.uiState.value.notes.firstOrNull { it.naturalKey == "CSC101|Note|2" }?.isPinned == true
            }
            vm.toggleNoteSelection("CSC101|Note|1")
            vm.toggleNoteSelection("CSC101|Note|2")
            vm.bulkPinSelected(pinned = true)
            awaitCondition(testScheduler) { vm.uiState.value.userMessage == "Selected notes are already pinned" }
            assertEquals("Selected notes are already pinned", vm.uiState.value.userMessage)

            // Missing saved folder falls back to All Notes and clears persisted pref
            onboarding.setActiveFolderFilter(NoteFilterKeys.forFolder("deleted_missing_folder"))
            val vmFallback = NotesViewModel(localRepo, computeDispatcher = dispatcher)
            awaitCondition(testScheduler) {
                !vmFallback.uiState.value.isLoading && onboarding.activeFolderFilterFlow.first() == null
            }
            assertEquals(NoteFilterKeys.ALL, vmFallback.uiState.value.selectedFilter)
            assertNull(onboarding.activeFolderFilterFlow.first())
        } finally {
            Dispatchers.resetMain()
            dataStoreScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            vmDb.close()
            dsFile.delete()
        }
    }

    private suspend fun awaitCondition(
        testScheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        timeoutMs: Long = 3_000L,
        predicate: suspend () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            testScheduler.advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(20)
        }
        testScheduler.advanceUntilIdle()
    }
}
