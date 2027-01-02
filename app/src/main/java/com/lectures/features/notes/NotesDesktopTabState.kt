package com.lectures.features.notes

import androidx.compose.runtime.Immutable

internal enum class DesktopEditorMode {
    WRITE,
    SPLIT,
    PREVIEW
}

internal enum class DesktopInspectorTab(val label: String) {
    OUTLINE("Outline"),
    BACKLINKS("Links"),
    TASKS("Tasks")
}

@Immutable
internal sealed interface DesktopTabKind {
    data class NoteTab(val noteKey: String) : DesktopTabKind
    data object GraphTab : DesktopTabKind
}

@Immutable
internal data class DesktopTab(
    val id: String,
    val kind: DesktopTabKind,
    val isPinned: Boolean = false,
    val mode: DesktopEditorMode = DesktopEditorMode.PREVIEW
)

@Immutable
internal data class DesktopTabHistory(
    val backStack: List<DesktopTabKind> = emptyList(),
    val forwardStack: List<DesktopTabKind> = emptyList()
)

@Immutable
internal data class DesktopTabsState(
    val tabs: List<DesktopTab> = emptyList(),
    val activeTabId: String? = null,
    val histories: Map<String, DesktopTabHistory> = emptyMap(),
    val closedStack: List<DesktopTabKind> = emptyList(),
    val dirtyNoteKeys: Set<String> = emptySet(),
    val pendingNoteKeys: Set<String> = emptySet(),
    val nextTabSeq: Int = 1
) {
    val activeTab: DesktopTab?
        get() = activeTabId?.let { id -> tabs.firstOrNull { it.id == id } }

    val activeNoteKey: String?
        get() = (activeTab?.kind as? DesktopTabKind.NoteTab)?.noteKey

    val canGoBack: Boolean
        get() = activeTabId?.let { histories[it]?.backStack?.isNotEmpty() == true } ?: false

    val canGoForward: Boolean
        get() = activeTabId?.let { histories[it]?.forwardStack?.isNotEmpty() == true } ?: false
}

internal object DesktopTabManager {
    private const val MAX_HISTORY_DEPTH = 40
    private const val MAX_CLOSED_STACK = 20

    private fun newId(seq: Int): String = "tab_$seq"

    fun openNote(
        state: DesktopTabsState,
        noteKey: String,
        inNewTab: Boolean = false,
        mode: DesktopEditorMode? = null
    ): DesktopTabsState {
        val targetKind = DesktopTabKind.NoteTab(noteKey)
        return openKind(state, targetKind, inNewTab, mode)
    }

    fun openGraphTab(
        state: DesktopTabsState,
        inNewTab: Boolean = true
    ): DesktopTabsState {
        return openKind(state, DesktopTabKind.GraphTab, inNewTab, DesktopEditorMode.PREVIEW)
    }

    private fun openKind(
        state: DesktopTabsState,
        targetKind: DesktopTabKind,
        inNewTab: Boolean,
        mode: DesktopEditorMode? = null
    ): DesktopTabsState {
        // Reuse an already-open tab for the same note/graph when navigating in a new tab or matching active
        val existing = state.tabs.firstOrNull { it.kind == targetKind }
        if (existing != null && (inNewTab || existing.id == state.activeTabId)) {
            val updatedTabs = if (mode != null && existing.mode != mode) {
                state.tabs.map { if (it.id == existing.id) it.copy(mode = mode) else it }
            } else {
                state.tabs
            }
            return state.copy(tabs = updatedTabs, activeTabId = existing.id)
        }

        val currentTab = state.activeTab
        val resolvedMode = mode ?: DesktopEditorMode.PREVIEW
        if (inNewTab || currentTab == null || currentTab.isPinned) {
            val id = newId(state.nextTabSeq)
            val newTab = DesktopTab(id = id, kind = targetKind, isPinned = false, mode = resolvedMode)
            return state.copy(
                tabs = state.tabs + newTab,
                activeTabId = id,
                nextTabSeq = state.nextTabSeq + 1
            )
        }

        // Navigate in place inside the active unpinned tab and record history
        val prevHistory = state.histories[currentTab.id] ?: DesktopTabHistory()
        val updatedBack = (prevHistory.backStack + currentTab.kind).takeLast(MAX_HISTORY_DEPTH)
        val updatedTabs = state.tabs.map { tab ->
            if (tab.id == currentTab.id) tab.copy(kind = targetKind, mode = resolvedMode) else tab
        }
        return state.copy(
            tabs = updatedTabs,
            activeTabId = currentTab.id,
            histories = state.histories + (
                currentTab.id to DesktopTabHistory(
                    backStack = updatedBack,
                    forwardStack = emptyList()
                )
            )
        )
    }

    fun setTabMode(
        state: DesktopTabsState,
        tabId: String,
        mode: DesktopEditorMode
    ): DesktopTabsState {
        val target = state.tabs.firstOrNull { it.id == tabId } ?: return state
        if (target.mode == mode) return state
        return state.copy(
            tabs = state.tabs.map { if (it.id == tabId) it.copy(mode = mode) else it }
        )
    }

    fun markPendingCreate(state: DesktopTabsState, noteKey: String): DesktopTabsState {
        if (noteKey in state.pendingNoteKeys) return state
        return state.copy(pendingNoteKeys = state.pendingNoteKeys + noteKey)
    }

    fun clearPendingCreate(state: DesktopTabsState, noteKey: String): DesktopTabsState {
        if (noteKey !in state.pendingNoteKeys) return state
        return state.copy(pendingNoteKeys = state.pendingNoteKeys - noteKey)
    }

    fun activateTab(state: DesktopTabsState, tabId: String): DesktopTabsState {
        if (state.tabs.none { it.id == tabId }) return state
        return state.copy(activeTabId = tabId)
    }

    fun closeTab(
        state: DesktopTabsState,
        tabId: String,
        force: Boolean = false
    ): DesktopTabsState {
        val index = state.tabs.indexOfFirst { it.id == tabId }
        if (index == -1) return state
        val target = state.tabs[index]
        if (target.isPinned && !force) return state

        val remaining = state.tabs.filterNot { it.id == tabId }
        val nextActiveId = when {
            state.activeTabId != tabId -> state.activeTabId
            remaining.isEmpty() -> null
            index < remaining.size -> remaining[index].id
            else -> remaining.last().id
        }
        val nextClosed = (state.closedStack + target.kind).takeLast(MAX_CLOSED_STACK)
        return state.copy(
            tabs = remaining,
            activeTabId = nextActiveId,
            histories = state.histories - tabId,
            closedStack = nextClosed
        )
    }

    fun closeOtherTabs(state: DesktopTabsState, keepTabId: String): DesktopTabsState {
        val kept = state.tabs.filter { it.id == keepTabId || it.isPinned }
        val closed = state.tabs.filter { it.id != keepTabId && !it.isPinned }.map { it.kind }
        val keptIds = kept.map { it.id }.toSet()
        return state.copy(
            tabs = kept,
            activeTabId = if (keepTabId in keptIds) keepTabId else kept.firstOrNull()?.id,
            histories = state.histories.filterKeys { it in keptIds },
            closedStack = (state.closedStack + closed).takeLast(MAX_CLOSED_STACK)
        )
    }

    fun togglePinTab(state: DesktopTabsState, tabId: String): DesktopTabsState {
        if (state.tabs.none { it.id == tabId }) return state
        val updated = state.tabs.map { tab ->
            if (tab.id == tabId) tab.copy(isPinned = !tab.isPinned) else tab
        }
        // Keep pinned tabs grouped to the left while preserving relative order
        val pinned = updated.filter { it.isPinned }
        val unpinned = updated.filterNot { it.isPinned }
        return state.copy(tabs = pinned + unpinned)
    }

    fun goBack(state: DesktopTabsState): DesktopTabsState {
        val tab = state.activeTab ?: return state
        val history = state.histories[tab.id] ?: return state
        if (history.backStack.isEmpty()) return state

        val previousKind = history.backStack.last()
        val newBack = history.backStack.dropLast(1)
        val newForward = (history.forwardStack + tab.kind).takeLast(MAX_HISTORY_DEPTH)
        return state.copy(
            tabs = state.tabs.map {
                if (it.id == tab.id) it.copy(kind = previousKind, mode = DesktopEditorMode.PREVIEW) else it
            },
            histories = state.histories + (tab.id to DesktopTabHistory(newBack, newForward))
        )
    }

    fun goForward(state: DesktopTabsState): DesktopTabsState {
        val tab = state.activeTab ?: return state
        val history = state.histories[tab.id] ?: return state
        if (history.forwardStack.isEmpty()) return state

        val nextKind = history.forwardStack.last()
        val newForward = history.forwardStack.dropLast(1)
        val newBack = (history.backStack + tab.kind).takeLast(MAX_HISTORY_DEPTH)
        return state.copy(
            tabs = state.tabs.map {
                if (it.id == tab.id) it.copy(kind = nextKind, mode = DesktopEditorMode.PREVIEW) else it
            },
            histories = state.histories + (tab.id to DesktopTabHistory(newBack, newForward))
        )
    }

    fun cycleTab(state: DesktopTabsState, delta: Int): DesktopTabsState {
        if (state.tabs.size <= 1) return state
        val currentIdx = state.tabs.indexOfFirst { it.id == state.activeTabId }.coerceAtLeast(0)
        val size = state.tabs.size
        val nextIdx = ((currentIdx + delta) % size + size) % size
        return state.copy(activeTabId = state.tabs[nextIdx].id)
    }

    fun reopenClosedTab(state: DesktopTabsState): DesktopTabsState {
        val lastClosed = state.closedStack.lastOrNull() ?: return state
        val withoutLast = state.closedStack.dropLast(1)
        return openKind(state.copy(closedStack = withoutLast), lastClosed, inNewTab = true)
    }

    fun setDirty(state: DesktopTabsState, noteKey: String, isDirty: Boolean): DesktopTabsState {
        val next = if (isDirty) state.dirtyNoteKeys + noteKey else state.dirtyNoteKeys - noteKey
        return if (next == state.dirtyNoteKeys) state else state.copy(dirtyNoteKeys = next)
    }

    fun replaceNoteKey(
        state: DesktopTabsState,
        oldKey: String,
        newKey: String
    ): DesktopTabsState {
        if (oldKey == newKey) return state
        fun DesktopTabKind.mapped(): DesktopTabKind =
            if (this is DesktopTabKind.NoteTab && noteKey == oldKey) DesktopTabKind.NoteTab(newKey) else this

        val updatedTabs = state.tabs.map { it.copy(kind = it.kind.mapped()) }
        val updatedHistories = state.histories.mapValues { (_, h) ->
            DesktopTabHistory(
                backStack = h.backStack.map { it.mapped() },
                forwardStack = h.forwardStack.map { it.mapped() }
            )
        }
        val updatedClosed = state.closedStack.map { it.mapped() }
        val updatedDirty = if (oldKey in state.dirtyNoteKeys) {
            (state.dirtyNoteKeys - oldKey) + newKey
        } else {
            state.dirtyNoteKeys
        }
        val updatedPending = if (oldKey in state.pendingNoteKeys) {
            (state.pendingNoteKeys - oldKey) + newKey
        } else {
            state.pendingNoteKeys
        }
        return state.copy(
            tabs = updatedTabs,
            histories = updatedHistories,
            closedStack = updatedClosed,
            dirtyNoteKeys = updatedDirty,
            pendingNoteKeys = updatedPending
        )
    }

    fun reconcileWithNotes(
        state: DesktopTabsState,
        validNoteKeys: Set<String>,
        fallbackNoteKey: String? = null
    ): DesktopTabsState {
        val remainingPending = state.pendingNoteKeys - validNoteKeys
        val preservedKeys = validNoteKeys + remainingPending
        fun DesktopTabKind.isValid(): Boolean =
            this is DesktopTabKind.GraphTab || (this is DesktopTabKind.NoteTab && noteKey in preservedKeys)

        val surviving = state.tabs.filter { it.kind.isValid() }
        val survivingIds = surviving.map { it.id }.toSet()
        val prunedHistories = state.histories
            .filterKeys { it in survivingIds }
            .mapValues { (_, h) ->
                DesktopTabHistory(
                    backStack = h.backStack.filter { it.isValid() },
                    forwardStack = h.forwardStack.filter { it.isValid() }
                )
            }
        val prunedClosed = state.closedStack.filter { it.isValid() }
        val prunedDirty = state.dirtyNoteKeys.intersect(preservedKeys)

        val nextActiveId = when {
            state.activeTabId in survivingIds -> state.activeTabId
            surviving.isNotEmpty() -> surviving.last().id
            else -> null
        }

        val reconciled = state.copy(
            tabs = surviving,
            activeTabId = nextActiveId,
            histories = prunedHistories,
            closedStack = prunedClosed,
            dirtyNoteKeys = prunedDirty,
            pendingNoteKeys = remainingPending
        )

        return if (reconciled.tabs.isEmpty() && fallbackNoteKey != null && fallbackNoteKey in validNoteKeys) {
            openNote(reconciled, fallbackNoteKey, inNewTab = true)
        } else {
            reconciled
        }
    }
}
