package com.papercache.mobile.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/** Keeps revision metadata, not another copy of the note text. */
@Entity(tableName = "exchange_checkpoints")
data class ExchangeCheckpoint(
    @PrimaryKey val noteId: String,
    val trace: String,
)

@Dao
interface ExchangeDao {
    @Query("SELECT * FROM exchange_checkpoints WHERE noteId = :noteId")
    suspend fun checkpoint(noteId: String): ExchangeCheckpoint?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun store(checkpoint: ExchangeCheckpoint)
}
