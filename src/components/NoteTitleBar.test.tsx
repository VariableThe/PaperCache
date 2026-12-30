import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAppStore, type Note } from '../store/useAppStore'
import { NoteTitleBar } from './NoteTitleBar'

const ideas: Note = { id: 'ideas.md', content: '# Ideas', mtime: 0 }
const todo: Note = { id: 'todo.md', content: '# Todo', mtime: 0 }

function renameTo(name: string) {
  fireEvent.click(screen.getByTitle('Click to rename'))
  const input = screen.getByDisplayValue('ideas.md')
  fireEvent.change(input, { target: { value: name } })
  fireEvent.keyDown(input, { key: 'Enter' })
}

describe('NoteTitleBar rename', () => {
  beforeEach(() => {
    useAppStore.setState({
      notes: [ideas, todo],
      currentNoteIndex: 0,
      isRenaming: false,
      renameValue: '',
      toasts: [],
    })
  })

  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  it.each([
    ['', 'New Note'],
    ['# Work/Notes\nBody', 'Work/Notes'],
    ['## Project #42\nBody', 'Project #42'],
  ])('leaves an untouched generated title alone on blur: %s', async (content, title) => {
    const generated = { id: '1234.md', content, mtime: 0 }
    useAppStore.setState({ notes: [generated] })
    render(<NoteTitleBar />)
    fireEvent.click(screen.getByTitle('Click to rename'))
    await act(async () => {
      fireEvent.blur(screen.getByRole('textbox'))
    })
    expect(screen.getByTitle('Click to rename')).toHaveTextContent(title)
    expect(window.electronAPI.saveNote).not.toHaveBeenCalled()
    expect(window.electronAPI.renameNote).not.toHaveBeenCalled()
    expect(useAppStore.getState().notes).toEqual([generated])
  })

  it('keeps a manually named Markdown filename independent of the heading', () => {
    const manual = { id: '# Manual.md', content: '## Secondary heading', mtime: 0 }
    useAppStore.setState({ notes: [manual] })
    render(<NoteTitleBar />)
    expect(screen.getByRole('button', { name: 'Rename # Manual.md' })).toBeVisible()
    expect(useAppStore.getState().notes).toEqual([manual])
  })

  it('keeps a failed first title in the editor and explains why it is unsaved', async () => {
    useAppStore.setState({ notes: [{ id: '5678.md', content: '', mtime: 0 }] })
    vi.mocked(window.electronAPI.saveNote).mockRejectedValueOnce(new Error('Disk full'))
    render(<NoteTitleBar />)
    fireEvent.click(screen.getByTitle('Click to rename'))
    const field = screen.getByRole('textbox')
    fireEvent.change(field, { target: { value: 'Draft' } })
    await act(async () => {
      fireEvent.keyDown(field, { key: 'Enter' })
    })
    expect(useAppStore.getState().notes[0]?.content).toBe('Draft\n\n')
    expect(useAppStore.getState().toasts[0]?.message).toContain('Disk full')
  })

  it('exposes a keyboard button and named input, without submitting IME confirmation', async () => {
    render(<NoteTitleBar />)
    fireEvent.click(screen.getByRole('button', { name: 'Rename ideas.md' }))
    const input = screen.getByRole('textbox', { name: 'Note title' })
    expect(input).toHaveFocus()
    fireEvent.change(input, { target: { value: '新しい' } })
    await act(async () => {
      fireEvent.keyDown(input, { key: 'Enter', isComposing: true })
    })
    expect(input).toHaveFocus()
    fireEvent.keyDown(input, { key: 'Escape' })
    expect(window.electronAPI.renameNote).not.toHaveBeenCalled()
    expect(screen.getByTitle('Click to rename')).toHaveTextContent(ideas.id)
  })

  it('renames the note when the new name is free', async () => {
    render(<NoteTitleBar />)
    renameTo('plans')

    await waitFor(() => expect(useAppStore.getState().notes[0]!.id).toBe('plans.md'))
    expect(window.electronAPI.renameNote).toHaveBeenCalledTimes(1)
    expect(window.electronAPI.renameNote).toHaveBeenCalledWith('ideas.md', 'plans.md')
    expect(useAppStore.getState().toasts).toEqual([])
  })

  it('keeps the note and says why when the rename is refused', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {})
    vi.mocked(window.electronAPI.renameNote).mockRejectedValueOnce(
      'A note with that name already exists'
    )
    render(<NoteTitleBar />)
    renameTo('todo')

    await waitFor(() => expect(useAppStore.getState().toasts).toHaveLength(1))
    expect(useAppStore.getState().toasts[0]).toMatchObject({
      type: 'error',
      message: 'Could not rename note: A note with that name already exists',
    })
    expect(useAppStore.getState().notes.map((n) => n.id)).toEqual(['ideas.md', 'todo.md'])
  })
})
