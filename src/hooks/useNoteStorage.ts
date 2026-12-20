import { useEffect, useState } from 'react'
import { useAppStore } from '../store/useAppStore'
import { createNote } from '../lib/noteActions'

const LAST_OPEN_NOTE = 'papercache-last-open-note'

export function useNoteStorage() {
  const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading')
  const activeId = useAppStore((state) => state.notes[state.currentNoteIndex]?.id)

  useEffect(() => {
    if (status !== 'loading') return
    let cancelled = false
    async function loadNotes() {
      try {
        const notes = await window.electronAPI.getNotes()
        if (cancelled) return
        let lastId: string | null = null
        try {
          lastId = localStorage.getItem(LAST_OPEN_NOTE)
        } catch {
          // A missing preference store must not hide an otherwise readable notebook.
        }
        const index = notes.findIndex((n) => n.id === lastId)
        useAppStore.setState({ notes, currentNoteIndex: Math.max(0, index) })
        setStatus('ready')
      } catch {
        if (!cancelled) setStatus('error')
      }
    }
    void loadNotes()
    return () => {
      cancelled = true
    }
  }, [status])

  useEffect(() => {
    if (status !== 'ready' || !activeId) return
    try {
      localStorage.setItem(LAST_OPEN_NOTE, activeId)
    } catch {
      // Remembering the selection is optional.
    }
  }, [status, activeId])

  useEffect(() => {
    if (status !== 'ready') return
    const handleOpenNote = (e: Event) => {
      const customEvent = e as CustomEvent
      let path = customEvent.detail.path.replace(/\\/g, '/')
      if (!path.endsWith('.md')) path += '.md'

      const { notes, setCurrentNoteIndex } = useAppStore.getState()
      const index = notes.findIndex((n) => n.id === path)
      if (index !== -1) setCurrentNoteIndex(index)
      else void createNote(path)
    }
    window.addEventListener('open-papercache-note', handleOpenNote)
    return () => window.removeEventListener('open-papercache-note', handleOpenNote)
  }, [status])

  return { status, retry: () => setStatus('loading') }
}
