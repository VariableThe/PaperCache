# PaperCache Android Preview

The offline notebook is derived from the Android portion of [#95](https://github.com/VariableThe/PaperCache/pull/95) and its [data-safety follow-up](https://github.com/VariableThe/PaperCache/pull/96). Desktop logic, the MCP server, and the proposed live sync adapters are not bundled here.

## Try it

The **Android preview** GitHub Actions run on main produces `papercache-android-preview`, a ZIP containing a debug-signed APK and its checksum. The APK needs Android 7.0 or newer. The preview installs as `com.papercache.mobile.preview` beside an existing app, not over it. Each hosted build uses a temporary debug signing key, so Android may refuse to update a previous CI preview. Export your notes before uninstalling any build or clearing its data. Use test notes only.

1. Add a note. Edit it, leave the editor, and reopen it.
2. Try **Preview** with `# Heading`, `- [ ] Task`, `/check Task` or a fenced code block. Tap a checkbox, then check the original text in **Edit**.
3. Move a note to **Trash**, then undo or restore. The last editor draft stays with the trashed note.
4. In **Notebook actions → Import Markdown**, choose a UTF-8 `.md` document (up to 512 KiB). A same-name note is imported as a new copy, never overwritten. From **Note actions → Export Markdown**, save the current text using Android's file picker. A desktop PaperCache note can be transferred this way without exposing an entire vault.
5. Switch Android's system theme between light and dark to try both paper palettes.

### Side-by-side Input Preview

Android pull requests test the isolated APK in both gesture and three-button navigation modes. The `papercache-android-input-preview` artifact is only uploaded after those checks and the manual note round trip pass.

Install **PaperCache Input Preview** without uninstalling either earlier preview. It uses `com.papercache.mobile.sidemenu.inputpreview`, displays **INPUT PREVIEW · 03** in the notebook, and starts with its own empty notebook. It does not read, overwrite, or migrate notes from another app. Use synthetic notes when testing it. The temporary CI signer is not a stable update channel.

Build the opt-in APK with `./gradlew -PpapercacheInputPreview=true :app:assembleDebug` from this directory. The regular debug, earlier Side Menu Preview and release IDs are unchanged.

## Gestures

- **Side menu:** Start on either purple arrow directly under the toolbar. Pull inward and keep your finger down. Slide up or down to highlight an item; lift to choose it. A changed highlight requests a haptic tick. **Cancel** starts selected; retreat toward the arrow to cancel. Tap either arrow instead to open the button menu without choosing anything.
- The very edge stays available for Android Back. The arrows are separate from the note area and hide while the keyboard is open, text is selected, or there is too little room to scrub. The toolbar’s **Side menu** still offers the same buttons. The menu can open Trash, but it cannot move, delete, or restore a note.
- In search, Back first dismisses the keyboard and then clears the filter. Use the search Back button or select **Clear search** from the side menu with the keyboard down.

- Swipe **right on a notebook row** to read it immediately. A tap opens the editor as before. Swipe left for actions and right to close them. You can also tap the row’s More button, then **Read**.
- Swipe **left on the page or title** to preview Markdown. Swipe right to return to Edit, then right again to return to the notebook. A swipe will not close an editor showing a save failure or conflict.
- Swipe right anywhere on the Trash or Recovery drafts page to return. No gesture deletes, restores or exchanges a note.
- Use one finger and start inside the screen. A label shows the destination as you drag. Reverse before lifting to cancel. Vertical scrolling, long presses, active text selections and composing text take priority; the title still works for switching modes while selecting text.
- Directions mirror in right-to-left layouts. Android keeps its normal Back gesture. Buttons remain available for TalkBack, keyboard and tap navigation. See **Notebook actions → Gestures** for a quick guide.

## Manual note exchange

From **Note actions → Export note bundle**, save a verified bundle for one
fully saved note. On a second phone, choose **Notebook actions → Preview note
bundle**. Inspect the note path and revision, then explicitly apply it. To
exchange with a desktop, see the [desktop bundle commands](../../sync/NOTE-EXCHANGE.md).

A second bundle updates the note only if the history follows your established
checkpoint and the local text is unchanged. If the client sees divergence, a
path collision, a renamed note, a missing checkpoint, or a trashed note, it
keeps the local version and reports that review is needed. Bundles are plaintext
and must be handled like the notes themselves. Nothing runs in the background.
When a previously exchanged note is deleted, the local revision metadata is retained so a stale bundle cannot revive it; the note body itself is removed on permanent deletion.

## What is not in the preview

- No automatic sync, Google Drive/Nextcloud login, account connection, or network permission. Markdown copies and note bundles are manual; neither connects to a service.
- Simple preview only: headings, lists, quotes, code blocks, rules, and checkboxes. Linked assets, nested formatting and attachments are not resolved.
- Desktop-only arithmetic and variables, inline AI, graph, command templates, reminders/timers, media, native shortcuts and share-sheet integration are not ported yet.
- Saves and Trash actions use the note version shown in the editor or list. If another window or bundle changes that version, PaperCache keeps the newer note and parks your unsaved text. A parked draft is read-only; choose **Save draft as copy** to continue editing it as a separate note.
- **Recovery drafts** in the notebook menu is still available after a notification expires, the original note goes to Trash, or the app restarts. A draft is durable once PaperCache reports it saved in Recovery drafts. If recovery storage fails, leave the app open and use **Save draft as copy** before closing.
- Normal saves happen on-device, including an on-navigation/background flush. An immediate force-stop can still interrupt a normal pending edit or a recovery write. Uninstalling clears local notes and recovery drafts, so export anything you need first.

## Build from source

Use JDK 17 with Android SDK platform 35 and build tools 35.0.0 installed:

```sh
cd mobile/android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
# Optional, with an Android emulator running:
./gradlew :app:connectedDebugAndroidTest
```

CI verifies the Gradle wrapper, tests the compiled app against an Android 35 emulator with synthetic notes, and checks the APK signature. No release keys or user data are used. The desktop install and release workflow are unchanged.

The launcher and notebook use the same PaperCache artwork as the desktop app. If the desktop artwork changes, update the exact Android copy in `app/src/main/res/drawable-nodpi/papercache_desktop_logo.png` from `src-tauri/icons/128x128@2x.png`; CI checks that those files match.

The bundled JetBrains Mono typeface is distributed under the [SIL Open Font License](JetBrainsMono-OFL.txt).
