package com.papercache.mobile.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A note. `noteId` is a stable UUID (matching the sync protocol's `note_id`),
 * independent of `path`, which is the vault-relative markdown path and changes
 * on rename. `tags` is a comma-separated string for simplicity.
 */
@Entity(tableName = "notes")
data class Note(
    @PrimaryKey val noteId: String,
    val path: String,
    val content: String,
    val mtime: Long,
    val deleted: Boolean = false,
    val tags: String = "",
    @ColumnInfo(defaultValue = "0") val writeEpoch: Long = 0,
)


// A coherent body and epoch read from one row. Do not refresh it to retry a rejected edit.
internal data class NoteStamp(val epoch: Long, val content: String)

internal val Note.stamp: NoteStamp get() = NoteStamp(writeEpoch, content)
