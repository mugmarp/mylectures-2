package com.lectures

import com.lectures.features.notes.DesktopEditorMode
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

    @Test
    fun reconcilePreservesPendingNewTabUntilRoomEmitsOrCleared() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "EXIST|Note|1", inNewTab = true)
        val pendingKey = "NEW|Note|2"
        state = DesktopTabManager.markPendingCreate(state, pendingKey)
        state = DesktopTabManager.openNote(state, pendingKey, inNewTab = true, mode = DesktopEditorMode.WRITE)
        state = DesktopTabManager.setDirty(state, pendingKey, true)

        // Room has not emitted pendingKey yet — tab, mode, and dirty flag must survive
        val beforeEmit = DesktopTabManager.reconcileWithNotes(
            state = state,
            validNoteKeys = setOf("EXIST|Note|1"),
            fallbackNoteKey = "EXIST|Note|1"
        )
        assertEquals(2, beforeEmit.tabs.size)
        assertEquals(pendingKey, beforeEmit.activeNoteKey)
        assertEquals(DesktopEditorMode.WRITE, beforeEmit.activeTab!!.mode)
        assertTrue(pendingKey in beforeEmit.dirtyNoteKeys)
        assertTrue(pendingKey in beforeEmit.pendingNoteKeys)

        // Once Room emits pendingKey, it is removed from pendingNoteKeys while keeping the tab
        val afterEmit = DesktopTabManager.reconcileWithNotes(
            state = beforeEmit,
            validNoteKeys = setOf("EXIST|Note|1", pendingKey),
            fallbackNoteKey = "EXIST|Note|1"
        )
        assertEquals(2, afterEmit.tabs.size)
        assertFalse(pendingKey in afterEmit.pendingNoteKeys)

        // If creation fails and pending is cleared before Room emits, reconcile prunes it
        val cleared = DesktopTabManager.clearPendingCreate(beforeEmit, pendingKey)
        val prunedOnFailure = DesktopTabManager.reconcileWithNotes(
            state = cleared,
            validNoteKeys = setOf("EXIST|Note|1"),
            fallbackNoteKey = "EXIST|Note|1"
        )
        assertEquals(1, prunedOnFailure.tabs.size)
        assertEquals("EXIST|Note|1", prunedOnFailure.activeNoteKey)
    }

    @Test
    fun perTabEditorModesRemainIndependent() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "CS101|Note|1", inNewTab = true, mode = DesktopEditorMode.PREVIEW)
        val tab1 = state.activeTabId!!
        state = DesktopTabManager.openNote(state, "CS101|Note|2", inNewTab = true, mode = DesktopEditorMode.SPLIT)
        val tab2 = state.activeTabId!!

        assertEquals(DesktopEditorMode.SPLIT, state.activeTab!!.mode)
        state = DesktopTabManager.setTabMode(state, tab1, DesktopEditorMode.WRITE)
        state = DesktopTabManager.activateTab(state, tab1)
        assertEquals(DesktopEditorMode.WRITE, state.activeTab!!.mode)
        state = DesktopTabManager.activateTab(state, tab2)
        assertEquals(DesktopEditorMode.SPLIT, state.activeTab!!.mode)
    }

    @Test
    fun replaceNoteKeyRemapsTabsHistoryClosedDirtyAndPending() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "OLD|Note|1", inNewTab = true)
        state = DesktopTabManager.openNote(state, "OTHER|Note|2", inNewTab = false)
        state = DesktopTabManager.openNote(state, "OLD|Note|1", inNewTab = false)
        state = DesktopTabManager.setDirty(state, "OLD|Note|1", true)
        state = DesktopTabManager.markPendingCreate(state, "OLD|Note|1")

        // Also put OLD in closed stack
        state = DesktopTabManager.openNote(state, "TEMP|Note|3", inNewTab = true)
        state = DesktopTabManager.closeTab(state, state.activeTabId!!)

        val rekeyed = DesktopTabManager.replaceNoteKey(state, "OLD|Note|1", "NEW|Note|99")
        assertEquals("NEW|Note|99", rekeyed.activeNoteKey)
        assertTrue("NEW|Note|99" in rekeyed.dirtyNoteKeys)
        assertFalse("OLD|Note|1" in rekeyed.dirtyNoteKeys)
        assertTrue("NEW|Note|99" in rekeyed.pendingNoteKeys)
        assertFalse("OLD|Note|1" in rekeyed.pendingNoteKeys)

        val history = rekeyed.histories[rekeyed.activeTabId]!!
        assertTrue(history.backStack.contains(DesktopTabKind.NoteTab("NEW|Note|99")))
        assertFalse(history.backStack.contains(DesktopTabKind.NoteTab("OLD|Note|1")))
    }

    @Test
    fun closeOtherTabsKeepsPinnedAndTargetTabs() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "PIN|Note|1", inNewTab = true)
        val pinnedId = state.activeTabId!!
        state = DesktopTabManager.togglePinTab(state, pinnedId)

        state = DesktopTabManager.openNote(state, "DROP|Note|2", inNewTab = true)
        state = DesktopTabManager.openNote(state, "KEEP|Note|3", inNewTab = true)
        val keepId = state.activeTabId!!
        state = DesktopTabManager.openNote(state, "DROP|Note|4", inNewTab = true)

        val result = DesktopTabManager.closeOtherTabs(state, keepId)
        assertEquals(2, result.tabs.size)
        assertEquals(keepId, result.activeTabId)
        assertTrue(result.tabs.any { it.id == pinnedId })
        assertEquals(2, result.closedStack.size)
    }

    @Test
    fun navigationHistoryRespectsMaxDepth() {
        var state = DesktopTabsState()
        state = DesktopTabManager.openNote(state, "N|Note|0", inNewTab = true)
        repeat(60) { i ->
            state = DesktopTabManager.openNote(state, "N|Note|${i + 1}", inNewTab = false)
        }
        val history = state.histories[state.activeTabId]!!
        assertEquals(40, history.backStack.size)
    }
}
