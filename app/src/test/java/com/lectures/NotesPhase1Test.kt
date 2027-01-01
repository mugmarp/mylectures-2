package com.lectures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.features.notes.MarkdownUtils
import com.lectures.features.notes.NoteAttachmentDraft
import com.lectures.features.notes.NoteDraft
import com.lectures.features.notes.NoteDraftStore
import com.lectures.features.notes.NoteSizeLevel
import com.lectures.features.notes.computeNoteSizeStatus
import com.lectures.features.notes.computeTrashDaysRemaining
import com.lectures.features.timetable.data.ETagStore
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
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
class NotesPhase1Test {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: TimetableRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>().applicationContext
        NoteDraftStore.clearAll(context)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefsName = "notes_phase1_prefs_${System.nanoTime()}"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        repository = TimetableRepository(
            dao = db.timetableDao(),
            eventDao = db.customEventDao(),
            assignmentDao = db.assignmentDao(),
            etagStore = ETagStore(context, prefsName),
            folderDao = db.noteFolderDao(),
            attachmentDao = db.noteAttachmentDao()
        )
    }

    @After
    fun tearDown() {
        NoteDraftStore.clearAll(context)
        db.close()
    }

    @Test
    fun noteSizeStatusTracksUtf8BytesAcrossFirestoreCapThresholds() {
        val normal = computeNoteSizeStatus("Short lecture summary")
        assertEquals(NoteSizeLevel.NORMAL, normal.level)
        assertFalse(normal.showPill)

        val warning = computeNoteSizeStatus("a".repeat(70_000))
        assertEquals(NoteSizeLevel.WARNING, warning.level)
        assertTrue(warning.showPill)

        val critical = computeNoteSizeStatus("a".repeat(95_000))
        assertEquals(NoteSizeLevel.CRITICAL, critical.level)
        assertTrue(critical.showPill)

        val overLimit = computeNoteSizeStatus("a".repeat(100_001))
        assertEquals(NoteSizeLevel.OVER_LIMIT, overLimit.level)
        assertTrue(overLimit.showPill)

        // Multi-byte UTF-8 characters count by encoded byte length (matching Firestore `.size()`).
        val utf8Text = "\u2014".repeat(25_000) // 3 bytes per char => 75,000 UTF-8 bytes
        val utf8Status = computeNoteSizeStatus(utf8Text)
        assertEquals(75_000, utf8Status.bytesUsed)
        assertEquals(NoteSizeLevel.WARNING, utf8Status.level)
    }

    @Test
    fun replaceWikiLinkTargetPreservesAliasesIsCaseInsensitiveAndSkipsCodeFences() {
        val input = """
            See [[Data Structures]] and [[data structures|DS Notes]] for details.
            Also keep [[Other Note]] untouched.
            ```markdown
            Do not rewrite [[Data Structures]] inside backtick fences.
            ```
            ~~~
            Nor [[data structures|Aliased]] inside tilde fences.
            ~~~
            Final ref: [[DATA STRUCTURES]].
        """.trimIndent()

        val result = MarkdownUtils.replaceWikiLinkTarget(
            markdown = input,
            oldTitle = "Data Structures",
            newTitle = "Algorithms & DS"
        )

        val expected = """
            See [[Algorithms & DS]] and [[Algorithms & DS|DS Notes]] for details.
            Also keep [[Other Note]] untouched.
            ```markdown
            Do not rewrite [[Data Structures]] inside backtick fences.
            ```
            ~~~
            Nor [[data structures|Aliased]] inside tilde fences.
            ~~~
            Final ref: [[Algorithms & DS]].
        """.trimIndent()

        assertEquals(expected, result)
    }

    @Test
    fun computeTrashDaysRemainingRespectsThirtyDayWindow() {
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 1_800_000_000_000L

        assertEquals(30, computeTrashDaysRemaining(deletedAtMs = now, nowMs = now))
        assertEquals(20, computeTrashDaysRemaining(deletedAtMs = now - 10 * dayMs, nowMs = now))
        assertEquals(1, computeTrashDaysRemaining(deletedAtMs = now - 29 * dayMs - 1000L, nowMs = now))
        assertEquals(0, computeTrashDaysRemaining(deletedAtMs = now - 30 * dayMs, nowMs = now))
        assertEquals(0, computeTrashDaysRemaining(deletedAtMs = now - 45 * dayMs, nowMs = now))
    }

    @Test
    fun noteAttachmentIsImageChecksMimeTypeAndExtension() {
        val byMime = NoteAttachment(
            noteKey = "k1",
            displayName = "scan",
            relativePath = "attachments/scan.bin",
            mimeType = "image/jpeg"
        )
        assertTrue(byMime.isImage)

        val byExt = NoteAttachment(
            noteKey = "k1",
            displayName = "board.WEBP",
            relativePath = "attachments/board.WEBP",
            mimeType = null
        )
        assertTrue(byExt.isImage)

        val pdf = NoteAttachment(
            noteKey = "k1",
            displayName = "slides.pdf",
            relativePath = "attachments/slides.pdf",
            mimeType = "application/pdf"
        )
        assertFalse(pdf.isImage)
    }

    @Test
    fun noteDraftStoreRoundTripsMultipleAttachments() {
        val draft = NoteDraft(
            courseCode = "CSC2101",
            title = "Draft with Attachments",
            content = "See whiteboard shots below.",
            tag = "Lecture",
            attachedClass = "",
            alarmMinutes = 15,
            attachmentName = "whiteboard_1.jpg",
            attachmentPath = "attachments/whiteboard_1.jpg",
            savedAt = 1_700_000_000_000L,
            folderId = "folder-1",
            hasFolderOverride = true,
            attachments = listOf(
                NoteAttachmentDraft(
                    id = "att-1",
                    displayName = "whiteboard_1.jpg",
                    relativePath = "attachments/whiteboard_1.jpg",
                    mimeType = "image/jpeg",
                    sizeBytes = 2048L,
                    createdAt = 1_700_000_000_001L
                ),
                NoteAttachmentDraft(
                    id = "att-2",
                    displayName = "handout.pdf",
                    relativePath = "attachments/handout.pdf",
                    mimeType = "application/pdf",
                    sizeBytes = 8192L,
                    createdAt = 1_700_000_000_002L
                )
            )
        )

        NoteDraftStore.save(context, "CSC2101|Note|draft1", draft)
        val loaded = NoteDraftStore.load(context, "CSC2101|Note|draft1")
        assertNotNull(loaded)
        assertEquals(2, loaded!!.attachments.size)
        assertEquals("att-1", loaded.attachments[0].id)
        assertEquals("whiteboard_1.jpg", loaded.attachments[0].displayName)
        assertEquals("image/jpeg", loaded.attachments[0].mimeType)
        assertEquals(2048L, loaded.attachments[0].sizeBytes)
        assertEquals("att-2", loaded.attachments[1].id)
        assertEquals("handout.pdf", loaded.attachments[1].displayName)
        assertEquals("application/pdf", loaded.attachments[1].mimeType)
        assertEquals(8192L, loaded.attachments[1].sizeBytes)

        NoteDraftStore.clear(context, "CSC2101|Note|draft1")
        assertNull(NoteDraftStore.load(context, "CSC2101|Note|draft1"))
    }

    @Test
    fun repositoryTrashRestorePermanentDeleteAndEmptyTrashPreserveSharedAttachments() = runBlocking {
        val sharedPath = "attachments/shared.jpg"
        val uniquePath1 = "attachments/unique1.pdf"
        val uniquePath2 = "attachments/unique2.png"

        repository.saveNote(
            naturalKey = "CSC1101|Note|1",
            content = "Note 1",
            title = "Note 1",
            attachmentName = "unique1.pdf",
            attachmentPath = uniquePath1
        )
        repository.replaceAttachmentsForNote(
            "CSC1101|Note|1",
            listOf(
                NoteAttachment(id = "a1", noteKey = "CSC1101|Note|1", displayName = "unique1.pdf", relativePath = uniquePath1),
                NoteAttachment(id = "a2", noteKey = "CSC1101|Note|1", displayName = "shared.jpg", relativePath = sharedPath)
            )
        )

        repository.saveNote(
            naturalKey = "CSC1101|Note|2",
            content = "Note 2",
            title = "Note 2",
            attachmentName = "shared.jpg",
            attachmentPath = sharedPath
        )
        repository.replaceAttachmentsForNote(
            "CSC1101|Note|2",
            listOf(
                NoteAttachment(id = "a3", noteKey = "CSC1101|Note|2", displayName = "shared.jpg", relativePath = sharedPath),
                NoteAttachment(id = "a4", noteKey = "CSC1101|Note|2", displayName = "unique2.png", relativePath = uniquePath2)
            )
        )

        // Soft delete Note 1 and restore it
        repository.deleteNote("CSC1101|Note|1")
        assertEquals(1, db.timetableDao().getTrashedNotesSync().size)
        assertEquals(2, repository.getAttachmentsForNoteSync("CSC1101|Note|1").size)

        repository.restoreNoteByKey("CSC1101|Note|1")
        assertEquals(0, db.timetableDao().getTrashedNotesSync().size)
        assertNotNull(db.timetableDao().getNoteDirect("CSC1101|Note|1"))

        // Soft delete Note 1 again and permanently delete -> shared.jpg MUST NOT be returned as deletable
        repository.deleteNote("CSC1101|Note|1")
        val orphanPaths1 = repository.permanentlyDeleteTrashedNote("CSC1101|Note|1")
        assertEquals(listOf(uniquePath1), orphanPaths1)
        assertNull(db.timetableDao().getNoteRawDirect("CSC1101|Note|1"))
        assertTrue(db.noteAttachmentDao().getForNoteSync("CSC1101|Note|1").isEmpty())

        // Now soft delete Note 2 and empty trash -> both shared.jpg and unique2.png are unreferenced
        repository.deleteNote("CSC1101|Note|2")
        val orphanPaths2 = repository.emptyTrash().toSet()
        assertEquals(setOf(sharedPath, uniquePath2), orphanPaths2)
        assertTrue(db.timetableDao().getTrashedNotesSync().isEmpty())
        assertTrue(db.noteAttachmentDao().getAllSync().isEmpty())
    }

    @Test
    fun repositoryRekeyMovesAttachmentsAndPropagatesWikiLinkRename() = runBlocking {
        repository.saveNote(
            naturalKey = "CSC1101|Note|old",
            content = "Original topic notes",
            title = "Old Topic"
        )
        repository.replaceAttachmentsForNote(
            "CSC1101|Note|old",
            listOf(
                NoteAttachment(id = "att-move", noteKey = "CSC1101|Note|old", displayName = "diagram.png", relativePath = "attachments/diagram.png")
            )
        )

        repository.saveNote(
            naturalKey = "CSC1102|Note|ref",
            content = "Review [[Old Topic]] and [[old topic|summary]] before exam.\n```\n[[Old Topic]]\n```",
            title = "Exam Prep"
        )

        val movedNote = LectureNote(
            naturalKey = "CSC2201|Note|new",
            content = "Original topic notes",
            updatedAt = System.currentTimeMillis(),
            title = "New Topic"
        )
        repository.rekeyNote("CSC1101|Note|old", movedNote)
        assertTrue(db.noteAttachmentDao().getForNoteSync("CSC1101|Note|old").isEmpty())
        val movedAttachments = db.noteAttachmentDao().getForNoteSync("CSC2201|Note|new")
        assertEquals(1, movedAttachments.size)
        assertEquals("diagram.png", movedAttachments.first().displayName)

        val updatedCount = repository.propagateWikiLinkRename(
            excludeNoteKey = "CSC2201|Note|new",
            oldTitle = "Old Topic",
            newTitle = "New Topic"
        )
        assertEquals(1, updatedCount)
        val refNote = db.timetableDao().getNoteDirect("CSC1102|Note|ref")
        assertEquals(
            "Review [[New Topic]] and [[New Topic|summary]] before exam.\n```\n[[Old Topic]]\n```",
            refNote?.content
        )
    }
}
