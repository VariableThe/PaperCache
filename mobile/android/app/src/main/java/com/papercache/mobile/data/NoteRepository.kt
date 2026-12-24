package com.papercache.mobile.data

import com.papercache.mobile.util.NoteFiles
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NoteRepository(private val dao: NoteDao) {
    companion object {
        // All path-claiming operations share this lock, including across repository instances.
        private val pathMutex = Mutex()
        internal suspend fun <T> withPathClaims(action: suspend () -> T): T = pathMutex.withLock { action() }
    }

    val trashedNotes: Flow<List<Note>> = dao.observeTrashedNotes()
    fun search(query: String): Flow<List<Note>> =
        if (query.isBlank()) dao.observeActiveNotes() else dao.search(query)

    suspend fun get(noteId: String): Note? = dao.get(noteId)

    internal suspend fun softDelete(noteId: String, mtime: Long, expected: NoteStamp, draft: String? = null): Boolean =
        dao.softDelete(noteId, mtime, expected.epoch, expected.content, draft) > 0

    suspend fun restore(noteId: String, mtime: Long, expectedEpoch: Long): Boolean = pathMutex.withLock {
        val note = dao.get(noteId) ?: return@withLock false
        if (!note.deleted || note.writeEpoch != expectedEpoch || pathOccupied(note.path)) return@withLock false
        dao.restoreIfFree(noteId, mtime, expectedEpoch) > 0
    }

    suspend fun hardDelete(noteId: String, expectedEpoch: Long): Boolean =
        dao.hardDelete(noteId, expectedEpoch) > 0

    /** Only the matching editable snapshot can be saved. A retry must not adopt a newer epoch. */
    internal suspend fun saveActiveContent(noteId: String, content: String, mtime: Long, expected: NoteStamp): Boolean =
        dao.saveActiveContent(noteId, content, mtime, expected.epoch, expected.content) > 0

    suspend fun createUntitled(noteId: String, content: String, mtime: Long): String =
        createCopy(noteId, "Untitled.md", content, mtime)

    /** Always insert a new identity; never replace an existing note or revive one in Trash. */
    suspend fun createCopy(noteId: String, requested: String, content: String, mtime: Long): String =
        pathMutex.withLock { insertCopyUnderPathClaim(noteId, requested, content, mtime) }

    /** Caller already holds withPathClaims, e.g. when atomically consuming a recovery receipt. */
    internal suspend fun insertCopyUnderPathClaim(noteId: String, requested: String, content: String, mtime: Long): String {
        val path = availablePath(NoteFiles.toMarkdownPath(requested) ?: "Imported note.md")
        dao.insert(Note(noteId = noteId, path = path, content = content, mtime = mtime))
        return path
    }

    suspend fun renameIfFree(noteId: String, newPath: String, mtime: Long): Boolean =
        pathMutex.withLock {
            val canonicalPath = NoteFiles.toMarkdownPath(newPath) ?: return@withLock false
            val existing = dao.get(noteId) ?: return@withLock false
            if (existing.deleted) return@withLock false
            if (existing.path == canonicalPath) return@withLock true
            if (pathOccupied(canonicalPath, existing.path)) return@withLock false
            dao.renameIfFree(noteId, canonicalPath, mtime) > 0
        }

    suspend fun nextUntitledPath(): String = availablePath("Untitled.md")

    private suspend fun pathOccupied(path: String, excluding: String? = null): Boolean {
        val wanted = NoteFiles.collisionKey(path)
        // Filter before folding so a case-only rename of the same row is allowed.
        return dao.activePaths().any { it != excluding && NoteFiles.collisionKey(it) == wanted }
    }

    private suspend fun availablePath(preferred: String): String {
        val taken = dao.activePaths().map(NoteFiles::collisionKey).toHashSet()
        if (NoteFiles.collisionKey(preferred) !in taken) return preferred
        val folder = preferred.substringBeforeLast('/', "")
        val stem = preferred.substringAfterLast('/').removeSuffix(".md")
        for (i in 2..(taken.size + 2)) {
            val leaf = stem.take(55) + " ($i).md"
            val candidate = if (folder.isEmpty()) leaf else "$folder/$leaf"
            val portable = NoteFiles.toMarkdownPath(candidate)
            if (portable != null) {
                if (NoteFiles.collisionKey(portable) !in taken) return portable
            } else {
                // Fall back only for an unrepresentably long or malformed original name.
                val fallback = "Imported note ($i).md"
                if (NoteFiles.collisionKey(fallback) !in taken) return fallback
            }
        }
        error("No available note name")
    }
}
