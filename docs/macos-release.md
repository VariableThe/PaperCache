# macOS release checklist

PaperCache v0.6.2 to v0.6.4 predate Developer ID signing and notarization.
v0.6.4 seals the whole bundle, but only with an ad hoc signature.
They are not substitutes for a release that macOS accepts on a clean first launch. Homebrew's
archive checksum and Tauri's updater signature authenticate the downloaded
bytes; neither signs the app bundle or registers it with Apple's notary service.
For an existing rejection, do not override the warning. Keep the user's notes
and prefer the first properly notarized version or the source for development.

## Opt in before making a new release

The owner needs a paid Apple Developer team with a **Developer ID Application**
certificate (not an Apple Development or Mac App Store certificate). Use
[Apple's notarization guidance](https://developer.apple.com/documentation/security/notarizing-macos-software-before-distribution)
and [Tauri's macOS signing guidance](https://v2.tauri.app/distribute/sign/macos/).
Do not put credential values in the repo, cask, PRs or logs.

`src-tauri/tauri.conf.json` turns on the hardened runtime and deliberately sets no
`signingIdentity`. Tauri takes the identity from `APPLE_SIGNING_IDENTITY`, which the
release job requires. Do not add the ad hoc identity `-` back to the config. A local
build without that variable is not signed for distribution.

Create a GitHub Actions environment named `macos-release`, limit it to the
protected `main` branch, and configure required reviewers where supported.
Add these environment variables:

| GitHub variable | Value |
| --- | --- |
| `APPLE_SIGNING_IDENTITY` | Exact certificate display name, `Developer ID Application: … (TEAMID)`. |
| `APPLE_TEAM_ID` | The matching ten-character Apple Developer Team ID. |
| `PAPERCACHE_MACOS_RELEASE_ENABLED` | Set to `true` only when the inputs are ready. |

Add these **environment secrets** in GitHub:

| GitHub secret | Purpose |
| --- | --- |
| `APPLE_CERTIFICATE` | Base64 of the password-protected Developer ID Application certificate and private key exported as a PKCS#12 file. |
| `APPLE_CERTIFICATE_PASSWORD` | Password for that export. |
| `APPLE_ID` | Apple account authorized to submit notarization for this team. |
| `APPLE_PASSWORD` | App-specific password for notarization, **not** the main account password. |

The existing repository secrets `TAURI_SIGNING_PRIVATE_KEY` and (if required
by that key) `TAURI_SIGNING_PRIVATE_KEY_PASSWORD` are separate. Do not rotate the
existing updater key when adding Developer ID signing. If your team uses a
different notarization authentication method, review it as its own change
rather than putting different credentials in these fields.

## Verify and distribute

1. Prepare and review a **new** app version with matching frontend and Tauri
   versions and a release note. Once the owner opts in, manually dispatch the
   **Release** workflow from `main` with the exact reviewed main commit and
   version. Use a new version even for the dry run; a version whose tag
   points at a different commit will be rejected. Leave **publish** unchecked for a signed macOS verification run
   with no tags, GitHub Release changes, or downloadable workflow artifact.
   This mode verifies Apple distribution policy; Tauri updater signature
   verification against the repository public key runs in the publisher.
   Then deliberately dispatch with **publish** checked when ready; the build
   and all checks run again. Normal push and pull-request CI do not require
   Apple credentials.
2. The Apple Silicon job compiles without signing credentials, then uses
   Tauri to sign with the hardened runtime, wait for Apple notarization and
   staple the ticket, and finally sign the updater archive. It extracts that
   exact archive and checks the app's strict native signature, Developer ID
   and team, secure timestamp, stapled ticket, and distribution assessment.
   A missing setting or failed check stops the workflow **before staging any
   new release or tag**, including the coordinated Windows and Linux release.
3. After all desktop packages pass, the publisher verifies that the macOS
   archive is the one checked by the macOS job, and verifies the independent
   Tauri updater signatures. Do not replace a published asset under an old
   version; it is tied to a Homebrew checksum and updater manifest.
4. On a fresh Mac with normal Gatekeeper settings, download/install the
   exact final asset without removing quarantine and check first launch.
   Native distribution checks do not exercise the GUI. Update the Homebrew
   cask to the new SHA only after the native checks and the clean install
   verify the release.

For read-only diagnostics of an already installed copy, these commands check
the app without launching it or changing trust settings:

```bash
codesign --verify --deep --strict --verbose=2 /Applications/PaperCache.app
syspolicy_check distribution /Applications/PaperCache.app
```
