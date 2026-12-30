import { describe, expect, it } from 'vitest'
import { formatMcpSetup, setupMcpLaunch } from './mcpSetup'

describe('PaperCache MCP client setup text', () => {
  const macScript = `/Applications/Paper "Cache".app/Contents/Resources/mcp/papercache-mcp.cjs`
  const macFolder = `/Users/example/Notes/Mira's café "ideas"`
  const macNode = '/Applications/Node Runtime/bin/node'
  const winScript = String.raw`C:\Program Files\PaperCache\mcp\papercache-mcp.cjs`
  const winFolder = String.raw`D:\Scratch\Mira's Notes`
  const winNode = String.raw`C:\Program Files\nodejs\node.exe`

  it.each([
    [macScript, macFolder, macNode],
    [winScript, winFolder, winNode],
  ])('keeps the executable, script and folder exact in JSON and TOML', (script, folder, node) => {
    const launch = setupMcpLaunch(script, folder, node)!
    expect(launch).toEqual({ command: node, args: [script], env: { PAPERCACHE_VAULT: folder } })
    const json = formatMcpSetup(launch, 'json')
    expect(JSON.parse(json)).toEqual({ mcpServers: { papercache: launch } })
    const toml = formatMcpSetup(launch, 'toml')
    expect(toml).toContain('[mcp_servers.papercache]')
    expect(toml).toContain('command = ' + JSON.stringify(node))
    expect(toml).toContain('args = ' + JSON.stringify([script]))
    expect(toml).toContain('[mcp_servers.papercache.env]')
    expect(toml).toContain('PAPERCACHE_VAULT = ' + JSON.stringify(folder))
  })

  it('copies a preview-first local-agent prompt, never an installation command', () => {
    const launch = setupMcpLaunch(macScript, macFolder)!
    const prompt = formatMcpSetup(launch, 'agent')
    expect(launch.command).toBe('node')
    expect(prompt).toContain(formatMcpSetup(launch, 'json'))
    expect(prompt).toContain('Ask before saving or starting')
    expect(prompt).toContain('Do not call them or inspect the folder')
    expect(prompt).toContain('mcp.servers in V2 or mcp in V1')
    expect(prompt).not.toMatch(/npx |curl |https:\/\//)
  })

  it('does not produce executable configuration for missing or unsafe values', () => {
    for (const folder of [
      '',
      'notes',
      '~/notes',
      String.raw`C:\Notes`,
      '/Notes/${HOME}',
      '/Notes/{env:USER}',
      '/Notes/{file:somewhere}',
      '/Notes/with\nnewline',
    ]) {
      expect(setupMcpLaunch(macScript, folder)).toBeNull()
    }
    for (const override of ['node --version', '"node"', '~/bin/node', '/bin/bash']) {
      expect(setupMcpLaunch(macScript, macFolder, override)).toBeNull()
    }
    expect(setupMcpLaunch(winScript, String.raw`\\server\share`)).toBeNull()
    expect(setupMcpLaunch(winScript, String.raw`\\?\C:\Notes`)).toBeNull()
  })
})
