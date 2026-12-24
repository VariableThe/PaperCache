import * as fs from 'node:fs'
import * as os from 'node:os'
import * as path from 'node:path'

export const MAX_NOTE_BYTES = 1024 * 1024
export const MAX_LIST_LIMIT = 500
export const MAX_SEARCH_LIMIT = 100
const MAX_SEARCH_BYTES = 16 * MAX_NOTE_BYTES

interface NoteRef {
  id: string
  bytes: number
  mtimeMs: number
}

// Only these errors may reach the client. Native errors can include absolute paths.
export class VaultError extends Error {}

function allowedPart(name: string): boolean {
  return (
    name.length > 0 &&
    !name.startsWith('.') &&
    !/[\\/:\x00-\x1f\x7f]/.test(name) &&
    !/[ .]$/.test(name) &&
    !/^(con|nul|prn|aux|com\d|lpt\d)(\.|$)/i.test(name)
  )
}

function validPath(id: string): boolean {
  const parts = id.split('/')
  return (
    id.length <= 4096 &&
    parts.length <= 64 &&
    parts[0].toLowerCase() !== 'commands' &&
    parts.every(allowedPart)
  )
}

function unavailable(): never {
  throw new VaultError('Note or folder unavailable in this vault.')
}

/** Require an explicit local directory. Never create or guess the user's vault. */
export function openVault(directory: string | undefined) {
  if (
    !directory ||
    !path.isAbsolute(directory) ||
    (process.platform === 'win32' && !/^[A-Za-z]:[\\/]/.test(directory))
  ) {
    throw new VaultError('Set PAPERCACHE_VAULT to an existing local vault (absolute path).')
  }

  const root = fs.realpathSync.native(path.resolve(directory))
  if (
    root === path.parse(root).root ||
    root === path.resolve(os.homedir()) ||
    !fs.lstatSync(path.resolve(directory)).isDirectory()
  ) {
    throw new VaultError('Select a dedicated vault directory, not a link, home or disk root.')
  }

  // Check one component at a time: neither links nor aliases are valid note IDs.
  // A prefix is a complete folder name, not a lexical match ("work" != "work2").
  function checked(id: string, isFolder: boolean) {
    if (id && !validPath(id)) unavailable()
    if (!isFolder && !id.endsWith('.md')) unavailable()

    let file = root
    if (fs.realpathSync.native(file) !== file) unavailable()
    for (const part of id ? id.split('/') : []) {
      file = path.join(file, part)
      if (fs.lstatSync(file).isSymbolicLink() || fs.realpathSync.native(file) !== file)
        unavailable()
    }
    const stat = fs.lstatSync(file)
    if (isFolder ? !stat.isDirectory() : !stat.isFile() || stat.nlink !== 1) unavailable()
    if (!isFolder && stat.size > MAX_NOTE_BYTES) throw new VaultError('Note exceeds 1 MiB.')
    return { file, stat }
  }

  function* walk(folder: string): Generator<NoteRef> {
    const { file } = checked(folder, true)
    const entries = fs.readdirSync(file, { withFileTypes: true })
    entries.sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
    for (const entry of entries) {
      const id = folder ? folder + '/' + entry.name : entry.name
      if (!validPath(id)) continue
      try {
        if (entry.isDirectory()) {
          yield* walk(id)
        } else if (entry.isFile() && entry.name.endsWith('.md')) {
          const { stat } = checked(id, false)
          yield { id, bytes: stat.size, mtimeMs: stat.mtimeMs }
        }
      } catch {
        // A single inaccessible, oversized or concurrently removed entry is not fatal.
      }
    }
  }

  function readNote(id: string): string {
    const { file, stat } = checked(id, false)
    const { O_RDONLY, O_NOFOLLOW, O_NONBLOCK } = fs.constants
    const fd = fs.openSync(file, O_RDONLY | O_NOFOLLOW | O_NONBLOCK)
    try {
      // Check the opened file, then cap the actual read even if the file grows.
      const current = fs.fstatSync(fd)
      if (
        !current.isFile() ||
        current.nlink !== 1 ||
        current.dev !== stat.dev ||
        current.ino !== stat.ino ||
        current.size !== stat.size ||
        fs.realpathSync.native(file) !== file
      )
        unavailable()

      const bytes = Buffer.alloc(current.size)
      let offset = 0
      while (offset < bytes.length) {
        const count = fs.readSync(fd, bytes, offset, bytes.length - offset, null)
        if (!count) unavailable()
        offset += count
      }
      return new TextDecoder('utf-8', { fatal: true }).decode(bytes)
    } finally {
      fs.closeSync(fd)
    }
  }

  function listNotes(prefix = '', limit = 100, offset = 0) {
    if (prefix === '/') unavailable()
    const notes: NoteRef[] = []
    let index = 0
    for (const note of walk(prefix.replace(/\/$/, ''))) {
      if (index++ < offset) continue
      if (notes.length >= limit) return { notes, nextOffset: offset + notes.length }
      notes.push(note)
    }
    return { notes, nextOffset: null }
  }

  function searchNotes(query: string, limit = 20, offset = 0) {
    const hits: { id: string; snippet: string }[] = []
    const needle = query.toLowerCase()
    let index = 0
    let bytes = 0
    for (const note of walk('')) {
      if (index < offset) {
        index++
        continue
      }
      if (
        hits.length >= limit ||
        index - offset >= MAX_LIST_LIMIT ||
        bytes + note.bytes > MAX_SEARCH_BYTES
      )
        return { hits, nextOffset: index }

      index++
      bytes += note.bytes
      let content: string
      try {
        content = readNote(note.id)
      } catch {
        continue
      }
      const match = content.toLowerCase().indexOf(needle)
      // Match the filename/folder even when the words aren't in the note body.
      if (match === -1 && !note.id.toLowerCase().includes(needle)) continue
      const snippet =
        match === -1
          ? content.slice(0, 120)
          : content.slice(Math.max(0, match - 40), match + needle.length + 80)
      hits.push({ id: note.id, snippet })
    }
    return { hits, nextOffset: null }
  }

  return { listNotes, searchNotes, readNote }
}
