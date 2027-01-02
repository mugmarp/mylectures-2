package com.lectures.features.notes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.sp

enum class CalloutType(val defaultTitle: String) {
    NOTE("Note"),
    TIP("Tip"),
    IMPORTANT("Important"),
    WARNING("Warning"),
    DANGER("Danger"),
    SUCCESS("Success"),
    INFO("Info"),
    QUESTION("Question"),
    EXAMPLE("Example"),
    QUOTE("Quote");

    companion object {
        fun fromString(str: String): CalloutType {
            val key = str.trim().uppercase(java.util.Locale.ROOT)
            return when {
                key in listOf("NOTE", "NOTES") -> NOTE
                key in listOf("TIP", "HINT") -> TIP
                key in listOf("IMPORTANT", "ATTENTION") -> IMPORTANT
                key in listOf("WARNING", "CAUTION") -> WARNING
                key in listOf("DANGER", "ERROR", "FAILURE", "FAIL") -> DANGER
                key in listOf("SUCCESS", "CHECK", "DONE") -> SUCCESS
                key in listOf("INFO", "INFORMATION") -> INFO
                key in listOf("QUESTION", "FAQ", "HELP") -> QUESTION
                key in listOf("EXAMPLE", "SAMPLE") -> EXAMPLE
                key in listOf("QUOTE", "CITE") -> QUOTE
                else -> NOTE
            }
        }
    }
}

enum class TableAlignment {
    LEFT, CENTER, RIGHT
}

sealed class MarkdownBlock {
    data class Header(val level: Int, val text: String) : MarkdownBlock()
    data class ChecklistItem(val isChecked: Boolean, val text: String, val lineIndex: Int) : MarkdownBlock()
    data class BulletItem(val text: String, val indentLevel: Int = 0) : MarkdownBlock()
    data class NumberedItem(val number: String, val text: String, val indentLevel: Int = 0) : MarkdownBlock()
    data class BlockQuote(val text: String) : MarkdownBlock()
    data class Callout(
        val type: CalloutType,
        val title: String,
        val content: String,
        val isFoldable: Boolean = false,
        val defaultCollapsed: Boolean = false
    ) : MarkdownBlock()
    data class Table(val headers: List<String>, val alignments: List<TableAlignment>, val rows: List<List<String>>) : MarkdownBlock()
    data class MathBlock(val formula: String) : MarkdownBlock()
    data class CodeBlock(val code: String, val language: String? = null) : MarkdownBlock()
    data class Image(val alt: String, val path: String) : MarkdownBlock()
    object Divider : MarkdownBlock()
    data class Paragraph(val text: String) : MarkdownBlock()
    object EmptyLine : MarkdownBlock()
}

/**
 * Provides comprehensive Markdown parsing, inline rich text rendering,
 * and Live Preview visual transformation for Obsidian-compatible notes.
 */
object MarkdownUtils {

    private val REGEX_CALLOUT_PREFIX = Regex("^>\\s*\\[!\\w+\\][+-]?\\s*")
    private val REGEX_CALLOUT_HEADER = Regex("^\\[!(\\w+)\\]([+-])?(.*)")
    private val REGEX_NUMBERED_PREFIX = Regex("^\\d+\\.\\s+")
    private val REGEX_NUMBERED_PARTS = Regex("^(\\d+)\\.\\s+(.*)")
    private val REGEX_HIGHLIGHT = Regex("==(.*?)==")
    private val REGEX_WIKILINK = Regex("\\[\\[(.*?)\\]\\]")
    private val REGEX_INLINE_MATH = Regex("\\$(.*?)\\$")
    private val REGEX_BOLD_ITALIC = Regex("\\*\\*\\*(.*?)\\*\\*\\*")
    private val REGEX_BOLD = Regex("\\*\\*(.*?)\\*\\*")
    private val REGEX_ITALIC = Regex("\\*(.*?)\\*")
    private val REGEX_STRIKE = Regex("~~(.*?)~~")
    private val REGEX_CODE = Regex("`(.*?)`")
    private val REGEX_LINK = Regex("\\[(.*?)\\]\\(.*?\\)")
    private val REGEX_IMAGE = Regex("^!\\[([^\\]]*)\\]\\(([^\\s)]+)\\)$")
    private val REGEX_IMAGE_INLINE = Regex("!\\[([^\\]]*)\\]\\([^)]*\\)")

    private val REGEX_SYNTAX_HIGHLIGHT = Regex("==([^=\n]+)==")
    private val REGEX_SYNTAX_BOLD = Regex("\\*\\*([^*\\n]+)\\*\\*")
    private val REGEX_SYNTAX_ITALIC = Regex("(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)")
    private val REGEX_SYNTAX_STRIKE = Regex("~~([^~\\n]+)~~")
    private val REGEX_SYNTAX_CODE = Regex("`([^`\\n]+)`")
    private val REGEX_SYNTAX_WIKILINK = Regex("\\[\\[([^\\]\\n]+)\\]\\]")
    private val REGEX_SYNTAX_MATH = Regex("\\$(?!\\s)([^\\$\\n]*?)(?<!\\s)\\$")
    private val REGEX_SYNTAX_TAG = Regex("(?<![\\w/#])#(?!(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})(?![a-zA-Z0-9_-]))[a-zA-Z][a-zA-Z0-9_-]*")
    private val REGEX_TABLE_SEPARATOR_CELL = Regex("^:?-{3,}:?$")

    private val EQUATION_REPLACEMENTS = listOf(
        "\\sum" to "∑",
        "\\int" to "∫",
        "\\prod" to "∏",
        "\\infty" to "∞",
        "\\sqrt" to "√",
        "\\cdot" to "·",
        "\\times" to "×",
        "\\div" to "÷",
        "\\pm" to "±",
        "\\mp" to "∓",
        "\\leq" to "≤",
        "\\geq" to "≥",
        "\\neq" to "≠",
        "\\approx" to "≈",
        "\\equiv" to "≡",
        "\\propto" to "∝",
        "\\rightarrow" to "→",
        "\\leftarrow" to "←",
        "\\Rightarrow" to "⇒",
        "\\Leftrightarrow" to "⇔",
        "\\alpha" to "α",
        "\\beta" to "β",
        "\\gamma" to "γ",
        "\\delta" to "δ",
        "\\Delta" to "Δ",
        "\\epsilon" to "ε",
        "\\theta" to "θ",
        "\\lambda" to "λ",
        "\\mu" to "μ",
        "\\pi" to "π",
        "\\sigma" to "σ",
        "\\Sigma" to "Σ",
        "\\omega" to "ω",
        "\\Omega" to "Ω",
        "\\sin" to "sin",
        "\\cos" to "cos",
        "\\tan" to "tan",
        "\\log" to "log",
        "\\ln" to "ln",
        "\\partial" to "∂",
        "\\nabla" to "∇",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\notin" to "∉",
        "\\in" to "∈",
        "\\subseteq" to "⊆",
        "\\subset" to "⊂",
        "\\supseteq" to "⊇",
        "\\supset" to "⊃",
        "\\cup" to "∪",
        "\\cap" to "∩",
        "\\emptyset" to "∅",
        "\\setminus" to "∖",
        "\\mapsto" to "↦",
        "\\to" to "→",
        "\\dots" to "…",
        "\\cdots" to "⋯",
        "\\ldots" to "…",
        "\\langle" to "⟨",
        "\\rangle" to "⟩",
        "\\varepsilon" to "ε",
        "\\phi" to "φ",
        "\\Phi" to "Φ",
        "\\rho" to "ρ",
        "\\tau" to "τ",
        "\\psi" to "ψ",
        "\\chi" to "χ",
        "\\deg" to "°",
        "^0" to "⁰",
        "^1" to "¹",
        "^2" to "²",
        "^3" to "³",
        "^4" to "⁴",
        "^5" to "⁵",
        "^6" to "⁶",
        "^7" to "⁷",
        "^8" to "⁸",
        "^9" to "⁹",
        "^n" to "ⁿ",
        "^i" to "ⁱ",
        "_0" to "₀",
        "_1" to "₁",
        "_2" to "₂",
        "_3" to "₃",
        "_4" to "₄",
        "_5" to "₅",
        "_6" to "₆",
        "_7" to "₇",
        "_8" to "₈",
        "_9" to "₉",
        "_n" to "ₙ",
        "_i" to "ᵢ",
        "_k" to "ₖ"
    )

    private val REGEX_LATEX_FRAC = Regex("\\\\frac\\{([^{}]+)\\}\\{([^{}]+)\\}")
    private val REGEX_LATEX_SQRT = Regex("\\\\sqrt\\{([^{}]+)\\}")
    private val REGEX_SUP_BRACE = Regex("\\^\\{([0-9ni+-]+)\\}")
    private val REGEX_SUB_BRACE = Regex("_\\{([0-9nik+-]+)\\}")

    fun prettyFormatEquation(raw: String): String {
        var result = raw.trim()
        // Expand \frac{a}{b} (supports simple nested cases up to 2 passes)
        repeat(2) {
            result = REGEX_LATEX_FRAC.replace(result) { match ->
                val num = match.groupValues[1].trim()
                val den = match.groupValues[2].trim()
                val numOut = if (num.contains(' ') || num.contains('+') || num.contains('-')) "($num)" else num
                val denOut = if (den.contains(' ') || den.contains('+') || den.contains('-')) "($den)" else den
                "$numOut/$denOut"
            }
        }
        result = REGEX_LATEX_SQRT.replace(result) { match -> "√(${match.groupValues[1].trim()})" }
        result = REGEX_SUP_BRACE.replace(result) { match ->
            match.groupValues[1].map { ch ->
                when (ch) {
                    '0' -> '⁰'; '1' -> '¹'; '2' -> '²'; '3' -> '³'; '4' -> '⁴'
                    '5' -> '⁵'; '6' -> '⁶'; '7' -> '⁷'; '8' -> '⁸'; '9' -> '⁹'
                    'n' -> 'ⁿ'; 'i' -> 'ⁱ'; '+' -> '⁺'; '-' -> '⁻'
                    else -> ch
                }
            }.joinToString("")
        }
        result = REGEX_SUB_BRACE.replace(result) { match ->
            match.groupValues[1].map { ch ->
                when (ch) {
                    '0' -> '₀'; '1' -> '₁'; '2' -> '₂'; '3' -> '₃'; '4' -> '₄'
                    '5' -> '₅'; '6' -> '₆'; '7' -> '₇'; '8' -> '₈'; '9' -> '₉'
                    'n' -> 'ₙ'; 'i' -> 'ᵢ'; 'k' -> 'ₖ'; '+' -> '₊'; '-' -> '₋'
                    else -> ch
                }
            }.joinToString("")
        }
        EQUATION_REPLACEMENTS.forEach { (token, glyph) ->
            result = result.replace(token, glyph)
        }
        return result
    }

    private fun isLikelyInlineMath(formula: String): Boolean {
        if (formula.isBlank()) return false
        if (formula.first().isWhitespace() || formula.last().isWhitespace()) return false
        // Reject common currency spans such as "$5 and $2" or "$100 to $200"
        val startsWithNumber = formula.first().isDigit()
        val hasMathSignal = formula.any { it in "=+-*/^_\\<>()[]{}∑∫√αβγθλμπσωΔ" }
        if (startsWithNumber && !hasMathSignal && formula.contains(' ')) return false
        return true
    }

    private fun stripFencedCodeBlocks(markdown: String): String {
        val out = StringBuilder(markdown.length)
        var inFence = false
        markdown.lines().forEach { line ->
            if (line.trimStart().startsWith("```")) {
                inFence = !inFence
            } else if (!inFence) {
                out.appendLine(line)
            }
        }
        return out.toString()
    }

    private fun splitTableRow(rawLine: String): List<String> {
        val trimmed = rawLine.trim()
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        val start = if (trimmed.startsWith("|")) 1 else 0
        val end = if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) trimmed.length - 1 else trimmed.length
        i = start
        while (i < end) {
            val ch = trimmed[i]
            if (ch == '\\' && i + 1 < end && trimmed[i + 1] == '|') {
                current.append('|')
                i += 2
            } else if (ch == '|') {
                cells.add(current.toString().trim())
                current.setLength(0)
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        cells.add(current.toString().trim())
        return cells
    }

    private fun isTableSeparatorRow(line: String): Boolean {
        if (!line.contains('|') || !line.contains("---")) return false
        val cells = splitTableRow(line)
        return cells.isNotEmpty() && cells.all { REGEX_TABLE_SEPARATOR_CELL.matches(it) }
    }

    fun extractInlineTags(markdown: String): List<String> {
        if (markdown.isBlank()) return emptyList()
        val searchable = stripFencedCodeBlocks(markdown)
        return REGEX_SYNTAX_TAG.findAll(searchable)
            .map { it.value.lowercase(java.util.Locale.ROOT) }
            .distinct()
            .toList()
    }

    private val SCHEME_PREFIX_REGEX = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")

    /**
     * Validates external web URLs from user-authored markdown, allowing only HTTP/HTTPS
     * targets with a non-blank host and rejecting schemes such as javascript:, file:, or intent:.
     */
    fun sanitizeWebUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) return null

        val schemeMatch = SCHEME_PREFIX_REGEX.find(trimmed)
        val normalized = if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase(java.util.Locale.ROOT)
            if (scheme != "http" && scheme != "https") return null
            if (!trimmed.startsWith("$scheme://", ignoreCase = true)) return null
            scheme + trimmed.substring(scheme.length)
        } else {
            val cleanHostPath = trimmed.removePrefix("//")
            if (cleanHostPath.isBlank() || !cleanHostPath.contains('.')) return null
            "https://$cleanHostPath"
        }

        val parsed = runCatching { android.net.Uri.parse(normalized) }.getOrNull() ?: return null
        val parsedScheme = parsed.scheme?.lowercase(java.util.Locale.ROOT)
        val host = parsed.host?.trim()
        if ((parsedScheme != "http" && parsedScheme != "https") || host.isNullOrBlank()) {
            return null
        }
        return normalized
    }

    /**
     * Strips Markdown syntax for clean card previews and subtitles.
     */
    fun stripMarkdown(markdown: String): String {
        if (markdown.isBlank()) return ""
        return markdown
            .lines()
            .map { line ->
                var l = line.trim()
                // Strip headers 1..6
                if (l.startsWith("###### ")) l = l.removePrefix("###### ")
                else if (l.startsWith("##### ")) l = l.removePrefix("##### ")
                else if (l.startsWith("#### ")) l = l.removePrefix("#### ")
                else if (l.startsWith("### ")) l = l.removePrefix("### ")
                else if (l.startsWith("## ")) l = l.removePrefix("## ")
                else if (l.startsWith("# ")) l = l.removePrefix("# ")

                // Strip Obsidian Callouts e.g. > [!NOTE] Title
                if (l.startsWith("> [!")) {
                    l = l.replace(REGEX_CALLOUT_PREFIX, "")
                } else if (l.startsWith("> ")) {
                    l = l.removePrefix("> ")
                }

                // Strip checklists
                if (l.startsWith("- [ ] ")) l = l.removePrefix("- [ ] ")
                else if (l.startsWith("- [x] ") || l.startsWith("- [X] ")) l = l.removePrefix(l.take(6))

                // Strip bullet points
                if (l.startsWith("- ") || l.startsWith("* ") || l.startsWith("+ ") || l.startsWith("• ")) l = l.substring(2)

                // Strip numbered list
                l = l.replace(REGEX_NUMBERED_PREFIX, "")

                // Strip highlight ==text== -> text
                l = l.replace(REGEX_HIGHLIGHT, "$1")

                // Strip WikiLinks [[Note Name]] -> Note Name
                l = l.replace(REGEX_WIKILINK, "$1")

                // Strip math $formula$ -> formula
                l = l.replace(REGEX_INLINE_MATH, "$1")

                // Strip bold/italics
                l = l.replace(REGEX_BOLD_ITALIC, "$1")
                l = l.replace(REGEX_BOLD, "$1")
                l = l.replace(REGEX_ITALIC, "$1")
                l = l.replace(REGEX_STRIKE, "$1")
                l = l.replace(REGEX_CODE, "$1")

                // Strip inline images ![caption](path) -> caption
                l = l.replace(REGEX_IMAGE_INLINE) { match ->
                    match.groupValues[1].ifBlank { "Image" }
                }

                // Strip markdown links [text](url) -> text
                l = l.replace(REGEX_LINK, "$1")

                // Clean table delimiters
                if (l.startsWith("|") && l.endsWith("|")) {
                    l = l.split("|").filter { it.isNotBlank() && !it.contains("---") }.joinToString(" · ") { it.trim() }
                }

                l.trim()
            }
            .filter { it.isNotBlank() && it != "---" && it != "***" && !it.startsWith("|---") }
            .joinToString(" ")
    }

    /**
     * Counts completed and total checklist items in a Markdown document.
     * Returns Pair(completed, total) or null if no checklist items exist.
     */
    fun countChecklistProgress(markdown: String): Pair<Int, Int>? {
        val lines = markdown.lines()
        var total = 0
        var completed = 0
        var inFence = false
        lines.forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                return@forEach
            }
            if (inFence) return@forEach
            when {
                trimmed == "- [ ]" || trimmed.startsWith("- [ ] ") -> total++
                trimmed == "- [x]" || trimmed == "- [X]" ||
                    trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") -> {
                    total++
                    completed++
                }
            }
        }
        return if (total > 0) Pair(completed, total) else null
    }

    /**
     * Toggles a checklist item at the given line index between checked and unchecked.
     */
    fun toggleChecklistAt(markdown: String, targetLineIndex: Int): String {
        val lines = markdown.lines().toMutableList()
        if (targetLineIndex in lines.indices) {
            val line = lines[targetLineIndex]
            val indent = line.takeWhile { it.isWhitespace() }
            val trimmed = line.trim()
            val toggled = when {
                trimmed == "- [ ]" -> "$indent- [x]"
                trimmed == "- [x]" || trimmed == "- [X]" -> "$indent- [ ]"
                trimmed.startsWith("- [ ] ") -> indent + "- [x] " + trimmed.removePrefix("- [ ] ")
                trimmed.startsWith("- [x] ") -> indent + "- [ ] " + trimmed.removePrefix("- [x] ")
                trimmed.startsWith("- [X] ") -> indent + "- [ ] " + trimmed.removePrefix("- [X] ")
                else -> line
            }
            lines[targetLineIndex] = toggled
        }
        return lines.joinToString("\n")
    }

    data class TextEditResult(
        val text: String,
        val selectionStart: Int,
        val selectionEnd: Int
    )

    private fun selectedLineSpan(text: String, rawStart: Int, rawEnd: Int): Pair<Int, Int> {
        val len = text.length
        val start = rawStart.coerceIn(0, len)
        val end = rawEnd.coerceIn(start, len)
        val lineStart = if (start == 0) 0 else text.lastIndexOf('\n', start - 1).let { if (it == -1) 0 else it + 1 }
        val effectiveEnd = if (end > start && text.getOrNull(end - 1) == '\n') end - 1 else end
        val lineEnd = text.indexOf('\n', effectiveEnd).let { if (it == -1) len else it }
        return lineStart to lineEnd
    }

    /**
     * Obsidian-style Ctrl+L checkbox toggle across the active line or selection:
     * plain text -> `- [ ] text`, bullet -> `- [ ] text`,
     * `- [ ] text` -> `- [x] text`, `- [x]`/`- [X]` -> `- [ ] text`.
     */
    fun toggleTaskCheckboxInSelection(text: String, rawStart: Int, rawEnd: Int): TextEditResult {
        val (lineStart, lineEnd) = selectedLineSpan(text, rawStart, rawEnd)
        val slice = text.substring(lineStart, lineEnd)
        val lines = slice.split("\n")
        val updatedLines = lines.map { line ->
            val indent = line.takeWhile { it == ' ' || it == '\t' }
            val rest = line.substring(indent.length)
            when {
                rest == "- [ ]" || rest == "* [ ]" -> "$indent- [x]"
                rest == "- [x]" || rest == "- [X]" || rest == "* [x]" || rest == "* [X]" -> "$indent- [ ]"
                rest.startsWith("- [ ] ") -> "$indent- [x] ${rest.removePrefix("- [ ] ")}"
                rest.startsWith("* [ ] ") -> "$indent- [x] ${rest.removePrefix("* [ ] ")}"
                rest.startsWith("- [x] ") -> "$indent- [ ] ${rest.removePrefix("- [x] ")}"
                rest.startsWith("- [X] ") -> "$indent- [ ] ${rest.removePrefix("- [X] ")}"
                rest.startsWith("* [x] ") -> "$indent- [ ] ${rest.removePrefix("* [x] ")}"
                rest.startsWith("* [X] ") -> "$indent- [ ] ${rest.removePrefix("* [X] ")}"
                rest.startsWith("- ") -> "$indent- [ ] ${rest.removePrefix("- ")}"
                rest.startsWith("* ") -> "$indent- [ ] ${rest.removePrefix("* ")}"
                rest.startsWith("• ") -> "$indent- [ ] ${rest.removePrefix("• ")}"
                rest.isEmpty() -> "$indent- [ ] "
                else -> "$indent- [ ] $rest"
            }
        }
        val replacement = updatedLines.joinToString("\n")
        val newText = text.substring(0, lineStart) + replacement + text.substring(lineEnd)
        val isCollapsed = rawStart == rawEnd
        return if (isCollapsed) {
            val delta = replacement.length - slice.length
            val cursor = (rawStart.coerceIn(0, text.length) + delta).coerceIn(lineStart, lineStart + replacement.length)
            TextEditResult(newText, cursor, cursor)
        } else {
            TextEditResult(newText, lineStart, lineStart + replacement.length)
        }
    }

    /**
     * Indents the active line or every line in selection by [spaces] spaces.
     */
    fun indentLinesInSelection(text: String, rawStart: Int, rawEnd: Int, spaces: Int = 2): TextEditResult {
        val pad = " ".repeat(spaces.coerceAtLeast(1))
        val (lineStart, lineEnd) = selectedLineSpan(text, rawStart, rawEnd)
        val slice = text.substring(lineStart, lineEnd)
        val updatedLines = slice.split("\n").map { "$pad$it" }
        val replacement = updatedLines.joinToString("\n")
        val newText = text.substring(0, lineStart) + replacement + text.substring(lineEnd)
        val isCollapsed = rawStart == rawEnd
        return if (isCollapsed) {
            val cursor = (rawStart.coerceIn(0, text.length) + pad.length).coerceIn(0, newText.length)
            TextEditResult(newText, cursor, cursor)
        } else {
            TextEditResult(newText, lineStart, lineStart + replacement.length)
        }
    }

    /**
     * Outdents the active line or every line in selection by up to [spaces] leading spaces (or one tab).
     */
    fun outdentLinesInSelection(text: String, rawStart: Int, rawEnd: Int, spaces: Int = 2): TextEditResult {
        val maxSpaces = spaces.coerceAtLeast(1)
        val (lineStart, lineEnd) = selectedLineSpan(text, rawStart, rawEnd)
        val slice = text.substring(lineStart, lineEnd)
        val originalLines = slice.split("\n")
        var firstRemoved = 0
        val updatedLines = originalLines.mapIndexed { idx, line ->
            val removed = when {
                line.startsWith("\t") -> 1
                else -> line.take(maxSpaces).takeWhile { it == ' ' }.length
            }
            if (idx == 0) firstRemoved = removed
            line.substring(removed)
        }
        val replacement = updatedLines.joinToString("\n")
        if (replacement == slice) {
            val s = rawStart.coerceIn(0, text.length)
            val e = rawEnd.coerceIn(s, text.length)
            return TextEditResult(text, s, e)
        }
        val newText = text.substring(0, lineStart) + replacement + text.substring(lineEnd)
        val isCollapsed = rawStart == rawEnd
        return if (isCollapsed) {
            val cursor = (rawStart.coerceIn(0, text.length) - firstRemoved).coerceAtLeast(lineStart)
            TextEditResult(newText, cursor, cursor)
        } else {
            TextEditResult(newText, lineStart, lineStart + replacement.length)
        }
    }

    /**
     * Deletes the active line or every line touched by the selection (Obsidian Ctrl+D behavior).
     */
    fun deleteLinesInSelection(text: String, rawStart: Int, rawEnd: Int): TextEditResult {
        if (text.isEmpty()) return TextEditResult("", 0, 0)
        val (lineStart, lineEnd) = selectedLineSpan(text, rawStart, rawEnd)
        val deleteFrom: Int
        val deleteTo: Int
        if (lineEnd < text.length) {
            deleteFrom = lineStart
            deleteTo = lineEnd + 1
        } else if (lineStart > 0) {
            deleteFrom = lineStart - 1
            deleteTo = lineEnd
        } else {
            deleteFrom = 0
            deleteTo = text.length
        }
        val newText = text.removeRange(deleteFrom, deleteTo)
        val nextCursor = if (lineEnd < text.length) lineStart else deleteFrom
        val clamped = nextCursor.coerceIn(0, newText.length)
        return TextEditResult(newText, clamped, clamped)
    }

    /**
     * Parses markdown text into a structured list of blocks for rendering,
     * fully supporting Obsidian Callouts, Markdown Tables, Math Blocks, and H1..H6.
     */
    fun parseBlocks(markdown: String): List<MarkdownBlock> {
        val lines = markdown.lines()
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0
        val count = lines.size

        while (i < count) {
            val line = lines[i]
            val trimmed = line.trim()

            // 1. Empty Line
            if (trimmed.isEmpty()) {
                blocks.add(MarkdownBlock.EmptyLine)
                i++
                continue
            }

            // 2. Horizontal Divider
            if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
                blocks.add(MarkdownBlock.Divider)
                i++
                continue
            }

            // 3. Code Block (```lang ... ```)
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim().ifBlank { null }
                val codeLines = mutableListOf<String>()
                i++
                while (i < count && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < count && lines[i].trim().startsWith("```")) {
                    i++ // Consume closing ```
                }
                blocks.add(MarkdownBlock.CodeBlock(codeLines.joinToString("\n"), lang))
                continue
            }

            // 4. Math Block ($$ ... $$)
            if (trimmed.startsWith("$$")) {
                val mathLines = mutableListOf<String>()
                val firstContent = trimmed.removePrefix("$$").trim()
                if (firstContent.endsWith("$$") && firstContent.length > 2) {
                    blocks.add(MarkdownBlock.MathBlock(firstContent.removeSuffix("$$").trim()))
                    i++
                    continue
                }
                if (firstContent.isNotEmpty()) mathLines.add(firstContent)
                i++
                while (i < count && !lines[i].trim().endsWith("$$")) {
                    mathLines.add(lines[i])
                    i++
                }
                if (i < count) {
                    val lastContent = lines[i].trim().removeSuffix("$$").trim()
                    if (lastContent.isNotEmpty()) mathLines.add(lastContent)
                    i++
                }
                blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n")))
                continue
            }

            // 5. Obsidian Callout Block (> [!TYPE] Title, > [!TYPE]- Collapsed, > [!TYPE]+ Expanded)
            if (trimmed.startsWith("> [!")) {
                val headerLine = trimmed.removePrefix(">").trim()
                val match = REGEX_CALLOUT_HEADER.find(headerLine)
                if (match != null) {
                    val typeStr = match.groupValues[1]
                    val foldMarker = match.groupValues[2]
                    val customTitle = match.groupValues[3].trim()
                    val calloutType = CalloutType.fromString(typeStr)
                    val calloutTitle = customTitle.ifBlank { calloutType.defaultTitle }

                    val calloutContent = mutableListOf<String>()
                    i++
                    while (i < count && lines[i].trim().startsWith(">")) {
                        val cLine = lines[i].trim().removePrefix(">").trimStart()
                        calloutContent.add(cLine)
                        i++
                    }
                    blocks.add(
                        MarkdownBlock.Callout(
                            type = calloutType,
                            title = calloutTitle,
                            content = calloutContent.joinToString("\n").trim(),
                            isFoldable = foldMarker.isNotEmpty(),
                            defaultCollapsed = foldMarker == "-"
                        )
                    )
                    continue
                }
            }

            // 6. Generic BlockQuote (> Quote)
            if (trimmed.startsWith("> ") || trimmed == ">") {
                val quoteLines = mutableListOf<String>()
                while (i < count && (lines[i].trim().startsWith(">") || lines[i].trim().isEmpty() && i + 1 < count && lines[i + 1].trim().startsWith(">"))) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                blocks.add(MarkdownBlock.BlockQuote(quoteLines.filter { it.isNotBlank() }.joinToString(" ")))
                continue
            }

            // 7. Markdown Table (supports escaped \| pipes and optional outer pipes)
            if (trimmed.contains("|") && i + 1 < count) {
                val nextLine = lines[i + 1].trim()
                if (isTableSeparatorRow(nextLine)) {
                    val headerRow = splitTableRow(trimmed)
                    val alignRow = splitTableRow(nextLine)
                    val alignments = alignRow.map { alignStr ->
                        when {
                            alignStr.startsWith(":") && alignStr.endsWith(":") -> TableAlignment.CENTER
                            alignStr.endsWith(":") -> TableAlignment.RIGHT
                            else -> TableAlignment.LEFT
                        }
                    }

                    val dataRows = mutableListOf<List<String>>()
                    i += 2 // Skip header and delimiter
                    while (i < count) {
                        val rowTrimmed = lines[i].trim()
                        if (rowTrimmed.isEmpty() || !rowTrimmed.contains("|")) break
                        dataRows.add(splitTableRow(rowTrimmed))
                        i++
                    }
                    blocks.add(MarkdownBlock.Table(headerRow, alignments, dataRows))
                    continue
                }
            }

            // 8. Headers (H1 to H6)
            when {
                trimmed.startsWith("###### ") -> {
                    blocks.add(MarkdownBlock.Header(6, trimmed.removePrefix("###### ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("##### ") -> {
                    blocks.add(MarkdownBlock.Header(5, trimmed.removePrefix("##### ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("#### ") -> {
                    blocks.add(MarkdownBlock.Header(4, trimmed.removePrefix("#### ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("### ") -> {
                    blocks.add(MarkdownBlock.Header(3, trimmed.removePrefix("### ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("## ") -> {
                    blocks.add(MarkdownBlock.Header(2, trimmed.removePrefix("## ").trim()))
                    i++
                    continue
                }
                trimmed.startsWith("# ") -> {
                    blocks.add(MarkdownBlock.Header(1, trimmed.removePrefix("# ").trim()))
                    i++
                    continue
                }
            }

            // 9. Checklist item (handles both "- [ ] task" and bare "- [ ]")
            if (trimmed == "- [ ]" || trimmed.startsWith("- [ ] ")) {
                blocks.add(MarkdownBlock.ChecklistItem(isChecked = false, text = trimmed.removePrefix("- [ ]").trim(), lineIndex = i))
                i++
                continue
            }
            if (trimmed == "- [x]" || trimmed == "- [X]" || trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ")) {
                val prefix = if (trimmed.startsWith("- [x]")) "- [x]" else "- [X]"
                blocks.add(MarkdownBlock.ChecklistItem(isChecked = true, text = trimmed.removePrefix(prefix).trim(), lineIndex = i))
                i++
                continue
            }

            // 10. Bullet item
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") || trimmed.startsWith("• ")) {
                val text = when {
                    trimmed.startsWith("- ") -> trimmed.removePrefix("- ")
                    trimmed.startsWith("* ") -> trimmed.removePrefix("* ")
                    trimmed.startsWith("+ ") -> trimmed.removePrefix("+ ")
                    else -> trimmed.removePrefix("• ")
                }.trim()
                val indent = line.takeWhile { it == ' ' || it == '\t' }.length / 2
                blocks.add(MarkdownBlock.BulletItem(text, indent))
                i++
                continue
            }

            // 11. Numbered item
            val numMatch = REGEX_NUMBERED_PARTS.find(trimmed)
            if (numMatch != null) {
                val indent = line.takeWhile { it == ' ' || it == '\t' }.length / 2
                blocks.add(MarkdownBlock.NumberedItem(numMatch.groupValues[1], numMatch.groupValues[2], indent))
                i++
                continue
            }

            // 11.5 Standalone Inline Image ![alt](attachments/...)
            val imgMatch = REGEX_IMAGE.find(trimmed)
            if (imgMatch != null) {
                blocks.add(
                    MarkdownBlock.Image(
                        alt = imgMatch.groupValues[1].trim(),
                        path = imgMatch.groupValues[2].trim()
                    )
                )
                i++
                continue
            }

            // 12. Standard Paragraph
            blocks.add(MarkdownBlock.Paragraph(line))
            i++
        }

        return blocks
    }

    /**
     * Renders inline markdown elements:
     * - **bold**, *italic*, ***bold italic***
     * - ==highlight== (Obsidian syntax)
     * - [[WikiLink]] (Obsidian cross-note link)
     * - $math formula$
     * - ~~strikethrough~~
     * - `inline code`
     * - [link title](url)
     */
    fun renderInlineMarkdown(
        text: String,
        isDark: Boolean,
        primaryColor: Color = Color(0xFF2563EB),
        onSurfaceColor: Color = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A),
        codeBgColor: Color = if (isDark) Color(0xFF20242D) else Color(0xFFF1F5F9),
        onWikiLinkClick: ((String) -> Unit)? = null,
        onUrlClick: ((String) -> Unit)? = null,
        onWikiLinkExists: ((String) -> Boolean)? = null,
        depth: Int = 0
    ): AnnotatedString {
        if (depth > 4) return AnnotatedString(text)
        return buildAnnotatedString {
            var i = 0
            val len = text.length

            val highlightBg = if (isDark) Color(0xFF713F12) else Color(0xFFFEF08A)
            val highlightText = if (isDark) Color(0xFFFEF08A) else Color(0xFF713F12)
            val linkStyle = SpanStyle(
                color = primaryColor,
                fontWeight = FontWeight.SemiBold,
                textDecoration = TextDecoration.Underline
            )

            while (i < len) {
                // 1. Obsidian Highlight: ==text==
                if (text.startsWith("==", i)) {
                    val end = text.indexOf("==", i + 2)
                    if (end != -1) {
                        pushStyle(
                            SpanStyle(
                                background = highlightBg,
                                color = highlightText,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        append(
                            renderInlineMarkdown(
                                text = text.substring(i + 2, end),
                                isDark = isDark,
                                primaryColor = primaryColor,
                                onSurfaceColor = highlightText,
                                codeBgColor = codeBgColor,
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = onUrlClick,
                                onWikiLinkExists = onWikiLinkExists,
                                depth = depth + 1
                            )
                        )
                        pop()
                        i = end + 2
                        continue
                    }
                }

                // 2. Obsidian WikiLink: [[Note Title]]
                if (text.startsWith("[[", i)) {
                    val end = text.indexOf("]]", i + 2)
                    if (end != -1) {
                        val linkText = text.substring(i + 2, end)
                        val exists = onWikiLinkExists?.invoke(linkText) ?: true
                        val wikiStyle = if (exists) {
                            linkStyle.copy(fontWeight = FontWeight.Bold)
                        } else {
                            SpanStyle(
                                color = primaryColor.copy(alpha = 0.55f),
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.None
                            )
                        }
                        if (onWikiLinkClick != null) {
                            withLink(
                                LinkAnnotation.Clickable(
                                    tag = "wikilink:$linkText",
                                    styles = TextLinkStyles(style = wikiStyle),
                                    linkInteractionListener = { onWikiLinkClick(linkText) }
                                )
                            ) {
                                append(linkText)
                            }
                        } else {
                            pushStyle(wikiStyle)
                            append(linkText)
                            pop()
                        }
                        i = end + 2
                        continue
                    }
                }

                // 3. Inline Math Formula: $formula$ (skips currency like "$5 and $2")
                if (text[i] == '$' && i + 1 < len && text[i + 1] != '$' && !text[i + 1].isWhitespace()) {
                    val end = text.indexOf('$', i + 1)
                    if (end != -1) {
                        val formula = text.substring(i + 1, end)
                        if (isLikelyInlineMath(formula)) {
                            pushStyle(
                                SpanStyle(
                                    fontStyle = FontStyle.Italic,
                                    fontFamily = FontFamily.Serif,
                                    color = if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8),
                                    background = if (isDark) Color(0xFF20242D) else Color(0xFFEFF6FF),
                                    fontWeight = FontWeight.Medium
                                )
                            )
                            append(prettyFormatEquation(formula))
                            pop()
                            i = end + 1
                            continue
                        }
                    }
                }

                // 4. Inline Code: `code`
                if (text[i] == '`') {
                    val nextBacktick = text.indexOf('`', i + 1)
                    if (nextBacktick != -1) {
                        val code = text.substring(i + 1, nextBacktick)
                        pushStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = codeBgColor,
                                color = if (isDark) Color(0xFF38BDF8) else Color(0xFF0369A1),
                                fontSize = 13.sp
                            )
                        )
                        append(code)
                        pop()
                        i = nextBacktick + 1
                        continue
                    }
                }

                // 5. Bold & Italic: ***text***
                if (text.startsWith("***", i)) {
                    val end = text.indexOf("***", i + 3)
                    if (end != -1) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                        append(
                            renderInlineMarkdown(
                                text = text.substring(i + 3, end),
                                isDark = isDark,
                                primaryColor = primaryColor,
                                onSurfaceColor = onSurfaceColor,
                                codeBgColor = codeBgColor,
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = onUrlClick,
                                onWikiLinkExists = onWikiLinkExists,
                                depth = depth + 1
                            )
                        )
                        pop()
                        i = end + 3
                        continue
                    }
                }

                // 6. Bold: **text**
                if (text.startsWith("**", i)) {
                    val end = text.indexOf("**", i + 2)
                    if (end != -1) {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = onSurfaceColor))
                        append(
                            renderInlineMarkdown(
                                text = text.substring(i + 2, end),
                                isDark = isDark,
                                primaryColor = primaryColor,
                                onSurfaceColor = onSurfaceColor,
                                codeBgColor = codeBgColor,
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = onUrlClick,
                                onWikiLinkExists = onWikiLinkExists,
                                depth = depth + 1
                            )
                        )
                        pop()
                        i = end + 2
                        continue
                    }
                }

                // 7. Strikethrough: ~~text~~
                if (text.startsWith("~~", i)) {
                    val end = text.indexOf("~~", i + 2)
                    if (end != -1) {
                        pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                        append(
                            renderInlineMarkdown(
                                text = text.substring(i + 2, end),
                                isDark = isDark,
                                primaryColor = primaryColor,
                                onSurfaceColor = onSurfaceColor,
                                codeBgColor = codeBgColor,
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = onUrlClick,
                                onWikiLinkExists = onWikiLinkExists,
                                depth = depth + 1
                            )
                        )
                        pop()
                        i = end + 2
                        continue
                    }
                }

                // 8. Italic: *text*
                if (text[i] == '*' && (i + 1 < len && text[i + 1] != '*')) {
                    val end = text.indexOf('*', i + 1)
                    if (end != -1) {
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        append(
                            renderInlineMarkdown(
                                text = text.substring(i + 1, end),
                                isDark = isDark,
                                primaryColor = primaryColor,
                                onSurfaceColor = onSurfaceColor,
                                codeBgColor = codeBgColor,
                                onWikiLinkClick = onWikiLinkClick,
                                onUrlClick = onUrlClick,
                                onWikiLinkExists = onWikiLinkExists,
                                depth = depth + 1
                            )
                        )
                        pop()
                        i = end + 1
                        continue
                    }
                }

                // 9. Markdown Link: [title](url)
                if (text[i] == '[') {
                    val closeBracket = text.indexOf(']', i + 1)
                    if (closeBracket != -1 && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                        val closeParen = text.indexOf(')', closeBracket + 2)
                        if (closeParen != -1) {
                            val linkTitle = text.substring(i + 1, closeBracket)
                            val linkUrl = text.substring(closeBracket + 2, closeParen).trim()
                            val safeUrl = sanitizeWebUrl(linkUrl)
                            if (safeUrl != null) {
                                withLink(
                                    LinkAnnotation.Url(
                                        url = safeUrl,
                                        styles = TextLinkStyles(style = linkStyle),
                                        linkInteractionListener = onUrlClick?.let { cb ->
                                            { cb(safeUrl) }
                                        }
                                    )
                                ) {
                                    append(linkTitle)
                                }
                            } else {
                                append(linkTitle)
                            }
                            i = closeParen + 1
                            continue
                        }
                    }
                }

                append(text[i])
                i++
            }
        }
    }

    /**
     * Highlights Markdown syntax in real time inside the editor (Obsidian Live Preview effect).
     * Maintains a strict 1-to-1 character offset mapping so cursor positioning never drifts.
     */
    fun highlightMarkdownSyntax(
        rawText: String,
        isDark: Boolean,
        primaryColor: Color
    ): AnnotatedString {
        return buildAnnotatedString {
            append(rawText)

            var currentOffset = 0
            var inFence = false

            val headingColor = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
            val calloutColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
            val tagColor = if (isDark) Color(0xFF34D399) else Color(0xFF059669)
            val dimSyntaxColor = if (isDark) Color(0xFF64748B) else Color(0xFF94A3B8)
            val codeColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF0369A1)
            val codeBg = if (isDark) Color(0xFF20242D) else Color(0xFFF1F5F9)
            val highlightBg = if (isDark) Color(0xFF713F12) else Color(0xFFFEF08A)

            while (currentOffset <= rawText.length) {
                val nextNewline = rawText.indexOf('\n', currentOffset)
                val lineRawEnd = if (nextNewline == -1) rawText.length else nextNewline
                val lineEnd = if (lineRawEnd > currentOffset && rawText[lineRawEnd - 1] == '\r') {
                    lineRawEnd - 1
                } else {
                    lineRawEnd
                }
                val line = rawText.substring(currentOffset, lineEnd)
                val lineLen = line.length
                val trimmed = line.trimStart()
                val lineStart = currentOffset + (lineLen - trimmed.length)

                // Fenced code blocks: style monospace & skip Markdown syntax highlighting inside
                if (trimmed.startsWith("```")) {
                    addStyle(
                        SpanStyle(fontFamily = FontFamily.Monospace, color = dimSyntaxColor),
                        lineStart,
                        lineEnd
                    )
                    inFence = !inFence
                } else if (inFence) {
                    if (lineEnd > currentOffset) {
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                color = codeColor,
                                background = codeBg
                            ),
                            currentOffset,
                            lineEnd
                        )
                    }
                } else {
                    // 1. Headings (# ... ######)
                    if (trimmed.startsWith("#")) {
                        val hashCount = trimmed.takeWhile { it == '#' }.length
                        if (hashCount in 1..6 && trimmed.length > hashCount && trimmed[hashCount] == ' ') {
                            val fontSize = when (hashCount) {
                                1 -> 18.sp
                                2 -> 16.sp
                                else -> 15.sp
                            }
                            addStyle(
                                SpanStyle(
                                    color = headingColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = fontSize
                                ),
                                lineStart,
                                lineEnd
                            )
                            addStyle(
                                SpanStyle(color = dimSyntaxColor, fontWeight = FontWeight.Normal),
                                lineStart,
                                lineStart + hashCount + 1
                            )
                        }
                    } else if (trimmed.startsWith("> [!")) {
                        addStyle(
                            SpanStyle(color = calloutColor, fontWeight = FontWeight.Bold),
                            lineStart,
                            lineEnd
                        )
                    } else if (trimmed.startsWith("> ")) {
                        addStyle(
                            SpanStyle(fontStyle = FontStyle.Italic, color = dimSyntaxColor),
                            lineStart,
                            lineEnd
                        )
                    } else if (
                        trimmed == "- [ ]" || trimmed == "- [x]" || trimmed == "- [X]" ||
                        trimmed.startsWith("- [ ] ") || trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ")
                    ) {
                        val isChecked = !trimmed.startsWith("- [ ]")
                        val checkColor = if (isChecked) (if (isDark) Color(0xFF4ADE80) else Color(0xFF16A34A)) else primaryColor
                        val prefixLen = if (trimmed.length >= 6) 6 else trimmed.length
                        addStyle(
                            SpanStyle(color = checkColor, fontWeight = FontWeight.Bold),
                            lineStart,
                            lineStart + prefixLen
                        )
                        if (isChecked && lineEnd > lineStart + prefixLen) {
                            addStyle(
                                SpanStyle(textDecoration = TextDecoration.LineThrough, color = dimSyntaxColor),
                                lineStart + prefixLen,
                                lineEnd
                            )
                        }
                    } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ")) {
                        addStyle(
                            SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold),
                            lineStart,
                            lineStart + 2
                        )
                    }

                    // Line-scoped inline syntax highlighters (skipping fenced code lines automatically)
                    REGEX_SYNTAX_HIGHLIGHT.findAll(line).forEach { match ->
                        addStyle(
                            SpanStyle(background = highlightBg, fontWeight = FontWeight.SemiBold),
                            currentOffset + match.range.first,
                            currentOffset + match.range.last + 1
                        )
                    }
                    REGEX_SYNTAX_BOLD.findAll(line).forEach { match ->
                        addStyle(
                            SpanStyle(fontWeight = FontWeight.Bold),
                            currentOffset + match.range.first,
                            currentOffset + match.range.last + 1
                        )
                    }
                    REGEX_SYNTAX_ITALIC.findAll(line).forEach { match ->
                        addStyle(
                            SpanStyle(fontStyle = FontStyle.Italic),
                            currentOffset + match.range.first,
                            currentOffset + match.range.last + 1
                        )
                    }
                    REGEX_SYNTAX_STRIKE.findAll(line).forEach { match ->
                        addStyle(
                            SpanStyle(textDecoration = TextDecoration.LineThrough, color = dimSyntaxColor),
                            currentOffset + match.range.first,
                            currentOffset + match.range.last + 1
                        )
                    }
                    REGEX_SYNTAX_CODE.findAll(line).forEach { match ->
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                color = codeColor,
                                background = codeBg
                            ),
                            currentOffset + match.range.first,
                            currentOffset + match.range.last + 1
                        )
                    }
                    REGEX_SYNTAX_WIKILINK.findAll(line).forEach { match ->
                        addStyle(
                            SpanStyle(
                                color = primaryColor,
                                fontWeight = FontWeight.Bold,
                                textDecoration = TextDecoration.Underline
                            ),
                            currentOffset + match.range.first,
                            currentOffset + match.range.last + 1
                        )
                    }
                    REGEX_SYNTAX_MATH.findAll(line).forEach { match ->
                        if (isLikelyInlineMath(match.groupValues[1])) {
                            addStyle(
                                SpanStyle(
                                    fontStyle = FontStyle.Italic,
                                    fontFamily = FontFamily.Serif,
                                    color = if (isDark) Color(0xFF93C5FD) else Color(0xFF1D4ED8)
                                ),
                                currentOffset + match.range.first,
                                currentOffset + match.range.last + 1
                            )
                        }
                    }
                    REGEX_SYNTAX_TAG.findAll(line).forEach { match ->
                        addStyle(
                            SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold),
                            currentOffset + match.range.first,
                            currentOffset + match.range.last + 1
                        )
                    }
                }

                if (nextNewline == -1) break
                currentOffset = nextNewline + 1
            }
        }
    }

    private val REGEX_WIKILINK_RENAME = Regex("\\[\\[([^\\]|]+)(\\|[^\\]]+)?\\]\\]")

    /**
     * Rewrites `[[oldTitle]]` and `[[oldTitle|alias]]` references (case-insensitive)
     * to `[[newTitle]]` / `[[newTitle|alias]]`, skipping fenced code blocks.
     */
    fun replaceWikiLinkTarget(
        markdown: String,
        oldTitle: String,
        newTitle: String
    ): String {
        val cleanOld = oldTitle.trim()
        val cleanNew = newTitle.trim()
        if (markdown.isEmpty() || cleanOld.isBlank() || cleanNew.isBlank() || cleanOld.equals(cleanNew, ignoreCase = true)) {
            return markdown
        }
        var inCodeFence = false
        var changed = false
        val lines = markdown.split("\n")
        val rewritten = lines.map { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCodeFence = !inCodeFence
                return@map line
            }
            if (inCodeFence || !line.contains("[[")) return@map line
            REGEX_WIKILINK_RENAME.replace(line) { match ->
                val target = match.groupValues[1].trim()
                if (target.equals(cleanOld, ignoreCase = true)) {
                    changed = true
                    val alias = match.groupValues[2]
                    "[[$cleanNew$alias]]"
                } else {
                    match.value
                }
            }
        }
        return if (changed) rewritten.joinToString("\n") else markdown
    }

    data class NoteReadingStats(
        val wordCount: Int,
        val charCount: Int,
        val readingMinutes: Int,
        val headingCount: Int,
        val checklistCompleted: Int,
        val checklistTotal: Int,
        val codeBlockCount: Int,
        val equationCount: Int
    ) {
        val readingTimeLabel: String
            get() = when {
                wordCount == 0 -> "Empty"
                readingMinutes <= 1 -> "< 1 min read"
                else -> "$readingMinutes min read"
            }
    }

    private val REGEX_WORDS = Regex("\\S+")

    fun computeNoteReadingStats(markdown: String): NoteReadingStats {
        if (markdown.isBlank()) {
            return NoteReadingStats(0, 0, 0, 0, 0, 0, 0, 0)
        }
        val plainText = stripMarkdown(markdown)
        val wordCount = REGEX_WORDS.findAll(plainText).count()
        val readingMinutes = if (wordCount == 0) 0 else kotlin.math.ceil(wordCount / 200.0).toInt().coerceAtLeast(1)
        val blocks = parseBlocks(markdown)
        val headingCount = blocks.count { it is MarkdownBlock.Header }
        val checklistProgress = countChecklistProgress(markdown)
        val codeBlockCount = blocks.count { it is MarkdownBlock.CodeBlock }
        val equationCount = blocks.count { it is MarkdownBlock.MathBlock }
        return NoteReadingStats(
            wordCount = wordCount,
            charCount = markdown.length,
            readingMinutes = readingMinutes,
            headingCount = headingCount,
            checklistCompleted = checklistProgress?.first ?: 0,
            checklistTotal = checklistProgress?.second ?: 0,
            codeBlockCount = codeBlockCount,
            equationCount = equationCount
        )
    }

    /**
     * Wraps the first unlinked, case-insensitive whole-phrase occurrence of [targetTitle]
     * in [markdown] with `[[targetTitle]]`, skipping fenced code blocks and existing `[[...]]`.
     * Returns null when no eligible unlinked occurrence exists.
     */
    fun linkFirstUnlinkedMention(markdown: String, targetTitle: String): String? {
        val cleanTarget = targetTitle.trim()
        if (markdown.isBlank() || cleanTarget.length < 3) return null
        val pattern = Regex("(?<![\\w\\[])(${Regex.escape(cleanTarget)})(?![\\w\\]])", RegexOption.IGNORE_CASE)
        var inCodeFence = false
        var replaced = false
        val lines = markdown.split("\n")
        val updated = lines.map { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCodeFence = !inCodeFence
                return@map line
            }
            if (inCodeFence || replaced) return@map line
            // Find existing [[...]] and `...` spans on this line so we never link inside them
            val protectedRanges = buildList {
                REGEX_SYNTAX_WIKILINK.findAll(line).forEach { add(it.range) }
                REGEX_SYNTAX_CODE.findAll(line).forEach { add(it.range) }
            }
            val match = pattern.findAll(line).firstOrNull { candidate ->
                protectedRanges.none { r -> candidate.range.first <= r.last && candidate.range.last >= r.first }
            } ?: return@map line
            replaced = true
            val matchedText = match.value
            val replacement = if (matchedText.equals(cleanTarget, ignoreCase = false)) {
                "[[$cleanTarget]]"
            } else {
                "[[$cleanTarget|$matchedText]]"
            }
            line.replaceRange(match.range, replacement)
        }
        return if (replaced) updated.joinToString("\n") else null
    }

    fun containsUnlinkedMention(markdown: String, targetTitle: String): Boolean {
        val cleanTarget = targetTitle.trim()
        if (markdown.isBlank() || cleanTarget.length < 3) return false
        return linkFirstUnlinkedMention(markdown, cleanTarget) != null
    }
}

/**
 * VisualTransformation that provides live syntax styling for the Markdown editor
 * without altering cursor offsets or raw characters.
 */
class MarkdownLiveVisualTransformation(
    private val isDark: Boolean,
    private val primaryColor: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = MarkdownUtils.highlightMarkdownSyntax(text.text, isDark, primaryColor)
        return TransformedText(styled, OffsetMapping.Identity)
    }
}
