package com.lectures

import com.lectures.features.notes.MarkdownUtils
import org.junit.Assert.assertEquals
import org.junit.Test

class ObsidianShortcutsMarkdownTest {

    @Test
    fun toggleTaskCheckbox_cyclesPlainBulletAndCheckStates() {
        val plain = MarkdownUtils.toggleTaskCheckboxInSelection("Study chapters", 3, 3)
        assertEquals("- [ ] Study chapters", plain.text)
        assertEquals(plain.selectionStart, plain.selectionEnd)

        val bullet = MarkdownUtils.toggleTaskCheckboxInSelection("- Read slides", 5, 5)
        assertEquals("- [ ] Read slides", bullet.text)

        val checked = MarkdownUtils.toggleTaskCheckboxInSelection(plain.text, plain.selectionStart, plain.selectionEnd)
        assertEquals("- [x] Study chapters", checked.text)

        val unchecked = MarkdownUtils.toggleTaskCheckboxInSelection(checked.text, checked.selectionStart, checked.selectionEnd)
        assertEquals("- [ ] Study chapters", unchecked.text)
    }

    @Test
    fun toggleTaskCheckbox_handlesMultiLineSelectionAndIndentation() {
        val input = "  - [ ] Task A\n  - [x] Task B\nPlain C"
        val res = MarkdownUtils.toggleTaskCheckboxInSelection(input, 0, input.length)
        assertEquals("  - [x] Task A\n  - [ ] Task B\n- [ ] Plain C", res.text)
    }

    @Test
    fun indentAndOutdent_shiftSelectedLinesByTwoSpaces() {
        val input = "Line 1\nLine 2\nLine 3"
        val indented = MarkdownUtils.indentLinesInSelection(input, 0, 12)
        assertEquals("  Line 1\n  Line 2\nLine 3", indented.text)

        val outdented = MarkdownUtils.outdentLinesInSelection(indented.text, indented.selectionStart, indented.selectionEnd)
        assertEquals(input, outdented.text)
    }

    @Test
    fun outdent_removesSingleTabOrUpToTwoSpaces() {
        val input = "\tTabbed\n Spaced"
        val res = MarkdownUtils.outdentLinesInSelection(input, 0, input.length)
        assertEquals("Tabbed\nSpaced", res.text)
    }

    @Test
    fun deleteLines_removesMiddleLastAndSingleLinesCleanly() {
        val input = "First\nSecond\nThird"
        val delMiddle = MarkdownUtils.deleteLinesInSelection(input, 8, 8)
        assertEquals("First\nThird", delMiddle.text)
        assertEquals(6, delMiddle.selectionStart)

        val delLast = MarkdownUtils.deleteLinesInSelection("First\nSecond", 9, 9)
        assertEquals("First", delLast.text)
        assertEquals(5, delLast.selectionStart)

        val delOnly = MarkdownUtils.deleteLinesInSelection("Only", 2, 2)
        assertEquals("", delOnly.text)
        assertEquals(0, delOnly.selectionStart)
    }
}
