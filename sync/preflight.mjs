#!/usr/bin/env node
import * as fs from 'node:fs'
import * as path from 'node:path'
import { pathToFileURL } from 'node:url'
import { digest, hash, MAX_NOTE_BYTES, readManifest, replay, versionedRecord } from './v1.mjs'

const RECORD_LIMIT = 5_000
const RECORD_BYTES = 8 * 1024
const CONTENT_BUDGET = 64 * MAX_NOTE_BYTES
const layout = '.papercache-sync'
const decoder = new TextDecoder('utf-8', { fatal: true })

function absoluteRoot(directory) {
  if (!directory) throw new Error('Choose an explicit local sync folder snapshot.')
  const requested = path.resolve(directory)
  if (!fs.lstatSync(requested).isDirectory()) throw new Error('Use a local directory, not a link.')
  const root = fs.realpathSync.native(requested)
  if (path.parse(root).root === root)
    throw new Error('Use a dedicated sync folder, not a disk root.')
  return root
}

function checked(root, parts, isDirectory) {
  let candidate = root
  if (fs.realpathSync.native(root) !== root) throw new Error('Folder moved.')
  for (const part of parts) {
    if (!part || part === '.' || part === '..' || /[/\\:\x00]/.test(part))
      throw new Error('Unsafe path.')
    candidate = path.join(candidate, part)
    if (
      fs.lstatSync(candidate).isSymbolicLink() ||
      fs.realpathSync.native(candidate) !== candidate
    ) {
      throw new Error('Linked paths are not supported.')
    }
  }
  const stat = fs.lstatSync(candidate)
  if (isDirectory ? !stat.isDirectory() : !stat.isFile() || stat.nlink !== 1) {
    throw new Error('Unsupported file type.')
  }
  return { candidate, stat }
}

function read(root, parts, maxBytes) {
  const { candidate, stat } = checked(root, parts, false)
  if (stat.size > maxBytes) throw new Error('File exceeds preview bounds.')
  const fd = fs.openSync(
    candidate,
    fs.constants.O_RDONLY | fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK
  )
  try {
    const current = fs.fstatSync(fd)
    if (
      !current.isFile() ||
      current.nlink !== 1 ||
      current.dev !== stat.dev ||
      current.ino !== stat.ino ||
      current.size !== stat.size ||
      fs.realpathSync.native(candidate) !== candidate
    )
      throw new Error('File changed.')
    const bytes = Buffer.alloc(stat.size)
    let offset = 0
    while (offset < bytes.length) {
      const n = fs.readSync(fd, bytes, offset, bytes.length - offset, null)
      if (!n) throw new Error('File changed.')
      offset += n
    }
    const end = fs.fstatSync(fd)
    if (end.size !== stat.size || end.mtimeMs !== stat.mtimeMs) throw new Error('File changed.')
    return bytes
  } finally {
    fs.closeSync(fd)
  }
}

function json(root, parts, maxBytes = RECORD_BYTES) {
  return JSON.parse(decoder.decode(read(root, parts, maxBytes)))
}

function sameIndex(candidate, notes) {
  if (
    candidate?.format_version !== 1 ||
    !candidate.notes ||
    Object.keys(candidate.notes).length !== notes.length
  )
    return false
  return notes.every((row) => {
    const old = candidate.notes[row.noteId]
    return (
      old &&
      old.path === row.path &&
      old.head_rev === row.revision &&
      old.deleted === row.tombstone &&
      old.content_hash === row.contentHash
    )
  })
}

export function inspectVault(directory) {
  const root = absoluteRoot(directory)
  const manifest = readManifest(json(root, ['vault.json']))
  const recordsDir = fs.opendirSync(checked(root, [layout, 'records'], true).candidate)
  const files = []
  try {
    for (let entry; (entry = recordsDir.readSync()); ) {
      if (files.length >= RECORD_LIMIT) throw new Error('Too many record files for one preview.')
      files.push(entry.name)
    }
  } finally {
    recordsDir.closeSync()
  }
  const entries = []
  const problems = []
  for (const name of files.sort()) {
    if (!name.endsWith('.json')) continue
    try {
      if (!digest.test(name.slice(0, -5))) throw new Error('Unexpected revision filename.')
      const entry = versionedRecord(json(root, [layout, 'records', name]))
      if (entry.id + '.json' !== name)
        throw new Error('Record did not match expected content address.')
      entries.push(entry)
    } catch {
      problems.push({ kind: 'unreadable-or-invalid-record', file: name })
    }
  }
  const { notes, conflicts, blocked } = replay(entries)
  problems.push(...blocked)
  let budget = CONTENT_BUDGET
  for (const note of notes) {
    if (note.tombstone) continue
    if (note.bytes > MAX_NOTE_BYTES || note.bytes > budget) {
      problems.push({ kind: 'verification-limit', noteId: note.noteId, path: note.path })
      continue
    }
    try {
      const content = read(
        root,
        ['notes', ...note.path.split('/')],
        Math.min(MAX_NOTE_BYTES, budget)
      )
      budget -= content.length
      if (content.length !== note.bytes || hash(content) !== note.contentHash) {
        problems.push({ kind: 'content-mismatch', noteId: note.noteId, path: note.path })
      } else {
        decoder.decode(content) // Validate UTF-8, but never return the note text.
      }
    } catch {
      problems.push({ kind: 'note-not-readable', noteId: note.noteId, path: note.path })
    }
  }
  let cachedIndex = 'absent-or-unusable'
  try {
    cachedIndex = sameIndex(json(root, [layout, 'index.json'], 8 * MAX_NOTE_BYTES), notes)
      ? 'matches'
      : 'stale'
  } catch {
    // No repair: immutable records, not the index cache, determine the result.
  }
  return {
    formatVersion: 1,
    vaultId: manifest.vault_id,
    status: problems.length || conflicts.length ? 'needs-review' : 'consistent',
    cachedIndex,
    notes,
    conflicts,
    problems,
    revisions: entries.map((entry) => entry.id),
  }
}

export function compareVaults(local, peer) {
  if (local.vaultId !== peer.vaultId)
    throw new Error('Different vault IDs; do not combine these folders.')
  const localIds = new Set(local.revisions)
  const peerIds = new Set(peer.revisions)
  const onlyLocal = local.revisions.filter((id) => !peerIds.has(id))
  const onlyPeer = peer.revisions.filter((id) => !localIds.has(id))
  const peerHeads = new Map(peer.notes.map(({ noteId, revision }) => [noteId, revision]))
  const differentKnownHeads = local.notes
    .filter((n) => peerHeads.has(n.noteId) && peerHeads.get(n.noteId) !== n.revision)
    .map((n) => n.noteId)
  return {
    status:
      local.status === 'consistent' &&
      peer.status === 'consistent' &&
      !onlyLocal.length &&
      !onlyPeer.length
        ? 'in-agreement'
        : 'needs-review',
    onlyLocal,
    onlyPeer,
    differentKnownHeads,
    deletionPolicy: 'Absence of a file or record is not evidence of deletion.',
  }
}

function cli(dirs) {
  if (dirs.length < 1 || dirs.length > 2 || dirs.some((arg) => arg.startsWith('-'))) {
    console.error('Usage: node sync/preflight.mjs /path/to/copied-sync-folder [/path/to/peer-copy]')
    return 2
  }
  try {
    const local = inspectVault(dirs[0])
    const peer = dirs.length === 2 ? inspectVault(dirs[1]) : null
    const comparison = peer ? compareVaults(local, peer) : null
    console.log(JSON.stringify(peer ? { local, peer, comparison } : local, null, 2))
    return local.status === 'consistent' && (!comparison || comparison.status === 'in-agreement')
      ? 0
      : 1
  } catch (error) {
    // Native file errors may include real paths; do not print them.
    const actionable = !error?.code && error instanceof Error && !(error instanceof SyntaxError)
    console.error(actionable ? error.message : 'Could not inspect the selected sync folder.')
    return 2
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) {
  process.exitCode = cli(process.argv.slice(2))
}
