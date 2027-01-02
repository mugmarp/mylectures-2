package com.lectures.features.notes

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.lectures.core.storage.AttachmentStore
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.NoteAttachment
import com.lectures.features.timetable.domain.NoteFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class VaultExportSummary(
    val zipFile: File,
    val noteCount: Int,
    val attachmentCount: Int
)

/**
 * Exports all active lecture notes into a portable, Obsidian-compatible `.zip` vault
 * with YAML frontmatter, mirrored folder hierarchy, an `INDEX.md` overview, and any
 * locally available attachments.
 */
internal object NoteVaultExporter {

    private const val EXPORT_CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    private fun sanitizeSegment(raw: String, fallback: String): String {
        val cleaned = raw
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '_', '.')
            .take(52)
        return cleaned.ifBlank { fallback }
    }

    private fun escapeYaml(raw: String): String =
        "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""

    private fun formatIsoDate(epochMs: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return sdf.format(Date(epochMs))
    }

    internal fun rewriteAttachmentLinksForVault(
        content: String,
        rewrites: Map<String, String>
    ): String {
        if (rewrites.isEmpty()) return content
        var updated = content
        rewrites.forEach { (origName, finalZipPath) ->
            val finalFileName = finalZipPath.removePrefix("attachments/")
            // Rewrite Obsidian embeds: ![[name.png]] or ![[name.png|caption]]
            val embedRegex = Regex("""!\[\[""" + Regex.escape(origName) + """((?:\|[^\]]*)?)\]\]""")
            updated = embedRegex.replace(updated) { m -> "![[$finalFileName${m.groupValues[1]}]]" }
            // Rewrite standard Markdown links/images: (attachments/name.png) or (name.png)
            val mdLinkRegex = Regex("""\]\((?:attachments/)?""" + Regex.escape(origName) + """\)""")
            updated = mdLinkRegex.replace(updated) { "]($finalZipPath)" }
        }
        return updated
    }

    fun writeVaultZip(
        outFile: File,
        notes: List<LectureNote>,
        folders: List<NoteFolder>,
        attachmentsByNoteKey: Map<String, List<NoteAttachment>> = emptyMap(),
        resolveAttachmentFile: (String) -> File? = { null }
    ): VaultExportSummary {
        outFile.parentFile?.mkdirs()
        val activeNotes = notes.filter { !it.isDeleted }
        val activeFoldersById = NoteFolderTreeHelper.buildFoldersById(folders)
        val usedPaths = mutableSetOf<String>()
        val copiedAttachmentPaths = mutableSetOf<String>()
        var attachmentCount = 0

        val courseCounts = sortedMapOf<String, Int>()
        val indexRows = mutableListOf<String>()
        var totalLinks = 0
        var totalOpenTasks = 0

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
            activeNotes.sortedWith(compareBy<LectureNote> { it.naturalKey }.thenBy { it.title ?: "" })
                .forEach { note ->
                    val courseCode = note.naturalKey.split("|").firstOrNull()?.trim().orEmpty().ifBlank { "General" }
                    courseCounts[courseCode] = (courseCounts[courseCode] ?: 0) + 1
                    val title = note.title?.trim().orEmpty().ifBlank { "Untitled Note" }
                    val segments = NoteFolderTreeHelper.folderPathSegments(note.folderId, activeFoldersById)
                    val dirPath = if (segments.isNotEmpty()) {
                        segments.joinToString("/") { sanitizeSegment(it.name, "Folder") }
                    } else {
                        sanitizeSegment(courseCode, "General")
                    }
                    val baseFileName = sanitizeSegment(title, "note")
                    var candidatePath = "$dirPath/$baseFileName.md"
                    var suffix = 2
                    while (!usedPaths.add(candidatePath.lowercase(Locale.ROOT))) {
                        candidatePath = "$dirPath/${baseFileName}_$suffix.md"
                        suffix++
                    }

                    val folderPathLabel = if (segments.isNotEmpty()) {
                        segments.joinToString(" / ") { it.name }
                    } else {
                        ""
                    }

                    totalLinks += NotesGraphEngine.extractWikiLinksOutsideCode(note.content).size
                    val checklist = MarkdownUtils.countChecklistProgress(note.content)
                    if (checklist != null) {
                        totalOpenTasks += (checklist.second - checklist.first).coerceAtLeast(0)
                    }

                    // Bundle available attachments once inside attachments/ and track any collision renames
                    val candidatePaths = buildList {
                        if (!note.attachmentPath.isNullOrBlank()) add(note.attachmentPath)
                        attachmentsByNoteKey[note.naturalKey].orEmpty().forEach { add(it.relativePath) }
                    }.distinct()

                    val attachmentNameRewrites = mutableMapOf<String, String>()
                    candidatePaths.forEach { relPath ->
                        val file = resolveAttachmentFile(relPath) ?: return@forEach
                        if (!file.exists() || !file.isFile) return@forEach
                        val safeName = sanitizeSegment(file.name, "attachment.bin")
                        if (relPath in copiedAttachmentPaths) return@forEach
                        var zipAttPath = "attachments/$safeName"
                        var attSuffix = 2
                        while (!usedPaths.add(zipAttPath.lowercase(Locale.ROOT))) {
                            val ext = safeName.substringAfterLast('.', "")
                            val stem = safeName.substringBeforeLast('.')
                            zipAttPath = if (ext.isNotEmpty() && ext != safeName) {
                                "attachments/${stem}_$attSuffix.$ext"
                            } else {
                                "attachments/${safeName}_$attSuffix"
                            }
                            attSuffix++
                        }
                        val finalZipName = zipAttPath.removePrefix("attachments/")
                        if (finalZipName != file.name) {
                            attachmentNameRewrites[file.name] = zipAttPath
                        }
                        if (finalZipName != safeName) {
                            attachmentNameRewrites[safeName] = zipAttPath
                        }
                        zip.putNextEntry(ZipEntry(zipAttPath))
                        file.inputStream().use { input -> input.copyTo(zip) }
                        zip.closeEntry()
                        copiedAttachmentPaths.add(relPath)
                        attachmentCount++
                    }

                    val rewrittenBody = rewriteAttachmentLinksForVault(note.content, attachmentNameRewrites)

                    val frontmatter = buildString {
                        append("---\n")
                        append("title: ").append(escapeYaml(title)).append('\n')
                        append("course: ").append(escapeYaml(courseCode)).append('\n')
                        if (!note.tag.isNullOrBlank()) {
                            append("tag: ").append(escapeYaml(note.tag.trim())).append('\n')
                        }
                        if (folderPathLabel.isNotBlank()) {
                            append("folder: ").append(escapeYaml(folderPathLabel)).append('\n')
                        }
                        if (note.isPinned) {
                            append("pinned: true\n")
                        }
                        append("updated: ").append(escapeYaml(formatIsoDate(note.updatedAt))).append('\n')
                        append("---\n\n")
                        if (!rewrittenBody.trimStart().startsWith("# ")) {
                            append("# ").append(title).append("\n\n")
                        }
                        append(rewrittenBody)
                        append('\n')
                    }

                    zip.putNextEntry(ZipEntry(candidatePath))
                    zip.write(frontmatter.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    indexRows.add("- [[$title]] — `$courseCode` (`$candidatePath`)")
                }

            val indexMarkdown = buildString {
                append("# Lectures Vault Index\n\n")
                append("- **Exported:** ").append(formatIsoDate(System.currentTimeMillis())).append('\n')
                append("- **Notes:** ").append(activeNotes.size).append('\n')
                append("- **Folders:** ").append(activeFoldersById.size).append('\n')
                append("- **WikiLinks:** ").append(totalLinks).append('\n')
                append("- **Open Tasks:** ").append(totalOpenTasks).append('\n')
                append("- **Attachments:** ").append(attachmentCount).append("\n\n")
                if (courseCounts.isNotEmpty()) {
                    append("## Courses\n\n")
                    courseCounts.forEach { (course, count) ->
                        append("- **$course**: $count ${if (count == 1) "note" else "notes"}\n")
                    }
                    append('\n')
                }
                if (indexRows.isNotEmpty()) {
                    append("## All Notes\n\n")
                    indexRows.forEach { append(it).append('\n') }
                }
            }
            zip.putNextEntry(ZipEntry("INDEX.md"))
            zip.write(indexMarkdown.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        return VaultExportSummary(
            zipFile = outFile,
            noteCount = activeNotes.size,
            attachmentCount = attachmentCount
        )
    }

    suspend fun exportAndShareVault(
        context: Context,
        notes: List<LectureNote>,
        folders: List<NoteFolder>,
        attachmentsByNoteKey: Map<String, List<NoteAttachment>>
    ): Result<VaultExportSummary> = try {
        val summary = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply {
                if (!exists()) {
                    mkdirs()
                } else {
                    val cutoff = System.currentTimeMillis() - EXPORT_CACHE_TTL_MS
                    listFiles()?.forEach { file ->
                        if (file.isFile && file.lastModified() < cutoff) file.delete()
                    }
                }
            }
            val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            val outFile = File(dir, "lectures_vault_$dateStamp.zip")
            writeVaultZip(
                outFile = outFile,
                notes = notes,
                folders = folders,
                attachmentsByNoteKey = attachmentsByNoteKey,
                resolveAttachmentFile = { rel -> AttachmentStore.resolveFile(context, rel) }
            )
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", summary.zipFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_SUBJECT, "Lectures Notes Vault (${summary.noteCount} notes)")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Lectures Vault (.zip)"))
        Result.success(summary)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
