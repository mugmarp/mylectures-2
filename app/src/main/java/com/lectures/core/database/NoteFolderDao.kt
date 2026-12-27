package com.lectures.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.lectures.features.timetable.domain.NoteFolder
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteFolderDao {
    @Query("SELECT * FROM note_folders WHERE isDeleted = 0 ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    fun getAllActive(): Flow<List<NoteFolder>>

    @Query("SELECT * FROM note_folders WHERE isDeleted = 0 ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
    suspend fun getAllActiveSync(): List<NoteFolder>

    @Query("SELECT * FROM note_folders WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getActiveById(id: String): NoteFolder?

    @Query("SELECT * FROM note_folders WHERE id = :id LIMIT 1")
    suspend fun getRawById(id: String): NoteFolder?

    @Query("SELECT * FROM note_folders WHERE ownerId = :userId OR ownerId IS NULL")
    suspend fun getAllRawSyncForUser(userId: String): List<NoteFolder>

    @Query("SELECT * FROM note_folders")
    suspend fun getAllRawSync(): List<NoteFolder>

    @Upsert
    suspend fun upsert(folder: NoteFolder)

    @Upsert
    suspend fun upsertAll(folders: List<NoteFolder>)

    @Query("UPDATE note_folders SET isDeleted = 1, updatedAt = :timestamp WHERE id = :id")
    suspend fun softDelete(id: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE note_folders SET isDeleted = 1, updatedAt = :timestamp WHERE isDeleted = 0")
    suspend fun softDeleteAll(timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE note_folders SET parentId = :newParentId, updatedAt = :timestamp WHERE parentId = :oldParentId AND isDeleted = 0")
    suspend fun reparentChildren(oldParentId: String, newParentId: String?, timestamp: Long)

    @Query("UPDATE note_folders SET ownerId = :userId WHERE ownerId IS NULL")
    suspend fun promoteGuestFolders(userId: String)

    @Query("UPDATE note_folders SET ownerId = NULL WHERE ownerId = :userId AND isDeleted = 0")
    suspend fun demoteUserFoldersToGuest(userId: String)

    @Query("DELETE FROM note_folders WHERE isDeleted = 1 AND updatedAt < :cutoffTimestamp")
    suspend fun purgeTombstones(cutoffTimestamp: Long): Int

    @Query("DELETE FROM note_folders WHERE ownerId = :userId AND isDeleted = 1")
    suspend fun purgeUserDeletedFolders(userId: String)

    @Query("DELETE FROM note_folders WHERE ownerId = :userId")
    suspend fun purgeUserFolders(userId: String)

    @Query("DELETE FROM note_folders")
    suspend fun deleteAll()
}
