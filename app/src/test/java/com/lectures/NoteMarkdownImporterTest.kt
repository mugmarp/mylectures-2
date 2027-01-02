package com.lectures

import com.lectures.features.notes.NoteMarkdownImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteMarkdownImporterTest {

    @Test
    fun isSupportedFileName_acceptsMarkdownAndTextExtensions() {
        assertTrue(NoteMarkdownImporter.isSupportedFileName("lecture_1.md"))
        assertTrue(NoteMarkdownImporter.isSupportedFileName("Notes.MARKDOWN"))
        assertTrue(NoteMarkdownImporter.isSupportedFileName("summary.mdown"))
        assertTrue(NoteMarkdownImporter.isSupportedFileName("outline.mkd"))
        assertTrue(NoteMarkdownImporter.isSupportedFileName("readme.txt"))
        assertFalse(NoteMarkdownImporter.isSupportedFileName("slides.pdf"))
        assertFalse(NoteMarkdownImporter.isSupportedFileName("diagram.png"))
        assertFalse(NoteMarkdownImporter.isSupportedFileName("noextension"))
        assertFalse(NoteMarkdownImporter.isSupportedFileName(null))
    }

    @Test
    fun parseMarkdown_extractsYamlFrontmatterAndStripsBomAndCrlf() {
        val raw = "\uFEFF---\r\n" +
            "title: \"Binary Trees & Traversal\"\r\n" +
            "course_code: csc2101\r\n" +
            "tag: 'Revision'\r\n" +
            "pinned: true\r\n" +
            "---\r\n\r\n" +
            "# Heading Inside Body\r\n" +
            "Line one\r\n" +
            "Line two   \r\n"

        val parsed = NoteMarkdownImporter.parseMarkdown(raw, fallbackFileName = "fallback_file.md")

        assertEquals("Binary Trees & Traversal", parsed.title)
        assertEquals("CSC2101", parsed.courseCode)
        assertEquals("Revision", parsed.tag)
        assertTrue(parsed.isPinned)
        assertEquals("# Heading Inside Body\nLine one\nLine two", parsed.content)
    }

    @Test
    fun parseMarkdown_fallsBackToFilenameThenH1ThenImportedNote() {
        val withFileName = NoteMarkdownImporter.parseMarkdown("# Inner Title\nBody", "my_lecture_notes.md")
        assertEquals("my lecture notes", withFileName.title)
        assertNull(withFileName.courseCode)
        assertNull(withFileName.tag)
        assertFalse(withFileName.isPinned)

        val withHeadingOnly = NoteMarkdownImporter.parseMarkdown("\n# Graph Algorithms\nBFS & DFS", null)
        assertEquals("Graph Algorithms", withHeadingOnly.title)

        val empty = NoteMarkdownImporter.parseMarkdown("   \r\n  ", null)
        assertEquals("Imported Note", empty.title)
        assertEquals("", empty.content)
    }

    @Test
    fun parseMarkdown_truncatesVeryLongTitlesAndIgnoresYamlArrays() {
        val longTitle = "A".repeat(150)
        val raw = "---\ntitle: $longTitle\ntags: [one, two]\n---\nBody text"
        val parsed = NoteMarkdownImporter.parseMarkdown(raw, "short.md")

        assertEquals(120, parsed.title.length)
        assertNull(parsed.tag)
        assertEquals("Body text", parsed.content)
    }
}
