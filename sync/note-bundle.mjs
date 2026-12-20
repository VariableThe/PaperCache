import { randomUUID } from 'node:crypto'
import { hash, isPortableNotePath, readManifest, versionedRecord } from './v1.mjs'

export const BUNDLE_MAX_BYTES = 2 * 1024 * 1024
export const BODY_MAX_BYTES = 256 * 1024
const HISTORY_LIMIT = 64

function hasKeys(value, keys) {
  return (
    value &&
    typeof value === 'object' &&
    !Array.isArray(value) &&
    Object.keys(value).length === keys.length &&
    keys.every((key) => Object.hasOwn(value, key))
  )
}

function canonicalPath(path) {
  if (!isPortableNotePath(path) || path !== path.normalize('NFC')) {
    throw new Error('Use a portable .md path.')
  }
  return path
}

function contentMetadata(body) {
  if (typeof body !== 'string' || !body.isWellFormed() || body.includes('\0')) {
    throw new Error('The bundle body must be UTF-8 text.')
  }
  const bytes = Buffer.from(body, 'utf8')
  if (bytes.length > BODY_MAX_BYTES) throw new Error('The note exceeds the 256 KiB preview limit.')
  return { size: bytes.length, digest: hash(bytes) }
}

export function verifyBundle(bundle) {
  if (
    !hasKeys(bundle, ['bundle_version', 'vault', 'revisions', 'body']) ||
    bundle.bundle_version !== 1 ||
    !hasKeys(bundle.vault, ['format_version', 'vault_id', 'created_at'])
  ) {
    throw new Error('This is not a supported PaperCache note bundle.')
  }
  const vault = readManifest(bundle.vault)
  const { size, digest } = contentMetadata(bundle.body)
  if (
    !Array.isArray(bundle.revisions) ||
    !bundle.revisions.length ||
    bundle.revisions.length > HISTORY_LIMIT
  ) {
    throw new Error('Missing or too many revisions in the bundle.')
  }

  let parent = null
  let noteId
  let path
  const records = bundle.revisions.map((entry) => {
    if (!hasKeys(entry, ['rev_id', 'record'])) throw new Error('Invalid bundle revision entry.')
    const { id, record } = versionedRecord(entry.record)
    if (
      id !== entry.rev_id ||
      record.parent_rev !== parent ||
      (parent && (record.note_id !== noteId || record.path !== path)) ||
      record.op !== 'upsert' ||
      record.content_length > BODY_MAX_BYTES
    ) {
      throw new Error('Bundle history is not a verified linear edit of one note.')
    }
    parent = id
    noteId = record.note_id
    path = canonicalPath(record.path)
    return { rev_id: id, record }
  })
  const latest = records.at(-1)
  if (latest.record.content_hash !== digest || latest.record.content_length !== size) {
    throw new Error('The note bytes do not match the final revision.')
  }
  return {
    bundle: { bundle_version: 1, vault, revisions: records, body: bundle.body },
    info: { vaultId: vault.vault_id, noteId, path, head: latest.rev_id, size, contentHash: digest },
  }
}

export function makeBundle({
  body,
  path,
  previous = null,
  noteId = randomUUID(),
  vaultId = randomUUID(),
  deviceId = randomUUID(),
  createdAt = new Date().toISOString(),
}) {
  const metadata = contentMetadata(body)
  const fixedPath = canonicalPath(path)
  const base = previous ? verifyBundle(previous) : null
  if (base && base.info.path !== fixedPath)
    throw new Error('Renames are not supported by this preview.')
  if (base && base.bundle.body === body) return base.bundle

  const vault = base?.bundle.vault ?? {
    format_version: 1,
    vault_id: vaultId,
    created_at: createdAt,
  }
  const { id, record } = versionedRecord({
    format_version: 1,
    note_id: base?.info.noteId ?? noteId,
    parent_rev: base?.info.head ?? null,
    op: 'upsert',
    path: fixedPath,
    old_path: null,
    content_hash: metadata.digest,
    content_length: metadata.size,
    device_id: deviceId,
    created_at: createdAt,
  })
  return verifyBundle({
    bundle_version: 1,
    vault,
    revisions: [...(base?.bundle.revisions ?? []), { rev_id: id, record }],
    body,
  }).bundle
}

/** No filename match counts as identity. No timestamps are used to choose content. */
export function decideExchange(incoming, { base = null, localBody = null } = {}) {
  const remote = verifyBundle(incoming)
  const info = remote.info
  if (base === null && localBody === null) return { status: 'new', info }
  if (base === null || localBody === null) {
    return {
      status: 'conflict',
      reason: 'Both the baseline bundle and local note are needed.',
      info,
    }
  }
  const local = verifyBundle(base)
  if (
    local.info.vaultId !== info.vaultId ||
    local.info.noteId !== info.noteId ||
    local.info.path !== info.path
  ) {
    return { status: 'conflict', reason: 'The bundle belongs to a different note or path.', info }
  }
  if (local.bundle.body !== localBody) {
    return {
      status: 'conflict',
      reason: 'Local text changed since the baseline. Keep both copies.',
      info,
    }
  }
  if (local.info.head === info.head) return { status: 'same', info }
  if (local.bundle.revisions.some((r) => r.rev_id === info.head)) return { status: 'older', info }
  if (!remote.bundle.revisions.some((r) => r.rev_id === local.info.head)) {
    return { status: 'conflict', reason: 'The histories diverged. Keep both copies.', info }
  }
  return { status: 'fast-forward', info }
}
