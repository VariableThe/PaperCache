import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { createRef, type RefObject } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAppStore, type Note } from '../store/useAppStore'
import { Editor, type EditorRef } from './Editor'
import { NoteTitleBar } from './NoteTitleBar'

const alpha: Note = { id: 'alpha.md', content: 'alpha', mtime: 0 }
const beta: Note = { id: 'beta.md', content: 'beta', mtime: 0 }
const fresh: Note = { id: 'fresh.md', content: '', mtime: 0 }

function renderEditor(withTitleBar = false) {
  const ref = createRef<EditorRef>()
  render(
    <>
      {withTitleBar && <NoteTitleBar />}
      <Editor ref={ref} noteFontFamily="monospace" noteFontSize={100} noteFontWeight={400} />
    </>
  )
  return ref
}

function type(ref: RefObject<EditorRef | null>, at: number, text: string) {
  act(() => ref.current!.dispatch({ changes: { from: at, insert: text } }))
}

function setNotes(notes: Note[], currentNoteIndex = useAppStore.getState().currentNoteIndex) {
  act(() => useAppStore.setState({ notes, currentNoteIndex }))
}

const saveNote = () => vi.mocked(window.electronAPI.saveNote)
const renameNote = () => vi.mocked(window.electronAPI.renameNote)

async function renameTo(name: string) {
  fireEvent.click(screen.getByTitle('Click to rename'))
  const input = screen.getByDisplayValue(alpha.id)
  fireEvent.change(input, { target: { value: name } })
  await act(async () => {
    fireEvent.keyDown(input, { key: 'Enter' })
  })
}

function mockDisk() {
  const files = new Map([
    [alpha.id, alpha.content],
    [beta.id, beta.content],
  ])

  const write = (id: string, content: string) => {
    files.set(id, content)
    return true
  }
  const rename = (oldId: string, newId: string) => {
    const content = files.get(oldId)
    if (content === undefined) throw new Error('Missing note')
    if (files.has(newId)) throw new Error('A note with that name already exists')
    files.set(newId, content)
    files.delete(oldId)
    return true
  }

  saveNote().mockImplementation(async (id, content) => write(id, content))
  renameNote().mockImplementation(async (oldId, newId) => rename(oldId, newId))
  return { files, write, rename }
}

function pauseOperation<T extends unknown[]>(operation: (...args: T) => boolean) {
  let release!: () => void
  const paused = new Promise<void>((resolve) => {
    release = resolve
  })
  return {
    release,
    run: async (...args: T) => {
      await paused
      return operation(...args)
    },
  }
}

describe('Editor autosave', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    // jsdom has no layout or scrolling APIs; CodeMirror measures and the editor scrolls on switch.
    Element.prototype.scrollTo = vi.fn()
    Range.prototype.getClientRects = () => [] as unknown as DOMRectList
    Range.prototype.getBoundingClientRect = () => ({}) as DOMRect
    useAppStore.setState({
      notes: [alpha, beta],
      currentNoteIndex: 0,
      isRenaming: false,
      renameValue: '',
      toasts: [],
    })
  })

  afterEach(() => {
    cleanup()
    vi.useRealTimers()
    saveNote().mockReset().mockResolvedValue(true)
    renameNote().mockReset().mockResolvedValue(true)
    vi.restoreAllMocks()
  })

  it('renders a bare heading and preserves heading-like text inside fenced code', () => {
    const content = '#\nText\n\n~~~md\n# Not a heading\n~~~\n\n# Next'
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
    setNotes([{ ...alpha, content }], 0)
    const ref = renderEditor()
    act(() => ref.current!.dispatch({ selection: { anchor: content.length } }))
    expect(screen.getByText('#', { exact: true })).toBeInTheDocument()
    expect(screen.getByText(/# Not a heading/)).toBeInTheDocument()
    expect(consoleError).not.toHaveBeenCalled()
    expect(useAppStore.getState().notes[0]!.content).toBe(content)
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

  it('never overwrites typing with the delayed first title of an empty note', async () => {
    const blank = { ...fresh, id: '1234.md' }
    setNotes([blank])
    const { files, write } = mockDisk()
    const pending = pauseOperation(write)
    saveNote().mockImplementationOnce(pending.run)
    const ref = renderEditor(true)
    fireEvent.click(screen.getByTitle('Click to rename'))
    const input = screen.getByDisplayValue('New Note')
    fireEvent.change(input, { target: { value: 'Plans' } })
    await act(async () => {
      fireEvent.keyDown(input, { key: 'Enter' })
    })
    expect(saveNote()).toHaveBeenCalledWith(blank.id, 'Plans\n\n')
    expect(screen.getByRole('textbox')).toHaveTextContent('Plans')
    type(ref, 'Plans\n\n'.length, 'book a train')
    await act(async () => vi.advanceTimersByTime(500))
    expect(saveNote()).toHaveBeenCalledTimes(1)
    await act(async () => pending.release())
    expect(files.get(blank.id)).toBe('Plans\n\nbook a train')
    expect(useAppStore.getState().notes[0]?.content).toBe(files.get(blank.id))
  })

  it('moves the latest on-disk content when renamed before the debounce', async () => {
    const { files } = mockDisk()
    const ref = renderEditor(true)
    type(ref, alpha.content.length, ' edited')

    await renameTo('plans')

    expect(files.get('plans.md')).toBe('alpha edited')
    expect(files.has(alpha.id)).toBe(false)
    expect(useAppStore.getState().notes[0]?.id).toBe('plans.md')
  })

  it('waits for an in-flight write and persists queued edits before moving the file', async () => {
    const { files, write } = mockDisk()
    const pausedWrite = pauseOperation(write)
    saveNote().mockImplementationOnce(pausedWrite.run)
    const ref = renderEditor(true)
    type(ref, alpha.content.length, ' edited')
    act(() => vi.advanceTimersByTime(500))
    expect(saveNote()).toHaveBeenCalledWith(alpha.id, 'alpha edited')

    type(ref, 'alpha edited'.length, ' again')
    await renameTo('plans')
    expect(renameNote()).not.toHaveBeenCalled()

    await act(async () => pausedWrite.release())

    expect(files.get('plans.md')).toBe('alpha edited again')
    expect(files.has(alpha.id)).toBe(false)
    expect(renameNote()).toHaveBeenCalledTimes(1)
  })

  it('saves edits typed while the rename is in flight under the new name', async () => {
    const { files, rename } = mockDisk()
    const pausedRename = pauseOperation(rename)
    renameNote().mockImplementationOnce(pausedRename.run)
    const ref = renderEditor(true)
    type(ref, alpha.content.length, ' edited')
    await renameTo('plans')
    expect(renameNote()).toHaveBeenCalledTimes(1)

    type(ref, 'alpha edited'.length, ' while renaming')
    await act(async () => vi.advanceTimersByTime(1000))
    expect(saveNote()).toHaveBeenCalledTimes(1)

    await act(async () => pausedRename.release())

    expect(files.get('plans.md')).toBe('alpha edited while renaming')
    expect(files.has(alpha.id)).toBe(false)
  })

  it('keeps both notes and their contents when a rename into an occupied name fails', async () => {
    const { files } = mockDisk()
    vi.spyOn(console, 'error').mockImplementation(() => {})
    const ref = renderEditor(true)
    type(ref, alpha.content.length, ' edited')

    await renameTo('beta')
    await act(async () => vi.advanceTimersByTime(1000))

    expect(files.get(alpha.id)).toBe('alpha edited')
    expect(files.get(beta.id)).toBe('beta')
    expect(useAppStore.getState().notes.map((note) => note.id)).toEqual([alpha.id, beta.id])
    expect(useAppStore.getState().toasts[0]?.message).toContain('already exists')
  })

  it('does not move the file when the pending write fails', async () => {
    const { files } = mockDisk()
    saveNote().mockRejectedValueOnce(new Error('Disk full'))
    const ref = renderEditor(true)
    type(ref, alpha.content.length, ' edited')

    await renameTo('plans')

    expect(renameNote()).not.toHaveBeenCalled()
    expect(files.get(alpha.id)).toBe('alpha')
    expect(useAppStore.getState().notes[0]).toMatchObject({ id: alpha.id, content: 'alpha edited' })
    expect(useAppStore.getState().toasts[0]?.message).toContain('Disk full')

    await act(async () => vi.advanceTimersByTime(500))
    expect(files.get(alpha.id)).toBe('alpha edited')
  })
})
