package com.lectures

import android.content.Context
import android.os.Looper
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lectures.core.database.AppDatabase
import com.lectures.features.notes.CalloutType
import com.lectures.features.notes.MarkdownBlock
import com.lectures.features.notes.MarkdownUtils
import com.lectures.features.notes.NotePdfExporter
import com.lectures.features.notes.NoteSlashCommands
import com.lectures.features.notes.NotesViewModel
import com.lectures.features.notes.applySlashCommand
import com.lectures.features.notes.computeUnlinkedMentions
import com.lectures.features.notes.filterSlashCommands
import com.lectures.features.notes.findActiveSlashCommand
import com.lectures.features.notes.findAllQueryOffsets
import com.lectures.features.notes.replaceAllQueryMatches
import com.lectures.features.timetable.data.ETagStore
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.LectureNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotesPhase2Test {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: TimetableRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>().applicationContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefsName = "notes_phase2_prefs_${System.nanoTime()}"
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
        db.close()
    }

    @Test
    fun slashCommandDetectionFilteringAndApplicationWorkCorrectly() {
        // Line start and after whitespace trigger palette
        val atStart = findActiveSlashCommand("/tab", 4)
        assertNotNull(atStart)
        assertEquals(0, atStart!!.startIndex)
        assertEquals(4, atStart.endIndex)
        assertEquals("tab", atStart.query)

        val afterSpace = findActiveSlashCommand("Intro /math", 11)
        assertNotNull(afterSpace)
        assertEquals(6, afterSpace!!.startIndex)
        assertEquals("math", afterSpace.query)

        // URLs and paths must NOT trigger slash commands
        assertNull(findActiveSlashCommand("https://example.com/notes", 25))
        assertNull(findActiveSlashCommand("folder/sub", 10))

        // Inside fenced code block must NOT trigger slash commands
        val insideFence = "```kotlin\n/todo"
        assertNull(findActiveSlashCommand(insideFence, insideFence.length))

        // Filtering matches id, label, and keywords
        val filteredMath = filterSlashCommands("latex")
        assertTrue(filteredMath.any { it.id == "math" })
        assertEquals(NoteSlashCommands.all.size, filterSlashCommands("").size)

        // Cursor offset inside code/math blocks lands between fences
        val codeCmd = NoteSlashCommands.all.first { it.id == "code" }
        val activeCode = findActiveSlashCommand("/code", 5)!!
        val appliedCode = applySlashCommand(TextFieldValue("/code", TextRange(5)), activeCode, codeCmd)
        assertEquals("```\n\n```", appliedCode.text)
        assertEquals(4, appliedCode.selection.start)

        val mathCmd = NoteSlashCommands.all.first { it.id == "math" }
        val activeMath = findActiveSlashCommand("/math", 5)!!
        val appliedMath = applySlashCommand(TextFieldValue("/math", TextRange(5)), activeMath, mathCmd)
        assertEquals("$$\n\n$$", appliedMath.text)
        assertEquals(3, appliedMath.selection.start)

        // Date command inserts non-blank formatted date stamp
        val dateCmd = NoteSlashCommands.all.first { it.id == "date" }
        val activeDate = findActiveSlashCommand("Logged: /date", 13)!!
        val appliedDate = applySlashCommand(TextFieldValue("Logged: /date", TextRange(13)), activeDate, dateCmd)
        assertTrue(appliedDate.text.startsWith("Logged: "))
        assertTrue(appliedDate.text.length > "Logged: ".length + 4)
        assertFalse(appliedDate.text.contains("/date"))
    }

    @Test
    fun markdownParserRecognizesFoldableAndStandardCallouts() {
        val markdown = """
            > [!NOTE]- Collapsed Proof
            > Step 1: assume P.

            > [!TIP]+ Expanded Hint
            > Start with the base case.

            > [!WARNING] Exam Watch-Out
            > Do not forget edge cases.
        """.trimIndent()

        val callouts = MarkdownUtils.parseBlocks(markdown).filterIsInstance<MarkdownBlock.Callout>()
        assertEquals(3, callouts.size)

        assertEquals(CalloutType.NOTE, callouts[0].type)
        assertEquals("Collapsed Proof", callouts[0].title)
        assertTrue(callouts[0].isFoldable)
        assertTrue(callouts[0].defaultCollapsed)

        assertEquals(CalloutType.TIP, callouts[1].type)
        assertEquals("Expanded Hint", callouts[1].title)
        assertTrue(callouts[1].isFoldable)
        assertFalse(callouts[1].defaultCollapsed)

        assertEquals(CalloutType.WARNING, callouts[2].type)
        assertEquals("Exam Watch-Out", callouts[2].title)
        assertFalse(callouts[2].isFoldable)
        assertFalse(callouts[2].defaultCollapsed)
    }

    @Test
    fun prettyFormatEquationFormatsFractionsRootsScriptsAndSymbols() {
        assertEquals("(a+b)/c", MarkdownUtils.prettyFormatEquation("\\frac{a+b}{c}"))
        assertEquals("√(x²+1)", MarkdownUtils.prettyFormatEquation("\\sqrt{x^2+1}"))
        assertEquals("xⁿ⁺¹", MarkdownUtils.prettyFormatEquation("x^{n+1}"))
        assertEquals("aₖ", MarkdownUtils.prettyFormatEquation("a_{k}"))
        assertEquals("∀ x ∈ A", MarkdownUtils.prettyFormatEquation("\\forall x \\in A"))
        assertEquals("∇ f", MarkdownUtils.prettyFormatEquation("\\nabla f"))
    }

    @Test
    fun computeNoteReadingStatsCountsStructureAndReadingTime() {
        val emptyStats = MarkdownUtils.computeNoteReadingStats("   ")
        assertEquals(0, emptyStats.wordCount)
        assertEquals(0, emptyStats.readingMinutes)
        assertEquals("Empty", emptyStats.readingTimeLabel)

        val richNote = """
            # Lecture 4: Graphs
            ## Breadth First Search
            BFS visits vertices level by level using a FIFO queue.
            - [x] Trace example graph
            - [ ] Prove shortest path property
            ```kotlin
            val queue = ArrayDeque<Int>()
            ```
            $$
            T(V, E) = O(V + E)
            $$
        """.trimIndent()

        val stats = MarkdownUtils.computeNoteReadingStats(richNote)
        assertTrue(stats.wordCount > 15)
        assertEquals(1, stats.readingMinutes)
        assertEquals("< 1 min read", stats.readingTimeLabel)
        assertEquals(2, stats.headingCount)
        assertEquals(1, stats.checklistCompleted)
        assertEquals(2, stats.checklistTotal)
        assertEquals(1, stats.codeBlockCount)
        assertEquals(1, stats.equationCount)
    }

    @Test
    fun unlinkedMentionHelpersPreserveAliasesAndSkipCodeAndExistingLinks() {
        val text = """
            ```kotlin
            val topic = "Graph Theory"
            ```
            Inline `Graph Theory` should stay plain.
            Existing [[Graph Theory]] link stays as-is.
            We will revise graph theory tomorrow.
        """.trimIndent()

        assertTrue(MarkdownUtils.containsUnlinkedMention(text, "Graph Theory"))
        val linked = MarkdownUtils.linkFirstUnlinkedMention(text, "Graph Theory")
        assertNotNull(linked)
        assertTrue(linked!!.contains("We will revise [[Graph Theory|graph theory]] tomorrow."))
        assertTrue(linked.contains("val topic = \"Graph Theory\""))
        assertTrue(linked.contains("Inline `Graph Theory` should stay plain."))
        assertFalse(MarkdownUtils.containsUnlinkedMention(linked, "Graph Theory"))

        val current = LectureNote(naturalKey = "k1", content = "Graph Theory core note", updatedAt = 1L, title = "Graph Theory")
        val mentionCandidate = LectureNote(naturalKey = "k2", content = "Review graph theory before quiz", updatedAt = 2L, title = "Quiz Prep")
        val alreadyLinked = LectureNote(naturalKey = "k3", content = "See [[Graph Theory]]", updatedAt = 3L, title = "Summary")

        val unlinkedList = computeUnlinkedMentions(
            currentNoteKey = current.naturalKey,
            currentTitle = current.title ?: "",
            allNotes = listOf(current, mentionCandidate, alreadyLinked)
        )
        assertEquals(listOf("k2"), unlinkedList.map { it.naturalKey })
    }

    @Test
    fun findAndReplaceSupportsCaseSensitiveAndCaseInsensitiveModes() {
        val sample = "Tree traversal visits every tree node in the TREE."

        assertEquals(3, findAllQueryOffsets(sample, "tree", matchCase = false).size)
        assertEquals(1, findAllQueryOffsets(sample, "tree", matchCase = true).size)

        val (replacedAll, countAll) = replaceAllQueryMatches(sample, "tree", "graph", matchCase = false)
        assertEquals(3, countAll)
        assertEquals("graph traversal visits every graph node in the graph.", replacedAll)

        val (replacedExact, countExact) = replaceAllQueryMatches(sample, "Tree", "Graph", matchCase = true)
        assertEquals(1, countExact)
        assertEquals("Graph traversal visits every tree node in the TREE.", replacedExact)
    }

    @Test
    fun notePdfExporterBuildsStyledInlineSpansForRichMarkdown() {
        val raw = "Intro with **bold**, *italic*, ==highlighted==, ~~old~~, `code`, [[Binary Trees]], [[AVL Trees|AVL]], \$\\alpha + \\beta\$, and [Docs](https://example.com)."
        val spannable = NotePdfExporter.buildInlineSpannable(raw, baseColor = 0xFF1E293B.toInt())
        val rendered = spannable.toString()

        assertEquals(
            "Intro with bold, italic, highlighted, old, code, Binary Trees, AVL, α + β, and Docs.",
            rendered
        )

        val spanned = spannable as android.text.Spanned
        val styleSpans = spanned.getSpans(0, spanned.length, android.text.style.StyleSpan::class.java)
        assertTrue(styleSpans.any { it.style == android.graphics.Typeface.BOLD })
        assertTrue(styleSpans.any { it.style == android.graphics.Typeface.ITALIC })
        assertTrue(spanned.getSpans(0, spanned.length, android.text.style.BackgroundColorSpan::class.java).size >= 2)
        assertTrue(spanned.getSpans(0, spanned.length, android.text.style.StrikethroughSpan::class.java).isNotEmpty())
        val typefaces = spanned.getSpans(0, spanned.length, android.text.style.TypefaceSpan::class.java).map { it.family }
        assertTrue(typefaces.contains("monospace"))
        assertTrue(typefaces.contains("serif"))

        // Also ensure a full academic note parses into the expected rich block types consumed by NotePdfExporter
        val content = """
            # Algorithms Lecture
            > [!NOTE]- Foldable Derivation
            > Use the master theorem when ${'$'}T(n) = 2T(\frac{n}{2}) + n${'$'}.

            - [x] Read chapter 4
            - [ ] Solve practice set

            | Algorithm | Time |
            | :--- | :--- |
            | Merge Sort | O(n log n) |

            ```kotlin
            fun solve(n: Int): Int = n * 2
            ```

            $$
            \sum_{i=1}^{n} i = \frac{n(n+1)}{2}
            $$
        """.trimIndent()
        val blocks = MarkdownUtils.parseBlocks(content)
        assertTrue(blocks.any { it is MarkdownBlock.Header })
        assertTrue(blocks.any { it is MarkdownBlock.Callout && it.isFoldable && it.defaultCollapsed })
        assertTrue(blocks.any { it is MarkdownBlock.ChecklistItem })
        assertTrue(blocks.any { it is MarkdownBlock.Table })
        assertTrue(blocks.any { it is MarkdownBlock.CodeBlock })
        assertTrue(blocks.any { it is MarkdownBlock.MathBlock })
    }

    @Test
    fun viewModelLinkUnlinkedMentionPersistsWikiLinkInRoom() = runBlocking {
        repository.saveNote(
            naturalKey = "CSC2101|Note|target",
            content = "Core definitions for Dijkstra Algorithm.",
            title = "Dijkstra Algorithm"
        )
        repository.saveNote(
            naturalKey = "CSC2101|Note|source",
            content = "Compare Bellman-Ford with Dijkstra Algorithm on sparse graphs.",
            title = "Shortest Paths"
        )

        val viewModel = NotesViewModel(repository = repository, computeDispatcher = Dispatchers.Unconfined)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        viewModel.linkUnlinkedMention(
            sourceNoteKey = "CSC2101|Note|source",
            targetTitle = "Dijkstra Algorithm"
        )

        var updatedContent: String? = null
        repeat(40) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val note = repository.dao.getNoteDirect("CSC2101|Note|source")
            if (note?.content?.contains("[[Dijkstra Algorithm]]") == true) {
                updatedContent = note.content
                return@repeat
            }
            delay(25L)
        }

        assertEquals(
            "Compare Bellman-Ford with [[Dijkstra Algorithm]] on sparse graphs.",
            updatedContent
        )
    }
}
