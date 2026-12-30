package com.papercache.mobile.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** No foreign key to the original: a draft is still recoverable after that note is deleted. */
@Entity(tableName = "recovery_drafts")
data class RecoveryDraft(
    @PrimaryKey val draftId: String,
    val sourceNoteId: String,
    val path: String,
    val content: String?,
    val parkedAt: Long,
    val copyId: String? = null,
)

@Dao
interface RecoveryDraftDao {
    @Query("SELECT * FROM recovery_drafts WHERE content IS NOT NULL ORDER BY parkedAt DESC")
    fun observePending(): Flow<List<RecoveryDraft>>

    @Query("SELECT * FROM recovery_drafts WHERE draftId = :draftId")
    suspend fun get(draftId: String): RecoveryDraft?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOnce(draft: RecoveryDraft): Long

    // Keep only the receipt after recovery, not the original filename or an extra body copy.
    @Query(
        "UPDATE recovery_drafts SET copyId = :copyId, path = '', content = NULL " +
            "WHERE draftId = :draftId AND sourceNoteId = :sourceNoteId AND content IS NOT NULL AND copyId IS NULL"
    )
    suspend fun finish(draftId: String, sourceNoteId: String, copyId: String): Int
}
