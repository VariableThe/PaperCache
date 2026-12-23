import { StrictMode } from 'react'
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { invoke } from '@tauri-apps/api/core'
import { getVersion } from '@tauri-apps/api/app'
import { confirm } from '@tauri-apps/plugin-dialog'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import App from './App'
import { tauriApi } from './api'
import { useAppStore, type Note } from './store/useAppStore'

vi.mock('@tauri-apps/api/core', () => ({ invoke: vi.fn() }))
vi.mock('@tauri-apps/api/event', () => ({ listen: vi.fn().mockResolvedValue(() => {}) }))
vi.mock('@tauri-apps/plugin-dialog', () => ({ confirm: vi.fn().mockResolvedValue(true) }))

const a = { id: 'first.md', content: '!old', mtime: 1 }
const b = { id: 'second.md', content: 'keep', mtime: 2 }

function holdLoad() {
  let resolve!: (notes: Note[]) => void
  const pending = new Promise<Note[]>((done) => {
    resolve = done
  })
  vi.mocked(window.electronAPI.getNotes).mockReturnValueOnce(pending)
  return async (notes: Note[]) => act(async () => resolve(notes))
}

describe('Notebook lifecycle', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.mocked(getVersion).mockReset().mockResolvedValue('0.5.7')
    vi.mocked(window.electronAPI.getNotes).mockReset().mockResolvedValue([])
    vi.mocked(window.electronAPI.saveNote).mockReset().mockResolvedValue(true)
    vi.mocked(window.electronAPI.deleteNote).mockReset().mockResolvedValue(true)
    useAppStore.setState(useAppStore.getInitialState(), true)
    Element.prototype.scrollTo = vi.fn()
    Range.prototype.getClientRects = () => [] as unknown as DOMRectList
    Range.prototype.getBoundingClientRect = () => ({}) as DOMRect
  })

  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  it('does not accept edits or replace the saved selection while notes load', async () => {
    localStorage.setItem('papercache-last-open-note', b.id)
    const finish = holdLoad()
    render(<App />)
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('Loading notes')
    fireEvent.keyDown(window, { key: 'n', ctrlKey: true })
    expect(window.electronAPI.saveNote).not.toHaveBeenCalled()
    await finish([a, b])
    expect(screen.getByTitle('Click to rename')).toHaveTextContent(b.id)
    expect(screen.getByRole('textbox')).toHaveTextContent(b.content)
  })

  it('distinguishes an unreadable notebook from an empty one and can retry', async () => {
    vi.mocked(invoke).mockRejectedValueOnce(new Error('Read failed'))
    vi.mocked(window.electronAPI.getNotes)
      .mockImplementationOnce(tauriApi.getNotes)
      .mockResolvedValueOnce([b])
    render(<App />)
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not load notes')
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Retry' }))
    expect(await screen.findByRole('textbox')).toHaveTextContent(b.content)
  })

  it('ignores an earlier load completing after StrictMode remount', async () => {
    const late = holdLoad()
    vi.mocked(window.electronAPI.getNotes).mockResolvedValueOnce([b])
    render(
      <StrictMode>
        <App />
      </StrictMode>
    )
    expect(await screen.findByRole('textbox')).toHaveTextContent(b.content)
    await late([a])
    expect(screen.getByRole('textbox')).toHaveTextContent(b.content)
  })

  it('does not reopen a starter note after the user has already changed notes', async () => {
    let finish!: (version: string) => void
    vi.mocked(getVersion).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve
      })
    )
    const welcome = { ...a, id: 'Welcome.md' }
    vi.mocked(window.electronAPI.getNotes).mockResolvedValueOnce([a, b, welcome])
    render(<App />)
    await screen.findByText(a.id)
    act(() => useAppStore.getState().setCurrentNoteIndex(1))
    await act(async () => finish('1.0.0'))
    expect(screen.getByTitle('Click to rename')).toHaveTextContent(b.id)
    act(() => useAppStore.getState().setNotes([a, { ...b, content: 'changed' }, welcome]))
    expect(getVersion).toHaveBeenCalledOnce()
  })

  it('discards a title draft when a shortcut opens a different note at the same index', async () => {
    vi.mocked(window.electronAPI.getNotes).mockResolvedValueOnce([a])
    render(<App />)
    fireEvent.click(await screen.findByTitle('Click to rename'))
    const field = screen.getByDisplayValue(a.id)
    fireEvent.change(field, { target: { value: 'old draft' } })
    await act(async () => {
      fireEvent.keyDown(field, { key: 'n', ctrlKey: true })
    })
    expect(screen.queryByDisplayValue('old draft')).not.toBeInTheDocument()
    expect(screen.getByTitle('Click to rename')).toHaveTextContent('New Note')
    expect(window.electronAPI.renameNote).not.toHaveBeenCalled()
    expect(window.electronAPI.saveNote).toHaveBeenCalledExactlyOnceWith(expect.any(String), '')
    expect(useAppStore.getState().notes[1]).toEqual(a)
  })

  it('reserves distinct names for rapid creates without replacing an existing note', async () => {
    const stamp = 1700000000000
    const existing = { ...a, id: stamp + '.md' }
    vi.mocked(window.electronAPI.getNotes).mockResolvedValueOnce([existing])
    render(<App />)
    await waitFor(() => expect(useAppStore.getState().notes).toEqual([existing]))
    vi.spyOn(Date, 'now').mockReturnValue(stamp)
    await act(async () => {
      fireEvent.keyDown(window, { key: 'n', ctrlKey: true })
      fireEvent.keyDown(window, { key: 'n', ctrlKey: true })
    })
    expect(window.electronAPI.saveNote).not.toHaveBeenCalledWith(existing.id, '')
    expect(new Set(useAppStore.getState().notes.map((note) => note.id)).size).toBe(3)
  })

  it('offers a real note after deleting the last one, and never opens a failed creation', async () => {
    vi.mocked(window.electronAPI.getNotes).mockResolvedValueOnce([a])
    render(<App />)
    await screen.findByText(a.id)
    const editor = screen.getByRole('textbox')
    fireEvent.keyDown(editor, { key: 'p', ctrlKey: true })
    const input = screen.getByPlaceholderText('Search notes by content...')
    fireEvent.keyDown(input, { key: 'k', ctrlKey: true })
    expect(screen.getByRole('button', { name: 'Delete' })).toBeVisible()
    expect(screen.queryByText('Settings')).not.toBeInTheDocument()
    fireEvent.keyDown(input, { key: 'Enter' })
    const create = await screen.findByRole('button', { name: 'New note' })
    expect(confirm).toHaveBeenCalledOnce()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    vi.mocked(window.electronAPI.saveNote).mockRejectedValueOnce(new Error('Disk full'))
    fireEvent.click(create)
    expect(await screen.findByText(/Could not create note/)).toBeVisible()
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument()
    fireEvent.click(create)
    expect(await screen.findByRole('textbox')).toBeVisible()
    const id = useAppStore.getState().notes[0]!.id
    expect(id).toMatch(/^\d+\.md$/)
    expect(window.electronAPI.saveNote).toHaveBeenLastCalledWith(id, '')
  })

  it('opens desktop Settings from the app shortcut and reaches MCP over keyboard using fixed IPC', async () => {
    const script = '/Applications/PaperCache.app/Contents/Resources/mcp/papercache-mcp.cjs'
    const folder = '/tmp/synthetic MCP selection'
    vi.mocked(window.electronAPI.getNotes).mockResolvedValueOnce([b])
    vi.mocked(window.electronAPI.getMcpBundle).mockImplementationOnce(tauriApi.getMcpBundle)
    vi.mocked(window.electronAPI.chooseMcpFolder).mockImplementationOnce(tauriApi.chooseMcpFolder)
    vi.mocked(invoke)
      .mockResolvedValueOnce({ status: 'available', path: script })
      .mockResolvedValueOnce(folder)
    render(<App />)
    const editor = await screen.findByRole('textbox')
    editor.focus()
    fireEvent.keyDown(editor, { key: 'S', ctrlKey: true, shiftKey: true })
    const settings = screen.getByRole('dialog', { name: 'Settings' })
    const appearance = screen.getByRole('tab', { name: 'Appearance' })
    expect(appearance).toHaveFocus()
    expect(appearance).toHaveAttribute('aria-selected', 'true')
    expect(window.electronAPI.getMcpBundle).not.toHaveBeenCalled()
    fireEvent.keyDown(appearance, { key: 'ArrowRight' })
    fireEvent.keyDown(screen.getByRole('tab', { name: 'Shortcuts' }), { key: 'ArrowRight' })
    const mcp = screen.getByRole('tab', { name: 'MCP' })
    expect(mcp).toHaveFocus()
    expect(mcp).toHaveAttribute('aria-selected', 'true')
    expect(await screen.findByText(script)).toBeVisible()
    expect(invoke).toHaveBeenCalledWith('get_mcp_bundle')
    fireEvent.click(screen.getByRole('button', { name: 'Set up MCP' }))
    const pick = screen.getByRole('button', { name: 'Choose folder…' })
    fireEvent.click(pick)
    expect(await screen.findByText(folder)).toBeVisible()
    expect(invoke).toHaveBeenLastCalledWith('choose_mcp_folder')
    fireEvent.keyDown(pick, { key: 'N', ctrlKey: true })
    expect(window.electronAPI.saveNote).not.toHaveBeenCalled()
    const save = screen.getByRole('button', { name: 'Save Settings' })
    save.focus()
    fireEvent.keyDown(save, { key: 'Tab' })
    expect(mcp).toHaveFocus()
    fireEvent.keyDown(settings, { key: 'Escape' })
    expect(settings).not.toBeInTheDocument()
    expect(editor).toHaveFocus()
  })

  it('does not remove the active note on a failed editor delete', async () => {
    vi.mocked(window.electronAPI.getNotes).mockResolvedValueOnce([b])
    vi.mocked(window.electronAPI.deleteNote).mockResolvedValueOnce(false)
    render(<App />)
    await screen.findByText(b.id)
    const editor = screen.getByRole('textbox')
    fireEvent.keyDown(editor, { key: 'Backspace', keyCode: 8, ctrlKey: true })
    await waitFor(() => expect(window.electronAPI.deleteNote).toHaveBeenCalledWith(b.id))
    expect(screen.getByRole('textbox')).toHaveTextContent(b.content)
    expect(await screen.findByText(/Could not delete/)).toBeVisible()
  })
})
