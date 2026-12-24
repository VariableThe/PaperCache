# PaperCache sync preflight

This checks a local copy of an experimental PaperCache **version 1 sync folder**. It is not a sync client. It does not touch the desktop vault, Android database, provider credentials, or network and never writes anything to the folder.

With Node 22 or newer:

```sh
node sync/preflight.mjs /path/to/snapshot
node sync/preflight.mjs /path/to/snapshot /path/to/peer-snapshot
node --test sync/preflight.fixtures.mjs
```

A sync folder has `vault.json`, immutable records in `.papercache-sync/records/`, and portable note files in `notes/`. Do **not** point the CLI at `~/.papercache`. Work against quiescent local copies of test folders. The checkout's small fixtures are wire examples, not a ready-to-mount sync folder; the tests arrange them in the real directory layout.

The preflight rebuilds heads from validated records and checks the referenced Markdown bytes. It flags missing parents, unsupported files/formats, stale note content, case-folded path collisions, and concurrent branches. The index is a cache, not a source of truth. The two-folder report is only for the same vault ID and distinguishes missing information from real tombstones. It prints relative paths, revision IDs and metadata, not note bodies.

- **Exit 0:** The inspected copy is internally consistent (and both snapshots have the same known revisions when two are supplied). This does not prove the provider has delivered every record.
- **Exit 1:** Review is needed before considering any changes. A missing note file, record, or network response is not permission to delete anything.
- **Exit 2:** The preflight cannot inspect the folder or compare different vault IDs.

The preview caps the scan at 5,000 directory entries, 8 KiB per record, 1 MiB per note and 64 MiB of checked content. It does not follow symlinks or hard links. These checks are for a trusted snapshot, not an OS sandbox for a live folder under someone else's control.

Live Android/desktop integration, resumable outbox, conflict-copy content retention, assets, and Nextcloud/Drive provider setup remain separate follow-ups. Never use a live provider or an editable synced SQLite file as a test fixture.

For an opt-in exchange of a single Markdown note, see the [note bundle preview](NOTE-EXCHANGE.md).

The [live-sync pilot plan](LIVE-SYNC-PILOT.md) separates transport, explicit opt-in and progressively tested write behavior.
