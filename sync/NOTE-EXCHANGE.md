# Manual note exchange (preview)

A PaperCache `.pc-note.json` bundle carries one UTF-8 Markdown note, a stable
vault/note identity, and a bounded linear chain of version 1 revision records.
It is an offline file, not a new provider and not an account connection. Treat
it like the original note: **it contains plaintext**.

You can exchange a test note with a peer without making any network requests.
The desktop command never opens a vault by default, overwrites an existing file, or deletes a note.

1. Desktop: `node sync/exchange.mjs start Test.md first.pc-note.json`.
2. On the other side, preview that bundle. On a second desktop, run:
   `node sync/exchange.mjs preview first.pc-note.json`.
3. Accept the exact revision from the preview to a **new** Markdown file:
   `node sync/exchange.mjs accept first.pc-note.json HEAD Peer.md`.
4. Edit that file. Create the return bundle quoting the accepted baseline:
   `node sync/exchange.mjs amend first.pc-note.json Peer.md back.pc-note.json`.
5. On the first desktop, preview against both the last common bundle and the
   **current** local Markdown:
   `node sync/exchange.mjs preview back.pc-note.json first.pc-note.json Test.md`.
6. If the report says `fast-forward`, confirm the displayed exact head, and
   create a new local copy:
   `node sync/exchange.mjs accept back.pc-note.json HEAD Updated.md first.pc-note.json Test.md`.

On Android use **Notebook actions → Preview note bundle** and confirm the exact
revision shown in the preview. Android retains a checkpoint and accepts later
edits only when its copy is unchanged and the history fast-forwards. **Note
actions → Export note bundle** writes a return bundle for the same note. The
bundles are transferred manually through the file picker.

Keep the last accepted desktop bundle as the next baseline. The local original remains
on disk. If the local text changed, the identities or paths don't match, the
histories diverged, or the incoming bytes or ancestry don't verify, the command
does not write an update. Use normal Markdown imports for one-off copies.

The pilot intentionally excludes renames, deletes, assets and live sync. It
supports ≤256 KiB of note text, ≤64 linear edits, and ≤2 MiB in the transport
file. Content hashes verify bytes and ancestry, not who wrote a note. Use
trusted exchange files and synthetic notes when testing. The desktop CLI
generates an attribution ID for each new revision, not a persistent device
identity. This field is not a signature or a device roster; the manual
preview performs no telemetry and keeps no machine profile.

## Development checks

Use Node 22 or newer and run `node --test sync/*.fixtures.mjs`. The Android
CI passes a freshly generated synthetic bundle from the actual desktop CLI
through the production Android codec and Room repository on an Android 35
emulator, then checks the Android-exported bytes with the desktop CLI. The
test also checks stale confirmation, duplicate delivery, a divergent edit,
a same-path collision, and that existing desktop files are unchanged.
The test uses an in-memory Room database, not an installed notebook or a provider.
