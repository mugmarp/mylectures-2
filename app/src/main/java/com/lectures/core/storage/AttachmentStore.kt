package com.lectures.core.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File

/**
 * Persists note attachments into the app's private storage.
 *
 * A content URI returned by a document/photo picker only carries a transient
 * read grant. Copying the bytes into `files/attachments/` at selection time
 * gives the note a durable reference that still works after a reboot, after
 * the picker's grant expires, and after the source file is moved or deleted.
 *
 * The database stores the path relative to [Context.getFilesDir] (for example
 * `attachments/1731_slides.pdf`), so the value stays valid even though the
 * absolute data directory path is not stable across installs.
 */
object AttachmentStore {

    private const val DIR_NAME = "attachments"
    const val MAX_ATTACHMENT_BYTES = 25L * 1024L * 1024L
    private const val MAX_FILE_NAME_LENGTH = 100

    /** Directory holding copied attachments, created on demand for writes. */
    private fun attachmentDir(context: Context, create: Boolean = true): File =
        File(context.filesDir, DIR_NAME).apply { if (create && !exists()) mkdirs() }

    /** Display name reported by the picker, or null when unavailable. */
    fun queryDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx != -1 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    } catch (_: Exception) {
        null
    }

    /** Size reported by the picker in bytes, or null when unavailable. */
    fun querySize(context: Context, uri: Uri): Long? = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx != -1 && cursor.moveToFirst()) cursor.getLong(idx) else null
        }
    } catch (_: Exception) {
        null
    }

    private fun sanitizeFileName(raw: String, fallbackName: String): String {
        val base = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\r\\n\\t:*?\"<>|]"), "_")
            .replace("..", "_")
            .trim()
            .ifBlank {
                fallbackName
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .replace(Regex("[\\r\\n\\t:*?\"<>|]"), "_")
                    .replace("..", "_")
                    .trim()
                    .ifBlank { "attachment.bin" }
            }
        if (base.length <= MAX_FILE_NAME_LENGTH) return base
        val dotIdx = base.lastIndexOf('.')
        return if (dotIdx in (base.length - 12)..(base.length - 2)) {
            val ext = base.substring(dotIdx)
            base.take((MAX_FILE_NAME_LENGTH - ext.length).coerceAtLeast(16)) + ext
        } else {
            base.take(MAX_FILE_NAME_LENGTH)
        }
    }

    /**
     * Copies [source] into private storage and returns the relative path to
     * store in the database, or null when the copy fails or exceeds [MAX_ATTACHMENT_BYTES].
     *
     * The filename is prefixed with a timestamp so repeated attachments with
     * the same display name do not overwrite each other.
     */
    fun copyIntoPrivateStorage(
        context: Context,
        source: Uri,
        fallbackName: String
    ): String? {
        var target: File? = null
        try {
            val declaredSize = querySize(context, source)
            if (declaredSize != null && declaredSize > MAX_ATTACHMENT_BYTES) {
                return null
            }

            val displayName = queryDisplayName(context, source)
                ?.takeIf { it.isNotBlank() }
                ?: fallbackName

            val safeName = sanitizeFileName(displayName, fallbackName)
            val dest = File(attachmentDir(context, create = true), "${System.currentTimeMillis()}_$safeName")
            target = dest

            val copiedBytes = context.contentResolver.openInputStream(source)?.use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > MAX_ATTACHMENT_BYTES) {
                            dest.delete()
                            return null
                        }
                        output.write(buffer, 0, read)
                    }
                    total
                }
            } ?: return null

            if (copiedBytes <= 0L || dest.length() == 0L) {
                dest.delete()
                return null
            }

            return "$DIR_NAME/${dest.name}"
        } catch (_: Exception) {
            target?.takeIf { it.exists() }?.delete()
            return null
        }
    }

    /** Absolute file for a stored relative path, or null when it is missing or outside the attachment directory. */
    fun resolveFile(context: Context, relativePath: String?): File? {
        if (relativePath.isNullOrBlank()) return null
        // Defense-in-depth: disallow directory traversal sequences and absolute root paths
        if (relativePath.contains("..") || relativePath.startsWith("/") || relativePath.startsWith("\\")) {
            return null
        }
        val baseDir = attachmentDir(context, create = false)
        if (!baseDir.exists()) return null
        val file = File(context.filesDir, relativePath)
        return try {
            val canonicalBase = baseDir.canonicalPath
            val canonicalFile = file.canonicalPath
            if (canonicalFile.startsWith(canonicalBase + File.separator) && file.exists()) {
                file
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Content URI suitable for handing to another app (viewer, share sheet).
     * Requires the FileProvider declared in AndroidManifest.xml.
     */
    fun contentUriFor(context: Context, relativePath: String): Uri? {
        val file = resolveFile(context, relativePath) ?: return null
        return try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } catch (_: Exception) {
            null
        }
    }

    /** Deletes the backing file for [relativePath], ignoring a missing file. Strictly guards against directory traversal. */
    fun delete(context: Context, relativePath: String?) {
        if (relativePath.isNullOrBlank()) return
        if (relativePath.contains("..") || relativePath.startsWith("/") || relativePath.startsWith("\\")) {
            return
        }
        try {
            val baseDir = attachmentDir(context)
            val file = File(context.filesDir, relativePath)
            val canonicalBase = baseDir.canonicalPath
            val canonicalFile = file.canonicalPath
            if (canonicalFile.startsWith(canonicalBase + File.separator)) {
                file.delete()
            }
        } catch (_: Exception) {
            // Nothing actionable — the note row is removed regardless.
        }
    }

    /** Deletes all copied attachments from private storage (e.g. when resetting all notes). */
    fun deleteAll(context: Context) {
        try {
            val dir = File(context.filesDir, DIR_NAME)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        file.delete()
                    }
                }
            }
        } catch (_: Exception) {
            // Best-effort cleanup
        }
    }
}
