import { act, cleanup, render } from '@testing-library/react'
import { createRef, type RefObject } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAppStore, type Note } from '../store/useAppStore'
import { Editor, type EditorRef } from './Editor'

const alpha: Note = { id: 'alpha.md', content: 'alpha', mtime: 0 }
const beta: Note = { id: 'beta.md', content: 'beta', mtime: 0 }
const fresh: Note = { id: 'fresh.md', content: '', mtime: 0 }

function renderEditor() {
  const ref = createRef<EditorRef>()
  render(<Editor ref={ref} noteFontFamily="monospace" noteFontSize={100} noteFontWeight={400} />)
  return ref
}

function type(ref: RefObject<EditorRef | null>, at: number, text: string) {
  act(() => ref.current!.dispatch({ changes: { from: at, insert: text } }))
}

function setNotes(notes: Note[], currentNoteIndex = useAppStore.getState().currentNoteIndex) {
  act(() => useAppStore.setState({ notes, currentNoteIndex }))
}

const saveNote = () => vi.mocked(window.electronAPI.saveNote)

describe('Editor autosave', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    // jsdom has no layout or scrolling APIs; CodeMirror measures and the editor scrolls on switch.
    Element.prototype.scrollTo = vi.fn()
    Range.prototype.getClientRects = () => [] as unknown as DOMRectList
    Range.prototype.getBoundingClientRect = () => ({}) as DOMRect
    useAppStore.setState({ notes: [alpha, beta], currentNoteIndex: 0 })
  })

  afterEach(() => {
    cleanup()
    vi.useRealTimers()
  })

  it('saves an edit once the debounce elapses', () => {
    const ref = renderEditor()
    type(ref, alpha.content.length, ' edited')

    act(() => vi.advanceTimersByTime(499))
    expect(saveNote()).not.toHaveBeenCalled()
    act(() => vi.advanceTimersByTime(1))
    expect(saveNote()).toHaveBeenCalledWith('alpha.md', 'alpha edited')
  })

  it('saves an edit made just before switching to another note', () => {
    const ref = renderEditor()
    type(ref, alpha.content.length, ' edited')

    setNotes(useAppStore.getState().notes, 1)
    act(() => vi.advanceTimersByTime(1000))

    expect(saveNote()).toHaveBeenCalledWith('alpha.md', 'alpha edited')
  })

  it('keeps an edit when a new note opens at the same position and is typed into', () => {
    const ref = renderEditor()
    type(ref, alpha.content.length, ' edited')

    // In-app "new note" prepends a note and selects index 0, which was already selected.
    setNotes([fresh, ...useAppStore.getState().notes], 0)
    type(ref, 0, 'new')
    act(() => vi.advanceTimersByTime(1000))

    expect(saveNote()).toHaveBeenCalledWith('alpha.md', 'alpha edited')
    expect(saveNote()).toHaveBeenCalledWith('fresh.md', 'new')
  })

  it('does not write back a note deleted while its edit was pending', () => {
    const ref = renderEditor()
    type(ref, alpha.content.length, ' edited')

    // Deleting the first note keeps index 0, which now shows the next note.
    setNotes([beta], 0)
    act(() => vi.advanceTimersByTime(1000))

    expect(saveNote()).not.toHaveBeenCalledWith('alpha.md', expect.anything())
  })

  it('does not write back the last note when it is deleted while its edit was pending', () => {
    useAppStore.setState({ currentNoteIndex: 1 })
    const ref = renderEditor()
    type(ref, beta.content.length, ' edited')

    setNotes([alpha], 0)
    act(() => vi.advanceTimersByTime(1000))

    expect(saveNote()).not.toHaveBeenCalledWith('beta.md', expect.anything())
  })
})
