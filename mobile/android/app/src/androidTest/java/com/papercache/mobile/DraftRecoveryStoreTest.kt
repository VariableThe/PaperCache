package com.papercache.mobile

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.papercache.mobile.data.AppDatabase
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.data.RecoveryDraft
import com.papercache.mobile.data.RoomDraftRecoveryStore
import com.papercache.mobile.data.stamp
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DraftRecoveryStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun recoverySurvivesReopenAndDeletingOriginalAndHasOneCopyAcrossWindows() {
        val name = "test-recovery-${UUID.randomUUID()}.db"
        val one = RecoveryDraft("draft-one", "original", "Original.md", "one unsaved edit 📚", 1)
        val two = RecoveryDraft("draft-two", "original", "Original.md", "the other window's draft", 2)
        try {
            using(Room.databaseBuilder(context, AppDatabase::class.java, name).build()) { db ->
                runBlocking {
                    val notes = db.noteDao()
                    val repo = NoteRepository(notes)
                    val original = Note("original", "Original.md", "earlier saved text", 1)
                    notes.insert(original)
                    notes.insert(Note("occupied", "Original (recovered).md", "keep this note", 2))
                    val store = RoomDraftRecoveryStore(db)
                    store.park(one)
                    store.park(two)
                    assertTrue(repo.softDelete(original.noteId, 3, original.stamp))
                    assertTrue(repo.hardDelete(original.noteId, 1))
                }
            }

            // A fresh Room database instance has no ViewModel, in-memory drafts, or snackbar.
            using(Room.databaseBuilder(context, AppDatabase::class.java, name).build()) { db ->
                runBlocking {
                    val a = RoomDraftRecoveryStore(db)
                    val b = RoomDraftRecoveryStore(db)
                    assertEquals(listOf(two.draftId, one.draftId), a.drafts.first().map { it.draftId })
                    assertNull(db.noteDao().get(one.sourceNoteId))
                    val first = async { requireNotNull(a.saveCopy(one.draftId)) }
                    val second = async { requireNotNull(b.saveCopy(one.draftId, one)) }
                    val results = listOf(first.await(), second.await())
                    assertEquals(1, results.count { it.created })
                    val copy = requireNotNull(db.noteDao().get(results.first().copyId))
                    assertEquals(copy.noteId, results.last().copyId)
                    assertEquals(one.content, copy.content)
                    assertEquals("Original (recovered) (2).md", copy.path)
                    assertEquals("keep this note", db.noteDao().get("occupied")?.content)
                    assertEquals(listOf(two.draftId), a.drafts.first().map { it.draftId })
                    val receipt = requireNotNull(db.recoveryDraftDao().get(one.draftId))
                    assertEquals("", receipt.path)
                    assertNull(receipt.content)

                    val repo = NoteRepository(db.noteDao())
                    assertTrue(repo.softDelete(copy.noteId, 4, copy.stamp))
                    assertTrue(repo.hardDelete(copy.noteId, 1))
                    a.park(one) // An old window cannot recreate a settled recovery.
                    assertFalse(requireNotNull(b.saveCopy(one.draftId)).created)
                    assertNull(db.noteDao().get(copy.noteId))
                    assertEquals(listOf(two.draftId), b.drafts.first().map { it.draftId })
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun failingReceiptRollsBackCopyAndLeavesTheDraft() {
        using(Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()) { db ->
            runBlocking {
                val store = RoomDraftRecoveryStore(db)
                val draft = RecoveryDraft("test-draft", "original", "Example.md", "synthetic recovery", 1)
                store.park(draft)
                db.openHelper.writableDatabase.execSQL(
                    "CREATE TRIGGER reject_test_receipt BEFORE UPDATE ON recovery_drafts " +
                        "BEGIN SELECT RAISE(ABORT, 'synthetic receipt failure'); END"
                )
                assertTrue(runCatching { store.saveCopy(draft.draftId) }.isFailure)
                assertTrue(db.noteDao().activePaths().isEmpty())
                assertEquals(draft, store.drafts.first().single())
                db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_test_receipt")
                val recovered = requireNotNull(store.saveCopy(draft.draftId))
                assertTrue(recovered.created)
                assertEquals(draft.content, db.noteDao().get(recovered.copyId)?.content)
            }
        }
    }
    private inline fun using(db: AppDatabase, block: (AppDatabase) -> Unit) {
        try {
            block(db)
        } finally {
            db.close()
        }
    }
}
