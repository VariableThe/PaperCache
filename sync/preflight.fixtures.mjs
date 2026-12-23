import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import * as fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import test from 'node:test'
import { compareVaults, inspectVault } from './preflight.mjs'
import { hash, replay, versionedRecord } from './v1.mjs'

const fixtures = fileURLToPath(new URL('./fixtures', import.meta.url))
const cli = fileURLToPath(new URL('./preflight.mjs', import.meta.url))
const fixtureManifest = JSON.parse(fs.readFileSync(path.join(fixtures, 'vault.json')))
const expected = JSON.parse(fs.readFileSync(path.join(fixtures, 'index.json')))
const noteId = Object.keys(expected.notes)[0]
const device = '11111111-1111-4111-8111-111111111111'
const original = fs.readFileSync(path.join(fixtures, 'notes', 'hello.md'))
const upstream = fs.readdirSync(path.join(fixtures, 'records')).map((name) => {
  const value = JSON.parse(fs.readFileSync(path.join(fixtures, 'records', name)))
  return { name, ...versionedRecord(value) }
})
const rootRev = upstream.find(({ record }) => record.parent_rev === null)

function snapshot(t, entries = [rootRev], content = original) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'papercache-sync-fixture-'))
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }))
  const layout = path.join(dir, '.papercache-sync')
  fs.mkdirSync(path.join(layout, 'records'), { recursive: true })
  fs.writeFileSync(path.join(dir, 'vault.json'), JSON.stringify(fixtureManifest))
  for (const { id, record } of entries) {
    fs.writeFileSync(path.join(layout, 'records', id + '.json'), JSON.stringify(record))
  }
  for (const n of replay(entries).notes) {
    if (!n.tombstone && content) {
      const dest = path.join(dir, 'notes', n.path)
      fs.mkdirSync(path.dirname(dest), { recursive: true })
      fs.writeFileSync(dest, content)
    }
  }
  return dir
}

function revision(op, overrides = {}) {
  return versionedRecord({
    format_version: 1,
    note_id: noteId,
    parent_rev: rootRev.id,
    op,
    path: rootRev.record.path,
    old_path: null,
    content_hash: op === 'upsert' ? hash(original) : null,
    content_length: op === 'upsert' ? original.length : 0,
    device_id: device,
    created_at: '2026-12-21T00:00:00.000Z',
    ...overrides,
  })
}

test('matches the upstream revision IDs and derives the same head regardless of order', () => {
  for (const { name, id } of upstream) assert.equal(name, id + '.json')
  const result = replay([...upstream].reverse().concat(upstream))
  assert.equal(result.notes.length, 1)
  assert.equal(result.notes[0].revision, expected.notes[noteId].head_rev)
  assert.equal(result.notes[0].path, expected.notes[noteId].path)
  assert.equal(result.conflicts.length, 1)
  assert.equal(result.blocked.length, 0)
})

test('real CLI checks portable Markdown without writing an index or emitting its body', (t) => {
  const dir = snapshot(t)
  const cached = path.join(dir, '.papercache-sync', 'index.json')
  const { status, stdout, stderr } = spawnSync(process.execPath, [cli, dir], { encoding: 'utf8' })
  assert.equal(status, 0, stderr)
  const report = JSON.parse(stdout)
  assert.equal(report.status, 'consistent')
  assert.equal(report.notes[0].bytes, original.length)
  assert.ok(!Object.hasOwn(report.notes[0], 'content'))
  assert.equal(fs.existsSync(cached), false)
  assert.deepEqual(fs.readFileSync(path.join(dir, 'notes', report.notes[0].path)), original)
})

test('a renamed head and its fork are reported using record ancestry, not index cache', (t) => {
  const dir = snapshot(t, upstream)
  const cache = path.join(dir, '.papercache-sync', 'index.json')
  fs.writeFileSync(cache, '{"format_version":1,"notes":{}}')
  const report = inspectVault(dir)
  assert.equal(report.cachedIndex, 'stale')
  assert.equal(report.status, 'needs-review')
  assert.equal(report.notes[0].path, 'notes/renamed.md')
  assert.equal(report.conflicts.length, 1)
  assert.equal(fs.readFileSync(cache, 'utf8'), '{"format_version":1,"notes":{}}')
})

test('only a tombstone counts as deletion, including edit/delete races', (t) => {
  const del = revision('delete')
  const report = inspectVault(snapshot(t, [rootRev, del, revision('upsert')], null))
  assert.equal(report.notes[0].tombstone, true)
  assert.equal(report.notes[0].revision, del.id)
  assert.equal(report.conflicts.length, 1)
  const missing = inspectVault(snapshot(t, [rootRev], null))
  assert.equal(missing.status, 'needs-review')
  assert.equal(missing.notes[0].tombstone, false)
  assert.equal(missing.problems[0].kind, 'note-not-readable')
})

test('missing parents and invalid rename path transitions are blocked', (t) => {
  const dangling = revision('upsert', { parent_rev: 'f'.repeat(64) })
  const rename = revision('rename', { old_path: 'wrong.md', path: 'new.md' })
  const report = inspectVault(snapshot(t, [rootRev, dangling, rename]))
  assert.equal(report.status, 'needs-review')
  assert.deepEqual(report.problems.map(({ kind }) => kind).sort(), [
    'invalid-path-transition',
    'missing-or-invalid-parent',
  ])
})

test('a tombstone for a different path cannot delete a note', (t) => {
  const wrong = revision('delete', { path: 'different.md' })
  const report = inspectVault(snapshot(t, [rootRev, wrong]))
  assert.equal(report.status, 'needs-review')
  assert.equal(report.notes[0].revision, rootRev.id)
  assert.equal(report.notes[0].tombstone, false)
  assert.equal(report.problems[0].kind, 'invalid-path-transition')
})

test('records with wrong names are not accepted and cannot delete notes', (t) => {
  const dir = snapshot(t)
  const recordFile = path.join(dir, '.papercache-sync', 'records', rootRev.id + '.json')
  fs.writeFileSync(recordFile, JSON.stringify(revision('delete').record))
  const report = inspectVault(dir)
  assert.equal(report.status, 'needs-review')
  assert.equal(report.notes.length, 0)
  assert.equal(report.problems[0].kind, 'unreadable-or-invalid-record')
  assert.equal(fs.existsSync(path.join(dir, 'notes', rootRev.record.path)), true)
})

test(
  'wrong note bytes and symlinks cannot pass verification',
  { skip: process.platform === 'win32' },
  (t) => {
    const dir = snapshot(t, [rootRev], Buffer.from('different'))
    const note = path.join(dir, 'notes', rootRev.record.path)
    assert.equal(inspectVault(dir).problems[0].kind, 'content-mismatch')
    fs.unlinkSync(note)
    fs.symlinkSync(path.join(fixtures, 'notes', 'hello.md'), note)
    assert.equal(inspectVault(dir).problems[0].kind, 'note-not-readable')
  }
)

test('a comparison only considers matching vault IDs and keeps absence explicitly unknown', (t) => {
  const local = inspectVault(snapshot(t))
  assert.equal(compareVaults(local, inspectVault(snapshot(t))).status, 'in-agreement')
  const empty = inspectVault(snapshot(t, [], null))
  const comparison = compareVaults(local, empty)
  assert.equal(comparison.status, 'needs-review')
  assert.deepEqual(comparison.onlyLocal, [rootRev.id])
  assert.deepEqual(comparison.onlyPeer, [])
  assert.match(comparison.deletionPolicy, /not evidence/)
  assert.throws(() => compareVaults(local, { ...empty, vaultId: device }), /Different vault IDs/)
})

test('unsupported vaults fail closed while unsafe revision paths fail before file access', (t) => {
  const dir = snapshot(t)
  fs.writeFileSync(
    path.join(dir, 'vault.json'),
    JSON.stringify({ ...fixtureManifest, format_version: 99 })
  )
  assert.throws(() => inspectVault(dir), /Unsupported vault format/)
  for (const file of ['../x.md', '/x.md', 'C:/x.md', 'commands/x.md', '.hidden/x.md']) {
    assert.throws(() => revision('upsert', { path: file }), /nonportable path/)
  }
})

test('separate note IDs cannot both claim the same portable path', (t) => {
  const newer = revision('upsert', {
    note_id: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb',
    parent_rev: null,
    path: rootRev.record.path.toUpperCase().replace(/\.MD$/, '.md'),
  })
  const report = inspectVault(snapshot(t, [rootRev, newer]))
  assert.ok(report.problems.some((problem) => problem.kind === 'note-path-collision'))
})
