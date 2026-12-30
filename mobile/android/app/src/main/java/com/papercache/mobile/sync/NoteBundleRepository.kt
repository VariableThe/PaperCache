package com.papercache.mobile.sync

import androidx.room.withTransaction
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.ExchangeCheckpoint
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.util.NoteFiles

/** Opt-in file exchange only. No provider, background jobs, rename, or delete operations. */
internal class NoteBundleRepository(private val db: AppDatabase, private val deviceId: String) {
    private val notes = db.noteDao()
    private val exchanges = db.exchangeDao()

    suspend fun preview(bundle: NoteBundle): ExchangeDecision =
        db.withTransaction { current(bundle.trace, notes.get(bundle.trace.head.noteId)) }

    suspend fun accept(bundle: NoteBundle, expectedHead: String, expectedDecision: ExchangeDecision): Boolean =
        NoteRepository.withPathClaims {
            db.withTransaction {
                val h = bundle.trace.head
                if (h.revId != expectedHead || BundleCodec.hashOf(bundle.body) != h.hash) return@withTransaction false
                val local = notes.get(h.noteId)
                val actual = current(bundle.trace, local)
                if (expectedDecision != actual) return@withTransaction false
                val now = System.currentTimeMillis()
                when (actual) {
                    ExchangeDecision.ADD -> notes.insert(Note(h.noteId, h.path, bundle.body, now))
                    ExchangeDecision.FAST_FORWARD -> {
                        val epoch = requireNotNull(local).writeEpoch
                        if (notes.applyExchangeContent(h.noteId, bundle.body, now, epoch) != 1) {
                            return@withTransaction false
                        }
                    }
                    else -> return@withTransaction false
                }
                exchanges.store(ExchangeCheckpoint(h.noteId, bundle.trace.checkpoint()))
                true
            }
        }

    suspend fun export(noteId: String): String = db.withTransaction {
        val note = requireNotNull(notes.get(noteId)?.takeUnless { it.deleted })
        val previous = exchanges.checkpoint(noteId)?.trace?.let(BundleCodec::readCheckpoint)
        val trace = BundleCodec.prepare(noteId, note.path, note.content, previous, deviceId)
        val bundle = trace.asBundle(note.content)
        // A cancelled or failed file-picker write doesn't publish anything. A later export
        // includes all local ancestors so it can fast-forward the last exported checkpoint.
        exchanges.store(ExchangeCheckpoint(noteId, trace.checkpoint()))
        bundle
    }

    private suspend fun current(incoming: BundleTrace, row: Note?): ExchangeDecision {
        val head = incoming.head
        val checkpoint = exchanges.checkpoint(head.noteId)?.trace?.let(BundleCodec::readCheckpoint)
        val wanted = NoteFiles.collisionKey(head.path)
        val occupied = notes.pathsClaimedByOtherNotes(head.noteId).any { path ->
            val other = NoteFiles.collisionKey(path)
            wanted == other || wanted.startsWith("$other/") || other.startsWith("$wanted/")
        }
        return exchangeDecision(incoming, row?.let { LocalNote(it.path, it.content, it.deleted) }, checkpoint, occupied)
    }
}
