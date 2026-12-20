package com.papercache.mobile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.papercache.mobile.data.Note
import com.papercache.mobile.data.NoteRepository
import com.papercache.mobile.util.Autosave
import com.papercache.mobile.util.NoteFiles
import com.papercache.mobile.util.toggleTask
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SaveState { SAVED, SAVING, FAILED }

data class EditorState(
    val noteId: String,
    val path: String,
    val content: String,
    val save: SaveState = SaveState.SAVED,
    val busy: Boolean = false,
)

data class NotesState(val notes: List<Note> = emptyList(), val loading: Boolean = true, val failed: Boolean = false)
data class Notice(val text: String, val undoTrash: String? = null)

class NoteViewModel(private val repo: NoteRepository) : ViewModel() {
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    private val refresh = MutableStateFlow(0)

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
    val editor = _editor.asStateFlow()
    private val _notices = Channel<Notice>(Channel.BUFFERED)
    val notices = _notices.receiveAsFlow()
    private var openRequest = 0L

    internal val autosave = Autosave(viewModelScope) { id, content ->
        try {
            if (repo.saveActiveContent(id, content, System.currentTimeMillis())) {
                updateSaveStatus(id, content, SaveState.SAVED)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateSaveStatus(id, content, SaveState.FAILED)
            throw e
        }
    }

    private fun updateSaveStatus(id: String, content: String, status: SaveState) {
        _editor.value?.takeIf { it.noteId == id && it.content == content }?.let {
            _editor.value = it.copy(save = status)
        }
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun reloadNotes() { refresh.value++ }
    fun flushEdits() = autosave.flush()

    fun openNote(noteId: String) {
        if (_editor.value?.busy == true) return
        val request = ++openRequest
        val beforeRead = autosave.latest(noteId)
        if (_editor.value?.noteId != noteId) flushEdits()
        viewModelScope.launch {
            reportErrors("Could not open note.") {
                repo.get(noteId)?.takeUnless { it.deleted }?.let { n ->
                    if (request == openRequest) {
                        val pending = autosave.latest(n.noteId)
                        _editor.value = EditorState(
                            n.noteId, n.path, pending ?: beforeRead ?: n.content,
                            if (pending == null) SaveState.SAVED else SaveState.SAVING,
                        )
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
        if (current.busy || current.content == content) return
        _editor.value = current.copy(content = content, save = SaveState.SAVING)
        autosave.schedule(current.noteId, content)
    }

    fun togglePreviewTask(index: Int, source: String) {
        _editor.value?.let { onEditorChange(toggleTask(it.content, index, source)) }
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
        if (current.busy) return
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
        moveToTrash(current.noteId)
    }

    fun moveToTrash(noteId: String) {
        val current = _editor.value?.takeIf { it.noteId == noteId }
        if (current?.busy == true) return
        if (current != null) _editor.value = current.copy(busy = true)
        viewModelScope.launch {
            reportErrors("Could not move note to Trash.") {
                // The latest draft and the tombstone go into one row update. Restore recovers the text.
                val draft = current?.content ?: autosave.latest(noteId)
                if (repo.softDelete(noteId, System.currentTimeMillis(), draft)) {
                    autosave.cancel(noteId)
                    if (_editor.value?.noteId == noteId) {
                        ++openRequest
                        _editor.value = null
                    }
                    notify("Moved to Trash", undoTrash = noteId)
                } else {
                    notify("That note is no longer available.")
                }
            }
            updateEditor(noteId) { copy(busy = false) }
        }
    }

    fun restore(noteId: String) {
        viewModelScope.launch {
            reportErrors("Could not restore note.") {
                if (!repo.restore(noteId, System.currentTimeMillis())) notify("Restore needs a free note name.")
            }
        }
    }

    fun hardDelete(noteId: String) {
        viewModelScope.launch {
            reportErrors("Could not delete note.") {
                // A note restored after opening the dialog is no longer eligible for permanent deletion.
                if (repo.hardDelete(noteId)) autosave.cancel(noteId) else notify("The note is no longer in Trash.")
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

    private fun updateEditor(noteId: String, transform: EditorState.() -> EditorState) {
        _editor.value?.takeIf { it.noteId == noteId }?.let { _editor.value = it.transform() }
    }

    private fun notify(text: String, undoTrash: String? = null) {
        _notices.trySend(Notice(text, undoTrash))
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
        fun factory(repo: NoteRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { NoteViewModel(repo) }
        }
    }
}
