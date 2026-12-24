package com.papercache.mobile.ui

import com.papercache.mobile.data.DraftRecoveryStore
import com.papercache.mobile.data.FakeNoteDao
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.data.RecoveredCopy
import com.papercache.mobile.data.RecoveryDraft
import com.papercache.mobile.data.stamp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Race regressions for the ViewModel's autosave/mutation coordination.
 * All interleavings are DETERMINISTIC: the fake DAO's gates hold a coroutine
 * at an exact suspension point while the test drives another mutation.
 */
class NoteViewModelTest {

    private lateinit var dao: FakeNoteDao
    private lateinit var repo: NoteRepository
    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        dao = FakeNoteDao()
        repo = NoteRepository(dao)
        kotlinx.coroutines.Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        kotlinx.coroutines.Dispatchers.resetMain()
    }

    private suspend fun seedNote(id: String, path: String): Note {
        val note = Note(noteId = id, path = path, content = "", mtime = 1)
        dao.insert(note)
        return note
    }

    @Test
    fun trashingANoteWhileItsSaveIsInFlightDoesNotResurrectIt() = runTest(mainDispatcher) {
        seedNote("a", "a.md")
        val vm = NoteViewModel(repo)
        vm.openNote("a")
        advanceUntilIdle()

        // A save goes in flight and is held at the database write.
        dao.writeGate = CompletableDeferred()
        vm.onEditorChange("hello")
        advanceUntilIdle() // the save is now suspended at the write

        // The user trashes the note while the write is in flight.
        vm.trashCurrent()
        advanceUntilIdle()
        assertTrue(dao.snapshot().first { it.noteId == "a" }.deleted)

        // The held write completes: it must NOT bring the note back.
        dao.writeGate!!.complete(Unit)
        advanceUntilIdle()

        val a = dao.snapshot().firstOrNull { it.noteId == "a" }
        assertTrue("trashed note was resurrected by the in-flight save", a!!.deleted)
    }

    @Test
    fun hardDeletingANoteWhileItsSaveIsInFlightDoesNotResurrectIt() = runTest(mainDispatcher) {
        seedNote("a", "a.md")
        val vm = NoteViewModel(repo)
        vm.openNote("a")
        advanceUntilIdle()

        dao.writeGate = CompletableDeferred()
        vm.onEditorChange("hello")
        advanceUntilIdle() // save in flight, held at the write

        // Move the latest draft to Trash, then permanently delete that trashed row.
        vm.trashCurrent()
        advanceUntilIdle()
        vm.hardDelete("a", 1)
        advanceUntilIdle()
        assertEquals(null, dao.snapshot().firstOrNull { it.noteId == "a" })

        dao.writeGate!!.complete(Unit)
        advanceUntilIdle()

        // The note must NOT come back from the held write.
        assertEquals(null, dao.snapshot().firstOrNull { it.noteId == "a" })
    }

    @Test
    fun aFailedTrashKeepsThePendingEditAndTheEditorOpen() = runTest(mainDispatcher) {
        seedNote("a", "a.md")
        val vm = NoteViewModel(repo)
        vm.openNote("a")
        advanceUntilIdle()

        // An unsaved edit is queued (debounce not yet fired).
        vm.onEditorChange("important")
        runCurrent()
        assertTrue(vm.autosave.isDirty())

        // The delete FAILS: the pending edit must be preserved, not discarded.
        dao.failSoftDelete = true
        vm.trashCurrent()
        advanceUntilIdle()

        // The user's edit must be preserved — either still queued or saved to
        // the still-active note — and the editor must stay open. It must NOT
        // be silently discarded because the delete failed.
        val a = dao.snapshot().first { it.noteId == "a" }
        assertFalse("note vanished on a FAILED delete", a.deleted)
        assertTrue("pending edit was discarded on a FAILED delete",
            vm.autosave.isDirty() || a.content == "important")
        assertEquals("a", vm.editor.value?.noteId)

        // Storage heals: trashing now works, and only then are the queued
        // bytes discarded (the note is gone on purpose).
        dao.failSoftDelete = false
        vm.trashCurrent()
        advanceUntilIdle()

        assertEquals(null, vm.editor.value?.noteId)
        assertFalse(vm.autosave.isDirty())
        assertTrue(dao.snapshot().first { it.noteId == "a" }.deleted)
    }

    @Test
    fun concurrentCreatesNeverShareAPath() = runTest(mainDispatcher) {
        val vm = NoteViewModel(repo)

        // Two creates race; the first create's database write is held at the
        // gate so the second create must not observe a half-committed state.
        dao.writeGate = CompletableDeferred()
        vm.createNote()
        vm.createNote()
        advanceUntilIdle() // both creates are in flight

        dao.writeGate!!.complete(Unit)
        advanceUntilIdle()

        val paths = dao.snapshot().filter { !it.deleted }.map { it.path }
        assertEquals(2, paths.size)
        assertEquals(2, paths.toSet().size)
    }

    @Test
    fun onlySuccessfulUndoRevealsTheRestoredRowOnce() = runTest(mainDispatcher) {
        val note = seedNote("a", "a.md")
        val vm = NoteViewModel(repo)
        val revealed = mutableListOf<TrashReceipt>()
        backgroundScope.launch { vm.restoredByUndo.collect { revealed += it } }
        runCurrent()
        vm.moveToTrash("a", note.stamp)
        runCurrent()
        vm.restore("a", 0, fromUndo = true) // stale receipt
        runCurrent()
        vm.restore("a", 1) // ordinary Trash screen
        runCurrent()
        assertTrue(revealed.isEmpty())
        vm.moveToTrash("a", checkNotNull(dao.get("a")).stamp)
        runCurrent()
        vm.restore("a", 3, fromUndo = true)
        runCurrent()
        assertEquals(listOf(TrashReceipt("a", 3)), revealed)
        assertTrue(vm.restoredByUndo.replayCache.isEmpty())
    }

    @Test
    fun restoreCannotReviveAnOldSaveAndKeepsTheLatestDraft() = runTest(mainDispatcher) {
        seedNote("a", "a.md")
        val vm = NoteViewModel(repo)
        vm.openNote("a")
        advanceUntilIdle()
        dao.writeGate = CompletableDeferred()
        vm.onEditorChange("outdated")
        advanceUntilIdle()
        vm.onEditorChange("keep this draft")
        vm.trashCurrent()
        advanceUntilIdle()
        vm.restore("a", 1)
        advanceUntilIdle()
        dao.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("keep this draft", dao.get("a")?.content)
    }

    @Test
    fun staleEditorKeepsItsDraftAndRecoversWithoutReplacingTheOtherEditor() = runTest(mainDispatcher) {
        seedNote("a", "a.md")
        val older = NoteViewModel(repo, recovery = FakeRecoveryStore(repo))
        val newer = NoteViewModel(NoteRepository(dao))
        older.openNote("a")
        newer.openNote("a")
        advanceUntilIdle()

        newer.onEditorChange("committed by the second editor")
        advanceUntilIdle()
        older.onEditorChange("from the first editor")
        advanceUntilIdle()
        assertEquals("committed by the second editor", dao.get("a")?.content)
        assertEquals(SaveState.CONFLICT, older.editor.value?.save)
        assertEquals("from the first editor", older.editor.value?.content)
        assertTrue(older.autosave.requiresRecovery("a"))

        older.trashCurrent()
        older.onEditorChange("cannot change an already parked draft")
        older.flushEdits()
        advanceUntilIdle()
        assertFalse(dao.get("a")!!.deleted)
        assertEquals("committed by the second editor", dao.get("a")?.content)
        assertEquals(SaveState.CONFLICT, older.editor.value?.save)

        older.closeEditor()
        older.openNote("a")
        advanceUntilIdle()
        assertEquals("from the first editor", older.editor.value?.content)
        older.saveDraftAsCopy()
        advanceUntilIdle()
        assertEquals("committed by the second editor", dao.get("a")?.content)
        assertEquals("from the first editor", older.editor.value?.content)
        assertEquals("a (recovered).md", older.editor.value?.path)
        assertEquals(SaveState.SAVED, older.editor.value?.save)
        assertFalse(older.autosave.isDirty())
        older.onEditorChange("continue editing the recovered copy")
        advanceUntilIdle()
        assertEquals("continue editing the recovered copy", dao.get(older.editor.value!!.noteId)?.content)
        assertEquals("committed by the second editor", dao.get("a")?.content)
    }

    @Test
    fun reopeningBeforeTheSaveCompletesKeepsThePendingText() = runTest(mainDispatcher) {
        seedNote("a", "a.md")
        val vm = NoteViewModel(repo)
        vm.openNote("a")
        advanceUntilIdle()
        dao.writeGate = CompletableDeferred()
        vm.onEditorChange("in flight")
        vm.closeEditor()
        vm.openNote("a")
        advanceUntilIdle()
        assertEquals("in flight", vm.editor.value?.content)
        dao.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(SaveState.SAVED, vm.editor.value?.save)
    }
}

// (Concurrent-rename race coverage lives in NoteRepositoryTest — it is a
// repository-level check-then-write race, not a ViewModel concern.)

private class FakeRecoveryStore(private val notes: NoteRepository) : DraftRecoveryStore {
    override val drafts = MutableStateFlow<List<RecoveryDraft>>(emptyList())
    private val saved = mutableMapOf<String, RecoveredCopy>()

    override suspend fun park(draft: RecoveryDraft) {
        if (draft.draftId !in saved && drafts.value.none { it.draftId == draft.draftId }) drafts.value += draft
    }

    override suspend fun saveCopy(draftId: String, pending: RecoveryDraft?): RecoveredCopy? {
        saved[draftId]?.let { return it.copy(created = false) }
        val draft = drafts.value.firstOrNull { it.draftId == draftId } ?: pending ?: return null
        val copyId = "recovery-$draftId"
        val requested = draft.path.removeSuffix(".md") + " (recovered).md"
        notes.createCopy(copyId, requested, requireNotNull(draft.content), 44L)
        val copied = RecoveredCopy(draft.sourceNoteId, copyId, created = true)
        saved[draftId] = copied
        drafts.value = drafts.value.filterNot { it.draftId == draftId }
        return copied
    }
}
