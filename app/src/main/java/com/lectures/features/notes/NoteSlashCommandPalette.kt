package com.lectures.features.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lectures.ui.LocalExtendedColors
import com.lectures.ui.components.desktopHandCursor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class SlashCommand(
    val id: String,
    val label: String,
    val description: String,
    val keywords: List<String>,
    val icon: ImageVector,
    val insertText: String,
    val cursorOffsetFromEnd: Int = 0
)

internal data class ActiveSlashQuery(
    val startIndex: Int,
    val endIndex: Int,
    val query: String
)

internal object NoteSlashCommands {
    fun todayDateStamp(): String =
        SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(Date())

    val all: List<SlashCommand> = listOf(
        SlashCommand("h1", "Heading 1", "Section title", listOf("h1", "title", "heading"), Icons.Outlined.Title, "# "),
        SlashCommand("h2", "Heading 2", "Sub-section", listOf("h2", "subtitle", "heading"), Icons.Outlined.Title, "## "),
        SlashCommand("h3", "Heading 3", "Topic heading", listOf("h3", "heading"), Icons.Outlined.Title, "### "),
        SlashCommand("todo", "Checklist", "Action item", listOf("todo", "task", "check", "checkbox"), Icons.Outlined.CheckBox, "- [ ] "),
        SlashCommand("bullet", "Bullet List", "Unordered item", listOf("list", "bullet", "ul"), Icons.AutoMirrored.Outlined.FormatListBulleted, "- "),
        SlashCommand("numbered", "Numbered", "Ordered list", listOf("num", "numbered", "ol", "1"), Icons.Outlined.FormatListNumbered, "1. "),
        SlashCommand(
            id = "callout_note",
            label = "Note Callout",
            description = "Info callout",
            keywords = listOf("note", "callout", "info"),
            icon = Icons.Outlined.Info,
            insertText = "> [!NOTE] Note\n> "
        ),
        SlashCommand(
            id = "callout_tip",
            label = "Tip Callout",
            description = "Study tip",
            keywords = listOf("tip", "hint", "callout"),
            icon = Icons.Outlined.Lightbulb,
            insertText = "> [!TIP] Study Tip\n> "
        ),
        SlashCommand(
            id = "callout_important",
            label = "Important",
            description = "Key takeaway",
            keywords = listOf("important", "key", "callout"),
            icon = Icons.Outlined.PriorityHigh,
            insertText = "> [!IMPORTANT] Key Point\n> "
        ),
        SlashCommand(
            id = "callout_warning",
            label = "Warning",
            description = "Exam watch-out",
            keywords = listOf("warning", "warn", "caution", "exam", "callout"),
            icon = Icons.Outlined.WarningAmber,
            insertText = "> [!WARNING] Watch Out\n> "
        ),
        SlashCommand(
            id = "callout_example",
            label = "Foldable Example",
            description = "Collapsible box",
            keywords = listOf("example", "fold", "collapse", "proof", "callout"),
            icon = Icons.Outlined.Science,
            insertText = "> [!EXAMPLE]- Worked Example\n> "
        ),
        SlashCommand(
            id = "table",
            label = "Table",
            description = "2-column table",
            keywords = listOf("table", "grid", "compare"),
            icon = Icons.Outlined.TableChart,
            insertText = "| Column A | Column B |\n| :--- | :--- |\n| Value 1 | Value 2 |"
        ),
        SlashCommand(
            id = "code",
            label = "Code Block",
            description = "Fenced code",
            keywords = listOf("code", "snippet", "fence", "program"),
            icon = Icons.Outlined.Code,
            insertText = "```\n\n```",
            cursorOffsetFromEnd = 4
        ),
        SlashCommand(
            id = "math",
            label = "Math Block",
            description = "Equation block",
            keywords = listOf("math", "equation", "formula", "latex"),
            icon = Icons.Outlined.Functions,
            insertText = "$$\n\n$$",
            cursorOffsetFromEnd = 3
        ),
        SlashCommand(
            id = "wikilink",
            label = "Link Note",
            description = "WikiLink [[...]]",
            keywords = listOf("link", "wiki", "reference", "note"),
            icon = Icons.Outlined.Link,
            insertText = "[["
        ),
        SlashCommand(
            id = "divider",
            label = "Divider",
            description = "Horizontal rule",
            keywords = listOf("divider", "hr", "line", "rule"),
            icon = Icons.Outlined.HorizontalRule,
            insertText = "---\n"
        ),
        SlashCommand(
            id = "date",
            label = "Today's Date",
            description = "Insert date",
            keywords = listOf("date", "today", "stamp"),
            icon = Icons.Outlined.CalendarToday,
            insertText = ""
        )
    )
}

/**
 * Detects whether the caret sits inside a `/command` token at the start of a line or
 * immediately after whitespace, skipping fenced code blocks and URLs (e.g. `https://`).
 */
internal fun findActiveSlashCommand(text: String, cursor: Int): ActiveSlashQuery? {
    val safeCursor = cursor.coerceIn(0, text.length)
    if (safeCursor == 0) return null

    // Skip if caret is inside a fenced code block
    var inFence = false
    val beforeAll = text.substring(0, safeCursor)
    beforeAll.lineSequence().forEach { line ->
        val t = line.trimStart()
        if (t.startsWith("```") || t.startsWith("~~~")) inFence = !inFence
    }
    if (inFence) return null

    val lineStart = text.lastIndexOf('\n', safeCursor - 1).let { if (it == -1) 0 else it + 1 }
    val beforeCursor = text.substring(lineStart, safeCursor)
    val slashIdx = beforeCursor.lastIndexOf('/')
    if (slashIdx == -1) return null

    // Must be at start of line or preceded by whitespace (rejects paths and URLs)
    if (slashIdx > 0 && !beforeCursor[slashIdx - 1].isWhitespace()) return null

    val query = beforeCursor.substring(slashIdx + 1)
    if (query.length > 20 || query.any { it.isWhitespace() || it == '/' }) return null

    return ActiveSlashQuery(
        startIndex = lineStart + slashIdx,
        endIndex = safeCursor,
        query = query
    )
}

internal fun filterSlashCommands(query: String): List<SlashCommand> {
    val needle = query.trim().lowercase(Locale.ROOT)
    if (needle.isEmpty()) return NoteSlashCommands.all
    return NoteSlashCommands.all.filter { cmd ->
        cmd.label.lowercase(Locale.ROOT).contains(needle) ||
            cmd.id.lowercase(Locale.ROOT).contains(needle) ||
            cmd.keywords.any { it.contains(needle) }
    }
}

internal fun applySlashCommand(
    value: TextFieldValue,
    active: ActiveSlashQuery,
    command: SlashCommand
): TextFieldValue {
    val text = value.text
    val safeStart = active.startIndex.coerceIn(0, text.length)
    val safeEnd = active.endIndex.coerceIn(safeStart, text.length)
    val insertion = if (command.id == "date") NoteSlashCommands.todayDateStamp() else command.insertText
    val nextText = text.substring(0, safeStart) + insertion + text.substring(safeEnd)
    val rawCursor = safeStart + insertion.length - command.cursorOffsetFromEnd
    return TextFieldValue(
        text = nextText,
        selection = TextRange(rawCursor.coerceIn(0, nextText.length))
    )
}

@Composable
internal fun NoteSlashCommandPalette(
    query: String,
    onSelectCommand: (SlashCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    val matches = remember(query) { filterSlashCommands(query) }
    if (matches.isEmpty()) return

    val ext = LocalExtendedColors.current
    Surface(
        color = ext.surfaceElevated,
        border = BorderStroke(0.5.dp, ext.borderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .testTag("slash_command_palette")
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(matches, key = { it.id }) { cmd ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.borderSubtle),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectCommand(cmd) }
                        .desktopHandCursor()
                        .testTag("slash_cmd_${cmd.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = cmd.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Column {
                            Text(
                                text = cmd.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = cmd.description,
                                fontSize = 10.sp,
                                color = ext.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}
