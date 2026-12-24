package com.papercache.mobile.data

import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal data class RecoveredCopy(val sourceNoteId: String, val copyId: String, val created: Boolean)

internal interface DraftRecoveryStore {
    val drafts: Flow<List<RecoveryDraft>>
    suspend fun park(draft: RecoveryDraft)
    suspend fun saveCopy(draftId: String, pending: RecoveryDraft? = null): RecoveredCopy?
}

internal class RoomDraftRecoveryStore(private val db: AppDatabase) : DraftRecoveryStore {
    private val recovery = db.recoveryDraftDao()
    private val notes = NoteRepository(db.noteDao())

    override val drafts = recovery.observePending()

    override suspend fun park(draft: RecoveryDraft) {
        db.withTransaction { register(draft) }
    }

    private suspend fun register(draft: RecoveryDraft) {
        require(draft.copyId == null && draft.content != null)
        val existing = recovery.get(draft.draftId)
        if (existing == null) {
            check(recovery.insertOnce(draft) != -1L)
        } else {
            // A stale view may re-register a settled draft; never reopen the receipt.
            require(existing.sourceNoteId == draft.sourceNoteId)
            require(existing.copyId != null || (existing.content == draft.content && existing.path == draft.path))
        }
    }

    override suspend fun saveCopy(draftId: String, pending: RecoveryDraft?): RecoveredCopy? =
        NoteRepository.withPathClaims {
            db.withTransaction {
                if (pending != null) {
                    require(pending.draftId == draftId)
                    register(pending)
                }
                val draft = recovery.get(draftId) ?: return@withTransaction null
                draft.copyId?.let { return@withTransaction RecoveredCopy(draft.sourceNoteId, it, created = false) }
                val newId = UUID.randomUUID().toString()
                val name = draft.path.removeSuffix(".md") + " (recovered).md"
                notes.insertCopyUnderPathClaim(newId, name, requireNotNull(draft.content), System.currentTimeMillis())
                check(recovery.finish(draftId, draft.sourceNoteId, newId) == 1)
                RecoveredCopy(draft.sourceNoteId, newId, created = true)
            }
        }
}
