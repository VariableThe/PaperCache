# New in PaperCache v0.6.4

- **Set up MCP from Settings.** Choose a dedicated folder, then copy an agent setup prompt, JSON or Codex TOML for a trusted local client. PaperCache does not save the setup draft or start the server.
- **Settings are easier to navigate.** Appearance, Shortcuts, MCP, Inline AI and System now have their own tabs, which also work from the keyboard.
- **The whole macOS app is now signed.** The app bundle has a valid ad hoc signature, so signature checks no longer reject it. PaperCache is still not notarized. If macOS blocks a manual download, run `xattr -cr /Applications/PaperCache.app`. Homebrew installs do this for you.
