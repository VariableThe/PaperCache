import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import * as fs from 'node:fs'
import * as os from 'node:os'
import * as path from 'node:path'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { decideExchange, makeBundle, verifyBundle } from './note-bundle.mjs'

const cli = fileURLToPath(new URL('./exchange.mjs', import.meta.url))
const noteId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
const vaultId = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
const deviceId = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc'
const createdAt = '2026-01-01T00:00:00.000Z'
const initial = makeBundle({
  path: 'notes/café.md',
  body: '# Café\r\nयोजना\n',
  noteId,
  vaultId,
  deviceId,
  createdAt,
})
const update = makeBundle({
  path: 'notes/café.md',
  body: 'Peer updated 🖊️\r\n',
  previous: initial,
  deviceId,
  createdAt: '2026-01-02T00:00:00.000Z',
})

function scratch(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'papercache-exchange-'))
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }))
  return dir
}

function invoke(dir, ...args) {
  const r = spawnSync(process.execPath, [cli, ...args], { cwd: dir, encoding: 'utf8' })
  return { status: r.status, report: r.stdout ? JSON.parse(r.stdout) : null, stderr: r.stderr }
}

test('wire-format bundle fixture is a reproducible single-note round trip', () => {
  const sample = JSON.parse(
    fs.readFileSync(new URL('./fixtures/note-bundle-v1.json', import.meta.url), 'utf8')
  )
  assert.deepEqual(verifyBundle(sample).bundle, update)
  const policy = decideExchange(sample, { base: initial, localBody: initial.body })
  assert.equal(policy.status, 'fast-forward')
  assert.equal(policy.info.vaultId, vaultId)
  assert.equal(policy.info.noteId, noteId)
  assert.equal(policy.info.path, 'notes/café.md')
  assert.equal(policy.info.size, Buffer.byteLength('Peer updated 🖊️\r\n'))
})

test('CLI prepares a desktop note and imports a later peer edit as a new exact copy', (t) => {
  const dir = scratch(t)
  fs.writeFileSync(path.join(dir, 'original.md'), '\ufeff# Café\r\nTail\n')
  const first = invoke(dir, 'start', 'original.md', 'origin.pc-note.json')
  assert.equal(first.status, 0, first.stderr)
  assert.equal(first.report.info.path, 'original.md')
  fs.writeFileSync(path.join(dir, 'peer.md'), 'नया text\r\n')
  assert.equal(
    invoke(dir, 'amend', 'origin.pc-note.json', 'peer.md', 'incoming.pc-note.json').status,
    0
  )
  const view = invoke(dir, 'preview', 'incoming.pc-note.json', 'origin.pc-note.json', 'original.md')
  assert.equal(view.report.status, 'fast-forward')
  assert.equal(view.report.info.noteId, first.report.info.noteId)
  assert.equal(view.report.info.vaultId, first.report.info.vaultId)
  assert.ok(!Object.hasOwn(view.report.info, 'body'))

  assert.equal(
    invoke(
      dir,
      'accept',
      'incoming.pc-note.json',
      first.report.info.head,
      'out.md',
      'origin.pc-note.json',
      'original.md'
    ).status,
    2
  )
  assert.equal(fs.existsSync(path.join(dir, 'out.md')), false)
  assert.equal(
    invoke(
      dir,
      'accept',
      'incoming.pc-note.json',
      view.report.info.head,
      'out.md',
      'origin.pc-note.json',
      'original.md'
    ).status,
    0
  )
  assert.equal(fs.readFileSync(path.join(dir, 'out.md'), 'utf8'), 'नया text\r\n')
  assert.equal(fs.readFileSync(path.join(dir, 'original.md'), 'utf8'), '\ufeff# Café\r\nTail\n')
  assert.equal(
    invoke(
      dir,
      'accept',
      'incoming.pc-note.json',
      view.report.info.head,
      'out.md',
      'origin.pc-note.json',
      'original.md'
    ).status,
    2
  )
})

test('CLI refuses a changed local body and preserves both files', (t) => {
  const dir = scratch(t)
  fs.writeFileSync(path.join(dir, 'before.json'), JSON.stringify(initial))
  fs.writeFileSync(path.join(dir, 'incoming.json'), JSON.stringify(update))
  fs.writeFileSync(path.join(dir, 'local.md'), 'Local edits are important.')
  const preview = invoke(dir, 'preview', 'incoming.json', 'before.json', 'local.md')
  assert.equal(preview.status, 1)
  assert.equal(preview.report.status, 'conflict')
  const apply = invoke(
    dir,
    'accept',
    'incoming.json',
    preview.report.info.head,
    'new.md',
    'before.json',
    'local.md'
  )
  assert.equal(apply.status, 1)
  assert.equal(fs.existsSync(path.join(dir, 'new.md')), false)
  assert.equal(fs.readFileSync(path.join(dir, 'local.md'), 'utf8'), 'Local edits are important.')
})

test('another vault or branch cannot silently replace a matching filename', () => {
  const fork = makeBundle({
    path: update.revisions[0].record.path,
    body: 'Local branch',
    previous: initial,
  })
  assert.equal(decideExchange(update, { base: fork, localBody: fork.body }).status, 'conflict')
  const another = makeBundle({ path: update.revisions[0].record.path, body: update.body })
  assert.equal(
    decideExchange(another, { base: initial, localBody: initial.body }).status,
    'conflict'
  )
  assert.equal(decideExchange(initial, { base: update, localBody: update.body }).status, 'older')
  assert.equal(decideExchange(update, { base: update, localBody: update.body }).status, 'same')
})

test('reading requires exact body and revision agreement with recognized bounds', () => {
  assert.throws(() => verifyBundle({ ...update, body: 'Wrong bytes' }), /bytes/)
  assert.throws(() => verifyBundle({ ...update, bundle_version: 2 }), /supported/)
  assert.throws(() => verifyBundle({ ...update, revisions: update.revisions.slice(1) }), /linear/)
  assert.throws(
    () => verifyBundle({ ...update, vault: { ...update.vault, extras: true } }),
    /supported/
  )
  assert.throws(() => makeBundle({ path: '../outside.md', body: '' }), /portable/)
  assert.throws(() => makeBundle({ path: 'too-big.md', body: 'x'.repeat(256 * 1024 + 1) }), /limit/)
  assert.throws(() => makeBundle({ path: 'note.md', body: '\ud800' }), /UTF-8/)
})

test('a completely new incoming note can be accepted with confirmation without a baseline', (t) => {
  const dir = scratch(t)
  fs.writeFileSync(path.join(dir, 'incoming.json'), JSON.stringify(update))
  const inspect = invoke(dir, 'preview', 'incoming.json')
  assert.equal(inspect.report.status, 'new')
  const r = invoke(dir, 'accept', 'incoming.json', inspect.report.info.head, 'independent.md')
  assert.equal(r.status, 0, r.stderr)
  assert.equal(fs.readFileSync(path.join(dir, 'independent.md'), 'utf8'), update.body)
})
