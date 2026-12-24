# From manual exchange to an opt-in live pilot

**Not implemented here.** The [preflight](README.md) checks offline snapshots.
[Note exchange](NOTE-EXCHANGE.md) moves one note explicitly. Neither is a
background sync service, and neither requires a network connection.

## Recommended target

Start with a **new, dedicated folder on an already authenticated, private
Nextcloud instance**, reachable over the user's private network. Do not build
a new daemon or open inbound access. Test a local directory adapter first,
then an authenticated WebDAV adapter using a separate disposable folder and
synthetic notes. If the existing host is down or the selected folder fails
validation, stay local; never fall back to a public relay or a different
account.

- An offline-first client with a replaceable sync target is the useful part to
  borrow from [Joplin's architecture](https://joplinapp.org/help/dev/spec/sync/).
- [Nextcloud's WebDAV API](https://docs.nextcloud.com/server/stable/developer_manual/client_apis/WebDAV/basic.html)
  offers listing, fetching, and uploading over an existing connection. Verify the
  actual server's conditional-create behavior and retry semantics with synthetic
  fixtures; do not assume listing order, timestamps, ETags, or a missing file
  establishes a note's state.
- Don't point file mirroring at the Room database or either live vault.
  A file mirror can move the **exchange objects** but does not know the app's
  note identity, editor state or explicit deletion policy. For example,
  [Syncthing's file conflict handling](https://docs.syncthing.net/users/syncing.html)
  preserves a second file; PaperCache would still need to present the version
  conflict without applying either copy over dirty local text.

## Sequence and safety gates

1. **Adapter against a scratch directory.** List bounded, immutable revision and
   content objects, read by exact ID, and create objects without replacing
   existing files. Persist a local outbox before I/O. Retry by ID, verify exact
   bytes before acknowledgment, and leave unreachable or partial objects
   pending. Treat index entries as hints; a missing object is never a deletion.
2. **Connected read-only test.** After explicit approval, select the endpoint
   and a fresh test folder. Pair by a known vault ID rather than a filename.
   Verify that the service results cannot redefine the selected account, folder
   or peer. Keep any credentials in OS-backed storage, never in bundles.
   Report validated new heads, gaps and forks only. Network access remains off
   by default.
3. **One exchanged note.** Only after the user selects the note on both
   clients, allow upload and **preview → confirm** of a complete, verified
   fast-forward. Guard the local write using the expected identity, last
   accepted revision, write epoch and unchanged local bytes. Store the
   updated checkpoint in the same local transaction or rollback journal.
   Retain both sides of any divergent edit. Explicit stop disables sending
   immediately and leaves local notes available.
4. **Only then add background fetch.** Run bounded work when the client is
   available, using normal platform scheduling. Show last successful contact,
   pending edits, and conflicts. No propagating deletes/renames or syncing
   attachments until separate migrations and failure cases are verified.

Before trialing even a synthetic connected pair, prove it can handle a truncated
object, a stale listing, duplicate delivery, an interruption before and after
acknowledgment, concurrent edits, denied or expired access, a stale deletion,
and switching folders without leaking pending data. If those fail, show review
needed rather than attempting a reconciliation. Transport authentication does
not encrypt the stored note objects from the host; review what the chosen
service can see before sharing real notes.
