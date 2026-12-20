import * as fs from 'node:fs'
import * as os from 'node:os'
import * as path from 'node:path'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

import { MAX_NOTE_BYTES, openVault } from '../src/vault.js'

let temp: string
let dir: string
let vault: ReturnType<typeof openVault>

beforeEach(() => {
  temp = fs.mkdtempSync(path.join(os.tmpdir(), 'papercache-vault-'))
  dir = path.join(temp, 'vault')
  fs.mkdirSync(path.join(dir, 'work'), { recursive: true })
  fs.writeFileSync(path.join(dir, 'hello.md'), '# Hello\n\nWorld\n')
  fs.writeFileSync(path.join(dir, 'work', 'a.md'), 'apple and banana')
  fs.writeFileSync(path.join(dir, 'work', 'b.md'), 'just banana')
  vault = openVault(dir)
})

afterEach(() => fs.rmSync(temp, { recursive: true, force: true }))

describe('vault scope', () => {
  it('requires a dedicated, existing, absolute directory and never creates one', () => {
    const absent = path.join(temp, 'absent')
    for (const root of [
      undefined,
      '',
      'notes',
      absent,
      path.join(dir, 'hello.md'),
      path.parse(dir).root,
    ]) {
      expect(() => openVault(root)).toThrow()
    }
    expect(fs.existsSync(absent)).toBe(false)
  })

  it.each([
    '../escape.md',
    'work/../hello.md',
    'work/./b.md',
    'work//b.md',
    '/hello.md',
    'C:/hello.md',
    'C:hello.md',
    'work\\a.md',
    'a\0b.md',
    'nul.md',
    'work/b.md:stream.md',
    '',
    'work',
    'a'.repeat(4096) + '.md',
  ])('refuses invalid note ID %j', (id) => {
    expect(() => vault.readNote(id)).toThrow()
  })

  it('does not expose JSON, private files, command templates, assets or trash via any tool', () => {
    const hidden = [
      'window-state.json',
      'note.json',
      'token.txt',
      '.hidden.md',
      'work/.hidden.md',
      '.images/asset.md',
      '.audio/data.md',
      '.papercache-trash/deleted.md',
      'commands/prompt.md',
    ]
    for (const id of hidden) {
      fs.mkdirSync(path.dirname(path.join(dir, id)), { recursive: true })
      fs.writeFileSync(path.join(dir, id), 'secret')
      expect(() => vault.readNote(id)).toThrow()
    }
    expect(vault.listNotes().notes).toHaveLength(3)
    expect(vault.searchNotes('secret').hits).toHaveLength(0)
    for (const prefix of ['..', 'work/..', '/', '.images/', 'commands', 'COMMANDS/', '.hidden']) {
      expect(() => vault.listNotes(prefix)).toThrow()
    }
  })

  it('refuses linked folders, including links used as the configured root', () => {
    const outside = path.join(temp, 'outside')
    const link = path.join(dir, 'alias')
    fs.mkdirSync(outside)
    fs.writeFileSync(path.join(outside, 'private.md'), 'secret')
    fs.symlinkSync(outside, link, process.platform === 'win32' ? 'junction' : 'dir')
    expect(() => openVault(link)).toThrow()
    expect(() => vault.listNotes('alias/')).toThrow()
    expect(() => vault.readNote('alias/private.md')).toThrow()
    expect(vault.searchNotes('secret').hits).toHaveLength(0)
  })

  it.skipIf(process.platform === 'win32')('rejects symlinks even to files inside the vault', () => {
    fs.symlinkSync(path.join(dir, 'hello.md'), path.join(dir, 'alias.md'))
    expect(() => vault.readNote('alias.md')).toThrow()
    expect(vault.listNotes().notes).toHaveLength(3)
  })

  it('rejects hard-linked notes and non-regular files', () => {
    const outside = path.join(temp, 'outside.md')
    fs.writeFileSync(outside, 'secret')
    fs.linkSync(outside, path.join(dir, 'alias.md'))
    fs.mkdirSync(path.join(dir, 'folder.md'))
    expect(() => vault.readNote('alias.md')).toThrow()
    expect(() => vault.readNote('folder.md')).toThrow()
    expect(vault.listNotes().notes).toHaveLength(3)
    expect(vault.searchNotes('secret').hits).toHaveLength(0)
  })
})

describe('Markdown tools', () => {
  it('returns exact UTF-8 text and uses a byte limit, not a character limit', () => {
    expect(vault.readNote('hello.md')).toBe('# Hello\n\nWorld\n')
    const full = 'é'.repeat(MAX_NOTE_BYTES / 2)
    fs.writeFileSync(path.join(dir, 'full.md'), full)
    expect(vault.readNote('full.md')).toBe(full)
    fs.appendFileSync(path.join(dir, 'full.md'), 'x')
    expect(() => vault.readNote('full.md')).toThrow(/1 MiB/)
    expect(vault.listNotes().notes).toHaveLength(3)
    expect(vault.searchNotes('é').hits).toHaveLength(0)
  })

  it('lists recursive folders with exact folder boundaries and resumable offsets', () => {
    fs.mkdirSync(path.join(dir, 'work2'))
    fs.writeFileSync(path.join(dir, 'work2', 'other.md'), 'hello')
    const first = vault.listNotes('work/', 1)
    expect(first.notes[0]).toMatchObject({ id: 'work/a.md', bytes: 16 })
    expect(first.nextOffset).toBe(1)
    const last = vault.listNotes('work', 1, first.nextOffset!)
    expect(last.notes.map((note) => note.id)).toEqual(['work/b.md'])
    expect(last.nextOffset).toBeNull()
  })

  it('returns case-insensitive snippets with no duplicates across pages', () => {
    const first = vault.searchNotes('BANANA', 1)
    expect(first.hits).toEqual([{ id: 'work/a.md', snippet: 'apple and banana' }])
    expect(first.nextOffset).toBe(2)
    const last = vault.searchNotes('BANANA', 1, first.nextOffset!)
    expect(last.hits).toEqual([{ id: 'work/b.md', snippet: 'just banana' }])
    expect(last.nextOffset).toBeNull()
  })

  it('signals more results when the per-search scan budget is exhausted without a match', () => {
    for (let i = 0; i < 500; i++) fs.writeFileSync(path.join(dir, 'a' + i + '.md'), 'none')
    const page = vault.searchNotes('world')
    expect(page).toEqual({ hits: [], nextOffset: 500 })
    expect(vault.searchNotes('world', 1, page.nextOffset!).hits[0].id).toBe('hello.md')
  })
})
