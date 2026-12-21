import { spawnSync } from 'node:child_process'
import { lstatSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

const teamFormat = /^[A-Z0-9]{10}$/
const developerIdPrefix = 'Developer ID Application: '
const appleInputs = [
  'APPLE_CERTIFICATE',
  'APPLE_CERTIFICATE_PASSWORD',
  'APPLE_SIGNING_IDENTITY',
  'APPLE_TEAM_ID',
  'APPLE_ID',
  'APPLE_PASSWORD',
  'TAURI_SIGNING_PRIVATE_KEY',
]

function expectedSigner(env) {
  const team = env.APPLE_TEAM_ID ?? ''
  const identity = env.APPLE_SIGNING_IDENTITY ?? ''
  if (!teamFormat.test(team)) throw new Error('APPLE_TEAM_ID must be the 10-character team ID.')
  if (
    !identity.startsWith(developerIdPrefix) ||
    !identity.endsWith(' (' + team + ')') ||
    !identity.slice(developerIdPrefix.length, -(team.length + 3)).trim() ||
    /[\r\n\0]/.test(identity)
  ) {
    throw new Error('APPLE_SIGNING_IDENTITY must be the Developer ID Application certificate name for this team.')
  }
  return { team, identity }
}

export function checkMacReleaseConfig(env) {
  if (env.PAPERCACHE_MACOS_RELEASE_ENABLED !== 'true') {
    throw new Error('macOS distribution is disabled. See docs/macos-release.md before enabling the release job.')
  }
  const missing = appleInputs.filter((name) => !env[name]?.trim())
  if (missing.length > 0) {
    throw new Error('Missing macOS release configuration: ' + missing.join(', '))
  }
  expectedSigner(env)
}

export function checkSignatureDetails(details, { team, identity }) {
  const lines = details.trim().split(/\r?\n/)
  const firstAuthority = lines.find((line) => line.startsWith('Authority='))
  if (firstAuthority !== 'Authority=' + identity || !lines.includes('TeamIdentifier=' + team)) {
    throw new Error('The app is not signed with the configured Developer ID Application identity.')
  }
  if (!lines.some((line) => /\bflags=0x[0-9a-f]+\([^)]*\bruntime\b[^)]*\)/i.test(line))) {
    throw new Error('The app is missing the hardened runtime signature option.')
  }
  if (!lines.some((line) => /^Timestamp=\S/.test(line))) {
    throw new Error('The app is missing a secure code-signing timestamp.')
  }
}

function runNative(command, args) {
  const result = spawnSync(command, args, { encoding: 'utf8', env: { ...process.env, LC_ALL: 'C' } })
  if (result.error || result.status !== 0) {
    const reason = result.error?.message || [result.stderr, result.stdout].filter(Boolean).join('\n').trim()
    throw new Error(command + ' failed' + (reason ? ': ' + reason : '.'))
  }
  return [result.stdout, result.stderr].filter(Boolean).join('\n')
}

export function verifyMacReleaseApp(app, version, config, run = runNative) {
  const signer = expectedSigner(config)
  const plist = join(app, 'Contents', 'Info.plist')
  const readPlist = (key) => run('/usr/bin/plutil', ['-extract', key, 'raw', '-o', '-', plist]).trim()
  if (
    readPlist('CFBundleIdentifier') !== 'com.variablethe.papercache' ||
    readPlist('CFBundleShortVersionString') !== version ||
    readPlist('CFBundleExecutable') !== 'papercache'
  ) {
    throw new Error('The archive does not contain the expected PaperCache app and version.')
  }
  if (run('/usr/bin/lipo', ['-archs', join(app, 'Contents', 'MacOS', 'papercache')]).trim() !== 'arm64') {
    throw new Error('The release app must be Apple Silicon (arm64).')
  }

  run('/usr/bin/codesign', ['--verify', '--deep', '--strict', '--verbose=2', app])
  checkSignatureDetails(run('/usr/bin/codesign', ['--display', '--verbose=4', app]), signer)
  run('/usr/bin/xcrun', ['stapler', 'validate', app])
  const assessment = run('/usr/bin/syspolicy_check', ['distribution', app])
  if (!assessment.split(/\r?\n/).includes('App passed all pre-distribution checks and is ready for distribution.')) {
    throw new Error('macOS did not confirm the app is ready for distribution.')
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const [command, path, version] = process.argv.slice(2)
    if (command === 'preflight' && !path) {
      checkMacReleaseConfig(process.env)
      console.log('Developer ID, notarization and separate updater inputs are configured.')
    } else if (command === 'verify' && path && version && process.platform === 'darwin') {
      const app = resolve(path)
      if (!lstatSync(app).isDirectory()) throw new Error('Expected an extracted app directory.')
      const seal = join(app, 'Contents', '_CodeSignature', 'CodeResources')
      if (!lstatSync(seal, { throwIfNoEntry: false })?.isFile()) {
        throw new Error('The app is missing its bundle resource seal.')
      }
      verifyMacReleaseApp(app, version, process.env)
      console.log('Apple Silicon app signature, notarization ticket and distribution policy passed.')
    } else {
      throw new Error('Use preflight or verify PATH VERSION (macOS only).')
    }
  } catch (error) {
    console.error(error.message)
    process.exitCode = 1
  }
}
