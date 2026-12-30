import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { checkMacReleaseConfig, checkSignatureDetails, verifyMacReleaseApp } from './macos-release.mjs'

const identity = 'Developer ID Application: Fixture Developer (TESTABCD12)'
const config = {
  PAPERCACHE_MACOS_RELEASE_ENABLED: 'true',
  APPLE_CERTIFICATE: 'fixture-cert',
  APPLE_CERTIFICATE_PASSWORD: 'fixture-cert-password',
  APPLE_SIGNING_IDENTITY: identity,
  APPLE_TEAM_ID: 'TESTABCD12',
  APPLE_ID: 'fixture@example.invalid',
  APPLE_PASSWORD: 'fixture-notary-password',
  TAURI_SIGNING_PRIVATE_KEY: 'fixture-updater-key',
}
const signature = [
  'CodeDirectory v=20500 size=400 flags=0x10000(runtime) hashes=15+7 location=embedded',
  'Authority=' + identity,
  'Authority=Developer ID Certification Authority',
  'Timestamp=Dec 21, 2026 at 09:30:00',
  'TeamIdentifier=TESTABCD12',
].join('\n')

test('distribution is deliberately enabled and requires separate updater and Apple inputs', () => {
  assert.doesNotThrow(() => checkMacReleaseConfig(config))
  assert.throws(() => checkMacReleaseConfig({ ...config, PAPERCACHE_MACOS_RELEASE_ENABLED: '' }), /disabled/)
  for (const name of ['APPLE_CERTIFICATE', 'APPLE_CERTIFICATE_PASSWORD', 'APPLE_PASSWORD', 'APPLE_ID', 'TAURI_SIGNING_PRIVATE_KEY']) {
    assert.throws(() => checkMacReleaseConfig({ ...config, [name]: ' ' }), new RegExp(name))
  }
})

test('ad hoc, wrong Apple certificate type and mismatched teams cannot be selected', () => {
  for (const id of ['-', 'Apple Development: Fixture Developer (TESTABCD12)', 'Developer ID Application: Other (OTHERTEAM1)']) {
    assert.throws(() => checkMacReleaseConfig({ ...config, APPLE_SIGNING_IDENTITY: id }), /Developer ID Application/)
  }
  assert.throws(() => checkMacReleaseConfig({ ...config, APPLE_TEAM_ID: 'SHORT' }), /team ID/)
})

test('the Tauri config has one macOS block, with hardened runtime and no built-in signing identity', () => {
  const text = readFileSync(new URL('../src-tauri/tauri.conf.json', import.meta.url), 'utf8')
  // JSON.parse keeps the last duplicate, so a clean merge can silently restore ad hoc signing.
  for (const key of ['macOS', 'hardenedRuntime']) {
    assert.equal(text.match(new RegExp('"' + key + '"\\s*:', 'g'))?.length, 1, key + ' must appear exactly once')
  }
  // The identity comes only from APPLE_SIGNING_IDENTITY, which preflight requires.
  assert.deepEqual(JSON.parse(text).bundle.macOS, { hardenedRuntime: true })
})

test('the app must carry the expected Developer ID, team, hardened runtime and timestamp', () => {
  const signer = { team: config.APPLE_TEAM_ID, identity }
  assert.doesNotThrow(() => checkSignatureDetails(signature, signer))
  assert.throws(() => checkSignatureDetails('Signature=adhoc\n' + signature.replace('Authority=' + identity, ''), signer), /Developer ID/)
  assert.throws(() => checkSignatureDetails(signature.replace('TeamIdentifier=TESTABCD12', 'TeamIdentifier=OTHERTEAM1'), signer), /Developer ID/)
  assert.throws(() => checkSignatureDetails(signature.replace('(runtime)', '(none)'), signer), /hardened runtime/)
  assert.throws(() => checkSignatureDetails(signature.replace('Timestamp=', 'Signed Time='), signer), /secure.*timestamp/)
})

const fixtureBundle = '/tmp/PaperCache.app'
const commands = []
function mockApple(command, args) {
  commands.push([command, args])
  if (command === '/usr/bin/plutil') {
    return {
      CFBundleIdentifier: 'com.variablethe.papercache',
      CFBundleShortVersionString: '0.6.4',
      CFBundleExecutable: 'papercache',
    }[args[1]]
  }
  if (command === '/usr/bin/lipo') return 'arm64'
  if (args[0] === '--display') return signature
  if (command === '/usr/bin/syspolicy_check') return 'App passed all pre-distribution checks and is ready for distribution.\n'
  return ''
}

test('native verification asks for a strict whole-bundle seal, stapled ticket, and distribution assessment', () => {
  commands.length = 0
  verifyMacReleaseApp(fixtureBundle, '0.6.4', config, mockApple)
  assert.deepEqual(commands.slice(-4), [
    ['/usr/bin/codesign', ['--verify', '--deep', '--strict', '--verbose=2', fixtureBundle]],
    ['/usr/bin/codesign', ['--display', '--verbose=4', fixtureBundle]],
    ['/usr/bin/xcrun', ['stapler', 'validate', fixtureBundle]],
    ['/usr/bin/syspolicy_check', ['distribution', fixtureBundle]],
  ])
})

test('bad bundle versions, wrong architectures, broken seals, missing staples and policy rejections stop distribution', () => {
  assert.throws(() => verifyMacReleaseApp(fixtureBundle, '0.6.5', config, mockApple), /expected PaperCache/)
  assert.throws(() => verifyMacReleaseApp(fixtureBundle, '0.6.4', config, (bin, args) =>
    bin === '/usr/bin/lipo' ? 'x86_64' : mockApple(bin, args)), /Apple Silicon/)
  for (const marker of ['/usr/bin/codesign', '/usr/bin/xcrun']) {
    assert.throws(() => verifyMacReleaseApp(fixtureBundle, '0.6.4', config, (bin, args) => {
      if (bin === marker) throw new Error('mocked native check failed')
      return mockApple(bin, args)
    }), /native check failed/)
  }
  assert.throws(() => verifyMacReleaseApp(fixtureBundle, '0.6.4', config, (bin, args) =>
    bin === '/usr/bin/syspolicy_check' ? 'Notary Ticket Missing' : mockApple(bin, args)),
  /did not confirm/)
})
