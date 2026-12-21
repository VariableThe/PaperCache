package com.papercache.mobile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.papercache.mobile.data.DraftRecoveryStore
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.data.NoteStamp
import com.papercache.mobile.data.RecoveryDraft
import com.papercache.mobile.data.stamp
import com.papercache.mobile.sync.ExchangeDecision
import com.papercache.mobile.sync.NoteBundle
import com.papercache.mobile.sync.NoteBundleRepository
import com.papercache.mobile.util.Autosave
import com.papercache.mobile.util.NoteFiles
import com.papercache.mobile.util.StaleAutosave
import com.papercache.mobile.util.toggleTask
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal enum class SaveState { SAVED, SAVING, FAILED, CONFLICT }

// Succession is local to this editor. Only its own successful write may advance the base text.
internal class EditableSnapshot(var stamp: NoteStamp, val recoveryId: String = UUID.randomUUID().toString())
internal data class EditorDraft(val content: String, val path: String, val base: EditableSnapshot)

internal data class EditorState(
    val noteId: String,
    val path: String,
    val content: String,
    val base: EditableSnapshot,
    val save: SaveState = SaveState.SAVED,
    val busy: Boolean = false,
    val startInPreview: Boolean = false,
) {
    fun draft() = EditorDraft(content, path, base)
}

data class NotesState(val notes: List<Note> = emptyList(), val loading: Boolean = true, val failed: Boolean = false)
internal data class TrashReceipt(val noteId: String, val epoch: Long)
internal data class Notice(val text: String, val undoTrash: TrashReceipt? = null, val recoverDraft: String? = null)

internal data class PendingExchange(val bundle: NoteBundle, val decision: ExchangeDecision)
internal data class RecoveryList(val drafts: List<RecoveryDraft> = emptyList(), val unavailable: Boolean = false)

class NoteViewModel internal constructor(
    private val repo: NoteRepository,
    private val exchange: NoteBundleRepository? = null,
    private val recovery: DraftRecoveryStore? = null,
) : ViewModel() {
    private val _exchangePreview = MutableStateFlow<PendingExchange?>(null)
    internal val exchangePreview = _exchangePreview.asStateFlow()
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    private val refresh = MutableStateFlow(0)
    private val memoryRecoveries = MutableStateFlow<Map<String, RecoveryDraft>>(emptyMap())
    private val _savingRecoveries = MutableStateFlow<Set<String>>(emptySet())
    internal val savingRecoveries = _savingRecoveries.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    internal val recoveries = combine(
        refresh.flatMapLatest {
            recovery?.drafts?.map { RecoveryList(it) }?.catch { emit(RecoveryList(unavailable = true)) }
                ?: flowOf(RecoveryList())
        },
        memoryRecoveries,
    ) { saved, memory ->
        saved.copy(drafts = (saved.drafts + memory.values).distinctBy(RecoveryDraft::draftId)
            .sortedByDescending(RecoveryDraft::parkedAt))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RecoveryList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val searchResults = combine(_searchQuery, refresh) { query, _ -> query }
        .flatMapLatest { query ->
            repo.search(query).map { NotesState(notes = it, loading = false) }
                .onStart { emit(NotesState()) }
                .catch { emit(NotesState(loading = false, failed = true)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NotesState())

    @OptIn(ExperimentalCoroutinesApi::class)
    val trashedNotes = refresh.flatMapLatest {
        repo.trashedNotes.map { NotesState(notes = it, loading = false) }
            .onStart { emit(NotesState()) }
            .catch { emit(NotesState(loading = false, failed = true)) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NotesState())

    private val _editor = MutableStateFlow<EditorState?>(null)
    internal val editor = _editor.asStateFlow()
    // No replay: opening the notebook later must not repeat an old scroll.
    private val _restoredByUndo = MutableSharedFlow<TrashReceipt>(extraBufferCapacity = 1)
    internal val restoredByUndo = _restoredByUndo.asSharedFlow()

    private val _notices = Channel<Notice>(Channel.BUFFERED)
    internal val notices = _notices.receiveAsFlow()
    private var openRequest = 0L
    private var bundlePreviewRequest = 0L
    private var applyingBundleNote: String? = null

    internal val autosave = Autosave<EditorDraft>(
        viewModelScope,
        onConflict = { id, draft ->
            _editor.value?.takeIf { it.noteId == id && it.base === draft.base }?.let {
                _editor.value = it.copy(save = SaveState.CONFLICT)
            }
            parkRecovery(id, draft)
        },
    ) { id, draft ->
        try {
            val expected = draft.base.stamp
            if (!repo.saveActiveContent(id, draft.content, System.currentTimeMillis(), expected)) throw StaleAutosave()
            // Do not read from Room here: another editor may already have committed something else.
            draft.base.stamp = expected.copy(content = draft.content)
            updateSaveStatus(id, draft, SaveState.SAVED)
        } catch (e: CancellationException) {
            throw e
        } catch (e: StaleAutosave) {
            throw e
        } catch (e: Exception) {
            updateSaveStatus(id, draft, SaveState.FAILED)
            throw e
        }
    }

    private fun updateSaveStatus(id: String, draft: EditorDraft, status: SaveState) {
        _editor.value?.takeIf {
            it.noteId == id && it.base === draft.base && it.content == draft.content
        }?.let { _editor.value = it.copy(save = status) }
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun reloadNotes() { refresh.value++ }
    fun flushEdits() = autosave.flush()

    fun openNote(noteId: String, startInPreview: Boolean = false) {
        if (_editor.value?.busy == true || applyingBundleNote == noteId) return
        val request = ++openRequest
        val beforeRead = autosave.latest(noteId)
        val beforeStamp = beforeRead?.base?.stamp
        if (_editor.value?.noteId != noteId) flushEdits()
        viewModelScope.launch {
            reportErrors("Could not open note.") {
                val row = repo.get(noteId)
                if (request == openRequest && applyingBundleNote != noteId) {
                    val pending = autosave.latest(noteId)
                    when {
                        pending != null -> {
                            val stale = row == null || row.deleted || row.stamp != pending.base.stamp ||
                                autosave.requiresRecovery(noteId)
                            _editor.value = EditorState(
                                noteId, row?.path ?: pending.path, pending.content, pending.base,
                                if (stale) SaveState.CONFLICT else SaveState.SAVING,
                                startInPreview = startInPreview && !stale,
                            )
                        }
                        row != null && !row.deleted -> {
                            // A write that completed during the read keeps the same known snapshot
                            // lineage. Never rebase a rejected draft onto whatever Room now holds.
                            val completed = beforeRead?.takeIf {
                                row.stamp == beforeStamp && it.content == it.base.stamp.content
                            }
                            _editor.value = EditorState(
                                noteId, row.path, completed?.content ?: row.content,
                                completed?.base ?: EditableSnapshot(row.stamp),
                                startInPreview = startInPreview,
                            )
                        }
                    }
                }
            }
        }
    }

    fun closeEditor() {
        if (_editor.value?.busy == true) return
        ++openRequest
        flushEdits()
        _editor.value = null
    }

    fun onEditorChange(content: String) {
        val current = _editor.value ?: return
        // A parked draft is a read-only snapshot. Recover a copy before continuing to edit.
        if (current.busy || current.save == SaveState.CONFLICT || current.content == content) return
        _editor.value = current.copy(content = content, save = SaveState.SAVING)
        autosave.schedule(current.noteId, EditorDraft(content, current.path, current.base))
    }

    fun togglePreviewTask(index: Int, source: String): String? {
        val current = _editor.value ?: return null
        if (current.busy || current.save == SaveState.CONFLICT) return null
        val updated = toggleTask(current.content, index, source)
        if (updated == current.content) return null
        onEditorChange(updated)
        return updated
    }

    fun createNote() = createFrom("Could not create note.") { id ->
        repo.createUntitled(id, "", System.currentTimeMillis())
    }

    /** Reads only the document selected by the user, then inserts a separate copy. */
    fun importNote(read: suspend () -> Pair<String, String>) = createFrom("Import failed. Choose a UTF-8 Markdown file under 512 KiB.") { id ->
        val (path, content) = read()
        repo.createCopy(id, path, content, System.currentTimeMillis())
    }

    private fun createFrom(error: String, create: suspend (String) -> Unit) {
        if (_editor.value?.busy == true) return
        val request = ++openRequest
        viewModelScope.launch {
            reportErrors(error) {
                val id = UUID.randomUUID().toString()
                create(id)
                if (request == openRequest) openNote(id)
            }
        }
    }

    fun renameNote(newPath: String) {
        val current = _editor.value ?: return
        if (current.busy || current.save == SaveState.CONFLICT) return
        val safePath = NoteFiles.toMarkdownPath(newPath)
        if (safePath == null) {
            notify("Use a note name or a folder/name without special path characters.")
            return
        }
        _editor.value = current.copy(busy = true)
        viewModelScope.launch {
            reportErrors("Could not rename note.") {
                if (repo.renameIfFree(current.noteId, safePath, System.currentTimeMillis())) {
                    updateEditor(current.noteId) { copy(path = safePath) }
                } else {
                    notify("That name is already in use.")
                }
            }
            updateEditor(current.noteId) { copy(busy = false) }
        }
    }

    fun trashCurrent() {
        val current = _editor.value ?: return
        moveToTrash(current.noteId, current.base.stamp)
    }

    internal fun moveToTrash(noteId: String, selected: NoteStamp) {
        val current = _editor.value?.takeIf { it.noteId == noteId }
        if (current?.busy == true) return
        if (current?.save == SaveState.CONFLICT || autosave.requiresRecovery(noteId)) {
            notify("Save your draft as a copy before moving this note to Trash.", recoverDraft = noteId)
            return
        }
        val draft = current?.draft() ?: autosave.latest(noteId)
        if (current != null) _editor.value = current.copy(busy = true)
        viewModelScope.launch {
            reportErrors("Could not move note to Trash.") {
                val expected = draft?.base?.stamp ?: selected
                // Use only this editor's own committed base or the observed list row.
                // Do not copy stale draft text into a newer note just to move it to Trash.
                if (expected.epoch == selected.epoch &&
                    repo.softDelete(noteId, System.currentTimeMillis(), expected, draft?.content)
                ) {
                    autosave.cancel(noteId)
                    if (_editor.value?.noteId == noteId) {
                        ++openRequest
                        _editor.value = null
                    }
                    notify("Moved to Trash", undoTrash = TrashReceipt(noteId, expected.epoch + 1))
                } else {
                    notify("The note changed. Nothing moved to Trash.")
                }
            }
            updateEditor(noteId) { copy(busy = false) }
        }
    }

    fun restore(noteId: String, expectedEpoch: Long, fromUndo: Boolean = false) {
        val originalQuery = searchQuery.value
        viewModelScope.launch {
            reportErrors("Could not restore note.") {
                if (!repo.restore(noteId, System.currentTimeMillis(), expectedEpoch)) {
                    notify("The Trash entry changed or its name is now in use.")
                } else if (fromUndo && searchQuery.value == originalQuery) {
                    _restoredByUndo.emit(TrashReceipt(noteId, expectedEpoch))
                }
            }
        }
    }

    fun hardDelete(noteId: String, expectedEpoch: Long) {
        viewModelScope.launch {
            reportErrors("Could not delete note.") {
                if (!repo.hardDelete(noteId, expectedEpoch)) notify("The Trash entry changed. Nothing was deleted.")
            }
        }
    }

    private fun recoveryRecord(noteId: String, draft: EditorDraft): RecoveryDraft = RecoveryDraft(
        draftId = draft.base.recoveryId,
        sourceNoteId = noteId,
        path = draft.path,
        content = draft.content,
        parkedAt = System.currentTimeMillis(),
    )

    private fun parkRecovery(noteId: String, draft: EditorDraft) {
        val record = recoveryRecord(noteId, draft)
        memoryRecoveries.value += record.draftId to record
        val store = recovery ?: return
        viewModelScope.launch {
            try {
                store.park(record)
                memoryRecoveries.value -= record.draftId
                notify("The note changed. Your draft is saved in Recovery drafts.", recoverDraft = record.draftId)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notify("Recovery storage failed. Keep the app open to save your draft as a copy.", recoverDraft = record.draftId)
            }
        }
    }

    fun saveDraftAsCopy() {
        val current = _editor.value ?: return
        if (current.busy || current.save != SaveState.CONFLICT) return
        val pending = autosave.latest(current.noteId) ?: current.draft()
        saveRecoveryCopy(pending.base.recoveryId, recoveryRecord(current.noteId, pending))
    }

    fun saveRecoveryCopy(draftId: String) = saveRecoveryCopy(draftId, memoryRecoveries.value[draftId])

    private fun saveRecoveryCopy(draftId: String, draft: RecoveryDraft?) {
        val store = recovery ?: return
        if (draftId in _savingRecoveries.value) return
        _savingRecoveries.value += draftId
        _editor.value?.takeIf { it.base.recoveryId == draftId }?.let { _editor.value = it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val saved = store.saveCopy(draftId, draft)
                if (saved == null) {
                    notify("This recovery draft is no longer available.")
                    return@launch
                }
                memoryRecoveries.value -= draftId
                // Don't discard a different parked draft, even if it came from the same note.
                if (autosave.latest(saved.sourceNoteId)?.base?.recoveryId == draftId) {
                    autosave.cancel(saved.sourceNoteId)
                }
                notify(if (saved.created) "Draft saved as a separate note." else "This draft already has a separate copy.")
                if (_editor.value?.base?.recoveryId == draftId) {
                    ++openRequest
                    _editor.value = null
                    openNote(saved.copyId)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notify("Could not save a separate copy. Your draft was not removed.", recoverDraft = draftId)
            } finally {
                _savingRecoveries.value -= draftId
                _editor.value?.takeIf { it.base.recoveryId == draftId }?.let { _editor.value = it.copy(busy = false) }
            }
        }
    }

    fun exportNote(content: String, write: suspend (String) -> Unit) {
        viewModelScope.launch {
            reportErrors("Could not export the Markdown file.") {
                write(content)
                notify("Markdown copy saved.")
            }
        }
    }

    private fun bundleBlocked(noteId: String): Boolean =
        autosave.latest(noteId) != null || _editor.value?.noteId == noteId

    internal fun previewBundle(read: suspend () -> NoteBundle) {
        val transfer = exchange ?: return
        if (applyingBundleNote != null) return
        val request = ++bundlePreviewRequest
        _exchangePreview.value = null
        viewModelScope.launch {
            reportErrors("Could not verify this PaperCache note bundle.") {
                val bundle = read()
                val id = bundle.trace.head.noteId
                val decision = if (bundleBlocked(id)) ExchangeDecision.CONFLICT else transfer.preview(bundle)
                if (request == bundlePreviewRequest) _exchangePreview.value = PendingExchange(bundle, decision)
            }
        }
    }

    fun dismissBundle() {
        ++bundlePreviewRequest
        _exchangePreview.value = null
    }

    fun acceptBundle() {
        val transfer = exchange ?: return
        val approved = _exchangePreview.value ?: return
        if (applyingBundleNote != null) return
        dismissBundle()
        val head = approved.bundle.trace.head
        if (bundleBlocked(head.noteId)) {
            notify("The local note changed or is not eligible. Nothing was replaced.")
            return
        }

        // Close the window between approval and the Room transaction. A just-opened editor
        // could otherwise start typing on stale content after the transaction advances it.
        applyingBundleNote = head.noteId
        val nav = ++openRequest
        viewModelScope.launch {
            var applied = false
            try {
                reportErrors("Could not apply this bundle.") {
                    applied = !bundleBlocked(head.noteId) && transfer.accept(approved.bundle, head.revId, approved.decision)
                    if (!applied) notify("The local note changed or is not eligible. Nothing was replaced.")
                }
            } finally {
                applyingBundleNote = null
            }
            if (applied) {
                notify("Note bundle applied.")
                if (nav == openRequest && _editor.value == null) openNote(head.noteId)
            }
        }
    }

    fun exportBundle(id: String, write: suspend (String) -> Unit) {
        val transfer = exchange ?: return
        viewModelScope.launch {
            reportErrors("Could not export bundle. Use a saved note under 256 KiB; renames cannot rejoin a bundle.") {
                check(autosave.latest(id) == null)
                write(transfer.export(id))
                notify("Note bundle saved.")
            }
        }
    }

    private fun updateEditor(noteId: String, transform: EditorState.() -> EditorState) {
        _editor.value?.takeIf { it.noteId == noteId }?.let { _editor.value = it.transform() }
    }

    private fun notify(text: String, undoTrash: TrashReceipt? = null, recoverDraft: String? = null) {
        _notices.trySend(Notice(text, undoTrash, recoverDraft))
    }

    private suspend fun reportErrors(text: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            notify(text)
        }
    }

    companion object {
        internal fun factory(
            repo: NoteRepository,
            exchange: NoteBundleRepository,
            recovery: DraftRecoveryStore,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { NoteViewModel(repo, exchange, recovery) }
        }
    }
}
