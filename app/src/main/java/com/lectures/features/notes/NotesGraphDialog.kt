package com.lectures.features.notes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import kotlin.math.hypot

@Composable
internal fun NotesGraphDialog(
    notes: List<LectureNote>,
    onOpenNote: (LectureNote, NoteEditorTab) -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    var graphResetNonce by remember { mutableStateOf(0) }
    var graphStatsText by remember { mutableStateOf("${notes.size} notes") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ext.surfaceBase,
            modifier = Modifier
                .fillMaxSize()
                .testTag("notes_knowledge_graph_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(primaryColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Hub,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Knowledge Graph",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = ext.textPrimary
                            )
                            Text(
                                text = graphStatsText,
                                fontSize = 12.sp,
                                color = ext.textMuted
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { graphResetNonce++ },
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor()
                                .testTag("graph_reset_view_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CenterFocusWeak,
                                contentDescription = "Reset graph view",
                                tint = ext.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .desktopHandCursor()
                                .testTag("graph_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close Knowledge Graph",
                                tint = ext.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                NotesGraphCanvasPane(
                    notes = notes,
                    resetNonce = graphResetNonce,
                    showResetButton = false,
                    onStatsChanged = { graphStatsText = it },
                    onOpenNote = { note, tab ->
                        onDismiss()
                        onOpenNote(note, tab)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
internal fun NotesGraphCanvasPane(
    notes: List<LectureNote>,
    resetNonce: Int = 0,
    showResetButton: Boolean = true,
    onStatsChanged: ((String) -> Unit)? = null,
    onOpenNote: (LectureNote, NoteEditorTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val textMeasurer = rememberTextMeasurer()

    var filterMode by remember { mutableStateOf(GraphFilterMode.ALL) }
    var selectedCourse by remember { mutableStateOf<String?>(null) }
    var selectedNodeKey by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    androidx.compose.runtime.LaunchedEffect(resetNonce) {
        if (resetNonce > 0) {
            scale = 1f
            panOffset = Offset.Zero
            selectedNodeKey = null
        }
    }

    val availableCourses = remember(notes) {
        notes.mapNotNull { it.naturalKey.split("|").firstOrNull()?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .sorted()
    }

    val graphData = remember(notes, filterMode, selectedCourse) {
        NotesGraphEngine.buildGraph(
            notes = notes,
            filterMode = filterMode,
            courseFilter = selectedCourse
        )
    }

    val statsText = "${graphData.nodes.size} notes · ${graphData.edges.size} links · ${graphData.orphanCount} orphans"
    androidx.compose.runtime.LaunchedEffect(statsText) {
        onStatsChanged?.invoke(statsText)
    }

    val nodesByKey = remember(graphData) { graphData.nodes.associateBy { it.noteKey } }
    val notesByKey = remember(notes) { notes.associateBy { it.naturalKey } }

    val selectedNode = remember(selectedNodeKey, nodesByKey) {
        selectedNodeKey?.let { nodesByKey[it] }
    }

    val neighborKeys = remember(selectedNodeKey, graphData) {
        val active = selectedNodeKey ?: return@remember emptySet<String>()
        buildSet {
            add(active)
            graphData.edges.forEach { edge ->
                if (edge.fromKey == active) add(edge.toKey)
                if (edge.toKey == active) add(edge.fromKey)
            }
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val outlineColor = MaterialTheme.colorScheme.outlineVariant

    val coursePalette = remember(primaryColor, secondaryColor, tertiaryColor) {
        listOf(
            primaryColor,
            Color(0xFF0D9488),
            Color(0xFF7C3AED),
            Color(0xFFD97706),
            Color(0xFF0284C7),
            Color(0xFF16A34A),
            tertiaryColor,
            secondaryColor
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Filter Strip + optional reset action for embedded tab mode
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GraphFilterMode.entries.forEach { mode ->
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = {
                            filterMode = mode
                            selectedNodeKey = null
                        },
                        label = { Text(mode.label, fontSize = 12.sp) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .desktopHandCursor()
                            .testTag("graph_filter_${mode.name.lowercase()}")
                    )
                }
                if (availableCourses.size > 1) {
                    Spacer(modifier = Modifier.width(4.dp))
                    availableCourses.forEach { course ->
                        val isSelected = selectedCourse == course
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedCourse = if (isSelected) null else course
                                selectedNodeKey = null
                            },
                            label = { Text(course, fontSize = 12.sp) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .desktopHandCursor()
                        )
                    }
                }
            }
            if (showResetButton) {
                Text(
                    text = statsText,
                    fontSize = 11.5.sp,
                    color = ext.textMuted,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                IconButton(
                    onClick = {
                        scale = 1f
                        panOffset = Offset.Zero
                        selectedNodeKey = null
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .desktopHandCursor()
                        .testTag("graph_reset_view_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CenterFocusWeak,
                        contentDescription = "Reset graph view",
                        tint = ext.textSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

                HorizontalDivider(color = ext.borderSubtle)

                // Graph Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.06f),
                                    ext.surfaceBase
                                )
                            )
                        )
                        .onSizeChanged { canvasSize = it }
                ) {
                    if (graphData.nodes.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Link,
                                contentDescription = null,
                                tint = ext.textMuted,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = when (filterMode) {
                                    GraphFilterMode.CONNECTED -> "No linked notes yet"
                                    GraphFilterMode.ORPHANS -> "Every note is connected!"
                                    GraphFilterMode.ALL -> "No notes match this filter"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ext.textPrimary
                            )
                            Text(
                                text = "Use [[Note Title]] inside any note to connect lecture concepts into a study graph.",
                                fontSize = 12.5.sp,
                                color = ext.textMuted
                            )
                        }
                    } else {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(graphData, scale, panOffset) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(0.6f, 3.2f)
                                        panOffset += pan
                                    }
                                }
                                .pointerInput(graphData, scale, panOffset, canvasSize) {
                                    detectTapGestures { tap ->
                                        if (canvasSize.width == 0 || canvasSize.height == 0) return@detectTapGestures
                                        val cx = canvasSize.width / 2f
                                        val cy = canvasSize.height / 2f
                                        val hit = graphData.nodes.minByOrNull { node ->
                                            val sx = (node.x * canvasSize.width - cx) * scale + cx + panOffset.x
                                            val sy = (node.y * canvasSize.height - cy) * scale + cy + panOffset.y
                                            hypot(tap.x - sx, tap.y - sy)
                                        }
                                        if (hit != null) {
                                            val sx = (hit.x * canvasSize.width - cx) * scale + cx + panOffset.x
                                            val sy = (hit.y * canvasSize.height - cy) * scale + cy + panOffset.y
                                            val radiusPx = (24f + hit.degree * 2.5f).coerceAtMost(42f) * scale.coerceAtMost(1.4f)
                                            if (hypot(tap.x - sx, tap.y - sy) <= radiusPx + 18f) {
                                                selectedNodeKey = if (selectedNodeKey == hit.noteKey) null else hit.noteKey
                                            } else {
                                                selectedNodeKey = null
                                            }
                                        }
                                    }
                                }
                                .testTag("graph_canvas")
                        ) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f

                            fun toScreen(node: KnowledgeGraphNode): Offset {
                                val rawX = node.x * size.width
                                val rawY = node.y * size.height
                                return Offset(
                                    x = (rawX - cx) * scale + cx + panOffset.x,
                                    y = (rawY - cy) * scale + cy + panOffset.y
                                )
                            }

                            val hasSelection = selectedNodeKey != null

                            // Edges
                            graphData.edges.forEach { edge ->
                                val fromNode = nodesByKey[edge.fromKey] ?: return@forEach
                                val toNode = nodesByKey[edge.toKey] ?: return@forEach
                                val isHighlighted = hasSelection &&
                                    (edge.fromKey == selectedNodeKey || edge.toKey == selectedNodeKey)
                                val edgeColor = when {
                                    isHighlighted -> primaryColor.copy(alpha = 0.85f)
                                    hasSelection -> outlineColor.copy(alpha = 0.2f)
                                    else -> outlineColor.copy(alpha = 0.65f)
                                }
                                drawLine(
                                    color = edgeColor,
                                    start = toScreen(fromNode),
                                    end = toScreen(toNode),
                                    strokeWidth = if (isHighlighted) 2.6.dp.toPx() else 1.25.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }

                            // Nodes & Labels
                            graphData.nodes.forEach { node ->
                                val center = toScreen(node)
                                val baseColor = coursePalette[
                                    NotesGraphEngine.coursePaletteIndex(node.courseCode, coursePalette.size)
                                ]
                                val isSelected = node.noteKey == selectedNodeKey
                                val isNeighbor = !hasSelection || node.noteKey in neighborKeys
                                val alpha = if (isNeighbor) 1f else 0.28f
                                val baseRadius = (10f + node.degree * 2.2f + (node.wordCount / 300f).coerceAtMost(4f))
                                    .coerceIn(9f, 22f)
                                    .dp.toPx() * scale.coerceIn(0.8f, 1.35f)

                                if (isSelected || node.noteKey == graphData.hubNodeKey) {
                                    drawCircle(
                                        color = baseColor.copy(alpha = if (isSelected) 0.26f else 0.14f),
                                        radius = baseRadius * 1.48f,
                                        center = center
                                    )
                                }

                                drawCircle(
                                    color = baseColor.copy(alpha = alpha),
                                    radius = baseRadius,
                                    center = center
                                )

                                if (isSelected) {
                                    drawCircle(
                                        color = Color.White,
                                        radius = baseRadius,
                                        center = center,
                                        style = Stroke(width = 2.5.dp.toPx())
                                    )
                                } else if (node.isOrphan) {
                                    drawCircle(
                                        color = errorColor.copy(alpha = alpha * 0.55f),
                                        radius = baseRadius + 2.dp.toPx(),
                                        center = center,
                                        style = Stroke(width = 1.dp.toPx())
                                    )
                                }

                                if (scale >= 0.72f || isSelected || node.degree > 0 || graphData.nodes.size <= 16) {
                                    val label = if (node.title.length > 22) node.title.take(21) + "…" else node.title
                                    val layout = textMeasurer.measure(
                                        text = label,
                                        style = TextStyle(
                                            color = onSurfaceColor.copy(alpha = if (isNeighbor) 0.92f else 0.25f),
                                            fontSize = if (isSelected) 12.sp else 10.5.sp,
                                            fontWeight = if (isSelected || node.degree > 1) FontWeight.Bold else FontWeight.Medium
                                        )
                                    )
                                    drawText(
                                        textLayoutResult = layout,
                                        topLeft = Offset(
                                            x = center.x - layout.size.width / 2f,
                                            y = center.y + baseRadius + 5.dp.toPx()
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Selected Node Inspector
                    androidx.compose.animation.AnimatedVisibility(
                        visible = selectedNode != null,
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp)
                    ) {
                        selectedNode?.let { node ->
                            val targetNote = notesByKey[node.noteKey]
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = ext.surfaceCard,
                                tonalElevation = 4.dp,
                                border = BorderStroke(1.dp, ext.borderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("graph_selected_node_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    coursePalette[
                                                        NotesGraphEngine.coursePaletteIndex(node.courseCode, coursePalette.size)
                                                    ]
                                                )
                                        )
                                        Text(
                                            text = node.courseCode,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primaryColor
                                        )
                                        Text(
                                            text = "· ${node.degree} ${if (node.degree == 1) "connection" else "connections"} · ${node.wordCount} words",
                                            fontSize = 11.5.sp,
                                            color = ext.textMuted
                                        )
                                    }
                                    Text(
                                        text = node.title,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (targetNote != null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    onOpenNote(targetNote, NoteEditorTab.PREVIEW)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .desktopHandCursor()
                                                    .testTag("graph_open_note_btn")
                                            ) {
                                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Read")
                                            }
                                            Button(
                                                onClick = {
                                                    onOpenNote(targetNote, NoteEditorTab.WRITE)
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .desktopHandCursor()
                                                    .testTag("graph_edit_note_btn")
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Edit")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
}
