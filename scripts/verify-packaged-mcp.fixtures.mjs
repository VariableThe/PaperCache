import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { test } from 'node:test'

const verifier = fileURLToPath(new URL('./verify_packaged_mcp.py', import.meta.url))
const resource = 'mcp/papercache-mcp.cjs'
const mcpContents =
  '// PaperCache MCP requires Node.js 22 or newer.\n// 2026-07-28 PAPERCACHE_VAULT\nprocess.exit(97)\n'

function makeFile(path, text) {
  mkdirSync(dirname(path), { recursive: true })
  writeFileSync(path, text)
}

function checked(command, args) {
  const result = spawnSync(command, args, { encoding: 'utf8' })
  assert.ifError(result.error)
  assert.equal(result.status, 0, result.stderr)
}

test(
  'verify the resource in actual archive formats without executing it',
  { skip: process.platform !== 'linux' },
  () => {
    const dir = mkdtempSync(join(tmpdir(), 'papercache-packaged-mcp-'))
    try {
      const macPackage = join(dir, 'PaperCache_aarch64.app.tar.gz')
      const debPackage = join(dir, 'PaperCache_0.6.3_amd64.deb')
      const debRoot = join(dir, 'deb')
      const macFile = join(dir, 'PaperCache.app', 'Contents', 'Resources', resource)
      makeFile(macFile, mcpContents)
      makeFile(
        join(debRoot, 'DEBIAN', 'control'),
        'Package: papercache-fixture\nVersion: 0.6.3\nArchitecture: all\nMaintainer: Test <test@example.test>\nDescription: Offline MCP archive fixture\n',
      )
      const debFile = join(debRoot, 'usr', 'lib', 'PaperCache', resource)
      makeFile(debFile, mcpContents)
      const buildMac = () => checked('tar', ['-czf', macPackage, '-C', dir, 'PaperCache.app'])
      const buildDeb = () =>
        checked('dpkg-deb', ['--build', '--root-owner-group', debRoot, debPackage])
      const verify = () =>
        spawnSync('python3', [verifier, macPackage, debPackage], { encoding: 'utf8' })

      buildMac()
      buildDeb()
      const good = verify()
      assert.equal(good.status, 0, good.stderr)
      assert.match(good.stdout, /macOS.*\n.*Debian/)

      writeFileSync(macFile, 'not-an-mcp-program')
      buildMac()
      const wrongMac = verify()
      assert.equal(wrongMac.status, 1)
      assert.match(wrongMac.stderr, /not the expected MCP program/)

      writeFileSync(macFile, mcpContents)
      buildMac()
      rmSync(debFile)
      buildDeb()
      const missingDeb = verify()
      assert.equal(missingDeb.status, 1)
      assert.match(missingDeb.stderr, /Missing bundled MCP resource/)
    } finally {
      rmSync(dir, { recursive: true, force: true })
    }
  },
)
