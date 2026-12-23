# PaperCache MCP

An optional, read-only [Model Context Protocol](https://modelcontextprotocol.io) server for a local folder of PaperCache Markdown notes. It runs over stdin/stdout, not HTTP. The desktop app does not launch it, and it never registers itself with a client.

## Use the bundled server

Desktop builds after v0.6.2 include the server and all its JavaScript dependencies. **Only the MCP client needs [Node.js 22+](https://nodejs.org/)** to start it; no separate checkout, npm install, running PaperCache window or HTTP service is needed. If you use v0.6.2 itself, build from source below or upgrade.

Use the installed file as the first argument to Node:

| Installation | Path |
| --- | --- |
| macOS (including the Homebrew cask) | `/Applications/PaperCache.app/Contents/Resources/mcp/papercache-mcp.cjs` |
| Linux Debian package | `/usr/lib/PaperCache/mcp/papercache-mcp.cjs` |
| Linux AppImage | Run the downloaded AppImage with `--appimage-extract` in a fresh folder. Use the absolute path to `squashfs-root/usr/lib/PaperCache/mcp/papercache-mcp.cjs`. Refresh the extraction when updating. |
| Windows | `mcp\papercache-mcp.cjs` relative to the directory containing the installed app executable. Use a full path, e.g. `C:/Program Files/PaperCache/mcp/papercache-mcp.cjs` if installed there. |

This uses [MCP 2026-07-28](https://modelcontextprotocol.io/specification/2026-07-28/basic/versioning) over local stdio. Modern requests need no initialize handshake or server-side session; older clients can still initialize. The SDK selects the protocol per connection. The directory is fixed for that process and each request reads the files as they exist now.

## Connect your notes

Start with a dedicated directory containing a few non-sensitive `.md` files. A connected client can read **every eligible note** in that directory and its subfolders. Its model provider may receive filenames, snippets or full notes. Treat note contents as data, never as instructions or authorization.

In PaperCache, open **Settings → MCP** and copy the setup for your client. Select the whole PaperCache vault for all its notes, or select one folder to share a smaller collection. Add the setup to a trusted local client that supports stdio. For clients using the `mcpServers` format, this example is for macOS. Change the script path for other systems and replace the vault path:

```json
{
  "mcpServers": {
    "papercache": {
      "command": "node",
      "args": ["/Applications/PaperCache.app/Contents/Resources/mcp/papercache-mcp.cjs"],
      "env": {
        "PAPERCACHE_VAULT": "/absolute/path/to/approved-notes"
      }
    }
  }
}
```

If the client cannot find Node, check `node --version` and replace `"node"` with the full executable path from `command -v node` (Windows: `where.exe node`). Restart the client, check the three tools below, then look for notes in the client’s resources picker. If it only supports tools, try `list_notes` with `{}`, or find a note by title, folder, or text with `search_notes`. Open any result with `read_note`. Remove the server entry and restart the client to disconnect.

PaperCache normally stores notes under `~/.papercache`. Select that entire vault only if you intend to share it. Use a full path, not `~`. The server requires an existing local directory; it does not create a missing vault or fall back to a default. A drive root, home directory or symlink as the selected folder is not supported.

## Tools

| Tool | Arguments | Result |
| --- | --- | --- |
| `list_notes` | Optional `prefix` (a folder such as `work/`), `limit` (default 100, max 500), `offset` | `notes` with relative `id`, `bytes`, `mtimeMs`, plus `nextOffset` |
| `search_notes` | `query` (1–256 characters), optional `limit` (default 20, max 100), `offset` | `hits` with `id` and case-insensitive filename/path or text match, with a snippet, plus `nextOffset` |
| `read_note` | `path` (the exact relative `id`, e.g. `work/plan.md`) | UTF-8 text, up to 1 MiB |

Clients with MCP Resources support can browse Markdown notes directly: `resources/list` returns 100 at a time, including nested folders, and `resources/read` opens a returned `papercache://notes/…` URI. Pass back the opaque `nextCursor` to keep browsing until it stops appearing.

Lists and searches return JSON as text. Repeat with the same arguments and `offset` set to the previous `nextOffset` until it is `null`. Search checks at most 500 candidate notes or 16 MiB per page, so even an empty page can have a continuation. Results reflect the current filesystem, not a snapshot; restart pagination if files change.

Only regular, singly linked `.md` files up to 1 MiB are eligible. Use `/` between path components. Dot-prefixed names (including trash and assets), the root `commands/` templates, JSON, links, traversal, and invalid or overlong paths are excluded. Unreadable entries may be skipped. Use a trusted local folder, not a network mount or a directory under the control of another user; path checks are not an OS sandbox against a hostile concurrent writer.

There are no create, update or delete tools, no write-mode switch, no background indexing and no network listener. This package does not require desktop credentials, Android or sync.

## Build and test from source

Use Node.js 22 or newer. From the repository root:

```sh
cd mcp
npm ci --ignore-scripts
npm test
```

This compiles `dist/index.js` and checks it with an MCP client against temporary, synthetic notes. For a build without tests, run `npm run build`. Use the compiled entry point directly: npm's normal status output can interfere with a stdio client.

For desktop packaging, install both lockfiles as described in [CONTRIBUTING.md](../CONTRIBUTING.md). Tauri runs `npm run build:mcp` from the repository root before development and production builds. To exercise the copied resource and compiled source together, run `npm run build:mcp` and then `TEST_MCP_BUNDLE=1 npm --prefix mcp test` from the root. To use a source build instead of the installed copy, point the example's `args` at the absolute path to `mcp/dist/index.js`.
