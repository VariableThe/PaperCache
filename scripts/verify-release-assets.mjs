import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'

const targets = {
  'darwin-aarch64': (v) => [null, 'PaperCache_aarch64.app.tar.gz'],
  'linux-x86_64': (v) => [
    ['PaperCache_' + v + '_amd64.AppImage', 'PaperCache_' + v + '_amd64.deb'],
    'PaperCache_' + v + '_amd64.AppImage.tar.gz',
  ],
  'windows-x86_64': (v) => [
    ['PaperCache_' + v + '_x64-setup.exe', 'PaperCache_' + v + '_x64_en-US.msi'],
    'PaperCache_' + v + '_x64-setup.nsis.zip',
  ],
}

const updaterTargets = {
  'darwin-aarch64-app': (v) => targets['darwin-aarch64'](v)[1],
  'linux-x86_64-appimage': (v) => targets['linux-x86_64'](v)[0][0],
  'linux-x86_64-deb': (v) => targets['linux-x86_64'](v)[0][1],
  'windows-x86_64-nsis': (v) => targets['windows-x86_64'](v)[0][0],
  'windows-x86_64-msi': (v) => targets['windows-x86_64'](v)[0][1],
  ...Object.fromEntries(Object.entries(targets).map(([key, files]) => [key, (v) => files(v)[1]])),
}

function downloadUrl(repository, tag, artifact) {
  return ['https://github.com', repository, 'releases/download', tag, artifact].join('/')
}

export function createManifest(read, tag, version, repository, date) {
  return {
    version,
    notes: read('notes.md').trim(),
    pub_date: date,
    platforms: Object.fromEntries(
      Object.entries(updaterTargets).map(([key, filename]) => {
        const artifact = filename(version)
        return [key, { url: downloadUrl(repository, tag, artifact), signature: read(artifact + '.sig').trim() }]
      }),
    ),
  }
}

export function verifyReleaseAssets(read, tag, version, repository) {
  assert.equal(tag, 'v' + version)
  const release = JSON.parse(read('release.json'))
  assert.equal(release.draft, true, 'Release must still be an unpublished draft')
  assert.equal(release.prerelease, false)
  assert.equal(release.tag_name, tag)

  const assets = new Map()
  for (const asset of release.assets) {
    assert(!assets.has(asset.name), 'Duplicate release asset: ' + asset.name)
    if (asset.state === 'uploaded' && Number.isSafeInteger(asset.size) && asset.size > 0) {
      assets.set(asset.name, asset)
    }
  }
  const requireAsset = (name) => {
    assert(assets.has(name), 'Missing, empty, or incomplete release asset: ' + name)
  }
  requireAsset('latest.json')
  const manifest = JSON.parse(read('latest.json'))
  assert.equal(manifest.version, version, 'Updater version must match the release')
  assert.deepEqual(Object.keys(manifest.platforms).sort(), Object.keys(updaterTargets).sort())
  for (const [platform, filename] of Object.entries(updaterTargets)) {
    const archive = filename(version)
    requireAsset(archive)
    requireAsset(archive + '.sig')
    const update = manifest.platforms[platform]
    assert.equal(
      update.url,
      downloadUrl(repository, tag, archive),
      'Unexpected updater URL for ' + platform,
    )
    const signature = read(archive + '.sig').trim()
    assert(signature.length > 0, 'Empty signature for ' + platform)
    const decoded = Buffer.from(signature, 'base64').toString('utf8')
    assert(decoded.startsWith('untrusted comment: '), 'Invalid minisign format for ' + platform)
    assert.equal(update.signature.trim(), signature, 'Manifest signature mismatch for ' + platform)
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [, , dir, tag, version, repository, mode] = process.argv
  const read = (file) => readFileSync(join(dir, file), 'utf8')
  if (mode === 'create') {
    const manifest = createManifest(read, tag, version, repository, new Date().toISOString())
    writeFileSync(join(dir, 'latest.json'), JSON.stringify(manifest, null, 2) + '\n')
  } else {
    verifyReleaseAssets(read, tag, version, repository)
  }
  if (!mode) console.log('Verified signed updater metadata and installer presence for all desktop targets.')
}
