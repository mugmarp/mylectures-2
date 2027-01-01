package com.lectures.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.lectures.features.timetable.domain.NoteAttachment
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteAttachmentDao {
    @Query("SELECT * FROM note_attachments WHERE noteKey = :noteKey ORDER BY createdAt ASC")
    fun getForNote(noteKey: String): Flow<List<NoteAttachment>>

    @Query("SELECT * FROM note_attachments WHERE noteKey = :noteKey ORDER BY createdAt ASC")
    suspend fun getForNoteSync(noteKey: String): List<NoteAttachment>

    @Query("SELECT * FROM note_attachments ORDER BY createdAt ASC")
    suspend fun getAllSync(): List<NoteAttachment>

    @Query("SELECT relativePath FROM note_attachments")
    suspend fun getAllPathsSync(): List<String>

    @Query("SELECT relativePath FROM note_attachments WHERE noteKey IN (:noteKeys)")
    suspend fun getPathsForNoteKeys(noteKeys: List<String>): List<String>

    @Query("SELECT relativePath FROM note_attachments WHERE ownerId = :userId")
    suspend fun getPathsForUserSync(userId: String): List<String>

    @Upsert
    suspend fun upsert(attachment: NoteAttachment)

    @Upsert
    suspend fun upsertAll(attachments: List<NoteAttachment>)

    @Query("DELETE FROM note_attachments WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM note_attachments WHERE noteKey = :noteKey")
    suspend fun deleteForNote(noteKey: String)

    @Query("DELETE FROM note_attachments WHERE noteKey = :noteKey AND relativePath = :relativePath")
    suspend fun deleteByNoteAndPath(noteKey: String, relativePath: String)

    @Query("UPDATE note_attachments SET noteKey = :newNoteKey, updatedAt = :timestamp WHERE noteKey = :oldNoteKey")
    suspend fun rekeyForNote(oldNoteKey: String, newNoteKey: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE note_attachments SET ownerId = :userId WHERE ownerId IS NULL")
    suspend fun promoteGuestAttachments(userId: String)

    @Query("UPDATE note_attachments SET ownerId = NULL WHERE ownerId = :userId")
    suspend fun demoteUserAttachmentsToGuest(userId: String)

    @Query("DELETE FROM note_attachments WHERE ownerId = :userId")
    suspend fun purgeUserAttachments(userId: String)

    @Query("DELETE FROM note_attachments")
    suspend fun deleteAll()
}
