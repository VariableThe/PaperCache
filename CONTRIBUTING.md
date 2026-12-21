# Contributing to PaperCache

First of all, thank you for considering contributing to PaperCache!

## Development Setup

1. **Clone the repository:**
   ```bash
   git clone https://github.com/VariableThe/PaperCache.git
   cd PaperCache
   ```

2. **Install dependencies:**
   We strictly use `npm ci` to ensure reproducible builds.
   ```bash
   npm ci
   npm --prefix mcp ci --ignore-scripts
   ```

3. **Start the Tauri development server:**
   ```bash
   npm run tauri dev
   ```
   > **Prerequisite:** A [Rust toolchain](https://rustup.rs) is required to compile the native backend.

## Development Guidelines
- **Pull Requests Required**: Never push new features directly to the `main` branch. Always create a new branch and push your changes as a Pull Request (PR) for review.
- **Pre-PR Checks**: Run `npm run lint`, `npm run typecheck`, `npm run format:check`, and `npm run test` before opening any PR — don't open a PR with failing checks.
- **Performance Reporting**: Performance changes require a before/after bundle size comparison in the PR description (just paste the Vite build output).
- **Audit Logging**: Every change or significant update made must also be documented in `AUDIT_LOG.md`. Log what was done, when it was done, and why. Additionally, any user-facing changes (Added, Changed, Fixed, Performance, Security) must be documented in `CHANGELOG.md` under the appropriate release section.

## Publishing a desktop release

1. Open a release PR that updates the package, Tauri and Cargo versions (including both lockfiles), changelog, audit log and the matching release note.
2. Review and merge the PR after Linux, macOS and Windows CI passes.
3. Run the **Release** workflow on main using the exact merged commit SHA and version. Regular merges do not publish. The reviewed v0.6.3 note addition is a one-time exception: its merge attempts the signed v0.6.3 release through the same verification and packaging gates. Later releases remain manual.
4. Check that the workflow verified the draft and published the GitHub release. Packaging, signature, or MCP resource verification failures leave it unpublished. The release checks the MCP resource inside the signed macOS updater archive and Debian package without running the installers. For a transient failure, retry failed jobs on the same run; do not move an existing tag or upload to a published release.
5. Download the published `PaperCache_aarch64.app.tar.gz` and verify its SHA-256 against GitHub's release asset digest. Open a pull request in [the Homebrew tap](https://github.com/VariableThe/homebrew-tap) changing only the cask version, URL and checksum. Review the PR and let the Apple Silicon cask checks pass before merging.

Thank you for your contributions!
