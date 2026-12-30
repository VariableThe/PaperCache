#!/usr/bin/env node
import * as fs from 'node:fs'
import * as path from 'node:path'
import { pathToFileURL } from 'node:url'
import {
  BUNDLE_MAX_BYTES,
  BODY_MAX_BYTES,
  decideExchange,
  makeBundle,
  verifyBundle,
} from './note-bundle.mjs'

function readText(file, limit) {
  const expected = fs.lstatSync(file)
  if (!expected.isFile() || expected.nlink !== 1 || expected.size > limit)
    throw new Error('Unsupported or oversized file.')
  const fd = fs.openSync(
    file,
    fs.constants.O_RDONLY | fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK
  )
  try {
    const actual = fs.fstatSync(fd)
    if (
      !actual.isFile() ||
      actual.nlink !== 1 ||
      actual.size !== expected.size ||
      actual.ino !== expected.ino ||
      actual.dev !== expected.dev
    )
      throw new Error('File changed during validation.')
    const body = Buffer.alloc(actual.size)
    let offset = 0
    while (offset < body.length) {
      const n = fs.readSync(fd, body, offset, body.length - offset, null)
      if (!n) throw new Error('File changed during validation.')
      offset += n
    }
    const end = fs.fstatSync(fd)
    if (end.size !== actual.size || end.mtimeMs !== actual.mtimeMs)
      throw new Error('File changed during validation.')
    return new TextDecoder('utf-8', { fatal: true, ignoreBOM: true }).decode(body)
  } finally {
    fs.closeSync(fd)
  }
}

function openBundle(file) {
  return verifyBundle(JSON.parse(readText(file, BUNDLE_MAX_BYTES)))
}

function saveNew(file, text, limit) {
  if (Buffer.byteLength(text) > limit) throw new Error('Output exceeds the exchange size limit.')
  fs.writeFileSync(file, text, { flag: 'wx', mode: 0o600 })
}

function saveBundle(file, bundle) {
  const info = verifyBundle(bundle).info
  saveNew(file, JSON.stringify(bundle) + '\n', BUNDLE_MAX_BYTES)
  console.log(JSON.stringify({ status: 'created', info }, null, 2))
}

function baseline(args) {
  if (!args.length) return {}
  if (args.length !== 2)
    throw new Error('Specify both the previous bundle and the current local Markdown file.')
  return { base: openBundle(args[0]).bundle, localBody: readText(args[1], BODY_MAX_BYTES) }
}

function usage() {
  console.error(
    [
      'Usage:',
      '  node sync/exchange.mjs start NOTE.md NEW.pc-note.json',
      '  node sync/exchange.mjs amend PREVIOUS.pc-note.json EDITED.md NEW.pc-note.json',
      '  node sync/exchange.mjs preview INCOMING.pc-note.json [PREVIOUS.pc-note.json LOCAL.md]',
      '  node sync/exchange.mjs accept INCOMING.pc-note.json EXPECTED_HEAD NEW.md [PREVIOUS.pc-note.json LOCAL.md]',
    ].join('\n')
  )
  return 2
}

function cli([command, ...args]) {
  try {
    if (command === 'start' && args.length === 2) {
      const [note, output] = args
      saveBundle(
        output,
        makeBundle({
          body: readText(note, BODY_MAX_BYTES),
          path: path.basename(note).normalize('NFC'),
        })
      )
      return 0
    }
    if (command === 'amend' && args.length === 3) {
      const [previousFile, edited, output] = args
      const previous = openBundle(previousFile)
      saveBundle(
        output,
        makeBundle({
          previous: previous.bundle,
          path: previous.info.path,
          body: readText(edited, BODY_MAX_BYTES),
        })
      )
      return 0
    }
    if (command === 'preview' && [1, 3].includes(args.length)) {
      const incoming = openBundle(args[0])
      const report = decideExchange(incoming.bundle, baseline(args.slice(1)))
      console.log(JSON.stringify(report, null, 2))
      return report.status === 'conflict' ? 1 : 0
    }
    if (command === 'accept' && [3, 5].includes(args.length)) {
      const [incomingFile, confirmedHead, output] = args
      const incoming = openBundle(incomingFile)
      if (confirmedHead !== incoming.info.head)
        throw new Error('The preview revision changed. Preview again first.')
      const report = decideExchange(incoming.bundle, baseline(args.slice(3)))
      if (report.status !== 'new' && report.status !== 'fast-forward') {
        console.log(JSON.stringify(report, null, 2))
        return 1
      }
      if (!output.endsWith('.md')) throw new Error('Choose a new .md output file.')
      saveNew(output, incoming.bundle.body, BODY_MAX_BYTES)
      console.log(JSON.stringify({ status: 'saved-new-copy', info: incoming.info }, null, 2))
      return 0
    }
    return usage()
  } catch (error) {
    if (error?.code === 'EEXIST')
      console.error('That output already exists. Choose a new filename.')
    else
      console.error(
        error?.code || error instanceof SyntaxError
          ? 'Could not read or write the selected exchange file.'
          : error.message
      )
    return 2
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) {
  process.exitCode = cli(process.argv.slice(2))
}
