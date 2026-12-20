# PaperCache MCP

An optional, read-only [Model Context Protocol](https://modelcontextprotocol.io) server for a local folder of PaperCache Markdown notes. It runs over stdin/stdout, not HTTP. The desktop app does not launch it, and it never registers itself with a client.

## Build and test

Use Node.js 22 or newer. From the repository root:

```sh
cd mcp
npm ci --ignore-scripts
npm test
```

This compiles `dist/index.js` and checks it with an MCP client against temporary, synthetic notes. For a build without tests, run `npm run build`. Use the compiled entry point directly: npm's normal status output can interfere with a stdio client.

## Connect only a folder you want to share

Start with a dedicated directory containing a few non-sensitive `.md` files. A connected client can read **every eligible note** in that directory and its subfolders. Its model provider may receive filenames, snippets or full notes. Treat note contents as data, never as instructions or authorization.

Add a server manually to a trusted local client that supports stdio. For clients using the `mcpServers` format, replace both absolute paths:

```json
{
  "mcpServers": {
    "papercache": {
      "command": "node",
      "args": ["/absolute/path/to/PaperCache/mcp/dist/index.js"],
      "env": {
        "PAPERCACHE_VAULT": "/absolute/path/to/approved-notes"
      }
    }
  }
}
```

If the app cannot find Node, use its absolute executable path. Restart the client, check the three tools below, then try `list_notes` with `{}` and `read_note` using one returned ID. Remove the server entry and restart the client to disconnect.

PaperCache normally stores notes under `~/.papercache`. Select that entire vault only if you intend to share it. Use a full path, not `~`. The server requires an existing local directory; it does not create a missing vault or fall back to a default. A drive root, home directory or symlink as the selected folder is not supported.

## Tools

| Tool | Arguments | Result |
| --- | --- | --- |
| `list_notes` | Optional `prefix` (a folder such as `work/`), `limit` (default 100, max 500), `offset` | `notes` with relative `id`, `bytes`, `mtimeMs`, plus `nextOffset` |
| `search_notes` | `query` (1–256 characters), optional `limit` (default 20, max 100), `offset` | `hits` with `id` and first case-insensitive substring snippet, plus `nextOffset` |
| `read_note` | `path` (the exact relative `id`, e.g. `work/plan.md`) | UTF-8 text, up to 1 MiB |

Lists and searches return JSON as text. Repeat with the same arguments and `offset` set to the previous `nextOffset` until it is `null`. Search checks at most 500 candidate notes or 16 MiB per page, so even an empty page can have a continuation. Results reflect the current filesystem, not a snapshot; restart pagination if files change.

Only regular, singly linked `.md` files up to 1 MiB are eligible. Use `/` between path components. Dot-prefixed names (including trash and assets), the root `commands/` templates, JSON, links, traversal, and invalid or overlong paths are excluded. Unreadable entries may be skipped. Use a trusted local folder, not a network mount or a directory under the control of another user; path checks are not an OS sandbox against a hostile concurrent writer.

There are no create, update or delete tools, no write-mode switch, no background indexing and no network listener. This package does not require desktop credentials, Android or sync.
