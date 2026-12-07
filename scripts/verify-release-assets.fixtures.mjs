import assert from 'node:assert/strict'
import test from 'node:test'
import { createManifest, verifyReleaseAssets } from './verify-release-assets.mjs'

const version = '0.6.0'
const tag = 'v' + version
const repo = 'example/PaperCache'
const targets = {
  'darwin-aarch64-app': 'PaperCache_aarch64.app.tar.gz',
  'linux-x86_64-appimage': 'PaperCache_0.6.0_amd64.AppImage',
  'linux-x86_64-deb': 'PaperCache_0.6.0_amd64.deb',
  'windows-x86_64-nsis': 'PaperCache_0.6.0_x64-setup.exe',
  'windows-x86_64-msi': 'PaperCache_0.6.0_x64_en-US.msi',
  'darwin-aarch64': 'PaperCache_aarch64.app.tar.gz',
  'linux-x86_64': 'PaperCache_0.6.0_amd64.AppImage.tar.gz',
  'windows-x86_64': 'PaperCache_0.6.0_x64-setup.nsis.zip',
}
const fixture = () => {
  const assets = new Set(['latest.json'])
  const signatures = {}
  for (const artifact of Object.values(targets)) {
    const signature = Buffer.from('untrusted comment: fixture ' + artifact).toString('base64')
    assets.add(artifact)
    assets.add(artifact + '.sig')
    signatures[artifact + '.sig'] = signature
  }
  const manifest = createManifest(
    (name) => name === 'notes.md' ? 'Fixture notes' : signatures[name],
    tag, version, repo, '2026-12-07T00:00:00.000Z',
  )
  const release = { draft: true, prerelease: false, tag_name: tag, assets: [...assets].map((name) => ({ name, state: 'uploaded', size: 5 })) }
  const verify = () => verifyReleaseAssets(
    (name) => name === 'release.json' ? JSON.stringify(release) : name === 'latest.json' ? JSON.stringify(manifest) : signatures[name],
    tag, version, repo,
  )
  return { manifest, release, verify }
}

test('accepts an unpublished, complete release candidate', () => fixture().verify())
test('rejects a previously published release', () => {
  const f = fixture()
  f.release.draft = false
  assert.throws(f.verify, /unpublished draft/)
})
test('rejects a missing installer', () => {
  const f = fixture()
  f.release.assets = f.release.assets.filter((a) => !a.name.endsWith('.deb'))
  assert.throws(f.verify, /Missing, empty, or incomplete/)
})
test('rejects an incomplete updater archive', () => {
  const f = fixture()
  f.release.assets.find((a) => a.name === targets['darwin-aarch64']).size = 0
  assert.throws(f.verify, /Missing, empty, or incomplete/)
})
test('rejects an old updater version', () => {
  const f = fixture()
  f.manifest.version = '0.5.9'
  assert.throws(f.verify, /Updater version/)
})
test('rejects an incomplete platform matrix', () => {
  const f = fixture()
  delete f.manifest.platforms['linux-x86_64']
  assert.throws(f.verify)
})
test('rejects downloads that do not belong to this release', () => {
  const f = fixture()
  f.manifest.platforms['darwin-aarch64'].url = 'https://example.com/old-download'
  assert.throws(f.verify, /Unexpected updater URL/)
})
test('rejects a stale manifest signature', () => {
  const f = fixture()
  f.manifest.platforms['darwin-aarch64'].signature = 'wrong'
  assert.throws(f.verify, /Manifest signature mismatch/)
})
