# PaperCache Android Preview

The offline notebook is derived from the Android portion of [#95](https://github.com/VariableThe/PaperCache/pull/95) and its [data-safety follow-up](https://github.com/VariableThe/PaperCache/pull/96). Desktop logic, the MCP server, and the proposed live sync adapters are not bundled here.

## Try it

The **Android preview** GitHub Actions run produces `papercache-android-preview`, a ZIP containing a debug-signed APK and its checksum. The APK needs Android 7.0 or newer. The preview installs as `com.papercache.mobile.preview` beside an existing app, not over it. Each hosted build uses a temporary debug signing key, so Android may refuse to update a previous CI preview. Export your notes before uninstalling any build or clearing its data. Use test notes only.

1. Add a note. Edit it, leave the editor, and reopen it.
2. Try **Preview** with `# Heading`, `- [ ] Task`, `/check Task` or a fenced code block. Tap a checkbox, then check the original text in **Edit**.
3. Move a note to **Trash**, then undo or restore. The last editor draft stays with the trashed note.
4. In **Notebook actions → Import Markdown**, choose a UTF-8 `.md` document (up to 512 KiB). A same-name note is imported as a new copy, never overwritten. From **Note actions → Export Markdown**, save the current text using Android's file picker. A desktop PaperCache note can be transferred this way without exposing an entire vault.
5. Switch Android's system theme between light and dark to try both paper palettes.

## Gestures

- Swipe left across a note's **title** to Preview and right to return to Edit. The editor and preview body still support scrolling and text selection.
- Swipe left across a **notebook row** to reveal actions, and right to close them. A swipe never moves a note to Trash.
- Use **Preview**, **Edit** and a row's **More actions** button if you prefer tapping or use TalkBack or a keyboard. Directions mirror in right-to-left layouts; Android still handles back gestures at the edges.

## What is not in the preview

- No automatic sync, Google Drive/Nextcloud login, account connection, or network permission. Markdown transfer is manual, not a sync engine.
- Simple preview only: headings, lists, quotes, code blocks, rules, and checkboxes. Linked assets, nested formatting and attachments are not resolved.
- Desktop-only arithmetic and variables, inline AI, graph, command templates, reminders/timers, media, native shortcuts and share-sheet integration are not ported yet.
- Saves happen locally with an on-navigation/background flush. Wait for **Saved on this device** before force-stopping the app. Pending edits cannot survive an immediate process kill.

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
