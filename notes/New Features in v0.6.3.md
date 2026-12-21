# New in PaperCache v0.6.3

- **Connect a trusted assistant to selected notes.** The desktop installer now includes the read-only PaperCache MCP server and its JavaScript dependencies. Use it to list, search or read Markdown from a folder you explicitly select.
- **Works with new and older MCP clients.** Supports the current stateless MCP revision (2026-07-28) and older clients that still initialize a session. Runs locally over stdin/stdout; no web server or background service.
- **Safer note titles.** Leaving an unchanged title alone no longer renames the note. Switching notes cancels an unfinished rename, and you can keep typing while the first title saves. PaperCache shows an error if that save fails.
- **Better title editing with the keyboard.** Focus the title without a mouse. Enter while composing a character finishes composition instead of submitting the rename, and long titles stay on one line.

PaperCache does not turn on MCP or grant access to notes automatically. To opt in, point a trusted local client using Node.js 22 or newer at the bundled script and set `PAPERCACHE_VAULT` to the exact folder you want to share. See the [setup guide](https://github.com/VariableThe/PaperCache/tree/v0.6.3/mcp).
