import { useLayoutEffect } from 'react'
import { getAutomaticNoteTitle, hasAutomaticNoteTitle } from '../lib/noteTitle'
import { flushNoteSave, renameNoteWithAutosave, scheduleNoteSave } from '../lib/noteAutosave'
import { useAppStore } from '../store/useAppStore'

export function NoteTitleBar() {
  const notes = useAppStore((state) => state.notes)
  const setNotes = useAppStore((state) => state.setNotes)
  const currentNoteIndex = useAppStore((state) => state.currentNoteIndex)
  const isRenaming = useAppStore((state) => state.isRenaming)
  const setIsRenaming = useAppStore((state) => state.setIsRenaming)
  const renameValue = useAppStore((state) => state.renameValue)
  const setRenameValue = useAppStore((state) => state.setRenameValue)

  const activeNote = notes[currentNoteIndex] || { id: 'note.md', content: '', mtime: 0 }

  const isAutoNamed = hasAutomaticNoteTitle(activeNote.id)
  const displayTitle = isAutoNamed
    ? getAutomaticNoteTitle(activeNote.content)
    : activeNote.id.split('/').pop()! || ''

  // A shortcut can open a different note without blurring the input, even
  // reusing index zero. Don't let the old draft follow the new selection.
  useLayoutEffect(() => {
    return () => setIsRenaming(false)
  }, [activeNote.id, setIsRenaming])

  const startRename = () => {
    setRenameValue(displayTitle)
    setIsRenaming(true)
  }

  const handleRenameSubmit = async () => {
    const state = useAppStore.getState()
    if (!state.isRenaming || state.notes[state.currentNoteIndex]?.id !== activeNote.id) return
    setIsRenaming(false)
    const newName = renameValue.trim()
    if (!newName || newName === displayTitle) return

    if (isAutoNamed && activeNote.content.trim() === '') {
      // An empty numeric note gets its title from its first line. Apply it
      // now, not after a slow write that could overwrite subsequent typing.
      const newContent = newName + '\n\n'
      setNotes((prev) =>
        prev.map((n) => (n.id === activeNote.id ? { ...n, content: newContent } : n))
      )
      scheduleNoteSave(activeNote.id)
      flushNoteSave(activeNote.id)
    } else {
      const parts = activeNote.id.split('/')
      parts.pop()
      const finalName = newName.endsWith('.md') ? newName : newName + '.md'
      parts.push(finalName)
      const newId = parts.join('/')

      try {
        await renameNoteWithAutosave(activeNote.id, newId)
      } catch (e) {
        // eslint-disable-next-line no-console
        console.error('Failed to rename note', e)
        useAppStore.getState().addToast({ message: `Could not rename note: ${e}`, type: 'error' })
      }
    }
  }

  const handleRenameKeyDown = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.nativeEvent.isComposing) return
    if (e.key === 'Enter') void handleRenameSubmit()
    if (e.key === 'Escape') setIsRenaming(false)
  }

  return (
    <div className="drag-region" data-tauri-drag-region>
      {isRenaming ? (
        <input
          className="rename-input"
          aria-label="Note title"
          data-tauri-drag-region="false"
          autoFocus
          value={renameValue}
          onChange={(e) => setRenameValue(e.target.value)}
          onBlur={handleRenameSubmit}
          onKeyDown={handleRenameKeyDown}
          onClick={(e) => e.stopPropagation()}
        />
      ) : (
        <button
          type="button"
          className="note-title"
          aria-label={'Rename ' + displayTitle}
          data-tauri-drag-region="false"
          onClick={(e) => {
            e.stopPropagation()
            startRename()
          }}
          title="Click to rename"
        >
          {displayTitle}
        </button>
      )}
    </div>
  )
}
