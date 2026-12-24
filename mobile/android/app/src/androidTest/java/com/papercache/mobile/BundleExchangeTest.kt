package com.papercache.mobile

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.data.stamp
import com.papercache.mobile.sync.BundleCodec
import com.papercache.mobile.sync.ExchangeDecision
import com.papercache.mobile.sync.NoteBundleRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BundleExchangeTest {
    @Test
    fun importOnlyFastForwardsAnUnchangedCheckpointAndNeverRevivesTrash() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val incoming = instrumentation.context.assets.open("note-bundle-v1.json").use(BundleCodec::read)
        val head = incoming.trace.head
        val baseBody = "# Café\r\nयोजना\n"
        val device = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        val original = BundleCodec.prepare(
            head.noteId, head.path, baseBody, null, device,
            "2026-01-01T00:00:00.000Z", incoming.trace.vaultId,
        )
        assertEquals(incoming.trace.revisions.first(), original.head.revId)
        val first = BundleCodec.parse(original.asBundle(baseBody))
        val db = Room.inMemoryDatabaseBuilder(instrumentation.targetContext, AppDatabase::class.java).build()
        try {
            runBlocking {
                val repo = NoteBundleRepository(db, device)
                assertEquals(ExchangeDecision.ADD, repo.preview(first))
                assertFalse(repo.accept(first, head.revId, ExchangeDecision.ADD))
                assertTrue(repo.accept(first, original.head.revId, ExchangeDecision.ADD))
                assertEquals(ExchangeDecision.FAST_FORWARD, repo.preview(incoming))
                val dao = db.noteDao()
                val olderEditor = NoteRepository(dao)
                val otherEditor = NoteRepository(dao)
                val staleSnapshot = requireNotNull(olderEditor.get(head.noteId)).stamp
                assertTrue(otherEditor.saveActiveContent(head.noteId, "local edit", 3, staleSnapshot))
                assertFalse(repo.accept(incoming, head.revId, ExchangeDecision.FAST_FORWARD))
                assertEquals("local edit", otherEditor.get(head.noteId)?.content)
                val dirty = requireNotNull(otherEditor.get(head.noteId)).stamp
                assertTrue(otherEditor.saveActiveContent(head.noteId, baseBody, 4, dirty))
                assertTrue(repo.accept(incoming, head.revId, ExchangeDecision.FAST_FORWARD))
                assertEquals(incoming.body, otherEditor.get(head.noteId)?.content)

                // The editor did not reopen and still has the snapshot it actually showed.
                // Calling production NoteRepository must not silently borrow the imported epoch.
                assertFalse(olderEditor.saveActiveContent(head.noteId, "late write", 5, staleSnapshot))
                assertFalse(olderEditor.softDelete(head.noteId, 5, staleSnapshot, "stale delete draft"))
                assertEquals(incoming.body, otherEditor.get(head.noteId)?.content)
                val sameTextOlderEpoch = requireNotNull(otherEditor.get(head.noteId)).stamp
                val intermediate = BundleCodec.prepare(head.noteId, head.path, "temporary text", incoming.trace, device)
                val next = BundleCodec.prepare(head.noteId, head.path, incoming.body, intermediate, device)
                val sameTextNewEpoch = BundleCodec.parse(next.asBundle(incoming.body))
                assertTrue(repo.accept(sameTextNewEpoch, next.head.revId, ExchangeDecision.FAST_FORWARD))
                assertFalse(olderEditor.saveActiveContent(head.noteId, "same text is not the same epoch", 6, sameTextOlderEpoch))
                assertEquals(incoming.body, otherEditor.get(head.noteId)?.content)
                val current = requireNotNull(otherEditor.get(head.noteId)).stamp
                assertTrue(otherEditor.softDelete(head.noteId, 7, current))
                assertEquals(ExchangeDecision.CONFLICT, repo.preview(incoming))
                val trashEpoch = requireNotNull(otherEditor.get(head.noteId)).writeEpoch
                assertTrue(otherEditor.hardDelete(head.noteId, trashEpoch))
                assertEquals(ExchangeDecision.CONFLICT, repo.preview(incoming))
            }
        } finally {
            db.close()
        }
    }
}
