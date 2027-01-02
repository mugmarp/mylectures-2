package com.lectures.features.notes

import com.lectures.features.timetable.domain.LectureNote
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

internal data class KnowledgeGraphNode(
    val noteKey: String,
    val title: String,
    val courseCode: String,
    val isPinned: Boolean,
    val wordCount: Int,
    val degree: Int,
    val x: Float, // normalized in [0f, 1f]
    val y: Float  // normalized in [0f, 1f]
) {
    val isOrphan: Boolean get() = degree == 0
}

internal data class KnowledgeGraphEdge(
    val fromKey: String,
    val toKey: String
)

internal data class KnowledgeGraphData(
    val nodes: List<KnowledgeGraphNode>,
    val edges: List<KnowledgeGraphEdge>,
    val orphanCount: Int,
    val connectedCount: Int,
    val hubNodeKey: String?
)

internal enum class GraphFilterMode(val label: String) {
    ALL("All"),
    CONNECTED("Connected"),
    ORPHANS("Orphans")
}

/**
 * Pure-Kotlin WikiLink graph builder with deterministic force-directed layout.
 * Skips fenced code blocks when extracting links so example syntax never creates phantom edges.
 */
internal object NotesGraphEngine {

    private val WIKI_LINK_REGEX = Regex("\\[\\[([^\\]|\\n]+)(?:\\|[^\\]\\n]+)?\\]\\]")

    fun extractWikiLinksOutsideCode(markdown: String): List<String> {
        if (markdown.isBlank()) return emptyList()
        var inFence = false
        val targets = linkedSetOf<String>()
        markdown.lineSequence().forEach { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence
                return@forEach
            }
            if (inFence) return@forEach
            WIKI_LINK_REGEX.findAll(line).forEach { match ->
                val target = match.groupValues[1].trim()
                if (target.isNotEmpty()) {
                    targets.add(target)
                }
            }
        }
        return targets.toList()
    }

    fun buildGraph(
        notes: List<LectureNote>,
        filterMode: GraphFilterMode = GraphFilterMode.ALL,
        courseFilter: String? = null,
        iterations: Int = 85
    ): KnowledgeGraphData {
        if (notes.isEmpty()) {
            return KnowledgeGraphData(emptyList(), emptyList(), 0, 0, null)
        }

        // Map normalized title -> noteKey (prefer pinned / most recently updated on collision)
        val sortedByPriority = notes.sortedWith(
            compareByDescending<LectureNote> { it.isPinned }.thenByDescending { it.updatedAt }
        )
        val titleToKey = LinkedHashMap<String, String>()
        sortedByPriority.forEach { note ->
            val cleanTitle = note.title?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (cleanTitle.isNotEmpty() && !titleToKey.containsKey(cleanTitle)) {
                titleToKey[cleanTitle] = note.naturalKey
            }
        }

        // Build undirected deduplicated edges between existing notes
        val edgePairs = linkedSetOf<Pair<String, String>>()
        val degreeMap = mutableMapOf<String, Int>()
        notes.forEach { note -> degreeMap[note.naturalKey] = 0 }

        notes.forEach { source ->
            val links = extractWikiLinksOutsideCode(source.content)
            links.forEach { rawTarget ->
                val targetKey = titleToKey[rawTarget.lowercase(Locale.ROOT)] ?: return@forEach
                if (targetKey == source.naturalKey) return@forEach
                val ordered = if (source.naturalKey < targetKey) {
                    source.naturalKey to targetKey
                } else {
                    targetKey to source.naturalKey
                }
                if (edgePairs.add(ordered)) {
                    degreeMap[source.naturalKey] = (degreeMap[source.naturalKey] ?: 0) + 1
                    degreeMap[targetKey] = (degreeMap[targetKey] ?: 0) + 1
                }
            }
        }

        val filteredNotes = notes.filter { note ->
            val courseCode = note.naturalKey.split("|").firstOrNull()?.trim().orEmpty()
            val matchesCourse = courseFilter.isNullOrBlank() || courseCode.equals(courseFilter, ignoreCase = true)
            val degree = degreeMap[note.naturalKey] ?: 0
            val matchesMode = when (filterMode) {
                GraphFilterMode.ALL -> true
                GraphFilterMode.CONNECTED -> degree > 0
                GraphFilterMode.ORPHANS -> degree == 0
            }
            matchesCourse && matchesMode
        }

        if (filteredNotes.isEmpty()) {
            return KnowledgeGraphData(emptyList(), emptyList(), 0, 0, null)
        }

        val visibleKeys = filteredNotes.mapTo(HashSet()) { it.naturalKey }
        val visibleEdges = edgePairs
            .filter { it.first in visibleKeys && it.second in visibleKeys }
            .map { KnowledgeGraphEdge(it.first, it.second) }

        val n = filteredNotes.size
        val indexByKey = filteredNotes.withIndex().associate { it.value.naturalKey to it.index }

        // Seed nodes deterministically on concentric/golden-angle spiral
        val px = DoubleArray(n)
        val py = DoubleArray(n)
        if (n == 1) {
            px[0] = 0.0
            py[0] = 0.0
        } else {
            val goldenAngle = 2.399963229728653
            for (i in 0 until n) {
                val radius = 0.42 * sqrt((i + 0.5) / n.toDouble())
                val angle = i * goldenAngle
                px[i] = cos(angle) * radius
                py[i] = sin(angle) * radius
            }
        }

        // Fruchterman-Reingold style deterministic relaxation
        if (n > 1) {
            val k = 0.95 / sqrt(n.toDouble())
            val dispX = DoubleArray(n)
            val dispY = DoubleArray(n)

            for (iter in 0 until iterations) {
                val temp = 0.14 * (1.0 - iter.toDouble() / iterations.toDouble()).coerceAtLeast(0.08)
                dispX.fill(0.0)
                dispY.fill(0.0)

                // Repulsion between all node pairs
                for (i in 0 until n) {
                    for (j in i + 1 until n) {
                        var dx = px[i] - px[j]
                        var dy = py[i] - py[j]
                        val dist = hypot(dx, dy).coerceAtLeast(0.001)
                        dx /= dist
                        dy /= dist
                        val rep = (k * k) / dist
                        dispX[i] += dx * rep
                        dispY[i] += dy * rep
                        dispX[j] -= dx * rep
                        dispY[j] -= dy * rep
                    }
                }

                // Spring attraction along edges
                for (edge in visibleEdges) {
                    val u = indexByKey[edge.fromKey] ?: continue
                    val v = indexByKey[edge.toKey] ?: continue
                    var dx = px[u] - px[v]
                    var dy = py[u] - py[v]
                    val dist = hypot(dx, dy).coerceAtLeast(0.001)
                    dx /= dist
                    dy /= dist
                    val att = (dist * dist) / k
                    dispX[u] -= dx * att * 0.7
                    dispY[u] -= dy * att * 0.7
                    dispX[v] += dx * att * 0.7
                    dispY[v] += dy * att * 0.7
                }

                // Gentle gravity toward origin keeps orphans compact
                for (i in 0 until n) {
                    dispX[i] -= px[i] * 0.18
                    dispY[i] -= py[i] * 0.18
                    val d = hypot(dispX[i], dispY[i]).coerceAtLeast(0.0001)
                    val step = d.coerceAtMost(temp)
                    px[i] += (dispX[i] / d) * step
                    py[i] += (dispY[i] / d) * step
                }
            }
        }

        // Normalize into [0.12f, 0.88f] so nodes never clip edges of the Canvas
        val minX = px.minOrNull() ?: 0.0
        val maxX = px.maxOrNull() ?: 0.0
        val minY = py.minOrNull() ?: 0.0
        val maxY = py.maxOrNull() ?: 0.0
        val spanX = (maxX - minX).takeIf { it > 0.0001 } ?: 1.0
        val spanY = (maxY - minY).takeIf { it > 0.0001 } ?: 1.0

        val nodes = filteredNotes.mapIndexed { idx, note ->
            val nx = if (n == 1 || maxX - minX <= 0.0001) 0.5f else (0.12 + 0.76 * ((px[idx] - minX) / spanX)).toFloat()
            val ny = if (n == 1 || maxY - minY <= 0.0001) 0.5f else (0.14 + 0.72 * ((py[idx] - minY) / spanY)).toFloat()
            val courseCode = note.naturalKey.split("|").firstOrNull()?.trim().orEmpty().ifBlank { "GEN" }
            val words = MarkdownUtils.computeNoteReadingStats(note.content).wordCount
            KnowledgeGraphNode(
                noteKey = note.naturalKey,
                title = note.title?.trim().orEmpty().ifBlank { "Untitled Note" },
                courseCode = courseCode,
                isPinned = note.isPinned,
                wordCount = words,
                degree = degreeMap[note.naturalKey] ?: 0,
                x = nx,
                y = ny
            )
        }

        val orphanCount = nodes.count { it.isOrphan }
        val connectedCount = nodes.size - orphanCount
        val hubKey = nodes.filter { it.degree > 0 }.maxByOrNull { it.degree }?.noteKey

        return KnowledgeGraphData(
            nodes = nodes,
            edges = visibleEdges,
            orphanCount = orphanCount,
            connectedCount = connectedCount,
            hubNodeKey = hubKey
        )
    }

    /** Computes deterministic color hue index for a course code so nodes cluster visually. */
    fun coursePaletteIndex(courseCode: String, paletteSize: Int): Int {
        if (paletteSize <= 0) return 0
        var hash = 0
        courseCode.uppercase(Locale.ROOT).forEach { ch ->
            hash = (hash * 31 + ch.code) and 0x7FFFFFFF
        }
        return hash % paletteSize
    }
}
