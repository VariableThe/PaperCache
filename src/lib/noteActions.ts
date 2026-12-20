import { confirm } from '@tauri-apps/plugin-dialog'
import { useAppStore, type Note } from '../store/useAppStore'

const creating = new Set<string>()

// A blank editor must already have a real backing note. Never put a failed
// creation into the list, where it would look indistinguishable from a save.
export async function createNote(path?: string, content = '') {
  const { notes } = useAppStore.getState()
  let stamp = Date.now()
  let id = path ?? stamp + '.md'
  if (path) {
    if (creating.has(id) || notes.some((n) => n.id === id)) return
  } else {
    while (creating.has(id) || notes.some((n) => n.id === id)) id = ++stamp + '.md'
  }

  creating.add(id)
  try {
    if (!(await window.electronAPI.saveNote(id, content))) throw new Error('Save refused')
    useAppStore.setState(({ notes }) => ({
      notes: [{ id, content, mtime: Date.now() }, ...notes],
      currentNoteIndex: 0,
    }))
  } catch {
    useAppStore
      .getState()
      .addToast({ type: 'error', message: 'Could not create note. Check storage and try again.' })
  } finally {
    creating.delete(id)
  }
}

// Search (keyboard and pointer) and the editor must agree on what survived.
// Re-read selection after the async dialog, and only remove confirmed writes.
export async function deleteNotes(notes: Note[], tag?: string): Promise<boolean> {
  const targets = notes.filter((note) => !note.id.startsWith('commands/'))
  if (!targets.length) {
    useAppStore
      .getState()
      .addToast({ type: 'warning', message: 'Command files cannot be deleted.' })
    return false
  }

  try {
    await window.electronAPI.setDialogOpen(true)
    try {
      const message = tag
        ? `Delete ${targets.length} notes containing tag ${tag}?`
        : 'Delete this note?'
      if (!(await confirm(message, { title: 'PaperCache', kind: 'warning' }))) return false
    } finally {
      await window.electronAPI.setDialogOpen(false)
    }

    for (const { id } of targets) {
      if (!(await window.electronAPI.deleteNote(id))) throw new Error('Delete refused')
      useAppStore.setState(({ notes, currentNoteIndex }) => {
        const activeId = notes[currentNoteIndex]?.id
        const remaining = notes.filter((n) => n.id !== id)
        const selected = remaining.findIndex((n) => n.id === activeId)
        return {
          notes: remaining,
          currentNoteIndex:
            selected >= 0
              ? selected
              : Math.max(0, Math.min(currentNoteIndex, remaining.length - 1)),
        }
      })
    }
    return true
  } catch {
    useAppStore.getState().addToast({
      type: 'error',
      message: tag
        ? 'Could not delete all notes. Check the remaining notes.'
        : 'Could not delete this note.',
    })
    return false
  }
}
