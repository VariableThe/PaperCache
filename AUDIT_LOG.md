# Project Audit Log

This log tracks all significant changes, updates, and versions in the PaperCache project.

## 2026-12-30 (macOS: keep Developer ID signing after merging main)

**Change:** Keep a single `bundle.macOS` block in the Tauri config, with Hardened Runtime on and no built-in signing identity. Remove the ad hoc signature check from the Windows and Linux packaging job, and add an offline check that rejects a duplicate block.

**Details/Why:** Merging main left two `bundle.macOS` keys. Parsers keep the last one, so the merged config used ad hoc signing with Hardened Runtime off. The release job takes the identity from `APPLE_SIGNING_IDENTITY` and runs stricter signature and notarization checks on the final archive. Local builds without that variable no longer get the v0.6.4 ad hoc bundle signature. A credentialed notarization run is still needed.

**Files changed:** `src-tauri/tauri.conf.json`, `.github/workflows/release.yml`, `scripts/macos-release.fixtures.mjs`, `docs/macos-release.md`, `AUDIT_LOG.md`.

## 2026-12-24 (macOS: archive findings for v0.6.2 and v0.6.3)

The [December 21 diagnostic run](https://github.com/VariableThe/PaperCache/actions/runs/50782454132/job/156712018684) on Apple Silicon, macOS 15.8.3, checked the published `PaperCache_aarch64.app.tar.gz` for each version. Both matched their expected lengths, SHA-256 hashes and app metadata. Both lacked an app resource seal and failed strict signature verification and Gatekeeper assessment with the same missing-resources error. Only v0.6.3 included the MCP resource, so the failure predates that addition.

The job succeeded in recording failures, not in passing the apps. Neither bundle was installed or launched. This is not a first-launch test or an assessment of newer releases. The [one-off workflow](https://github.com/VariableThe/PaperCache/blob/06145f919aa774a2c50e9d7ea4fb511dc4d5dfdf/.github/workflows/macos-archive-diagnostics.yml) remains in the diagnostic commit, not in active CI.

## 2026-12-23 (Desktop: Markdown organization and checklist editing)
**Change:** Derive automatic note titles without ATX heading markers, expose heading folding in the editor, and add a disabled-by-default checklist continuation preference.

**Details/Why:** Titles stay readable without changing the original Markdown or named files. Fold ranges follow the parsed Markdown hierarchy and do not treat escaped or fenced examples as headings. Collapsing around the cursor keeps it at the visible fold boundary. Checklist continuation respects Markdown list nesting and leaves normal Enter behavior alone when disabled. The native Android preview uses a separate editor and is not changed.

**Files changed:** Desktop settings and settings store, note title surfaces, CodeMirror extensions and Markdown rendering, regression tests, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-24 (Android: verify the integrated notebook)

**Change:** Reconcile the Android notebook with the desktop snapshot validator while preserving its invalid-tombstone regression test. Run the isolated input preview on Android pull requests and the regular debug build on main. Check SystemUI readiness before asking Android to handle edge Back.

**Why:** Compose-only touches cannot prove that Android receives the reserved edges. The emulator must register a software navigation bar and pass native gestures from both edges, three-button Back and the synthetic note round trip before CI uploads the test APK.

## 2026-12-21 (Android: make the side-menu handles actual controls)
**Change:** Replace the decorative side grips and root-wide gesture detector with two inset, 48dp handle buttons in their own toolbar strip. Tapping an arrow opens the button menu; a pull, scrub and release stays one continuous interaction.

**Details/Why:** A phone showed both indicators but did not start a swipe. The previous tests injected into the Compose View directly and the permitted start and angle were narrower than the affordance suggested. The actual touch targets now own their local stroke, allow a slow or mildly diagonal start, and stay mounted while the same pointer scrubs. The untouched outer region belongs to Android Back. The application adds no runtime logging, gesture exclusions, or note mutations. The opt-in Input Preview is intentionally a separate install with a distinct launcher and header. CI checks coexistence with two separately signed prior-identity fixtures and verifies their synthetic data stays private and intact.

**Files changed:** `mobile/android/`, `.github/workflows/android.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Android: discoverable controls throughout the preview)
**Change:** Show the bilateral pull grips, reuse the safe side menu in Trash and Recovery, and make search clear its local filter after the keyboard closes.

**Details/Why:** The otherwise invisible start rail was only 18dp wide. The visible grips provide a wider target without taking the system Back strip, taps, or vertical scrolling. Page navigation yields to a visible keyboard or active editor selection. Real touch tests include multiple short events during the initial pull, wide grips, a vertical scroll from a grip, and Search/Trash/Recovery.

**Files changed:** `mobile/android/`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Android: isolated Side Menu preview build)
**Change:** Add an opt-in debug identity and a visible Side Menu Preview label, leaving the existing debug and release IDs and version strings intact.

**Details/Why:** The previous CI APKs shared a package and version but used different signers. Android will not update across these signers. A separate ID is safer than uninstalling or moving notes. Native CI installs two builds with different signers, verifies their separate UIDs and private scratch data, and exercises the new preview through MainActivity.

**Files changed:** `mobile/android/`, `.github/workflows/android.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Android: one-thumb side menu)
**Change:** Add a bilateral pull, hold, scrub and release menu to the notebook and editor, with a button alternative.

**Details/Why:** Reserve Android's Back edges. The app claims only an inward horizontal start just beyond the reserved edge. Vertical scrolling, keyboard input and text selection keep priority. A neutral Cancel slot, reversible pull and detent haptics keep repeated moves intentional; the drawer never deletes, restores or transfers a note.

**Files changed:** `mobile/android/`, `.github/workflows/android.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Android: page and notebook gestures)
**Change:** Add one-finger navigation on full note pages and the Trash and Recovery drafts screens. Open Preview directly from a notebook row. Show the action during a swipe and add a short guide to Notebook actions.

**Details/Why:** A title-only swipe missed the area where people read and edit. Page swipes yield to vertical scrolling, selection and composing text. A drag must finish in the intended direction; no gesture confirms a destructive action or a transfer. The emulator exposed a restored row hidden above the keyed viewport. Reveal it only after a successful Undo and a matching Room update, without resetting scroll for ordinary list changes.

**Files changed:** `mobile/android/`, `.github/workflows/android.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Android: durable recovery drafts)
**Change:** Show parked conflict drafts under Recovery drafts and store them in the private Android database. Recovery makes a new note only on an explicit request.

**Details/Why:** The recovery entry outlives a snackbar, an original note moving to Trash, and a database reopen. Save copy creates a note and consumes the draft in one database transaction. The receipt records only IDs after recovery, so repeated taps cannot create duplicate copies. Force-stopping before the recovery write commits remains a risk.

**Files changed:** `mobile/android/`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Sync: portable single-note bundles)
**Change:** Add a local desktop exchange command and Android document-picker actions to preview, confirm and export one verified revision chain.

**Details/Why:** Exercise a shared wire format without connecting a vault or provider. Android binds the note and its revision checkpoint in one Room transaction. Dirty edits, unrelated paths, divergent histories and stale imports never replace local content. Android editors bind drafts to the body and epoch they observed; if another editor or exchange wins, stale drafts are held for recovery as separate notes. Older Trash confirmations cannot affect a newer Trash entry. The desktop command writes only a new copy at the selected path. No service, runtime connections, deletes, renames or desktop release edits.

**Files changed:** `sync/`, `mobile/android/`, `.github/workflows/{android,sync-preview}.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Android: shared branding and swipe controls)
**Change:** Use the original desktop mark in the notebook and Android launcher. Swiping the editor title changes mode; swiping a notebook row reveals or hides its actions.

**Details/Why:** Keep the Android preview recognizable and easy to use one-handed. Gestures are scoped to the title or rows, mirror in right-to-left layouts, and never trash notes. Standard tappable controls remain enabled. Device tests use real touches and check both adaptive icon routes.

**Files changed:** `mobile/android/`, `.github/workflows/android.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Android: offline notebook preview)
**Change:** Reused the Android portion of #95/#96 on current main. Added an installable debug preview, native light/dark UI, Markdown preview with task toggles and explicit document import/export.

**Details/Why:** Keep the minimal layout without using a synced database. Restoring a note can't revive a stale pending save; permanent deletion requires confirmation and applies only to Trash. A Room migration adds an epoch without replacing existing data. Hosted CI exercises the real app, unit tests, APK signature and the database on a synthetic emulator. Android is not deployed and doesn't connect to a provider.

**Files changed:** `mobile/android/`, `.github/workflows/android.yml`, `README.md`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Sync: read-only snapshot preflight)
**Change:** Added a version 1 protocol preview and its wire fixtures from #95. The new CLI replays records, checks the portable note bytes and reports conflicts, incomplete histories and unrelated vault IDs without writes.

**Details/Why:** A missing file, mismatched index, or failed provider must not become an overwrite or deletion. The CLI tests both metadata and actual content against synthetic folder copies. Live synchronization and provider setup are explicitly out of scope. The review added a synthetic regression test for invalid tombstones that name a different path from their parent.

**Files changed:** `sync/`, `docs/sync-protocol.md`, `.github/workflows/sync-preview.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Desktop release: v0.6.4)
**Change:** Bump the desktop app and lockfiles to v0.6.4 and add its upgrade note.

**Details/Why:** Ship the guided MCP setup, the tabbed Settings and the whole-bundle macOS signature. No other code changes. This release uses the normal manual workflow.

**Files changed:** Desktop version manifests and locks, `CHANGELOG.md`, `notes/New Features in v0.6.4.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Homebrew updates follow releases)
**Change:** Document that the Homebrew tap now finds, verifies and merges new stable releases itself.

**Details/Why:** Cask updates were opened by hand after each release. The release workflow is unchanged.

**Files changed:** `CONTRIBUTING.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Desktop: Settings and MCP setup)
**Change:** Organize Settings into navigable categories and add a manual setup guide for the bundled, read-only MCP server.

**Details/Why:** Users can find the installed helper, choose an explicit local folder, and copy exact client instructions or configuration without installing an extra server. The setup checks only the fixed resource and selected folder metadata. It does not read notes, touch credentials, persist paths, edit a client config or start a server. The UI explains how to verify and remove the connection in the chosen client and warns about provider visibility.

**Files changed:** `src/Settings.*`, `src/components/McpSettings.tsx`, `src/lib/mcpSetup.*`, `src/{api.ts,types.d.ts,setupTests.ts,App.test.tsx}`, `src/hooks/useGlobalHotkey.ts`, `src-tauri/src/{lib.rs,commands/mod.rs,commands/mcp_settings.rs}`, `mcp/test/stdio.fixtures.ts`, `.github/workflows/ci.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (macOS: sign the whole app bundle)
**Change:** Set Tauri's macOS signing identity to `-` so the bundle and its resources get an ad hoc signature. The release workflow now runs a strict `codesign` check on the packaged archive; a failure leaves the release unpublished.

**Details/Why:** Published builds had only the linker's executable signature, with no sealed resources, so `codesign --verify` failed. This needs no Apple account. Hardened Runtime stays off, as in earlier releases; enable it with notarization. This does not replace Developer ID signing or notarization.

**Files changed:** `src-tauri/tauri.conf.json`, `.github/workflows/release.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (v0.6.2 desktop release)
**Change:** Align all desktop version declarations and lockfiles, and record the reviewed note-preservation fixes in the release notes. Keep desktop release verification intact and move the Homebrew cask change to a separate pull request.

**Details/Why:** A Homebrew update must use the final published Mac archive and pass tap review and checks. Only the reviewed addition of the exact v0.6.2 release note on main can trigger this one release without manual dispatch, and only if the workflow is still on the reviewed commit. Later versions are still manual. No Android, sync or standalone MCP package version changes.

**Files changed:** `package.json`, `package-lock.json`, `src-tauri/{tauri.conf.json,Cargo.toml,Cargo.lock}`, `.github/workflows/release.yml`, `CONTRIBUTING.md`, `CHANGELOG.md`, `notes/New Features in v0.6.2.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Desktop: protect title edits)
**Change:** Ignore unchanged titles, discard an unfinished rename on note switch, and write the first title of a blank note through the same autosave queue as the editor. Use a keyboard-accessible title button, keep long titles on one line, and ignore Enter during input composition.

**Details/Why:** Clicking away could insert “New Note” or rename a file after its first line. A slow first-title save could replace subsequent typing, and failed saves only reached the console. Added app, editor and title-bar regression tests for these interactions.

**Files changed:** `src/App.css`, `src/App.test.tsx`, `src/components/{NoteTitleBar.tsx,NoteTitleBar.test.tsx,Editor.test.tsx}`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Desktop: preserve notes on upgrade, load and delete)
**Change:** Seed missing starter files without replacing edits. Restrict onboarding cleanup to unchanged bundled guides. Keep the existing IPC commands. Distinguish loading, read failure and empty notebooks; require a successful save before opening a new note. Share confirmed deletion and selection handling across search, tag and editor actions.

**Details/Why:** Upgrades could overwrite customized Markdown, and cleanup could remove unrelated notes. An editable placeholder could lose input, a delayed load could change the selection and partial deletions could leave stale rows. Added temporary-vault Rust tests in Ubuntu CI and frontend regression tests. No change to Android, sync, MCP access, or release versions.

**Files changed:** `src-tauri/src/commands/{fs,mod,onboarding}.rs`, `.github/workflows/ci.yml`, `src/App.*`, `src/api.ts`, `src/types.d.ts`, desktop note storage, hotkeys, search and actions, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-21 (Desktop release: v0.6.3)
**Change:** Bump the desktop app and lockfiles to v0.6.3 and add its upgrade note. Check the bundled MCP resource inside the signed macOS and Debian artifacts before publishing.

**Details/Why:** Ship the read-only MCP as part of the desktop install while leaving existing v0.6.2 assets and signatures untouched. The versioned release-note addition can trigger this release once; the normal manual path remains available. Archive checks read the exact bundled file without running or installing the download.

**Files changed:** Desktop version manifests and locks, `CHANGELOG.md`, `CONTRIBUTING.md`, `notes/New Features in v0.6.3.md`, `.github/workflows/release.yml`, and the packaged-MCP verifier and fixtures.

## 2026-12-21 (MCP: include the server in desktop packages)
**Change:** Build the local MCP server and its dependencies into one desktop resource. Run real stdio clients against both the source build and an isolated copy of that resource in CI.

**Details/Why:** Users no longer need a source checkout for MCP. The official TypeScript SDK 2.6.0 supports modern 2026-07-28 requests and legacy initialization. No background process, automatic registration, HTTP listener, write access, vault defaults or changes to published versions.

**Files changed:** `mcp/`, `scripts/bundle-mcp.mjs`, `src-tauri/tauri.conf.json`, `package.json`, `.gitignore`, `.github/workflows/{ci,release}.yml`, `README.md`, `CONTRIBUTING.md`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-20 (MCP: optional read-only Markdown access)
**Change:** Isolated the MCP work from #95 as a standalone stdio package. Require an explicit local vault and expose only bounded list, search and read operations. Added temporary-vault and compiled-client tests to CI.

**Details/Why:** Allow a trusted client to read selected notes without enabling writes or connecting it automatically. Exclude private metadata, command templates, non-Markdown files and links. No changes to desktop behavior, Android, sync or release versions.

**Files changed:** `mcp/`, `.github/workflows/ci.yml`, `README.md`, `CHANGELOG.md`, `AUDIT_LOG.md`.

## 2026-12-20 (Desktop: autosave follows the edited note)
**Change:** Flush the pending debounced save when switching notes. Before renaming, wait for any active write and save the latest content; edits made during the rename follow the new filename.

**Details/Why:** Switching notes used to drop recent edits. A rename also changes the note ID, so discarding the old-ID save without writing before the move leaves stale contents on disk. Serializing writes and the move prevents that loss and prevents a delayed write from restoring the old name. A note removed from the store before its pending save no longer gets written back.

**Files changed:** `src/components/Editor.tsx`, `src/components/Editor.test.tsx`, `src/components/NoteTitleBar.tsx`, `src/lib/noteAutosave.ts`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-12-20 (Rename no longer overwrites another note)
**Change:** `rename_note` refuses a destination that is a different existing file, and the title bar shows rename errors as a toast.

**Details/Why:** `fs::rename` replaces an existing destination on macOS, Linux and Windows, so renaming a note to another note's name silently destroyed that note's content. An existing destination is still accepted when it canonicalizes to the same path as the source, which covers a case-only rename on macOS and Windows. On Linux, `canonicalize` keeps the requested case, so a case-only rename in a case-insensitive directory is refused. Rust unit tests use temporary directories, and a component test covers the toast.

**Files changed:** `src-tauri/src/commands/fs.rs`, `src/components/NoteTitleBar.tsx`, `src/components/NoteTitleBar.test.tsx`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-12-20 (Typecheck script checks the TypeScript projects)
**Change:** `npm run typecheck` now runs `tsc -b`. The root `tsconfig.json` only references `tsconfig.app.json` and `tsconfig.node.json`, and `tsc --noEmit` does not follow references, so the script checked no files and passed even with type errors. The CI typecheck step and the pre-PR check now cover `src/` and `vite.config.ts`, as `npm run build` already did. No app code changes.

## 2026-12-07 (v0.6.1 release)
**Change:** Align the desktop package, Tauri, Cargo, and lockfile versions for the reviewed typography, note search, reminder, and secure-storage fixes. Publish only through the signed release workflow after platform CI passes.

## 2026-12-07 (Desktop typography controls)
**Change:** Add independent size and weight controls for the desktop interface and notes, including the active note title. Keep saved families and existing default sizes, and remeasure the editor after typography changes.

## 2026-12-07 (Release verifier on Ubuntu)
**Change:** Use the checksum-pinned upstream Minisign 2.0.0 binary in the publish job because GitHub's Ubuntu 22.04 runner could not install minisign from apt. Installer targets, embedded public key and verification requirements are unchanged.

## 2026-12-07 (v0.6.0 release)
**Change:** Versioned the separate desktop fonts and switched publication to explicit, version-confirmed CI. The release workflow verifies the source tag, stages all supported targets in a draft, and checks the updater manifest before publication. Existing releases are not modified.

## 2026-12-07 (Independent desktop fonts)
**Change:** Split interface and note-content font preferences. Existing settings migrate their previous font to both controls. Custom names resolve through installed system fonts with a local fallback. No note files, font files, or Tauri permissions are changed.

## 2026-11-25 (Stable note search selection)
**Change:** Keep the highlighted result valid when the list shrinks or is empty. Bind the action menu to the chosen note ID so a list refresh cannot redirect the action.

**Details/Why:** Enter previously used a stale index after result updates. Action menus now keep their target across reordering, and a disappeared target cannot trigger an action on another note. Component tests cover keyboard navigation and action-menu behavior.

**Files changed:** `src/components/NoteSearch.tsx`, `src/components/NoteSearch.test.tsx`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-11-27 (Desktop: resilient reminder cache)
- A corrupt or inaccessible notification cache no longer stops desktop reminder scheduling or in-app notices. The current renderer remembers delivered keys if the cache cannot be written; unknown stored data is left untouched.
- Existing reminder parsing, Tauri scheduling, and on-disk note content are unchanged. Added synthetic cache-failure regressions at the renderer hook entry point.

## 2026-11-02 (Safe-storage Keyring Failure Handling)
**Change:** fix(security): generate a safe-storage master key only after a confirmed missing-key result

**Details/Why:**
1. **Preserve Existing Encrypted Data:** Previously, any keyring read error was treated as a missing credential and caused a replacement encryption key to be stored. Keyring access and platform failures now return an error instead, so PaperCache does not overwrite the key needed to decrypt existing data.
2. **Regression Coverage:** Added focused Rust unit coverage distinguishing the confirmed-missing `NoEntry` result from a keyring failure, without reading or mutating the host keychain.

**Files changed:** `src-tauri/src/commands/keychain.rs`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-07-01 (v0.5.9 Release: Image Support & UI Consistency)
**Change:** feat(release): bump version to 0.5.9; implement image paste support and markdown image widget; align background blur and font typography across modals and timers; extract audio recording features to external project

**Details/Why:**
1. **Version Bump**: Bumped application version to 0.5.9 across `package.json`, `src-tauri/tauri.conf.json`, and `src-tauri/Cargo.toml`. Added release note `notes/New Features in v0.5.9.md`.
2. **Image Support**: Implemented image paste handler in `src/lib/editor/extensions.ts` which captures pasted images, saves them to `.images` directory via Tauri `save_asset` IPC command, and inserts markdown `![image](path)`. Rendered inline via `ImageWidget` in CodeMirror (`src/lib/editor/widgets.ts`, `markdownPlugin.ts`).
3. **UI Consistency**: Standardized background blur styling across search modal and timers menu (`TimersPage.tsx`, `KeybindsModal.tsx`, `App.css`). Ensured timers menu adheres to custom app typography.
4. **Product Scope Separation**: Extracted voice memo audio recording and floating indicator features into a dedicated standalone repository at `~/Projects/Memo` per user instruction.

**Files changed:** `package.json`, `src-tauri/tauri.conf.json`, `src-tauri/Cargo.toml`, `src/api.ts`, `src/types.d.ts`, `src/App.css`, `src/components/KeybindsModal.tsx`, `src/components/TimersPage.tsx`, `src/lib/editor/extensions.ts`, `src/lib/editor/markdownPlugin.ts`, `src/lib/editor/widgets.ts`, `src/lib/editor/widgets.test.ts`, `src-tauri/src/lib.rs`, `src-tauri/src/commands/fs.rs`, `notes/New Features in v0.5.9.md` [NEW], `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-30 (Linux Runner Pinning for `glibc` Compatibility Fix)
**Change:** fix(ci): pin Linux workflow runner to `ubuntu-22.04` across CI and release workflows to ensure `glibc 2.35` compatibility

**Details/Why:**
1. **Linux `glibc` Compatibility**: GitHub Actions updated `ubuntu-latest` to Ubuntu 24.04 LTS, which links built Tauri binaries and AppImages against `glibc 2.38`. When users on Ubuntu 22.04 LTS or Debian 12 attempted to launch the Linux AppImage or run the binary, the dynamic linker failed with `version glibc 2.38 not found`. Changed runner matrix from `ubuntu-latest` to `ubuntu-22.04` and updated conditional steps (`startsWith(matrix.os, 'ubuntu')`) so that compiled Linux artifacts target `glibc 2.35` and run seamlessly on Ubuntu 22.04 LTS and newer distros without requiring OS upgrades.

**Files changed:** `.github/workflows/ci.yml`, `.github/workflows/release.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-29 (v0.5.8 Release: Custom Evaluator, Strict Mode, Dep Cleanup)
**Change:** chore(release): bump version to 0.5.8; replace expr-eval with custom arithmetic evaluator; enable TypeScript strict mode; remove unused dependencies; fix any type in onEvent helper; add coverage thresholds

**Details/Why:**
1. **Version Bump**: Bumped version to 0.5.8 across `package.json`, `package-lock.json`, `Cargo.toml`, `Cargo.lock`, and `tauri.conf.json`. Added release note `notes/New Features in v0.5.8.md`.
2. **expr-eval Replacement**: `expr-eval` had a high-severity prototype pollution vulnerability (GHSA-8gw3-rxh4-v6jx, GHSA-jc85-fpwf-qm7x) with no fix available. Replaced with `src/lib/evaluator.ts` — a ~150-line recursive descent parser supporting `+`, `-`, `*`, `/`, `%`, `^`, parentheses, unary operators, and variable scope resolution. Includes 26 unit tests covering arithmetic, precedence, variables, and error cases. Removed `expr-eval` from `package.json`.
3. **TypeScript Strict Mode**: Enabled `"strict": true` in `tsconfig.app.json`. Codebase was already compatible — zero new type errors.
4. **Unused Dependency Removal**: Removed `@tauri-apps/plugin-fs` and `@tauri-apps/plugin-shell` from `package.json` — these npm packages were not imported anywhere in the JS/TS codebase and had no corresponding Rust plugin in `Cargo.toml`. Note: `@emnapi/core` and `@emnapi/runtime` were initially removed but restored because they are required in the lockfile as transitive WASM fallback dependencies for Linux/Windows CI runners.
5. **API Type Safety**: Changed `onEvent` from `(payload: any) => void` to generic `<T>(name, callback: (payload: T) => void)`, removing the eslint-disable comment.
6. **Coverage Thresholds**: Added minimum coverage guardrails to `vite.config.ts` (statements 65%, branches 50%, functions 55%, lines 65%).

**Files changed:** `package.json`, `package-lock.json`, `src-tauri/Cargo.toml`, `src-tauri/Cargo.lock`, `src-tauri/tauri.conf.json`, `tsconfig.app.json`, `vite.config.ts`, `src/api.ts`, `src/lib/evaluator.ts` [NEW], `src/lib/evaluator.test.ts` [NEW], `src/lib/editor/MathEvaluator.ts`, `src/lib/editor/VariableScope.ts`, `src/hooks/useVariables.ts`, `notes/New Features in v0.5.8.md` [NEW], `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-29 (CI Signing Key Sanitization Fix)
**Change:** fix(ci): sanitize `TAURI_SIGNING_PRIVATE_KEY` before `tauri build` to strip trailing terminal prompt artifacts (`%`) or URL encoding

**Details/Why:**
1. **Secret Key Sanitization**: When copying private keys from macOS Zsh terminals without trailing newlines (`cat ~/.tauri/papercache.key`), Zsh appends an inverted `%` symbol at EOF. When pasted into GitHub repository secrets, this trailing `%` causes base64 decoding errors (`Invalid symbol 37, offset 348`). Added a pre-build workflow step in `.github/workflows/release.yml` to automatically strip trailing `%` symbols and decode URL encoding before running `tauri-action`.

**Files changed:** `.github/workflows/release.yml`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-29 (v0.5.7 Release: Auto-Update Overhaul, On-Demand Update Checks, and Build Fixes)
**Change:** chore(release): bump version to 0.5.7; feat(updater): overhaul auto-update flow with real-time UI feedback ("Checking…"), toast notification with "Restart Now" button, and manifest configuration; fix(api): update `onEvent` listener helper to forward payloads to callbacks fixing TS2345 strict build error

**Details/Why:**
1. **Version Bump**: Bumped application version to 0.5.7 across `package.json`, `package-lock.json`, `Cargo.toml`, `Cargo.lock`, `tauri.conf.json`, `Settings.tsx`, and `setupTests.ts`, and added release note `notes/New Features in v0.5.7.md`.
2. **Auto-Update & On-Demand Checks**: Overhauled Tauri updater mechanism to emit status events and prompt user for controlled restart when updates are ready. Added "Check for Updates" visual feedback in Settings.
3. **Build Fix**: Fixed TS2345 error where `onEvent` discarded payload parameters, ensuring strict `tsc -b` compilation succeeds cleanly.

**Files changed:** `package.json`, `package-lock.json`, `src-tauri/Cargo.toml`, `src-tauri/Cargo.lock`, `src-tauri/tauri.conf.json`, `src/Settings.tsx`, `src/setupTests.ts`, `notes/New Features in v0.5.7.md`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-29 (Security & Repo Hygiene Audit Fixes)
**Change:** chore(ci): pin action references in `release.yml` to SHA digests; chore(repo): untrack build binary `PaperCache_aarch64.app.tar.gz` and update `.gitignore`; fix(rust): replace `#[allow(dead_code)]` with `#[cfg(not(target_os = "macos"))]` on debounce constants

**Details/Why:**
1. **Supply-Chain Security**: Pinned `actions/checkout`, `actions/setup-node`, `dtolnay/rust-toolchain`, and `tauri-apps/tauri-action` in `.github/workflows/release.yml` to immutable SHA digests to prevent action tag hijacking on write-privileged workflows.
2. **Repository Hygiene**: Removed 7MB untracked build archive `PaperCache_aarch64.app.tar.gz` and added `*.app.tar.gz`, `dist/`, and `coverage/` patterns to `.gitignore`.
3. **Rust Config Gating**: Gated `FOCUS_LOSS_DEBOUNCE_MS` in `src-tauri/src/lib.rs` with `#[cfg(not(target_os = "macos"))]` so it is cleanly excluded on macOS where it is not used, eliminating dead-code warnings without blanket suppressions.

**Files changed:** `.github/workflows/release.yml`, `.gitignore`, `src-tauri/src/lib.rs`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---
## 2026-06-29 (Code Quality Refactor & Test Suite)
**Change:** refactor(shortcuts): extract helper to deduplicate global shortcut trigger logic; fix(timers): manage completion timeout lifecycle in store; test(editor): add comprehensive unit test suite for `VariableScope`

**Details/Why:**
1. **Shortcut Deduplication**: Extracted `handle_shortcut_trigger` helper in `src-tauri/src/commands/shortcuts.rs` to replace 16 lines of identical duplicate code across `update_global_shortcut` and `resume_shortcuts`.
2. **Managed Timeout Lifecycle**: Replaced unmanaged 5-second `setTimeout` in `useTimerStore.ts` with a tracked Map of active timeouts aligned to `COMPLETED_TIMER_CLEANUP_MS` (10s), ensuring timers cleaned up early or removed explicitly do not trigger orphan state updates.
3. **VariableScope Unit Tests**: Created `src/lib/editor/VariableScope.test.ts` testing global/note scope merging and debounced regex mathematical expression parsing (`/var x = ...`) using fake timers.

**Files changed:** `src-tauri/src/commands/shortcuts.rs`, `src/store/useTimerStore.ts`, `src/lib/editor/VariableScope.test.ts`, `AUDIT_LOG.md`, `CHANGELOG.md`.

---

## 2026-06-29 (Security & Auto-Update Overhaul)
**Change:** fix(security): pin third-party GitHub Action references in release workflow to immutable SHA-1 digests, disable persisted checkout credentials, and pass stable toolchain selector; fix(updater): overhaul Tauri auto-update mechanism to emit granular status events and require user-triggered restarts

**Details/Why:**
1. **Supply-Chain & CI Security**: Pinned `actions/checkout`, `dtolnay/rust-toolchain`, `actions/setup-node`, and `tauri-apps/tauri-action` to immutable SHA-1 commit hashes in `.github/workflows/release.yml`. Disabled persisted checkout credentials (`persist-credentials: false`) so read-only clones do not store auth tokens. Explicitly passed `toolchain: stable` to `rust-toolchain` action since pinned SHA references do not inherit default branch selectors.
2. **Updater Artifact Configuration**: Enabled `"createUpdaterArtifacts": "v1Compatible"` in `tauri.conf.json` and added `updaterJsonPreferNsis: true` to `release.yml` to ensure manifest generation (`latest.json`) functions properly for both v1 and v2 clients.
3. **Event-Driven Update Flow**: Refactored `check_for_updates` in `system.rs` to emit `update-status` events (`checking`, `available`, `downloading`, `ready`, `error`, `up-to-date`) instead of executing opaque silent updates. Added a user-triggered `restart_app` command.
4. **Contextual UI Feedback**: Updated `Settings.tsx` button to display "Checking…" visual state with disabled interaction during update checks. Updated `App.tsx` to display a persistent toast notification when an update is downloaded and ready, featuring a prominent "Restart Now" button that calls `restart_app`.
5. **Dead Code Gate**: Gated `FOCUS_LOSS_DEBOUNCE_MS` constant in `lib.rs` with `#[cfg(not(target_os = "macos"))]` to prevent unused code warnings on non-macOS targets.

**Files changed:** `.github/workflows/release.yml`, `src-tauri/tauri.conf.json`, `src-tauri/src/lib.rs`, `src-tauri/src/commands/system.rs`, `src/types.d.ts`, `src/api.ts`, `src/store/useAppStore.ts`, `src/App.tsx`, `src/Settings.tsx`, `src/setupTests.ts`, `AUDIT_LOG.md`, `CHANGELOG.md`.

---

## 2026-06-29 (Code Quality Cleanup)
**Change:** refactor: code quality cleanup — dead code, boilerplate, types, constants, AI comments; fix: address PR review findings — listener leak, type contracts, dead ref, stale guard, cfg scope, shortcut loop, timer constant

**Details/Why:**
1. **Dead Code Removal**: Removed `resumeTimer` no-op stub from useTimerStore; removed `onSwipeGesture` (ignored callback) from api.ts and types; removed `themePreset`/`setThemePreset` from useAppStore (duplicated in useSettingsStore, all consumers used the latter); removed `prevNotesRef` from useReminders (assigned but never read).
2. **Boilerplate Consolidation**: `useAppStore.ts` — consolidated 9 setters into `booleanSetter`/`simpleSetter` helpers; `api.ts` — extracted 5×8-line identical listener patterns into shared `onEvent` helper; `KeybindsModal.tsx` — replaced 9 parallel `useState`/`getShortcut` calls with data-driven config array; `useSettingsStore.ts` — removed 11 redundant individual setters (use `setSettings` instead).
3. **Rust Fixes**: Fixed clippy `needless_borrows_for_generic_args` in `notifications.rs`; added doc-commented `[lints.rust] unexpected_cfgs = "allow"` for objc crate macro warnings.
4. **Type Safety**: `any` → typed `GraphControls` interface in GraphView; `Promise<unknown>` → properly typed `openAIChat` response; replaced unsafe `as` casts with wrapper functions; `pauseShortcuts`/`resumeShortcuts` changed to return `Promise<void>`.
5. **Magic Numbers → Named Constants**: Extracted ~25 magic numbers across the codebase (z-indices, timeouts, force params, debounce intervals, canvas dimensions, etc.).
6. **Comment Cleanup**: Removed ~15 pedagogical/AI-generated comments.
7. **PR Review Fixes**: Fixed `onEvent` listener leak (added `disposed` flag); fixed stale-token guard in `useReminders` to gate before backend call; fixed `openAIChat` response validation for missing content; removed dead `searchInputRef`/`useEffect` in App.tsx; narrowed `unexpected_cfgs` suppression; made KeybindsModal global shortcut loop data-driven via config; aligned initial timer tick constant in TimersPage.

**Files changed:** `src/store/useTimerStore.ts`, `src/api.ts`, `src/types.d.ts`, `src/setupTests.ts`, `src/store/useAppStore.ts`, `src/store/useAppStore.test.ts`, `src/store/useSettingsStore.ts`, `src/hooks/useReminders.ts`, `src/components/KeybindsModal.tsx`, `src/components/TimersPage.tsx`, `src/GraphView.tsx`, `src/App.tsx`, `src/lib/editor/extensions.ts`, `src/lib/editor/MathEvaluator.ts`, `src/lib/editor/VariableScope.ts`, `src/components/Editor.tsx`, `src-tauri/src/commands/notifications.rs`, `src-tauri/Cargo.toml`, `src-tauri/src/lib.rs`, `src-tauri/src/macos.rs`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-28 (v0.5.6 Release: Keybinds Modal, Shortcut Mappings, Timer Auto-Delete, and Graph Link Refinement)
**Change:** chore(release): bump version to 0.5.6; feat(shortcuts): add dedicated keybinds settings modal and update global hotkeys (`Cmd+R` for tasks, `Cmd+T` for timers); feat(timers): auto-delete expired timers after 5 seconds; feat(graph): support standard markdown links and wikilinks

**Details/Why:**
1. **Version Bump**: Bumped application version to 0.5.6 across `package.json`, `Cargo.toml`, `tauri.conf.json`, and added release notes file `New Features in v0.5.6.md`.
2. **Keybinds Settings Panel**: Created `ShortcutInput.tsx` as a shared component and `KeybindsModal.tsx` as a dedicated settings panel for remapping shortcuts, accessible via Settings. Added new storage keys in `settingsKeys.ts` and updated `useGlobalHotkey.ts` to dynamically match keyboard events against customizable shortcut settings. Refined UI layout so keycaps are centered horizontally and the container/buttons match the main Settings window.
3. **Keybind Updates**: Updated default shortcuts so `Cmd+R` opens Tasks/Reminders and `Cmd+T` opens the countdown Timers panel, aligning with user navigation habits. Preserved cleared shortcuts via `getShortcut` helper distinguishing `null` from `''`. Dynamically generated the shortcuts reference note (`Cmd+/`) and added recording guards in `useGlobalHotkey.ts` and `ShortcutInput.tsx`. Persisted toggle shortcut changes in `Settings.tsx`.
4. **Timer Auto-Deletion**: Updated `useTimerStore.ts` and `App.tsx` so that when a countdown timer completes, it schedules a targeted 5-second `setTimeout` to call `removeTimer(id)`, reducing UI clutter. Moved backend `timer-complete` event listener to `App.tsx` with robust late-resolution cleanup tracking so completion notifications and auto-cleanup function globally even when the panel is closed or unmounted.
5. **Graph View Link Parsing**: Expanded regex detection in `GraphView.tsx` to link notes using standard markdown links (`[Title](Title.md)`) and wikilinks (`[[Title]]`, stripping aliases like `[[Title|Display]]`) in addition to `/file` links, and removed unused `cz` centroid force values to keep layout logic consistent.

**Files changed:** `package.json`, `src-tauri/Cargo.toml`, `src-tauri/tauri.conf.json`, `notes/New Features in v0.5.6.md`, `src/lib/settingsKeys.ts`, `src/components/ShortcutInput.tsx`, `src/components/KeybindsModal.tsx`, `src/store/useAppStore.ts`, `src/App.tsx`, `src/Settings.tsx`, `src/hooks/useGlobalHotkey.ts`, `src/store/useTimerStore.ts`, `src/components/TimersPage.tsx`, `src/GraphView.tsx`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-27 (API Key Persistence & Graph View Fixes)
**Change:** fix(ai): fix API key saving/clearing logic and macOS keychain credential updating; fix(graph): prevent `fg.graphData` crashes when opening or closing Graph View

**Details/Why:**
1. **API Key Persistence**: When opening Settings, `apiKey` state initialized to empty string `''`. Clicking "Save Settings" after changing other preferences unintentionally took the `else` branch (`await window.electronAPI.setApiKey('')`), erasing existing keys from the OS keyring. Updated `saveSettings` to only save when `apiKey.trim()` is non-empty, and only clear when `!isApiKeySet`. Added an explicit "Clear Key" UI button next to the password input field when an API key is set.
2. **Keyring Credential Updating**: In `src-tauri/src/commands/keychain.rs`, calling `set_password` on an existing keychain entry could fail on macOS. Updated `set_api_key` to delete any existing credential before setting the new password.
3. **Graph View Crash Fixes**: Merged comprehensive defensive checks (`typeof fg.method === 'function'`) and ref caching into `GraphView.tsx` to prevent `fg.graphData is not a function` crashes when unmounting or toggling Graph View via `Cmd+G`.

**Files changed:** `src/Settings.tsx`, `src-tauri/src/commands/keychain.rs`, `src/GraphView.tsx`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-27 (Graph View Bugfix)
**Change:** fix(graph): prevent `e.graphData is not a function` crash on unmount and replace setInterval

**Details/Why:**
1. When navigating to a note from Graph View (`onNodeClick`), the unmounting sequence destroyed internal `react-force-graph-3d` methods on `fgRef.current` before `GraphView`'s effect cleanup ran. Calling `fg.graphData()` threw a TypeError (`e.graphData is not a function`). Added defensive `typeof fg.graphData === 'function'` verification before invocation and introduced `graphDataRef` as a safe fallback cache for node positions.
2. Replaced the active `setInterval` loop in `GraphView.tsx` with a chained `setTimeout` pattern to comply with project timer guidelines (`No setInterval in renderer or main process`).

**Files changed:** `src/GraphView.tsx`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-27 (v0.5.5 Release & Smart Onboarding)
**Change:** chore(release): bump version to 0.5.5; implement smart onboarding and release notes routing

**Details/Why:**
1. Bumped application version from 0.5.3 to 0.5.5 across `package.json`, `src-tauri/Cargo.toml`, and `src-tauri/tauri.conf.json`.
2. Implemented smart onboarding routing: detected brand new installations vs existing user upgrades in `run_onboarding` (`fs.rs`). For new installs, release notes (`New Features in v0.5.5.md`) are suppressed and cleaned up so users open directly into a clean `Welcome.md`. For upgrading users, the release note is copied and opened automatically on startup via `checkVersion` (`App.tsx`).
3. Consolidated settings UI by removing duplicate "Check for updates" option from System settings, keeping it inside the new About menu.
4. Added "Submit a Bug Report" button and About section (logo, Ko-fi link, version display).
5. Fixed Windows path normalization for note IDs and internal links.

**Files changed:** `package.json`, `src-tauri/Cargo.toml`, `src-tauri/tauri.conf.json`, `src/App.tsx`, `src/Settings.tsx`, `src/setupTests.ts`, `src-tauri/src/commands/fs.rs`, `src/hooks/useNoteStorage.ts`, `src/lib/editor/markdownPlugin.ts`, `src/GraphView.tsx`, `CHANGELOG.md`, `AUDIT_LOG.md`.

---

## 2026-06-27 (Lockfile Sync)
**Change:** build(deps): move @emnapi WASM fallbacks to devDependencies for deterministic lockfile resolution across OS targets

**Details/Why:**
When `@emnapi/core` and `@emnapi/runtime` were listed under `optionalDependencies` in `package.json`, running `npm install` on macOS arm64 stripped their resolution metadata from `package-lock.json` (since npm deemed WASM fallback bindings inapplicable to macOS native architecture). However, sub-dependencies like `@rolldown/binding-wasm32-wasi` still referenced them, causing `npm ci` on Linux and Windows runners to crash with `Missing: @emnapi/core@1.11.1 from lock file`. Moved `@emnapi/core` and `@emnapi/runtime` to `devDependencies` to guarantee their resolution entries are preserved in `package-lock.json` across all OS targets.

**Files changed:** `package.json`, `package-lock.json`, `AUDIT_LOG.md`.

---

## 2026-06-27 (Update)
**Change:** fix: resolve TypeScript strict build errors in GraphView and setupTests

**Details/Why:**
Resolved production build (`npm run tauri build` / `tsc -b`) failures caused by strict typing mismatches:
1. **`ForceGraphMethods` Typing (`GraphView.tsx`)** — Configured `ForceGraphInstance` to extend `ForceGraphMethods` imported from `react-force-graph-3d`, enabling type-safe calls to `d3Force`, `strength`, `d3ReheatSimulation`, and `cameraPosition`.
2. **Ref Variance (`GraphView.tsx`)** — Casted `<ForceGraph3D>` ref prop to resolve strict `MutableRefObject` variance mismatch.
3. **Mock Contract (`setupTests.ts`)** — Added missing `onUpdateReady` mock implementation to `window.electronAPI` in unit test environment setup.

**Files changed:** `src/GraphView.tsx`, `src/setupTests.ts`, `AUDIT_LOG.md`, `CHANGELOG.md`.

---

## 2026-06-27
**Change:** fix: address audit findings — ESC logic, IPC types, update UX, mutex safety, ESLint (PR #68)

**Details/Why:**
Full-pass code-quality audit surfaced several correctness bugs and robustness issues that were fixed in a single PR:

1. **ESC key logic** (`useGlobalHotkey.ts`) — The window was being hidden before checking whether any overlay (graph, timer panel, reminders) was open. Restructured to dismiss overlays in priority order; window hides only as final fallback.
2. **IPC `void` types** (`types.d.ts`, `api.ts`) — `openExternal`, `openFile`, `setLaunchAtStartup`, `quitApp` were declared as returning `void` but the underlying `invoke()` is async. Changed to `Promise<void>`; `setLaunchAtStartup` now returns its promise instead of fire-and-forget.
3. **Silent auto-restart** (`system.rs`) — App was calling `app.restart()` immediately after an update download with no user notice. Now runs download in a background Tokio task, emits `update-ready` to the frontend (which shows a toast), waits 3 seconds, then restarts.
4. **Mutex `unwrap()` panics** (`shortcuts.rs`) — Two `.unwrap()` calls on `Mutex::lock()` replaced with `.map_err(|e| e.to_string())?` for graceful error propagation.
5. **Dead-end Pause button** (`TimersPage.tsx`) — Removed the ⏸ button since `resumeTimer` is an unimplemented stub; a button with no un-pause path was worse UX than no button.
6. **macOS `AppHandle` memory leak** (`macos.rs`) — Added a `SAFETY` comment documenting why `Box::into_raw` is intentionally not paired with `Box::from_raw`.
7. **ESLint warnings** (`GraphView.tsx`) — Introduced a `ForceGraphInstance` interface replacing the `any` ref type; snapshotted `fgRef.current` inside effect body to fix stale-ref cleanup warning.
8. **`react`/`react-dom` dependency category** (`package.json`) — Moved from `devDependencies` to `dependencies`.

**Files changed:** `src/hooks/useGlobalHotkey.ts`, `src/types.d.ts`, `src/api.ts`, `src/App.tsx`, `src-tauri/src/commands/system.rs`, `src-tauri/src/commands/shortcuts.rs`, `src-tauri/src/macos.rs`, `src/components/TimersPage.tsx`, `src/GraphView.tsx`, `package.json`, `CHANGELOG.md`.

---

## 2026-06-25
**Change:** fix: switch autostart from LaunchAgent to LoginItem (AppleScript)

**Details/Why:**
The app was registered via `MacosLauncher::LaunchAgent`, creating a hidden `.plist` in `~/Library/LaunchAgents/` invisible to the user. Changed to `MacosLauncher::AppleScript`, which uses AppleScript to register via System Events — the app now appears in System Settings > General > Login Items as a user-manageable entry. The `--silently` flag and `hide_dock_icon()` still work as before.

**Files changed:** `src-tauri/src/lib.rs`, `CHANGELOG.md`.

---

### 2026-06-25 - fix: remove macOS frameless window 28px shift compensation (PR #62)

**Details/Why:**
The v0.5.4 window-state fix incorrectly added +/-28px compensation for a supposed macOS frameless window titlebar offset in `tauri-plugin-window-state`. Tracing through the full stack (`tauri-plugin-window-state` v2.4.1 → `tauri-runtime-wry` → `tao` 0.35.3) confirmed no such offset exists for `decorations: false` windows — `outer_position()` returns the window frame origin and `set_position()` sets it correctly. Removed all compensation from save and restore paths.

**Files changed:** `src-tauri/src/commands/system.rs`, `src-tauri/src/lib.rs`, `CHANGELOG.md`.

---

### 2026-06-25 - fix: shortcut key pill "+" centered between key caps

**Details/Why:**
In the Settings global shortcuts section, the `renderShortcutDisplay` function grouped each key cap and the `+` to its right in a wrapper `<span>`, with the outer container using `justify-content: space-evenly`. This made the `+` appear closer to the left key cap. Fixed by flattening to `<Fragment>` siblings in a flex row with `justify-content: center` and `gap: 4px`.

**Files changed:** `src/Settings.tsx`, `CHANGELOG.md`.

---

### 2026-06-25 - fix: hide scrollbars on Windows/Linux in Settings and editor

**Details/Why:**
`.settings-content` and `.editor-container` used `overflow-y: auto`/`overflow: auto` without scrollbar-hiding rules. macOS overlay scrollbars auto-hide, but Windows/Linux show persistent scrollbars. Added `scrollbar-width: none` (Firefox), `-ms-overflow-style: none` (IE/Edge), and `::-webkit-scrollbar { display: none }` (Chrome/Edge/Safari) to both containers.

**Files changed:** `src/Settings.css`, `src/App.css`, `CHANGELOG.md`.

---

### 2026-06-25 - fix: window state persistence and login-item toggle desync (v0.5.4)

**Details/Why:**
Two bug fixes for window state and settings reliability:

1. **Window position/size not persisting across restarts**: The `tauri-plugin-window-state` v2.4.1's `on_window_ready` fires before the macOS display server is ready, causing `available_monitors()` to return empty and the saved position to be silently discarded. Fixed with a two-pronged approach: (a) `lib.rs:107-140` spawns a background thread that sleeps 300ms then dispatches `restore_state` + direct file read via `run_on_main_thread` — ensures display server is ready; (b) `commands/system.rs:33-73` new `restore_window_state` command reads `.window-state.json` directly and calls `set_position`/`set_size`, bypassing the plugin's intersection check as a fallback. Both tray "Quit" and Settings "Quit" now call `app.save_window_state()` explicitly before `app.exit(0)`.

2. **Launch-at-startup toggle desync with macOS System Settings**: The toggle only read from `localStorage`, so removing PaperCache from System Settings left it permanently stuck on. Fixed by adding `get_launch_at_startup` Tauri command (`system.rs:96-98`) that queries `app.autolaunch().is_enabled()`, bridged to frontend via `api.ts`/`types.d.ts`. `Settings.tsx:52-59` runs `getLaunchAtStartup()` on mount to sync toggle and `localStorage` with real OS state.

**Files changed:** `src-tauri/src/commands/system.rs`, `src-tauri/src/tray.rs`, `src-tauri/src/lib.rs`, `src/App.tsx:56`, `src/Settings.tsx:48-61`, `src/Settings.test.tsx`, `src/types.d.ts`, `src/api.ts`, `CHANGELOG.md`.

---

## 2026-06-24 - (Uncommitted)
**Change:** feat: graph view rebuilt, Windows focus-loss fix, Cmd+/ shortcuts, welcome revamp (v0.5.3)

**Details/Why:**
Major graph view overhaul and cross-platform fixes:

1. **Flat Circle Nodes with Occlusion**: Replaced default 3D spheres with `CircleGeometry` meshes. Circles render in the transparent pass at `renderOrder: 1` (after edges), with `depthWrite: true` — edges passing through nodes are now cleanly occluded.

2. **Always-Visible Labels**: Each node returns a `THREE.Group` containing the circle mesh plus a canvas-based `THREE.Sprite` label. Labels are positioned below each circle and always visible (never fade on zoom).

3. **Cmd+F Fuzzy Search in Graph**: Search bar with character-order fuzzy matching, arrow-key navigation, and Enter to fly the camera to the matched node.

4. **Folder Clustering**: `d3-force` `forceX`/`forceY` at 0.008 strength weakly attract same-folder nodes toward shared centroids on a 60-unit radius, creating subtle visual groupings.

5. **Cmd+Shift+N No Longer Hides Open App**: Changed the Rust global shortcut handler in `shortcuts.rs` — for `new-note` action, window only shows if hidden; never hides when already visible. All other shortcuts (toggle, etc.) retain `toggle_window` behavior.

6. **Windows Focus-Loss Debounce**: `lib.rs` focus-loss handler now uses a 200ms debounce via `AtomicBool` + `std::thread::spawn`. Clicking the title bar on Windows 10 briefly triggers `Focused(false)` — the debounce waits 200ms for a matching `Focused(true)` before hiding. On macOS, hide remains immediate.

7. **Cmd+/ Shortcuts Reference**: New shortcut opens or auto-creates `Shortcuts.md` with all keyboard shortcuts and slash commands listed.

8. **Fresh Install Welcome**: Version check in `App.tsx` detects `null` last-seen-version (fresh install) and opens `Welcome.md` instead of looking for a new-features note. The Rust onboarding template (`fs.rs`) was revamped with a bullet-list feature overview.

9. **Lazy-Loaded Graph**: `GraphView` dynamically imported via `React.lazy()` — Three.js bundle (~1.3 MB) loads only on first graph open.

10. **Doc Updates**: Version bumped to 0.5.3 across all manifest files. `CHANGELOG.md`, `features.md`, `README.md`, `notes/New Features in v0.5.3.md` all updated.

---

## 2026-06-24 - Native Notifications, Timers, DSL Engine, WebGL Graph
**Change:** feat: native notifications, timers, DSL regex engine, WebGL graph with folder attraction

**Details/Why:**
Implemented four major platform features as requested:

1. **Native Reminder Notifications (Rust Backend):** Removed the old Web Notification API + `setTimeout` polling loop from the JS renderer. All reminder scheduling is now delegated to a new `commands/notifications.rs` Rust module. Uses `tokio::spawn` + `tokio::time::sleep` to wait for exact due times and fires native OS notifications via `tauri_plugin_notification`. This ensures reminders are reliable when the app is minimized, handles OS notification permission gracefully, and eliminates renderer-side timer drift. A `reminder-fired` Tauri event is emitted to the frontend to show an in-app toast and update localStorage.

2. **Timers:** Added a new `useTimerStore.ts` Zustand store and `TimersPage.tsx` component with a glassmorphic panel UI. Countdowns use a chained `setTimeout` pattern (no `setInterval`) for drift-corrected display. The Rust backend (`schedule_timer` / `cancel_timer` commands) fires the native OS notification and emits `timer-complete` on completion — ensuring timers complete even when minimized. A "Timers" button was added to `MainActionMenu`, and the `/timer` slash command was added to the editor.

3. **DSL Regex Parsing Engine:** Created `src/lib/editor/dslPlugin.ts` — a factory `createRegexPlugin(rules: DSLRule[])` that generates CodeMirror ViewPlugins. Scans only `view.visibleRanges` per update tick (O(visible lines)), guaranteeing lag-free typing at any document size. Supports `className` mark decorations, `widget` factories, and `onMatch` callbacks per rule.

4. **WebGL Graph with Folder Attraction:** Replaced `react-force-graph-2d` (Canvas 2D) with `react-force-graph-3d` (Three.js / WebGL) lazy-loaded via `React.Suspense`. The graph is configured in 2D mode (z-axis locked). Added custom `d3-force` `forceX` and `forceY` forces that pull nodes toward per-folder centroid positions, creating organic cluster layouts where notes from the same folder attract each other.

**Files changed:** `src-tauri/src/commands/notifications.rs` [NEW], `src-tauri/src/commands/mod.rs`, `src-tauri/src/lib.rs`, `src-tauri/Cargo.toml`, `src-tauri/capabilities/default.json`, `package.json`, `src/types.d.ts`, `src/api.ts`, `src/hooks/useReminders.ts`, `src/hooks/useReminders.test.ts`, `src/store/useAppStore.ts`, `src/store/useTimerStore.ts` [NEW], `src/components/TimersPage.tsx` [NEW], `src/components/MainActionMenu.tsx`, `src/lib/editor/slashCommands.ts`, `src/lib/editor/dslPlugin.ts` [NEW], `src/GraphView.tsx`, `src/App.tsx`, `src/App.css`.

---

## 2026-06-24 - (Uncommitted)
**Change:** feat: add slash command autosuggest, auto-open new features note, and tag action menu for v0.5.2

**Details/Why:**
Implemented a ghost-text inline autosuggest widget for slash commands to reduce friction. Added logic to auto-open `New Features in v[version].md` once per update, and automatically cleanup older version notes in the base directory via `fs.rs`. Replaced `/task-done` with `/check` to streamline UX. Added a right-click inline Tag Action Menu to allow bulk deletion and native Tauri-based export of notes containing specific tags. Fixed UI collision issues where the tag menu was inheriting `.note-action-menu` CSS class and spawning off-screen.

---

## 2026-06-23 - (Uncommitted)
**Change:** fix: shift all keybinds to Alt and disable window auto-hide

**Details/Why:**
Changed default keybindings across the application from `Ctrl/Cmd` to `Alt` to prevent conflicts. Disabled auto-hide on focus loss in `lib.rs` to allow the app to be used as a persistent window, fixing Wayland shortcut issues.

---

## 2026-06-23 - a250dce8a
**Change:** feat: enable auto-updates on startup and add manual check button

**Details/Why:**

---

## 2026-06-23 - 1b84df0ff
**Change:** fix: remaining 5 issues from user plan

**Details/Why:**

---

## 2026-06-23 - 5ca20d975
**Change:** style: run prettier on App.css

**Details/Why:**

---

## 2026-06-23 - b38393e16
**Change:** fix: final v0.5.0-beta fixes and pipeline repair

**Details/Why:**

---

## 2026-06-23 - c10990f77
**Change:** Merge pull request #43 from VariableThe/feature/tauri-migration

**Details/Why:**
fix: ignore legacy Electron window-state.json files when loading notes
---

## 2026-06-23 - d88a88329
**Change:** Merge pull request #42 from VariableThe/VariableThe-patch-4

**Details/Why:**
Update README.md
---

## 2026-06-23 - cdaf5c781
**Change:** Update README.md

**Details/Why:**

---

## 2026-06-23 - 4a166b557
**Change:** fix: ignore legacy Electron window-state.json files when loading notes

**Details/Why:**

---

## 2026-06-23 - f89eb6d10
**Change:** Merge pull request #41 from VariableThe/feature/tauri-migration

**Details/Why:**
chore: ignore window-state.json
---

## 2026-06-23 - 5608178b2
**Change:** chore: ignore window-state.json

**Details/Why:**

---

## 2026-06-23 - 666ede05c
**Change:** Merge pull request #40 from VariableThe/feature/tauri-migration

**Details/Why:**
chore: documentation and CI/CD fixes
---

## 2026-06-23 - f8f51faf9
**Change:** ci: fix Homebrew Cask auto-update logic for Tauri artifact names

**Details/Why:**

---

## 2026-06-23 - 2b941c48e
**Change:** docs: remove zoom shortcuts from README

**Details/Why:**

---

## 2026-06-23 - f72b83a8b
**Change:** Merge pull request #39 from VariableThe/feature/tauri-migration

**Details/Why:**
v0.5.0-beta: Tauri Migration
---

## 2026-06-23 - 35be397a1
**Change:** docs: add TAURI_MIGRATION.md

**Details/Why:**

---

## 2026-06-23 - ffc9f57a0
**Change:** v0.5.0-beta: Tauri Migration

**Details/Why:**

---

## 2026-06-23 - be279b7c1
**Change:** fix: shortcut input styling, prevent Escape from closing app, prevent window drift

**Details/Why:**

---

## 2026-06-23 - 666e275e8
**Change:** fix: enable macOSPrivateApi to fix black corners on transparent windows

**Details/Why:**

---

## 2026-06-23 - f30b20ed3
**Change:** fix: remove invalid Objective-C selector call causing panic on launch

**Details/Why:**

---

## 2026-06-23 - 8db08c783
**Change:** fix: resolve window cascading and shadow glitches, update performance audit

**Details/Why:**

---

## 2026-06-23 - 587fd7369
**Change:** Merge pull request #38 from VariableThe/fix/ts-build-errors

**Details/Why:**
fix: remove beta from version to fix Windows MSI bundle error
---

## 2026-06-23 - ecb47f5cd
**Change:** fix: remove beta from version to fix Windows MSI bundle error

**Details/Why:**

---

## 2026-06-23 - 39f484c62
**Change:** Merge pull request #37 from VariableThe/fix/ts-build-errors

**Details/Why:**
fix: resolve TS build errors related to expr-eval and vitest
---

## 2026-06-23 - af869e4b7
**Change:** fix: resolve TS build errors related to expr-eval and vitest

**Details/Why:**

---

## 2026-06-23 - 7e85f4ce3
**Change:** Merge pull request #36 from VariableThe/fix/github-action-tauri

**Details/Why:**
Fix/GitHub action tauri
---

## 2026-06-23 - abeb0577f
**Change:** fix: add tauri script for github action

**Details/Why:**

---

## 2026-06-22 - c8218a284
**Change:** fix: resolve eslint and clippy warnings

**Details/Why:**

---

## 2026-06-22 - f1364165e
**Change:** chore: clean up orphaned files and co-locate tests

**Details/Why:**

---

## 2026-06-22 - 09ad105b5
**Change:** docs: fix stale Electron references in features.md and CONTRIBUTING.md

**Details/Why:**

---

## 2026-06-22 - a5922693c
**Change:** Merge pull request #35 from VariableThe/chore/tauri-docs-v0.5.0

**Details/Why:**
v0.5.0-beta: Tauri Migration
---

## 2026-06-22 - de4350a24
**Change:** fix: regenerate package-lock.json from scratch for CI sync

**Details/Why:**

---

## 2026-06-22 - 5397fb511
**Change:** fix: sync package-lock.json for CI

**Details/Why:**

---

## 2026-06-22 - 16f4b76ba
**Change:** v0.5.0-beta: Tauri Migration

**Details/Why:**

---

## 2026-06-22 - b9755fd9f
**Change:** Merge pull request #34 from VariableThe/fix/package-lock-sync

**Details/Why:**
fix: synchronize package-lock for cross-platform builds
---

## 2026-06-22 - 821b3e2ed
**Change:** fix: synchronize package-lock for cross-platform builds

**Details/Why:**

---

## 2026-06-22 - 3e506c424
**Change:** Merge pull request #33 from VariableThe/chore/clean-dependencies

**Details/Why:**
chore: clean up orphaned and unused dev dependencies
---

## 2026-06-22 - 2c767c3c2
**Change:** chore: clean up orphaned and unused dev dependencies

**Details/Why:**

---

## 2026-06-22 - c0977f663
**Change:** Merge pull request #32 from VariableThe/docs-gatekeeper-warning

**Details/Why:**
Docs: Improve macOS Gatekeeper warning
---

## 2026-06-22 - 333f8f2ed
**Change:** docs: improve macos gatekeeper warning

**Details/Why:**

---

## 2026-06-22 - 93be431df
**Change:** Merge pull request #31 from VariableThe/update-screenshots

**Details/Why:**
Docs: Update README with new feature showcase screenshots
---

## 2026-06-22 - e0673321f
**Change:** docs: update readme with new feature showcase screenshots

**Details/Why:**

---

## 2026-06-22 - b381cdb5d
**Change:** Merge pull request #30 from VariableThe/fix-onboarding-update

**Details/Why:**
Fix: Force-update onboarding docs for existing users
---

## 2026-06-22 - 32a2a8734
**Change:** fix: forcefully update markdown onboarding for existing users

**Details/Why:**

---

## 2026-06-22 - 6dfaeaece
**Change:** Merge pull request #29 from VariableThe/chore-update-philosophy

**Details/Why:**
Docs: Ground the core philosophy and add Antinote origin story
---

## 2026-06-22 - 5f66af8d2
**Change:** docs: ground philosophy and add antinote origin story

**Details/Why:**

---

## 2026-06-22 - 5260e4630
**Change:** Merge pull request #28 from VariableThe/fix-onboarding-openrouter

**Details/Why:**
Docs: Add OpenRouter API key link to onboarding
---

## 2026-06-22 - fdaddb5c2
**Change:** docs: add openrouter api key link to onboarding

**Details/Why:**

---

## 2026-06-22 - 078b47c26
**Change:** Merge pull request #27 from VariableThe/VariableThe-patch-3

**Details/Why:**
Update PERFORMANCE_AUDIT.md
---

## 2026-06-22 - e4395c76b
**Change:** Update PERFORMANCE_AUDIT.md

**Details/Why:**

---

## 2026-06-22 - eca60354f
**Change:** Merge pull request #26 from VariableThe/VariableThe-patch-2

**Details/Why:**
Update OS version in performance audit documentation
---

## 2026-06-22 - 21228254f
**Change:** Update OS version in performance audit documentation

**Details/Why:**

---

## 2026-06-22 - fc3f0456b
**Change:** Merge pull request #25 from VariableThe/VariableThe-patch-1

**Details/Why:**
Update PERFORMANCE_AUDIT.md
---

## 2026-06-22 - 01e468fc6
**Change:** Update PERFORMANCE_AUDIT.md

**Details/Why:**

---

## 2026-06-22 - 235790b27
**Change:** Merge pull request #24 from VariableThe/fix-release-sync-step

**Details/Why:**
CI: Remove redundant npm version sync step
---

## 2026-06-22 - 6b4a79e6e
**Change:** ci: remove unnecessary npm version sync step

**Details/Why:**

---

## 2026-06-22 - 8da45c35a
**Change:** Merge pull request #23 from VariableThe/fix-release-workflow

**Details/Why:**
CI: Strictly sync release tags with package.json
---

## 2026-06-22 - 87184535f
**Change:** ci: read release version strictly from package.json

**Details/Why:**

---

## 2026-06-22 - 716e5ae44
**Change:** Merge pull request #22 from VariableThe/release-0.4.0

**Details/Why:**
Release v0.4.0
---

## 2026-06-22 - 8d5c23bfd
**Change:** chore: regenerate package-lock.json to fix emnapi CI error

**Details/Why:**

---

## 2026-06-22 - b8652d603
**Change:** chore: sync package-lock.json

**Details/Why:**

---

## 2026-06-22 - 036276ec8
**Change:** chore: release v0.4.0 with updated docs and onboarding

**Details/Why:**

---

## 2026-06-22 - 1a4a4ad3c
**Change:** Merge pull request #21 from VariableThe/update-security-md

**Details/Why:**
docs: simplify security policy
---

## 2026-06-22 - 0b7db023a
**Change:** docs: simplify security policy

**Details/Why:**

---

## 2026-06-22 - c576b17ac
**Change:** Merge pull request #20 from VariableThe/add-llms-txt

**Details/Why:**
docs: add llms.txt for AI context
---

## 2026-06-22 - 6e1258bff
**Change:** docs: add llms.txt for AI context

**Details/Why:**

---

## 2026-06-22 - 67bbcd757
**Change:** Merge pull request #19 from VariableThe/feat/shortcut-recorder

**Details/Why:**
feat: UI improvements and recording bug fixes
---

## 2026-06-22 - da51cfe31
**Change:** ci: automate release on push to main

**Details/Why:**

---

## 2026-06-22 - a6ac8a560
**Change:** Merge pull request #18 from VariableThe/feat/shortcut-recorder

**Details/Why:**
feat: interactive shortcut recorder in settings
---

## 2026-06-22 - 6dd614a2c
**Change:** feat: render shortcut keys as squircles and pause global shortcuts while recording

**Details/Why:**

---

## 2026-06-22 - 9211ca184
**Change:** feat: use symbols for shortcut display

**Details/Why:**

---

## 2026-06-22 - fe4be4635
**Change:** feat: replace text inputs with interactive shortcut recorder in settings

**Details/Why:**

---

## 2026-06-22 - ca42baa1f
**Change:** Merge pull request #17 from VariableThe/fix/internal-link-overwrite

**Details/Why:**
fix: prevent linked notes from being overwritten with old state
---

## 2026-06-22 - 2d3e14887
**Change:** fix: completely remount CodeMirror on note change to prevent state overwrites

**Details/Why:**

---

## 2026-06-21 - d808eb150
**Change:** docs: add core philosophy

**Details/Why:**

---

## 2026-06-21 - b1883cc4b
**Change:** Merge pull request #16 from VariableThe/feat/production-hardening

**Details/Why:**
chore: final cleanup and lint fixes
---

## 2026-06-21 - d280c6e06
**Change:** docs: add ko-fi support link

**Details/Why:**

---

## 2026-06-21 - 950ccff30
**Change:** chore: final cleanup and lint fixes

**Details/Why:**

---

## 2026-06-21 - 73535a6c9
**Change:** Merge pull request #15 from VariableThe/feat/production-hardening

**Details/Why:**
feat: Production readiness & security hardening
---

## 2026-06-21 - a2f80e74b
**Change:** fix: support closing Tasks and Graph view with Escape key

**Details/Why:**

---

## 2026-06-21 - 840eec732
**Change:** ui: normalize fonts across the app according to settings and adjust weights

**Details/Why:**

---

## 2026-06-21 - 02b1c6660
**Change:** ui: adjust Graph View font and hide node labels on zoom out

**Details/Why:**

---

## 2026-06-21 - 2e7655406
**Change:** fix: import autoUpdater as CJS default export

**Details/Why:**

---

## 2026-06-21 - e300f4a93
**Change:** chore: bump version to 0.2.10

**Details/Why:**

---

## 2026-06-21 - 74d96589f
**Change:** 0.1.18

**Details/Why:**

---

## 2026-06-21 - 20cf69f10
**Change:** chore: address PR review feedback and fix dev build

**Details/Why:**

---

## 2026-06-21 - e28566e9c
**Change:** fix: apply CodeRabbit auto-fixes

**Details/Why:**
Fixed 5 file(s) based on 7 unresolved review comments.

Co-authored-by: CodeRabbit <noreply@coderabbit.ai>
---

## 2026-06-21 - 1e7f47682
**Change:** chore: Sync package-lock.json

**Details/Why:**

---

## 2026-06-21 - cf9770dda
**Change:** feat: Production readiness & security hardening

**Details/Why:**

---

## 2026-06-21 - ecdf6781d
**Change:** Merge pull request #14 from VariableThe/docs/update-demo-images

**Details/Why:**
docs: update README with new demo images
---

## 2026-06-21 - 75d828c6e
**Change:** docs: update README with new demo images

**Details/Why:**

---

## 2026-06-21 - 45f617909
**Change:** Merge pull request #13 from VariableThe/fix-agent-rule-violations

**Details/Why:**
Fix agent rule violations
---

## 2026-06-21 - 8c43d0303
**Change:** fix: resolve tasks toggle listener leak and rename menu button

**Details/Why:**

---

## 2026-06-20 - 375b5a7ed
**Change:** fix: apply CodeRabbit auto-fixes

**Details/Why:**
Fixed 3 file(s) based on 2 unresolved review comments.

Co-authored-by: CodeRabbit <noreply@coderabbit.ai>
---

## 2026-06-21 - 8d028e67e
**Change:** Merge pull request #12 from VariableThe/fix-agent-rule-violations

**Details/Why:**
fix: resolve architecture rule violations from AGENTS.md
---

## 2026-06-21 - 369b454ed
**Change:** fix: resolve architecture rule violations from AGENTS.md

**Details/Why:**

---

## 2026-06-20 - f2aed06f6
**Change:** Merge pull request #11 from VariableThe/feature/component-refactor-and-math-fixes

**Details/Why:**
CI/CD Pipeline Refactoring and Test Type Fixes
---

## 2026-06-20 - b04e33035
**Change:** Refactor release.yml to use matrix strategy, sync version, and auto-update homebrew tap

**Details/Why:**

---

## 2026-06-20 - a8d4f0f5a
**Change:** Merge pull request #10 from VariableThe/feature/component-refactor-and-math-fixes

**Details/Why:**
Refactor App.tsx, fix MathEvaluator, and optimize bundles
---

## 2026-06-20 - 0e655854c
**Change:** Fix mock view annotations in widgets.test.ts

**Details/Why:**

---

## 2026-06-20 - 91e2eb1b8
**Change:** Fix inline bugs and verify math evaluator stability

**Details/Why:**

---

## 2026-06-20 - 408790d6f
**Change:** Refactor App components, fix math logic, and fix build typescript errors

**Details/Why:**

---

## 2026-06-20 - 1c30cf59a
**Change:** Update LICENSE

**Details/Why:**

---

## 2026-06-20 - ef84064e7
**Change:** Merge pull request #9 from VariableThe/perf-optimizations

**Details/Why:**
perf: optimize mathjs lazy loading and debouncing
---

## 2026-06-20 - 9aee209e3
**Change:** fix: resolve TS catch clause type and useVariables race condition

**Details/Why:**

---

## 2026-06-20 - b4b60d4dd
**Change:** perf: optimize mathjs lazy loading and debouncing

**Details/Why:**

---

## 2026-06-20 - ebb422316
**Change:** docs: add comprehensive project rules for agents

**Details/Why:**

---

## 2026-06-20 - 99a0aad69
**Change:** chore: add agent rules to prevent direct pushes to main

**Details/Why:**

---

## 2026-06-20 - 6e5fb4cf0
**Change:** feat: interactive hex color pills and DD-MM-YYYY date support

**Details/Why:**

---

## 2026-06-20 - d6d58ca2b
**Change:** style: change default number highlighting color to pastel blue

**Details/Why:**

---

## 2026-06-20 - f33d06863
**Change:** fix: memory leak in power IPC listeners

**Details/Why:**

---

## 2026-06-20 - 6b6d2d1aa
**Change:** docs: link performance audit in README

**Details/Why:**

---

## 2026-06-20 - f801f04ae
**Change:** Update performance audit status

**Details/Why:**

---

## 2026-06-20 - 3a329cadb
**Change:** Fix performance and battery issues

**Details/Why:**

---

## 2026-06-20 - 4cecf985d
**Change:** Merge branch 'fix/settings-tests'

**Details/Why:**

---

## 2026-06-20 - 21d9321ec
**Change:** docs: refresh features list

**Details/Why:**

---

## 2026-06-20 - f64087625
**Change:** Merge pull request #8 from VariableThe/fix/settings-tests

**Details/Why:**
test: fix broken settings tests
---

## 2026-06-20 - 7644dfd24
**Change:** test: fix broken tests after UI and safe storage updates

**Details/Why:**

---

## 2026-06-20 - f51dff1b0
**Change:** Merge pull request #7 from VariableThe/fix/openrouter-defaults-and-settings

**Details/Why:**
fix: updated openrouter defaults and settings window
---

## 2026-06-20 - f4be61061
**Change:** fix: updated openrouter defaults and made settings window track main window bounds

**Details/Why:**

---

## 2026-06-20 - e90bccf1e
**Change:** 0.1.17

**Details/Why:**

---

## 2026-06-20 - 5cbe87b02
**Change:** Add GH_TOKEN to package script

**Details/Why:**

---

## 2026-06-20 - 2121cd375
**Change:** 0.1.16

**Details/Why:**

---

## 2026-06-20 - c73f2eede
**Change:** Fix final two TS errors

**Details/Why:**

---

## 2026-06-20 - 9b085b431
**Change:** 0.1.15

**Details/Why:**

---

## 2026-06-20 - d00d16399
**Change:** Remove exactOptionalPropertyTypes

**Details/Why:**

---

## 2026-06-20 - 1ee93519b
**Change:** 0.1.14

**Details/Why:**

---

## 2026-06-20 - 0c10d9836
**Change:** 0.1.13

**Details/Why:**

---

## 2026-06-20 - 7782afbff
**Change:** Disable strict mode to fix build

**Details/Why:**

---

## 2026-06-20 - 1ba8687a0
**Change:** 0.1.12

**Details/Why:**

---

## 2026-06-20 - 24c247e24
**Change:** Change npm ci to npm install

**Details/Why:**

---

## 2026-06-20 - 21053d058
**Change:** 0.1.11

**Details/Why:**

---

## 2026-06-20 - 290e1a5f6
**Change:** Fix GH Actions node version and runner

**Details/Why:**

---

## 2026-06-20 - e8467aece
**Change:** 0.1.10

**Details/Why:**

---

## 2026-06-20 - 26422cf47
**Change:** Update package-lock

**Details/Why:**

---

## 2026-06-20 - 1b28deff8
**Change:** 0.1.9

**Details/Why:**

---

## 2026-06-20 - 2d46b7513
**Change:** Refactor App.tsx, move to zustand, and update code quality (#6)

**Details/Why:**

---

## 2026-06-20 - 0cd6242dd
**Change:** 0.1.8

**Details/Why:**

---

## 2026-06-20 - 955b8ea1a
**Change:** 0.1.7

**Details/Why:**

---

## 2026-06-20 - 05a2010eb
**Change:** Merge pull request #5 from VariableThe/feature/tasks

**Details/Why:**
feat: Add Tasks feature
---

## 2026-06-20 - e36a94c72
**Change:** feat: Add Tasks feature, onboard docs, and updates

**Details/Why:**

---

## 2026-06-15 - c0d1328e5
**Change:** Merge pull request #4 from VariableThe/feature/currency-and-open-note

**Details/Why:**
feat: persist last open note and add currency pills
---

## 2026-06-15 - 65084de03
**Change:** feat: persist last open note and add currency pills

**Details/Why:**

---

## 2026-06-13 - e0524dff5
**Change:** Merge pull request #3 from VariableThe/feature/checkbox

**Details/Why:**
Feature/checkbox
---

## 2026-06-13 - 20c31c489
**Change:** style: fix prettier formatting issues

**Details/Why:**

---

## 2026-06-13 - 28fe0eb6d
**Change:** fix: add author field for linux deb build

**Details/Why:**

---

## 2026-06-13 - e0f2d4a5c
**Change:** feat: add interactive checkbox feature

**Details/Why:**

---

## 2026-06-08 - 205494cdf
**Change:** Merge pull request #2 from blackfang007/add-windows-ci

**Details/Why:**
Add Windows CI testing
---

## 2026-06-07 - 2439b4490
**Change:** Apply Prettier formatting

**Details/Why:**

---

## 2026-06-07 - 29ab65d25
**Change:** Fix workflow formatting

**Details/Why:**

---

## 2026-06-07 - 17a1f3754
**Change:** Merge pull request #1 from blackfang007/fix-windows-line-endings

**Details/Why:**
Add .gitattributes for consistent line endings across platforms
---

## 2026-06-05 - a5dc15ec7
**Change:** Add Windows CI testing

**Details/Why:**

---

## 2026-06-05 - 6dfaed51e
**Change:** Add .gitattributes for consistent line endings

**Details/Why:**

---

## 2026-06-02 - 58c70415e
**Change:** Add empty line before horizontal rule demo and bump to 0.1.5

**Details/Why:**

---

## 2026-06-02 - 69acb2415
**Change:** Add horizontal rule demo and update copy button text in intro notes

**Details/Why:**

---

## 2026-06-02 - 6262b4f51
**Change:** Fix Prettier errors in CSS

**Details/Why:**

---

## 2026-06-02 - 1bea6a335
**Change:** Fix ESLint and Prettier errors

**Details/Why:**

---

## 2026-06-02 - 80f03f8e2
**Change:** Bump version to 0.1.3

**Details/Why:**

---

## 2026-06-02 - a19d034ef
**Change:** Fix --- rendering and update commands

**Details/Why:**

---

## 2026-06-01 - e7e3f2679
**Change:** feat: shortcuts and hr support

**Details/Why:**

---

## 2026-05-31 - 86f0fd727
**Change:** chore: bump version to v0.1.1

**Details/Why:**

---

## 2026-05-31 - 775dfc378
**Change:** fix: run prettier on markdown files to fix CI

**Details/Why:**

---

## 2026-05-31 - 997d87551
**Change:** fix: use new logo files for menu bar tray icon and clean up old ones

**Details/Why:**

---

## 2026-05-31 - 308669a44
**Change:** docs: rename screenshots, update README layout and add features doc

**Details/Why:**

---

## 2026-05-31 - d84628d6b
**Change:** style: fix prettier formatting errors

**Details/Why:**

---

## 2026-05-31 - e85b37c91
**Change:** chore: resize icon to 512x512 for electron-builder

**Details/Why:**

---

## 2026-05-31 - 4b9813f10
**Change:** 0.1.0

**Details/Why:**

---

## 2026-05-31 - ad9a895db
**Change:** feat: add format and color recognition, tag support, and new logos

**Details/Why:**

---

## 2026-05-31 - bfe6db4cb
**Change:** fix: use npm install instead of npm ci in github actions to avoid cross-platform lockfile mismatches

**Details/Why:**

---

## 2026-05-31 - 8ca13f0c1
**Change:** fix: update Node.js version in CI and sync lockfile

**Details/Why:**

---

## 2026-05-31 - bbc42a3d0
**Change:** fix: vite config typescript errors

**Details/Why:**

---

## 2026-05-31 - 35bc61bea
**Change:** style: run prettier to fix formatting for CI

**Details/Why:**

---

## 2026-05-31 - 952804642
**Change:** fix: relax strict ESLint rules to unblock CI

**Details/Why:**

---

## 2026-05-31 - 77509f754
**Change:** build: add support for Linux builds (AppImage and deb)

**Details/Why:**

---

## 2026-05-31 - 53cc97759
**Change:** chore: implement tests, formatters, and address feedback

**Details/Why:**

---

## 2026-05-31 - a59a0fc4b
**Change:** Bump version to 0.0.1

**Details/Why:**

---

## 2026-05-31 - 1c0442269
**Change:** Enhance default tutorial notes with explicit examples and code snippets explanation

**Details/Why:**

---

## 2026-05-31 - 50e884dfe
**Change:** Add launch at startup setting

**Details/Why:**

---

## 2026-05-31 - b8ef7e0d2
**Change:** Auto-hide on blur and ignore dialogs

**Details/Why:**

---

## 2026-05-31 - 2afa3a306
**Change:** Permanently render window across all workspaces to fully prevent jumping

**Details/Why:**

---

## 2026-05-31 - 12f683101
**Change:** Fix window positioning across monitors and prevent space jumping

**Details/Why:**

---

## 2026-05-31 - d50451293
**Change:** Fix export dialog import and stop window centering on focus

**Details/Why:**

---

## 2026-05-31 - abc7ee851
**Change:** Update default toggle shortcut and improve active workspace pulling

**Details/Why:**

---

## 2026-05-31 - 27b34ddf5
**Change:** Add toggle shortcut setting and fix window spawning on active workspace

**Details/Why:**

---

## 2026-05-31 - 19ec34f3a
**Change:** Rename antipaper to papercache

**Details/Why:**

---

## 2026-05-31 - 0f104dd90
**Change:** updating readme

**Details/Why:**

---

## 2026-05-31 - 28cbe7161
**Change:** Update install instructions

**Details/Why:**

---

## 2026-05-31 - f4ff65571
**Change:** Add MIT License

**Details/Why:**

---

## 2026-05-31 - ef1abfe3a
**Change:** Update README.md

**Details/Why:**

---

## 2026-05-31 - eeb97b067
**Change:** Configure mac package build and update icon

**Details/Why:**

---

## 2026-05-31 - 07093fd44
**Change:** Initial commit of PaperCache

**Details/Why:**

---

## 2026-12-23 (MCP: discover notes in the approved vault)
**Change:** Add standard paginated MCP Resources to the bundled desktop helper and let note searches match a filename or folder as well as body text.

**Details/Why:** Compatible clients can browse and read eligible Markdown notes anywhere in the vault they were configured to use. Existing tool schemas, authorization and stdio startup are unchanged. The Settings chooser starts in an existing PaperCache vault when available, but still waits for a folder selection; nothing is authorized or started automatically. Synthetic tests cover both protocol versions, source and packaged entry points, pagination, and excluded resources.

**Files changed:** `mcp/{README.md,src/index.ts,src/resources.ts,src/vault.ts,test/stdio.fixtures.ts}`, `src/components/McpSettings.tsx`, `src-tauri/src/commands/mcp_settings.rs`, `CHANGELOG.md`, `AUDIT_LOG.md`.
