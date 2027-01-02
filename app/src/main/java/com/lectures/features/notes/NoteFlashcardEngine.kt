package com.lectures.features.notes

import com.lectures.features.timetable.domain.LectureNote
import java.util.Locale

internal enum class FlashcardType(val badge: String) {
    QUESTION("Q&A"),
    CLOZE("CLOZE"),
    DEFINITION("DEF")
}

internal enum class FlashcardRating(val label: String) {
    AGAIN("Again"),
    GOOD("Good"),
    EASY("Easy")
}

internal data class StudyFlashcard(
    val id: String,
    val type: FlashcardType,
    val prompt: String,
    val answer: String,
    val sourceNoteKey: String,
    val sourceNoteTitle: String,
    val courseCode: String
)

/**
 * Pure-Kotlin, offline active-recall flashcard extractor.
 * Generates high-signal flashcards from structured student Markdown without extra storage:
 * - Q&A Callouts: `> [!QUESTION] Prompt` + body
 * - Cloze deletions: `==highlighted key term==` inside a sentence
 * - Definition lines: `**Term**: Definition` or `**Term** — Definition`
 */
internal object NoteFlashcardEngine {

    private val REGEX_CLOZE = Regex("==([^=\\n]{2,120})==")
    private val REGEX_DEFINITION = Regex("^(?:[-*]\\s+)?\\*\\*([^*\\n]{2,80})\\*\\*\\s*(?::|—|–|-)\\s+(.{4,})$")

    fun extractFromMarkdown(
        markdown: String,
        noteKey: String,
        noteTitle: String,
        courseCode: String
    ): List<StudyFlashcard> {
        if (markdown.isBlank()) return emptyList()
        val cleanTitle = noteTitle.trim().ifBlank { "Untitled Note" }
        val cleanCourse = courseCode.trim().ifBlank { "GEN" }
        val cards = mutableListOf<StudyFlashcard>()
        val seenKeys = mutableSetOf<String>()

        fun addCard(type: FlashcardType, rawPrompt: String, rawAnswer: String) {
            val prompt = rawPrompt.trim().replace(Regex("\\s+"), " ")
            val answer = rawAnswer.trim().replace(Regex("\\s+"), " ")
            if (prompt.length < 3 || answer.isEmpty()) return
            val dedupeKey = "${type.name}:${prompt.lowercase(Locale.ROOT)}::${answer.lowercase(Locale.ROOT)}"
            if (!seenKeys.add(dedupeKey)) return
            cards.add(
                StudyFlashcard(
                    id = "$noteKey:${cards.size}",
                    type = type,
                    prompt = prompt,
                    answer = answer,
                    sourceNoteKey = noteKey,
                    sourceNoteTitle = cleanTitle,
                    courseCode = cleanCourse
                )
            )
        }

        // 1. Q&A callouts parsed through MarkdownUtils so foldable (> [!QUESTION]-) works automatically
        val blocks = MarkdownUtils.parseBlocks(markdown)
        blocks.filterIsInstance<MarkdownBlock.Callout>()
            .filter { it.type == CalloutType.QUESTION && it.content.isNotBlank() }
            .forEach { callout ->
                val prompt = callout.title.takeUnless { it.equals("Question", ignoreCase = true) }
                    ?: "Recall this question"
                addCard(FlashcardType.QUESTION, prompt, MarkdownUtils.stripMarkdown(callout.content))
            }

        // 2. Cloze deletions & 3. Bold definitions (skipping fenced code blocks and headings)
        var inFence = false
        markdown.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence
                return@forEach
            }
            if (inFence || trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(">")) {
                return@forEach
            }

            // Definition lines: **Term**: Explanation
            val defMatch = REGEX_DEFINITION.matchEntire(trimmed)
            if (defMatch != null) {
                val term = defMatch.groupValues[1].trim()
                val explanation = MarkdownUtils.stripMarkdown(defMatch.groupValues[2].trim())
                if (term.isNotEmpty() && explanation.isNotEmpty()) {
                    addCard(FlashcardType.DEFINITION, term, explanation)
                }
            }

            // Cloze highlights: ==key term==
            val clozeMatches = REGEX_CLOZE.findAll(trimmed).toList()
            clozeMatches.forEach { match ->
                val answer = match.groupValues[1].trim()
                val promptRaw = trimmed.replaceRange(match.range, "[ ... ]")
                    .replace(Regex("^(?:[-*+]\\s+|\\d+\\.\\s+|\\[[ xX]\\]\\s*)"), "")
                    .replace("==", "")
                val promptClean = MarkdownUtils.stripMarkdown(promptRaw)
                if (promptClean.contains("[ ... ]") && answer.isNotEmpty()) {
                    addCard(FlashcardType.CLOZE, promptClean, answer)
                }
            }
        }

        return cards
    }

    fun extractFromNotes(notes: List<LectureNote>): List<StudyFlashcard> {
        val all = mutableListOf<StudyFlashcard>()
        notes.forEach { note ->
            val courseCode = note.naturalKey.split("|").firstOrNull()?.trim().orEmpty().ifBlank { "GEN" }
            val title = note.title?.trim().orEmpty().ifBlank { "Untitled Note" }
            all.addAll(
                extractFromMarkdown(
                    markdown = note.content,
                    noteKey = note.naturalKey,
                    noteTitle = title,
                    courseCode = courseCode
                )
            )
        }
        return all
    }
}
