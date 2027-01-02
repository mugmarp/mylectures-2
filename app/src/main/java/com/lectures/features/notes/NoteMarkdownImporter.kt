package com.lectures.features.notes

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale

internal data class ParsedMarkdownImport(
    val title: String,
    val content: String,
    val courseCode: String? = null,
    val tag: String? = null,
    val isPinned: Boolean = false
)

internal data class MarkdownImportResult(
    val imported: List<ParsedMarkdownImport>,
    val skippedCount: Int,
    val failureReason: String? = null
)

/**
 * Pure parser and zero-permission SAF loader for importing `.md`, `.markdown`, or `.txt`
 * notes (including Obsidian-exported notes with YAML frontmatter).
 */
internal object NoteMarkdownImporter {
    const val MAX_IMPORT_FILE_BYTES = 2 * 1024 * 1024 // 2 MB per note
    const val MAX_IMPORT_BATCH = 50
    private val ALLOWED_EXTENSIONS = setOf("md", "markdown", "mdown", "mkd", "txt")
    private val FRONTMATTER_REGEX = Regex("""\A---\r?\n([\s\S]*?)\r?\n---(?:\r?\n|$)""")
    private val H1_REGEX = Regex("""^\s*#\s+(.+?)\s*$""")

    fun isSupportedFileName(displayName: String?): Boolean {
        val clean = displayName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (clean.isEmpty()) return false
        val ext = clean.substringAfterLast('.', missingDelimiterValue = "")
        return ext in ALLOWED_EXTENSIONS
    }

    fun parseMarkdown(
        rawText: String,
        fallbackFileName: String? = null
    ): ParsedMarkdownImport {
        val normalized = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

        var frontmatterTitle: String? = null
        var courseCode: String? = null
        var tag: String? = null
        var isPinned = false

        val bodyWithoutFrontmatter = FRONTMATTER_REGEX.find(normalized)?.let { match ->
            val yamlBlock = match.groupValues[1]
            parseFrontmatterFields(yamlBlock).let { fields ->
                frontmatterTitle = fields["title"]?.takeIf { it.isNotBlank() }
                courseCode = (fields["course"] ?: fields["course_code"] ?: fields["coursecode"])
                    ?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                tag = (fields["tag"] ?: fields["category"])?.takeIf { it.isNotBlank() }
                isPinned = fields["pinned"]?.lowercase(Locale.ROOT) in setOf("true", "yes", "1")
            }
            normalized.substring(match.range.last + 1)
        } ?: normalized

        val trimmedBody = bodyWithoutFrontmatter.trimStart('\n').trimEnd()
        val fileBaseTitle = fallbackFileName
            ?.trim()
            ?.substringBeforeLast('.', missingDelimiterValue = fallbackFileName.trim())
            ?.replace('_', ' ')
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val firstHeadingTitle = trimmedBody
            .lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.let { H1_REGEX.matchEntire(it)?.groupValues?.getOrNull(1)?.trim() }
            ?.takeIf { it.isNotBlank() }

        val resolvedTitle = (frontmatterTitle ?: fileBaseTitle ?: firstHeadingTitle ?: "Imported Note")
            .take(120)

        return ParsedMarkdownImport(
            title = resolvedTitle,
            content = trimmedBody,
            courseCode = courseCode,
            tag = tag,
            isPinned = isPinned
        )
    }

    private fun parseFrontmatterFields(yamlBlock: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        yamlBlock.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val colonIdx = trimmed.indexOf(':')
            if (colonIdx <= 0) return@forEach
            val key = trimmed.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
            val rawVal = trimmed.substring(colonIdx + 1).trim()
            val unquoted = when {
                rawVal.length >= 2 && rawVal.startsWith("\"") && rawVal.endsWith("\"") ->
                    rawVal.substring(1, rawVal.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
                rawVal.length >= 2 && rawVal.startsWith("'") && rawVal.endsWith("'") ->
                    rawVal.substring(1, rawVal.length - 1)
                else -> rawVal
            }.trim()
            if (unquoted.isNotEmpty() && !unquoted.startsWith("[")) {
                result[key] = unquoted
            }
        }
        return result
    }

    suspend fun loadFromUris(
        context: Context,
        uris: List<Uri>
    ): MarkdownImportResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext MarkdownImportResult(emptyList(), 0)
        val imported = mutableListOf<ParsedMarkdownImport>()
        var skipped = 0
        var lastReason: String? = null

        uris.take(MAX_IMPORT_BATCH).forEach { uri ->
            val displayName = queryDisplayName(context, uri)
            val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                ?.lowercase(Locale.ROOT).orEmpty()
            val looksLikeText = isSupportedFileName(displayName) ||
                mimeType.startsWith("text/") ||
                mimeType == "application/octet-stream" && displayName.isNullOrBlank()
            if (!looksLikeText) {
                skipped++
                lastReason = "Unsupported file type (choose .md, .markdown, or .txt)"
                return@forEach
            }

            val bytes = readBoundedBytes(context, uri, MAX_IMPORT_FILE_BYTES)
            if (bytes == null) {
                skipped++
                lastReason = "Could not read file or file exceeds 2 MB"
                return@forEach
            }
            if (bytes.contains(0.toByte())) {
                skipped++
                lastReason = "Binary file skipped (choose plain Markdown text)"
                return@forEach
            }
            val text = bytes.toString(Charsets.UTF_8)
            val parsed = parseMarkdown(text, displayName)
            imported.add(parsed)
        }
        if (uris.size > MAX_IMPORT_BATCH) {
            skipped += uris.size - MAX_IMPORT_BATCH
            lastReason = "Imported first $MAX_IMPORT_BATCH files"
        }
        MarkdownImportResult(
            imported = imported,
            skippedCount = skipped,
            failureReason = lastReason
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) return@runCatching null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }
}
