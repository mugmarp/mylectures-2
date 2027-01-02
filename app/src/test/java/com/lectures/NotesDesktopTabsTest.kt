package com.lectures

import com.lectures.features.notes.DesktopTabKind
import com.lectures.features.notes.DesktopTabManager
import com.lectures.features.notes.DesktopTabsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesDesktopTabsTest {

    @Test
    fun openNoteReplacesUnpinnedActiveTabAndRecordsHistory() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "CS101|Note|1", inNewTab = true)
        state = DesktopTabManager.openNote(state, "CS101|Note|2", inNewTab = false)

        assertEquals(1, state.tabs.size)
        assertEquals("CS101|Note|2", state.activeNoteKey)
        assertTrue(state.canGoBack)
        assertFalse(state.canGoForward)

        state = DesktopTabManager.goBack(state)
        assertEquals("CS101|Note|1", state.activeNoteKey)
        assertFalse(state.canGoBack)
        assertTrue(state.canGoForward)

        state = DesktopTabManager.goForward(state)
        assertEquals("CS101|Note|2", state.activeNoteKey)
    }

    @Test
    fun pinnedTabIsProtectedFromCloseAndOpensNavigationInNewTab() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "CS101|Note|1", inNewTab = true)
        val firstTabId = state.activeTabId!!
        state = DesktopTabManager.togglePinTab(state, firstTabId)
        assertTrue(state.activeTab!!.isPinned)

        // Closing pinned tab without force is a no-op
        val afterClose = DesktopTabManager.closeTab(state, firstTabId)
        assertEquals(1, afterClose.tabs.size)

        // Opening another note while active tab is pinned creates a new tab
        state = DesktopTabManager.openNote(state, "CS101|Note|2", inNewTab = false)
        assertEquals(2, state.tabs.size)
        assertEquals("CS101|Note|2", state.activeNoteKey)
        assertEquals(firstTabId, state.tabs.first().id)
    }

    @Test
    fun openGraphTabDeduplicatesExistingGraphTab() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "CS101|Note|1", inNewTab = true)
        state = DesktopTabManager.openGraphTab(state, inNewTab = true)
        assertEquals(2, state.tabs.size)
        assertEquals(DesktopTabKind.GraphTab, state.activeTab!!.kind)

        state = DesktopTabManager.activateTab(state, state.tabs.first().id)
        state = DesktopTabManager.openGraphTab(state, inNewTab = true)
        assertEquals(2, state.tabs.size)
        assertEquals(DesktopTabKind.GraphTab, state.activeTab!!.kind)
    }

    @Test
    fun cycleTabAndReopenClosedTabWorkProperly() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "A|Note|1", inNewTab = true)
        state = DesktopTabManager.openNote(state, "B|Note|2", inNewTab = true)
        state = DesktopTabManager.openNote(state, "C|Note|3", inNewTab = true)

        assertEquals("C|Note|3", state.activeNoteKey)
        state = DesktopTabManager.cycleTab(state, 1)
        assertEquals("A|Note|1", state.activeNoteKey)
        state = DesktopTabManager.cycleTab(state, -1)
        assertEquals("C|Note|3", state.activeNoteKey)

        val closingId = state.activeTabId!!
        state = DesktopTabManager.closeTab(state, closingId)
        assertEquals(2, state.tabs.size)
        assertEquals("B|Note|2", state.activeNoteKey)

        state = DesktopTabManager.reopenClosedTab(state)
        assertEquals(3, state.tabs.size)
        assertEquals("C|Note|3", state.activeNoteKey)
    }

    @Test
    fun reconcileWithNotesPrunesDeletedNotesAndFallsBack() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "DEL|Note|1", inNewTab = true)
        state = DesktopTabManager.openNote(state, "DEL|Note|2", inNewTab = false)
        state = DesktopTabManager.setDirty(state, "DEL|Note|2", true)

        val pruned = DesktopTabManager.reconcileWithNotes(
            state = state,
            validNoteKeys = setOf("KEEP|Note|9"),
            fallbackNoteKey = "KEEP|Note|9"
        )
        assertEquals(1, pruned.tabs.size)
        assertEquals("KEEP|Note|9", pruned.activeNoteKey)
        assertTrue(pruned.dirtyNoteKeys.isEmpty())
        assertFalse(pruned.canGoBack)

        val empty = DesktopTabManager.reconcileWithNotes(
            state = pruned,
            validNoteKeys = emptySet(),
            fallbackNoteKey = null
        )
        assertTrue(empty.tabs.isEmpty())
        assertNull(empty.activeTabId)
    }
}
