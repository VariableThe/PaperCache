import { spawnSync } from 'node:child_process'
import * as fs from 'node:fs'
import * as os from 'node:os'
import * as path from 'node:path'
import { fileURLToPath } from 'node:url'
import { Client } from '@modelcontextprotocol/sdk/client/index.js'
import { StdioClientTransport } from '@modelcontextprotocol/sdk/client/stdio.js'
import { afterEach, beforeEach, expect, it } from 'vitest'

const entry = fileURLToPath(new URL('../dist/index.js', import.meta.url))
let vault: string

beforeEach(() => {
  vault = fs.mkdtempSync(path.join(os.tmpdir(), 'papercache-stdio-'))
  fs.writeFileSync(path.join(vault, 'demo.md'), 'Read me first.\n')
})

afterEach(() => fs.rmSync(vault, { recursive: true, force: true }))

it('fails closed before the handshake if no vault is selected', () => {
  const result = spawnSync(process.execPath, [entry], {
    env: { ...process.env, PAPERCACHE_VAULT: '' },
    encoding: 'utf8',
    timeout: 10_000,
  })
  expect(result.status).toBe(1)
  expect(result.stdout).toBe('')
  expect(result.stderr).toContain('PAPERCACHE_VAULT')
})

it('runs the built entry point through a real MCP client with only three read-only tools', async () => {
  const client = new Client({ name: 'synthetic-vault-test', version: '1.0.0' })
  const transport = new StdioClientTransport({
    command: process.execPath,
    args: [entry],
    env: { PAPERCACHE_VAULT: vault, PAPERCACHE_MCP_WRITE: '1' },
  })
  try {
    await client.connect(transport)
    const { tools } = await client.listTools()
    expect(tools.map((tool) => tool.name).sort()).toEqual([
      'list_notes',
      'read_note',
      'search_notes',
    ])
    expect(tools.every((tool) => tool.annotations?.readOnlyHint)).toBe(true)

    const call = async (name: string, args: Record<string, unknown>) => {
      const result = await client.callTool({ name, arguments: args })
      expect(result.isError).not.toBe(true)
      return (result.content as { text: string }[])[0].text
    }
    expect(JSON.parse(await call('list_notes', {})).notes[0].id).toBe('demo.md')
    expect(JSON.parse(await call('search_notes', { query: 'FIRST' })).hits[0].id).toBe('demo.md')
    expect(await call('read_note', { path: 'demo.md' })).toBe('Read me first.\n')

    for (const [name, args] of [
      ['list_notes', { limit: 501 }],
      ['list_notes', { offset: -1 }],
      ['list_notes', { typo: 'demo' }],
      ['search_notes', { query: ' ' }],
      ['search_notes', { query: 'first', limit: 101 }],
      ['read_note', { path: '../demo.md' }],
      ['read_note', { path: 'unavailable.md' }],
      ['read_note', { path: 'notes.json' }],
    ] as const) {
      const result = await client.callTool({ name, arguments: args })
      expect(result.isError).toBe(true)
      expect(JSON.stringify(result)).not.toContain(JSON.stringify(vault).slice(1, -1))
    }
    expect(fs.readdirSync(vault)).toEqual(['demo.md'])
    expect(fs.readFileSync(path.join(vault, 'demo.md'), 'utf8')).toBe('Read me first.\n')
  } finally {
    await client.close()
  }
})
