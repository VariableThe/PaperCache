import { createHash } from 'node:crypto'

export const VERSION = 1
export const MAX_NOTE_BYTES = 1024 * 1024
const revisionFields = [
  'format_version',
  'note_id',
  'parent_rev',
  'op',
  'path',
  'old_path',
  'content_hash',
  'content_length',
  'device_id',
  'created_at',
]
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/
export const digest = /^[0-9a-f]{64}$/
const milliseconds = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/
const invalidPart = /[\x00-\x1f\x7f\\:"*?<>|]/
const reserved = /^(con|prn|aux|nul|com[1-9¹²³]|lpt[1-9¹²³])(?:\.|$)/i

export function hash(bytes) {
  return createHash('sha256').update(bytes).digest('hex')
}

function match(regex, text) {
  return typeof text === 'string' && regex.test(text)
}

function isTimestamp(text) {
  return (
    match(milliseconds, text) &&
    !Number.isNaN(Date.parse(text)) &&
    new Date(text).toISOString() === text
  )
}

export function isPortableNotePath(id) {
  if (typeof id !== 'string' || !id.endsWith('.md') || id.length > 512 || !id.isWellFormed())
    return false
  const parts = id.split('/')
  return (
    parts.length <= 16 &&
    parts[0].toLowerCase() !== 'commands' &&
    parts.every(
      (part) =>
        part !== '' &&
        part === part.trim() &&
        !part.startsWith('.') &&
        !part.endsWith('.') &&
        Buffer.byteLength(part) <= 255 &&
        !invalidPart.test(part) &&
        !reserved.test(part)
    )
  )
}

export function readManifest(value) {
  if (value?.format_version !== VERSION) throw new Error('Unsupported vault format version.')
  if (!match(uuid, value.vault_id) || !isTimestamp(value.created_at))
    throw new Error('Invalid vault manifest.')
  return value
}

export function versionedRecord(value) {
  if (
    !value ||
    typeof value !== 'object' ||
    Object.keys(value).length !== revisionFields.length ||
    revisionFields.some((field) => !Object.hasOwn(value, field))
  )
    throw new Error('Invalid revision fields.')
  if (value.format_version !== VERSION) throw new Error('Unsupported revision version.')
  if (
    !match(uuid, value.note_id) ||
    !match(uuid, value.device_id) ||
    !isTimestamp(value.created_at) ||
    !isPortableNotePath(value.path) ||
    !(value.parent_rev === null || match(digest, value.parent_rev))
  ) {
    throw new Error('Invalid revision metadata or nonportable path.')
  }
  if (!Number.isSafeInteger(value.content_length) || value.content_length < 0) {
    throw new Error('Invalid content length.')
  }
  if (value.op === 'upsert') {
    if (!match(digest, value.content_hash) || value.old_path !== null)
      throw new Error('Invalid upsert record.')
  } else if (value.op === 'rename' || value.op === 'delete') {
    const pathMatchesOp =
      value.op === 'rename' ? isPortableNotePath(value.old_path) : value.old_path === null
    if (
      value.parent_rev === null ||
      value.content_length !== 0 ||
      value.content_hash !== null ||
      !pathMatchesOp
    )
      throw new Error('Invalid rename or tombstone record.')
  } else {
    throw new Error('Unknown revision operation.')
  }

  // Fixed struct field order; JSON.stringify and serde_json agree on valid Unicode strings
  // in this subset. Digest validation checks data integrity; it does not authenticate a peer.
  const record = Object.fromEntries(revisionFields.map((field) => [field, value[field]]))
  const id = hash(JSON.stringify(record))
  return { id, record }
}

function forkOrder(a, b) {
  const aDelete = a.record.op === 'delete'
  const bDelete = b.record.op === 'delete'
  if (aDelete !== bDelete) return aDelete ? -1 : 1
  return a.id < b.id ? -1 : a.id > b.id ? 1 : 0
}

export function replay(entries) {
  const known = new Map(entries.map((entry) => [entry.id, entry]))
  const roots = new Map()
  const children = new Map()
  const blocked = []
  for (const entry of known.values()) {
    const r = entry.record
    if (r.parent_rev === null) {
      if (!roots.has(r.note_id)) roots.set(r.note_id, [])
      roots.get(r.note_id).push(entry)
    } else {
      const parent = known.get(r.parent_rev)?.record
      if (!parent || parent.note_id !== r.note_id) {
        blocked.push({ kind: 'missing-or-invalid-parent', revision: entry.id, noteId: r.note_id })
        continue
      }
      if (
        r.op !== 'upsert' &&
        (parent.op === 'delete' ||
          (r.op === 'rename' && r.old_path !== parent.path) ||
          (r.op === 'delete' && r.path !== parent.path))
      ) {
        blocked.push({ kind: 'invalid-path-transition', revision: entry.id, noteId: r.note_id })
        continue
      }
      if (!children.has(r.parent_rev)) children.set(r.parent_rev, [])
      children.get(r.parent_rev).push(entry)
    }
  }

  const notes = []
  const conflicts = []
  const visited = new Set()
  function walkBranches(start) {
    const stack = [start]
    while (stack.length) {
      const next = stack.pop()
      if (visited.has(next.id)) continue
      visited.add(next.id)
      for (const child of children.get(next.id) ?? []) stack.push(child)
    }
  }

  for (const [id, first] of [...roots].sort(([a], [b]) => (a < b ? -1 : 1))) {
    let options = first
    let active = null
    while (options.length) {
      options.sort(forkOrder)
      const head = options[0]
      if (visited.has(head.id)) break
      visited.add(head.id)
      for (const fork of options.slice(1)) {
        conflicts.push({
          noteId: id,
          revision: fork.id,
          path: fork.record.path,
          op: fork.record.op,
        })
        walkBranches(fork)
      }
      const r = head.record
      active = {
        noteId: id,
        path: r.path,
        revision: head.id,
        contentHash:
          r.op === 'upsert' ? r.content_hash : r.op === 'delete' ? null : active?.contentHash,
        bytes: r.op === 'upsert' ? r.content_length : r.op === 'delete' ? 0 : active?.bytes,
        tombstone: r.op === 'delete',
      }
      options = children.get(head.id) ?? []
    }
    if (active) notes.push(active)
  }

  const blockedIds = new Set(blocked.map((item) => item.revision))
  for (const entry of known.values()) {
    if (!visited.has(entry.id) && !blockedIds.has(entry.id)) {
      blocked.push({
        kind: 'unreachable-revision',
        revision: entry.id,
        noteId: entry.record.note_id,
      })
    }
  }
  const paths = new Map()
  for (const note of notes) {
    if (note.tombstone) continue
    const key = note.path.toUpperCase().toLowerCase().normalize('NFC')
    if (paths.has(key)) blocked.push({ kind: 'note-path-collision', path: note.path })
    paths.set(key, note.path)
  }
  for (const [key, original] of paths) {
    const parts = key.split('/')
    for (let n = 1; n < parts.length; n++) {
      if (paths.has(parts.slice(0, n).join('/'))) {
        blocked.push({ kind: 'file-folder-collision', path: original })
        break
      }
    }
  }

  return { notes, conflicts, blocked }
}
