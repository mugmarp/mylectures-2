package com.lectures

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lectures.features.notes.FlashcardType
import com.lectures.features.notes.GraphFilterMode
import com.lectures.features.notes.NoteFlashcardEngine
import com.lectures.features.notes.NoteVaultExporter
import com.lectures.features.notes.NotesGraphEngine
import com.lectures.features.notes.extractAllNoteTasks
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
import com.lectures.features.timetable.domain.NoteFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotesPhase3Test {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>().applicationContext
    }

    @Test
    fun graphEngineExtractsLinksOutsideCodeAndDetectsHubsAndOrphans() {
        val noteA = LectureNote(
            naturalKey = "CSC2101|Note|a",
            title = "Graphs",
            content = """
                Connects to [[Trees]] and [[trees|Tree Basics]] and [[Shortest Paths]].
                ```markdown
                Should ignore [[Ghost Note]] inside backtick fence.
                ```
                ~~~
                Also ignore [[Another Ghost]] inside tilde fence.
                ~~~
            """.trimIndent(),
            updatedAt = 100L
        )
        val noteB = LectureNote(
            naturalKey = "CSC2101|Note|b",
            title = "Trees",
            content = "Special case of [[Graphs]].",
            updatedAt = 101L
        )
        val noteC = LectureNote(
            naturalKey = "CSC2101|Note|c",
            title = "Shortest Paths",
            content = "Dijkstra runs on [[Graphs]].",
            updatedAt = 102L
        )
        val noteD = LectureNote(
            naturalKey = "MTH1101|Note|d",
            title = "Calculus Notes",
            content = "Standalone note with no wiki links.",
            updatedAt = 103L
        )
        val notes = listOf(noteA, noteB, noteC, noteD)

        val extractedLinks = NotesGraphEngine.extractWikiLinksOutsideCode(noteA.content)
        assertFalse(extractedLinks.contains("Ghost Note"))
        assertFalse(extractedLinks.contains("Another Ghost"))
        assertTrue(extractedLinks.contains("Trees"))
        assertTrue(extractedLinks.contains("Shortest Paths"))

        val fullGraph = NotesGraphEngine.buildGraph(notes, filterMode = GraphFilterMode.ALL)
        assertEquals(4, fullGraph.nodes.size)
        assertEquals(2, fullGraph.edges.size) // Graphs-Trees and Graphs-Shortest Paths (deduplicated)
        assertEquals(1, fullGraph.orphanCount)
        assertEquals(3, fullGraph.connectedCount)
        assertEquals(noteA.naturalKey, fullGraph.hubNodeKey)

        // All coordinates safely normalized within canvas bounds
        fullGraph.nodes.forEach { node ->
            assertTrue(node.x in 0.12f..0.88f)
            assertTrue(node.y in 0.14f..0.86f)
        }

        // Deterministic layout across repeated runs
        val secondRun = NotesGraphEngine.buildGraph(notes, filterMode = GraphFilterMode.ALL)
        assertEquals(fullGraph.nodes.map { it.x to it.y }, secondRun.nodes.map { it.x to it.y })

        val orphansOnly = NotesGraphEngine.buildGraph(notes, filterMode = GraphFilterMode.ORPHANS)
        assertEquals(listOf(noteD.naturalKey), orphansOnly.nodes.map { it.noteKey })

        val connectedCourse = NotesGraphEngine.buildGraph(
            notes,
            filterMode = GraphFilterMode.CONNECTED,
            courseFilter = "CSC2101"
        )
        assertEquals(3, connectedCourse.nodes.size)
        assertEquals(2, connectedCourse.edges.size)
    }

    @Test
    fun flashcardEngineExtractsQuestionClozeAndDefinitionCardsAndSkipsCodeFences() {
        val markdown = """
            # Sorting Algorithms

            **Big-O Notation**: Describes the upper bound of an algorithm's runtime.
            - **Stable Sort** — Preserves the relative order of equal keys.

            Merge sort achieves ==O(n log n)== worst-case time complexity.

            > [!QUESTION]- Why does Quick Sort degrade to O(n²)?
            > Poor pivot selection creates unbalanced partitions.

            ```kotlin
            val fake = "==ignored inside code=="
            // **Ignored**: Not a flashcard
            ```
        """.trimIndent()

        val cards = NoteFlashcardEngine.extractFromMarkdown(
            markdown = markdown,
            noteKey = "CSC2101|Note|sorting",
            noteTitle = "Sorting Algorithms",
            courseCode = "CSC2101"
        )

        assertEquals(4, cards.size)
        assertTrue(cards.any { it.type == FlashcardType.QUESTION && it.prompt.contains("Quick Sort") })
        assertTrue(cards.any { it.type == FlashcardType.CLOZE && it.answer == "O(n log n)" && it.prompt.contains("[ ... ]") })
        assertTrue(cards.any { it.type == FlashcardType.DEFINITION && it.prompt == "Big-O Notation" })
        assertTrue(cards.any { it.type == FlashcardType.DEFINITION && it.prompt == "Stable Sort" })
        assertFalse(cards.any { it.answer.contains("ignored inside code") })
    }

    @Test
    fun vaultExporterCreatesPortableZipWithFoldersFrontmatterIndexAndAttachments() {
        val tempRoot = File(context.cacheDir, "vault_test_${System.nanoTime()}").apply { mkdirs() }
        val sharedAttachment = File(tempRoot, "whiteboard.png").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val zipFile = File(tempRoot, "out_vault.zip")

        try {
            val rootFolder = NoteFolder(id = "f1", name = "Semester 1", parentId = null)
            val subFolder = NoteFolder(id = "f2", name = "Algorithms", parentId = "f1")

            val note1 = LectureNote(
                naturalKey = "CSC2101|Note|1",
                title = "Recursion",
                content = "Base case stops recursion. See [[Dynamic Programming]].\n- [ ] Practice problems",
                folderId = "f2",
                isPinned = true,
                tag = "Lecture",
                updatedAt = 1_700_000_000_000L
            )
            val note2 = LectureNote(
                naturalKey = "CSC2101|Note|2",
                title = "Recursion", // Duplicate title in same folder tests suffixing
                content = "# Recursion Lab\nExtra notes.",
                folderId = "f2",
                updatedAt = 1_700_000_001_000L
            )
            val noteUnfiled = LectureNote(
                naturalKey = "MTH1102|Note|3",
                title = "Linear Algebra",
                content = "Eigenvalues and eigenvectors.",
                folderId = null,
                updatedAt = 1_700_000_002_000L
            )
            val deletedNote = LectureNote(
                naturalKey = "CSC2101|Note|del",
                title = "Should Be Excluded",
                content = "Deleted content",
                isDeleted = true,
                updatedAt = 1_700_000_003_000L
            )

            val attachments = mapOf(
                note1.naturalKey to listOf(
                    NoteAttachment(
                        id = "a1",
                        noteKey = note1.naturalKey,
                        displayName = "whiteboard.png",
                        relativePath = "attachments/whiteboard.png"
                    )
                ),
                note2.naturalKey to listOf(
                    NoteAttachment(
                        id = "a2",
                        noteKey = note2.naturalKey,
                        displayName = "whiteboard.png",
                        relativePath = "attachments/whiteboard.png"
                    )
                )
            )

            val summary = NoteVaultExporter.writeVaultZip(
                outFile = zipFile,
                notes = listOf(note1, note2, noteUnfiled, deletedNote),
                folders = listOf(rootFolder, subFolder),
                attachmentsByNoteKey = attachments,
                resolveAttachmentFile = { rel ->
                    if (rel == "attachments/whiteboard.png") sharedAttachment else null
                }
            )

            assertEquals(3, summary.noteCount)
            assertEquals(1, summary.attachmentCount) // Shared attachment copied once
            assertTrue(zipFile.exists())

            ZipFile(zipFile).use { zip ->
                val entries = zip.entries().toList().map { it.name }.toSet()
                assertTrue(entries.contains("INDEX.md"))
                assertTrue(entries.contains("Semester 1/Algorithms/Recursion.md"))
                assertTrue(entries.contains("Semester 1/Algorithms/Recursion_2.md"))
                assertTrue(entries.contains("MTH1102/Linear Algebra.md"))
                assertTrue(entries.contains("attachments/whiteboard.png"))
                assertFalse(entries.any { it.contains("Should Be Excluded") })

                val note1Text = zip.getInputStream(zip.getEntry("Semester 1/Algorithms/Recursion.md"))
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                assertTrue(note1Text.startsWith("---\n"))
                assertTrue(note1Text.contains("course: \"CSC2101\""))
                assertTrue(note1Text.contains("pinned: true"))
                assertTrue(note1Text.contains("folder: \"Semester 1 / Algorithms\""))

                val indexText = zip.getInputStream(zip.getEntry("INDEX.md"))
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                assertTrue(indexText.contains("**Notes:** 3"))
                assertTrue(indexText.contains("**Open Tasks:** 1"))
                assertTrue(indexText.contains("**WikiLinks:** 1"))
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun extractAllNoteTasksCollectsOpenAndDoneTasksOutsideCodeFences() {
        val note1 = LectureNote(
            naturalKey = "CSC2101|Note|1",
            title = "Lab 3",
            content = """
                # Lab 3
                - [ ] Implement BFS
                - [x] Write unit tests
                ```markdown
                - [ ] Ignore code fence task
                ```
            """.trimIndent(),
            updatedAt = 1L
        )
        val note2 = LectureNote(
            naturalKey = "MTH1101|Note|2",
            title = "Homework",
            content = "* [ ] Submit problem set 2",
            updatedAt = 2L
        )

        val tasks = extractAllNoteTasks(listOf(note1, note2))
        assertEquals(3, tasks.size)
        assertEquals(2, tasks.count { !it.isChecked })
        assertEquals(1, tasks.count { it.isChecked })
        assertFalse(tasks.any { it.text.contains("Ignore code fence") })
        assertEquals(1, tasks.first { it.text == "Implement BFS" }.lineIndex)
        assertEquals("MTH1101", tasks.first { it.text == "Submit problem set 2" }.courseCode)
    }
}
