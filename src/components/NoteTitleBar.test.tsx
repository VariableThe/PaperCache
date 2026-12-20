import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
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
