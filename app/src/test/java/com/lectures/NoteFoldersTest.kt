package com.lectures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.features.timetable.data.ETagStore
import com.lectures.core.sync.SyncConflictResolver
import com.lectures.features.notes.NoteFolderTreeHelper
import com.lectures.features.settings.SettingsBackupExporter
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import kotlinx.coroutines.runBlocking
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
}
