import { useAppStore } from '../store/useAppStore'

const SAVE_DEBOUNCE_MS = 500

interface NoteSaveState {
  dirty: boolean
  renaming: boolean
  timer?: ReturnType<typeof setTimeout>
  writing?: Promise<void>
}

const noteSaves = new Map<string, NoteSaveState>()

function getSaveState(id: string) {
  const existing = noteSaves.get(id)
  if (existing) return existing
  const state: NoteSaveState = { dirty: false, renaming: false }
  noteSaves.set(id, state)
  return state
}

function stopTimer(state: NoteSaveState) {
  if (state.timer !== undefined) clearTimeout(state.timer)
  state.timer = undefined
}

function releaseIdleState(id: string, state: NoteSaveState) {
  if (!state.dirty && !state.writing && !state.renaming && noteSaves.get(id) === state) {
    noteSaves.delete(id)
  }
}

async function writePendingEdits(id: string, state: NoteSaveState) {
  while (state.dirty) {
    stopTimer(state)
    state.dirty = false
    const note = useAppStore.getState().notes.find((n) => n.id === id)
    if (!note) return // Don't recreate a note removed since the edit.

    try {
      const saved = await window.electronAPI.saveNote(id, note.content)
      if (!saved) throw new Error('The save did not complete')
    } catch (error) {
      state.dirty = true
      throw error
    }
  }
}

function flush(id: string, state: NoteSaveState) {
  state.writing ??= writePendingEdits(id, state).finally(() => {
    state.writing = undefined
    releaseIdleState(id, state)
  })
  return state.writing
}

export function flushNoteSave(id: string) {
  const state = noteSaves.get(id)
  if (!state || state.renaming || state.writing) return
  void flush(id, state).catch((error: unknown) => {
    useAppStore.getState().addToast({ message: `Could not save note: ${error}`, type: 'error' })
  })
}

export function scheduleNoteSave(id: string) {
  const state = getSaveState(id)
  state.dirty = true
  stopTimer(state)
  if (!state.renaming) state.timer = setTimeout(() => flushNoteSave(id), SAVE_DEBOUNCE_MS)
}

export async function renameNoteWithAutosave(oldId: string, newId: string) {
  if (oldId === newId) return

  const state = getSaveState(oldId)
  if (state.renaming) return
  state.renaming = true
  stopTimer(state)

  try {
    // Wait for any earlier write as well as edits still in the debounce window.
    do {
      await flush(oldId, state)
    } while (state.dirty)

    if (!useAppStore.getState().notes.some((note) => note.id === oldId)) return
    if (!(await window.electronAPI.renameNote(oldId, newId))) return

    useAppStore
      .getState()
      .setNotes((notes) => notes.map((note) => (note.id === oldId ? { ...note, id: newId } : note)))

    // An edit made while the rename IPC was in flight belongs to the new name.
    if (state.dirty) {
      state.dirty = false
      scheduleNoteSave(newId)
      flushNoteSave(newId)
    }
  } finally {
    state.renaming = false
    if (state.dirty) scheduleNoteSave(oldId)
    else releaseIdleState(oldId, state)
  }
}
