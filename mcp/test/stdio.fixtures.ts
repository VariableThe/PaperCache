import { spawnSync } from 'node:child_process'
import * as fs from 'node:fs'
import * as os from 'node:os'
import * as path from 'node:path'
import { fileURLToPath } from 'node:url'
import { Client } from '@modelcontextprotocol/client'
import { StdioClientTransport } from '@modelcontextprotocol/client/stdio'
import { formatMcpSetup, setupMcpLaunch } from '../../src/lib/mcpSetup'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

const targets = process.env.TEST_MCP_BUNDLE === '1' ? ['source', 'bundle'] : ['source']

describe.each(targets)('%s entry point', (target) => {
  let entry: string
  let temp: string
  let vault: string

  beforeEach(() => {
    temp = fs.mkdtempSync(path.join(os.tmpdir(), 'papercache-stdio-'))
    vault = path.join(temp, "Mira's test notes")
    fs.mkdirSync(vault)
    entry = fileURLToPath(new URL('../dist/index.js', import.meta.url))
    if (target === 'bundle') {
      const resource = 'mcp/papercache-mcp.cjs'
      const tauri = fileURLToPath(new URL('../../src-tauri/', import.meta.url))
      const config = JSON.parse(fs.readFileSync(path.join(tauri, 'tauri.conf.json'), 'utf8'))
      expect(config.bundle.resources).toContain(resource)
      // Copy only the shipping resource to a fresh installation outside node_modules.
      entry = path.join(temp, 'PaperCache install', resource)
      fs.mkdirSync(path.dirname(entry), { recursive: true })
      fs.copyFileSync(path.join(tauri, resource), entry)
    }
    fs.writeFileSync(path.join(vault, 'demo.md'), 'Read me first.\n')
  })

  afterEach(() => fs.rmSync(temp, { recursive: true, force: true }))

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

  it.each(['legacy', 'modern'] as const)(
    'browses and reads nested vault resources with a %s client',
    async (era) => {
      fs.mkdirSync(path.join(vault, 'work', '2026'), { recursive: true })
      fs.writeFileSync(path.join(vault, 'work', '2026', 'résumé #1%.md'), '# Notes\n')
      for (let i = 0; i < 100; i++) {
        fs.writeFileSync(path.join(vault, `filler-${i}.md`), '')
      }
      fs.writeFileSync(path.join(temp, 'outside.md'), 'Synthetic outside data')
      fs.writeFileSync(path.join(vault, '.secret.md'), 'Synthetic excluded data')
      fs.mkdirSync(path.join(vault, 'commands'))
      fs.writeFileSync(path.join(vault, 'commands', 'private.md'), 'Synthetic excluded command')
      const client = new Client(
        { name: 'synthetic-resources-test', version: '1.0.0' },
        { versionNegotiation: { mode: era === 'modern' ? { pin: '2026-07-28' } : 'legacy' } }
      )
      const transport = new StdioClientTransport({
        command: process.execPath,
        args: [entry],
        env: { PAPERCACHE_VAULT: vault },
      })
      try {
        await client.connect(transport)
        expect(client.getServerCapabilities()?.resources).toBeDefined()

        const first = await client.request({ method: 'resources/list', params: {} })
        expect(first.resources).toHaveLength(100)
        expect(first.nextCursor).toBeDefined()
        const last = await client.listResources({ cursor: first.nextCursor })
        expect(last.resources).toHaveLength(2)
        expect(last.nextCursor).toBeUndefined()
        const listed = [...first.resources, ...last.resources]
        expect(new Set(listed.map(({ uri }) => uri)).size).toBe(102)
        expect(listed.map(({ name }) => name)).not.toContain('.secret.md')
        expect(listed.map(({ name }) => name)).not.toContain('commands/private.md')

        const note = listed.find(({ name }) => name === 'work/2026/résumé #1%.md')
        expect(note).toMatchObject({
          uri: 'papercache://notes/work/2026/r%C3%A9sum%C3%A9%20%231%25.md',
          mimeType: 'text/markdown',
        })
        await expect(client.readResource({ uri: note!.uri })).resolves.toMatchObject({
          contents: [{ uri: note!.uri, mimeType: 'text/markdown', text: '# Notes\n' }],
        })

        const result = await client.callTool({
          name: 'search_notes',
          arguments: { query: '2026/RÉSUMÉ' },
        })
        expect(result.isError).not.toBe(true)
        expect(JSON.parse((result.content as { text: string }[])[0].text).hits).toEqual([
          { id: 'work/2026/résumé #1%.md', snippet: '# Notes\n' },
        ])

        for (const uri of [
          'papercache://notes/../outside.md',
          'papercache://notes/%2E%2E/outside.md',
          'papercache://notes/work%2F2026/r%C3%A9sum%C3%A9%20%231%25.md',
          'papercache://notes/work/%5Coutside.md',
          'papercache://notes/commands/private.md',
          'papercache://notes/.secret.md',
          'papercache://notes/unknown.md',
          'papercache://notes/demo.md?query=1',
          'papercache://notes/demo.md#fragment',
          'papercache://notes/bad%.md',
          'file:///outside.md',
        ]) {
          await expect(client.readResource({ uri })).rejects.toMatchObject({ code: -32602 })
        }
        await expect(client.listResources({ cursor: 'bad-cursor' })).rejects.toMatchObject({
          code: -32602,
        })
        fs.renameSync(vault, path.join(temp, 'removed-vault'))
        await expect(
          client.request({ method: 'resources/list', params: {} })
        ).rejects.toMatchObject({
          code: -32603,
          message: 'The selected vault is unavailable.',
        })
      } finally {
        await client.close()
      }
    }
  )

  it.each(['legacy', 'modern'] as const)(
    'serves only read-only tools to a %s client',
    async (era) => {
      const client = new Client(
        { name: 'synthetic-vault-test', version: '1.0.0' },
        {
          versionNegotiation: {
            mode: era === 'modern' ? { pin: '2026-07-28' } : 'legacy',
          },
        }
      )
      const launch = setupMcpLaunch(entry, vault, process.execPath)
      expect(launch).not.toBeNull()
      const config = JSON.parse(formatMcpSetup(launch!, 'json')).mcpServers.papercache
      const transport = new StdioClientTransport({
        ...config,
        cwd: temp,
        env: { ...config.env, PAPERCACHE_MCP_WRITE: '1' },
      })
      try {
        await client.connect(transport)
        expect(client.getProtocolEra()).toBe(era)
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
        expect(JSON.parse(await call('search_notes', { query: 'FIRST' })).hits[0].id).toBe(
          'demo.md'
        )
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
    }
  )
})
