package com.lectures.features.timetable.domain

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * First-class nested folder for organizing [LectureNote] items.
 *
 * Folders support up to [MAX_DEPTH] nesting levels (root = 1, child = 2, grandchild = 3)
 * so hierarchies remain readable on both narrow mobile screens and wide desktop explorers.
 * Syncs to `/users/{userId}/folders/{id}` in Cloud Firestore using Last-Write-Wins + tombstones.
 */
@Entity(
    tableName = "note_folders",
    indices = [
        Index(value = ["parentId"]),
        Index(value = ["isDeleted"]),
        Index(value = ["ownerId"]),
        Index(value = ["updatedAt"])
    ]
)
data class NoteFolder(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val parentId: String? = null,
    val colorHex: String? = null,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val ownerId: String? = null
) {
    companion object {
        const val MAX_NAME_LENGTH = 80
        const val MAX_DEPTH = 3

        /** Curated academic swatch palette matching the app's 5 accent families + slate. */
        val PALETTE_HEX: List<String> = listOf(
            "#2563EB", // Royal Blue
            "#047857", // Emerald
            "#7C3AED", // Violet
            "#B45309", // Amber
            "#0369A1", // Ocean Teal
            "#64748B"  // Slate
        )
    }
}
