export type McpCopyFormat = 'agent' | 'json' | 'toml'

const windowsPath = /^[A-Za-z]:[/\\]/

function literalAbsolutePath(path: string, windows: boolean) {
  return (
    (windows ? windowsPath.test(path) : path.startsWith('/') && !path.startsWith('//')) &&
    !['${', '{env:', '{file:'].some((placeholder) => path.includes(placeholder)) &&
    [...path].every((character) => {
      const code = character.codePointAt(0)!
      return code >= 32 && !(code >= 127 && code <= 159)
    })
  )
}

export function isMcpNodePath(script: string, override: string) {
  if (!override) return true
  const windows = windowsPath.test(script)
  const filename = override.split(windows ? /[/\\]/ : '/').at(-1)
  return (
    literalAbsolutePath(override, windows) &&
    (windows ? filename?.toLowerCase() === 'node.exe' : filename === 'node')
  )
}

/** Supply the exact argv/env values without shell quoting, substitution or fallback. */
export function setupMcpLaunch(script: string, folder: string, nodeOverride = '') {
  const windows = windowsPath.test(script)
  if (
    !literalAbsolutePath(script, windows) ||
    !literalAbsolutePath(folder, windows) ||
    !isMcpNodePath(script, nodeOverride)
  ) {
    return null
  }
  return { command: nodeOverride || 'node', args: [script], env: { PAPERCACHE_VAULT: folder } }
}

export function formatMcpSetup(
  launch: NonNullable<ReturnType<typeof setupMcpLaunch>>,
  format: McpCopyFormat
) {
  if (format === 'toml') {
    // TOML basic strings share JSON's string escaping for these validated
    // values. Keep each argument distinct: none of this is shell source.
    return [
      '[mcp_servers.papercache]',
      `command = ${JSON.stringify(launch.command)}`,
      `args = ${JSON.stringify(launch.args)}`,
      '',
      '[mcp_servers.papercache.env]',
      `PAPERCACHE_VAULT = ${JSON.stringify(launch.env.PAPERCACHE_VAULT)}`,
    ].join('\n')
  }
  const json = JSON.stringify({ mcpServers: { papercache: launch } }, null, 2)
  if (format === 'json') return json
  return [
    'Help me connect PaperCache as a read-only MCP server in this local client, on this same computer.',
    'Check the client version and the relevant local MCP settings. First show me the proposed change to my private local client settings. Ask before saving or starting anything. Keep unrelated entries and any existing papercache entry unless I approve replacing it. Do not use project config, a cloud session, a shell wrapper or a network listener.',
    'Use the exact paths below as separate command, argument and environment values. For Codex, use the local config.toml. For OpenCode, use its existing MCP config format: mcp.servers in V2 or mcp in V1, with type local, a command array and environment. Do not migrate the file. Node.js 22+ is required; if unavailable, tell me rather than installing it.',
    'After I approve, verify discovery of list_notes, search_notes and read_note. Do not call them or inspect the folder until I ask. Do not request or copy any API keys.',
    '',
    '```json',
    json,
    '```',
  ].join('\n')
}
