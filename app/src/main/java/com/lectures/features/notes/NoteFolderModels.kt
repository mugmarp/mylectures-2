package com.lectures.features.notes

import androidx.compose.ui.graphics.Color
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteFolder
import java.util.Locale

enum class NotesExplorerMode(val prefValue: String, val label: String) {
    FOLDERS("FOLDERS", "Folders"),
    COURSES("COURSES", "Courses");

    companion object {
        fun fromPref(value: String?): NotesExplorerMode =
            entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: FOLDERS
    }
}

object NoteFilterKeys {
    const val ALL = "All Notes"
    const val PINNED = "Pinned"
    const val ALERTS = "Alerts"
    const val CHECKLISTS = "Checklists"
    const val UNFILED = "__unfiled__"
    const val FOLDER_PREFIX = "folder:"

    fun forFolder(folderId: String): String = "$FOLDER_PREFIX$folderId"
    fun isFolder(filter: String): Boolean = filter.startsWith(FOLDER_PREFIX)
    fun extractFolderId(filter: String): String? =
        filter.removePrefix(FOLDER_PREFIX).takeIf { filter.startsWith(FOLDER_PREFIX) && it.isNotBlank() }
}

data class FolderTreeNode(
    val folder: NoteFolder,
    val depth: Int,
    val directNoteCount: Int,
    val totalNoteCount: Int,
    val pathLabel: String,
    val children: List<FolderTreeNode>
)

data class FlatFolderRow(
    val folder: NoteFolder,
    val depth: Int,
    val directNoteCount: Int,
    val totalNoteCount: Int,
    val pathLabel: String,
    val hasChildren: Boolean,
    val isExpanded: Boolean
)

internal object NoteFolderTreeHelper {

    fun buildFoldersById(folders: List<NoteFolder>): Map<String, NoteFolder> =
        folders.filter { !it.isDeleted }.associateBy { it.id }

    fun effectiveFolderId(note: LectureNote, activeById: Map<String, NoteFolder>): String? {
        val fid = note.folderId?.takeIf { it.isNotBlank() } ?: return null
        return if (activeById.containsKey(fid)) fid else null
    }

    fun folderPathSegments(folderId: String?, activeById: Map<String, NoteFolder>): List<NoteFolder> {
        if (folderId.isNullOrBlank()) return emptyList()
        val result = mutableListOf<NoteFolder>()
        val visited = mutableSetOf<String>()
        var cursor: String? = folderId
        while (cursor != null && visited.add(cursor) && result.size < NoteFolder.MAX_DEPTH + 1) {
            val node = activeById[cursor] ?: break
            result.add(node)
            cursor = node.parentId
        }
        return result.reversed()
    }

    fun folderPathString(folderId: String?, activeById: Map<String, NoteFolder>): String =
        folderPathSegments(folderId, activeById).joinToString(" / ") { it.name }

    fun folderDepth(folderId: String?, activeById: Map<String, NoteFolder>): Int =
        folderPathSegments(folderId, activeById).size

    fun descendantIdsIncludingSelf(folderId: String, folders: List<NoteFolder>): Set<String> {
        val active = folders.filter { !it.isDeleted }
        val byParent = active.groupBy { it.parentId }
        val result = linkedSetOf<String>()
        fun walk(id: String) {
            if (!result.add(id)) return
            byParent[id].orEmpty().forEach { walk(it.id) }
        }
        walk(folderId)
        return result
    }

    fun subtreeHeight(folderId: String, folders: List<NoteFolder>, visited: Set<String> = emptySet()): Int {
        if (folderId in visited) return 0
        val children = folders.filter { !it.isDeleted && it.parentId == folderId }
        if (children.isEmpty()) return 1
        return 1 + children.maxOf { subtreeHeight(it.id, folders, visited + folderId) }
    }

    /** Returns valid target parent folders when creating a new folder (`movingFolderId == null`) or moving one. */
    fun validParentOptions(
        movingFolderId: String?,
        folders: List<NoteFolder>
    ): List<Pair<NoteFolder, String>> {
        val active = folders.filter { !it.isDeleted }
        val byId = buildFoldersById(active)
        val blocked = if (movingFolderId != null) descendantIdsIncludingSelf(movingFolderId, active) else emptySet()
        val movingHeight = if (movingFolderId != null) subtreeHeight(movingFolderId, active) else 1

        return flattenAllOrdered(buildTree(active, emptyList()))
            .filter { row ->
                row.folder.id !in blocked && (row.depth + movingHeight) <= NoteFolder.MAX_DEPTH
            }
            .map { row -> row.folder to folderPathString(row.folder.id, byId) }
    }

    fun buildTree(
        folders: List<NoteFolder>,
        notes: List<LectureNote>
    ): List<FolderTreeNode> {
        val activeFolders = folders.filter { !it.isDeleted }
        val byId = activeFolders.associateBy { it.id }

        val directCounts = mutableMapOf<String, Int>()
        notes.forEach { note ->
            val fid = effectiveFolderId(note, byId)
            if (fid != null) {
                directCounts[fid] = (directCounts[fid] ?: 0) + 1
            }
        }

        // Group children; any folder whose parent is missing/deleted promotes cleanly to root.
        val childrenByParent = activeFolders.groupBy { folder ->
            val pid = folder.parentId
            if (pid != null && byId.containsKey(pid) && pid != folder.id) pid else null
        }.mapValues { (_, list) ->
            list.sortedWith(
                compareBy<NoteFolder> { it.sortOrder }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            )
        }

        val visited = mutableSetOf<String>()
        fun buildNode(folder: NoteFolder, depth: Int): FolderTreeNode {
            if (!visited.add(folder.id)) {
                return FolderTreeNode(folder, depth, directCounts[folder.id] ?: 0, directCounts[folder.id] ?: 0, folder.name, emptyList())
            }
            val childNodes = if (depth < NoteFolder.MAX_DEPTH) {
                childrenByParent[folder.id].orEmpty().map { buildNode(it, depth + 1) }
            } else {
                emptyList()
            }
            val direct = directCounts[folder.id] ?: 0
            val total = direct + childNodes.sumOf { it.totalNoteCount }
            val path = folderPathString(folder.id, byId)
            return FolderTreeNode(
                folder = folder,
                depth = depth,
                directNoteCount = direct,
                totalNoteCount = total,
                pathLabel = path,
                children = childNodes
            )
        }

        return childrenByParent[null].orEmpty().map { buildNode(it, 1) }
    }

    fun flattenVisible(
        roots: List<FolderTreeNode>,
        expandedIds: Set<String>
    ): List<FlatFolderRow> {
        val out = mutableListOf<FlatFolderRow>()
        fun walk(node: FolderTreeNode) {
            val isExpanded = node.folder.id in expandedIds
            out.add(
                FlatFolderRow(
                    folder = node.folder,
                    depth = node.depth,
                    directNoteCount = node.directNoteCount,
                    totalNoteCount = node.totalNoteCount,
                    pathLabel = node.pathLabel,
                    hasChildren = node.children.isNotEmpty(),
                    isExpanded = isExpanded
                )
            )
            if (isExpanded) {
                node.children.forEach(::walk)
            }
        }
        roots.forEach(::walk)
        return out
    }

    fun flattenAllOrdered(roots: List<FolderTreeNode>): List<FlatFolderRow> {
        val out = mutableListOf<FlatFolderRow>()
        fun walk(node: FolderTreeNode) {
            out.add(
                FlatFolderRow(
                    folder = node.folder,
                    depth = node.depth,
                    directNoteCount = node.directNoteCount,
                    totalNoteCount = node.totalNoteCount,
                    pathLabel = node.pathLabel,
                    hasChildren = node.children.isNotEmpty(),
                    isExpanded = true
                )
            )
            node.children.forEach(::walk)
        }
        roots.forEach(::walk)
        return out
    }

    fun matchesFolderQuery(folderPath: String, query: String): Boolean {
        val normalized = query.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return true
        return folderPath.lowercase(Locale.ROOT).contains(normalized)
    }

    fun parseFolderColor(hex: String?, fallback: Color): Color {
        if (hex.isNullOrBlank()) return fallback
        return try {
            Color(android.graphics.Color.parseColor(hex))
        } catch (_: Exception) {
            fallback
        }
    }
}
