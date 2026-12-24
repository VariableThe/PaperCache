// Test harness: CLI -> an isolated Android 35 emulator -> CLI. No real vaults.
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { fileURLToPath } from 'node:url'

const cli = fileURLToPath(new URL('./exchange.mjs', import.meta.url))
const [phase, dir, ...extra] = process.argv.slice(2)
assert.ok(dir && extra.length === 0 && ['prepare', 'verify'].includes(phase), 'Expected prepare|verify TEMP_DIRECTORY.')

const original = '# Desktop handoff\r\nCafé and योजना\n'
const edited = '# Android handoff\r\nReopened 📚\n'
const fork = 'A separate desktop edit\n'
const desktop = 'desktop-phone.md'
const outbound = 'to-phone.pc-note.json'
const inbound = 'from-phone.pc-note.json'
const branched = 'desktop-fork.pc-note.json'
const localFork = 'local-fork.md'
const result = 'accepted.md'
const noWrite = 'must-not-be-created.md'

function save(name, data) {
  writeFileSync(join(dir, name), data, { flag: 'wx', mode: 0o600 })
}

function read(name) {
  return readFileSync(join(dir, name), 'utf8')
}

function call(status, ...args) {
  const r = spawnSync(process.execPath, [cli, ...args], { cwd: dir, encoding: 'utf8' })
  assert.ifError(r.error)
  assert.equal(r.status, status, r.stderr || r.stdout)
  return r.stdout ? JSON.parse(r.stdout) : null
}

const absent = (name) => assert.throws(() => read(name), { code: 'ENOENT' })

if (phase === 'prepare') {
  save(desktop, original)
  save(localFork, fork)
  const base = call(0, 'start', desktop, outbound)
  assert.equal(base.info.path, desktop)
  const other = call(0, 'amend', outbound, localFork, branched)
  assert.equal(other.info.noteId, base.info.noteId)
  assert.notEqual(other.info.head, base.info.head)
  console.log('Desktop CLI produced the synthetic bundle and a separate branch.')
} else {
  const out = call(0, 'preview', outbound)
  const received = call(0, 'preview', inbound, outbound, desktop)
  assert.equal(received.status, 'fast-forward')
  for (const key of ['noteId', 'vaultId', 'path']) assert.equal(received.info[key], out.info[key])
  assert.notEqual(received.info.head, out.info.head)
  assert.equal(received.info.size, Buffer.byteLength(edited))

  call(2, 'accept', inbound, out.info.head, noWrite, outbound, desktop)
  absent(noWrite)
  assert.equal(call(1, 'preview', inbound, outbound, localFork).status, 'conflict')
  assert.equal(call(1, 'preview', inbound, branched, localFork).status, 'conflict')
  assert.equal(call(1, 'accept', inbound, received.info.head, noWrite, branched, localFork).status, 'conflict')
  absent(noWrite)

  assert.equal(call(0, 'accept', inbound, received.info.head, result, outbound, desktop).status, 'saved-new-copy')
  assert.equal(read(result), edited)
  assert.equal(read(desktop), original)
  assert.equal(read(localFork), fork)

  assert.equal(call(0, 'preview', inbound, inbound, result).status, 'same')
  assert.equal(call(1, 'accept', inbound, received.info.head, noWrite, inbound, result).status, 'same')
  assert.equal(call(0, 'preview', outbound, inbound, result).status, 'older')
  assert.equal(call(1, 'accept', outbound, out.info.head, noWrite, inbound, result).status, 'older')
  absent(noWrite)
  call(2, 'accept', inbound, received.info.head, desktop, outbound, desktop)
  assert.equal(read(desktop), original)
  console.log('Desktop CLI accepted the Android edit only as a new copy; divergence, replays and overwrites were blocked.')
}
