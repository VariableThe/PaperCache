//! Default notes are ordinary editable files once seeded. Never replace an
//! existing path on upgrade, even if its name still looks like a template.
use std::fs;
use std::io::{self, ErrorKind, Write};
use std::path::Path;

fn create_missing(base: &Path, relative: &str, content: &str) -> io::Result<()> {
    let path = base.join(relative);
    if let Some(parent) = path.parent() {
        fs::create_dir_all(parent)?;
        if !fs::symlink_metadata(parent)?.is_dir() {
            return Ok(());
        }
    }
    match fs::OpenOptions::new().write(true).create_new(true).open(path) {
        Ok(mut file) => file.write_all(content.as_bytes()),
        Err(e) if e.kind() == ErrorKind::AlreadyExists => Ok(()),
        Err(e) => Err(e),
    }
}

pub fn install(base: &Path, version: &str, resources: Option<&Path>) -> io::Result<()> {
    let marker = base.join(".onboarding_version");
    let existing = marker.exists() || has_user_notes(base);
    let changed = fs::read_to_string(&marker).ok().as_deref() != Some(version);
    visit_templates(|name, body| create_missing(base, name, body))?;

    if !base.join("commands").exists() || changed {
        for (name, body) in [
            ("commands/summarize.md", "# Summarize\n\nPlease summarize the selected text into 3 bullet points."),
            ("commands/translate.md", "# Translate\n\nPlease translate the following text into English."),
        ] {
            create_missing(base, name, body)?;
        }
    }

    if existing && changed {
        if let Some(dir) = resources {
            let name = format!("New Features in v{version}.md");
            for folder in ["notes", "_up_/notes"] {
                if let Ok(body) = fs::read_to_string(dir.join(folder).join(&name)) {
                    create_missing(base, &name, &body)?;
                    break;
                }
            }
        }
    }
    if changed {
        fs::write(marker, version)?;
    }
    Ok(())
}

/// Preserve the reset command without deleting an entire user-editable folder.
/// Unknown, edited, and older unrecognized templates are deliberately kept.
pub fn remove_unmodified(base: &Path) -> io::Result<()> {
    let dir = base.join("onboarding");
    if fs::symlink_metadata(&dir).is_ok_and(|m| m.is_dir()) {
        visit_templates(|name, body| {
            if !name.starts_with("onboarding/") {
                return Ok(());
            }
            let path = base.join(name);
            if fs::symlink_metadata(&path).is_ok_and(|m| m.is_file())
                && fs::read(&path).is_ok_and(|bytes| bytes.as_slice() == body.as_bytes())
            {
                fs::remove_file(path)?;
            }
            Ok(())
        })?;
        let _ = fs::remove_dir(dir); // Only succeeds if empty.
    }
    match fs::remove_file(base.join(".onboarding_version")) {
        Err(e) if e.kind() != ErrorKind::NotFound => Err(e),
        _ => Ok(()),
    }
}

fn has_user_notes(dir: &Path) -> bool {
    if let Ok(entries) = fs::read_dir(dir) {
        for entry in entries.filter_map(Result::ok) {
            let path = entry.path();
            let Ok(kind) = entry.file_type() else { continue };
            if kind.is_dir() {
                if has_user_notes(&path) {
                    return true;
                }
            } else if kind.is_file() {
                if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                    if name.ends_with(".md")
                        && !name.starts_with("Welcome")
                        && !name.starts_with("New Features")
                        && !name.starts_with("Shortcuts")
                    {
                        return true;
                    }
                }
            }
        }
    }
    false
}

fn visit_templates(mut visit: impl FnMut(&str, &str) -> io::Result<()>) -> io::Result<()> {
    let is_hyprland = std::env::var("HYPRLAND_INSTANCE_SIGNATURE").is_ok()
        || std::env::var("HYPRLAND_CMD").is_ok();
    let mk = if is_hyprland { "Alt" } else { "Command/Ctrl" };

    visit("Welcome.md", &format!(
        "# Welcome to PaperCache\n\n\
        This is your first note. Start typing to edit it, or use **{0} + N** to create a new one. \
        PaperCache is a markdown-based knowledge manager with AI, graph visualization, tasks, timers, and more.\n\n\
        ## Quick Start\n\n\
        - **New note** — Press {0} + N (or {0} + Shift + N from anywhere)\n\
        - **Search notes** — Press {0} + P\n\
        - **Graph view** — Press {0} + G\n\
        - **Tasks & timers** — Press {0} + T\n\
        - **Settings** — Press {0} + Shift + S\n\n\
        ## Explore by Topic\n\n\
        - [Editor Features](/file onboarding/Editor.md) — Markdown, highlights, tags, pills, math, variables\n\
        - [Slash Commands](/file onboarding/Commands.md) — AI, tasks, checkboxes, timers, variables\n\
        - [Keyboard Shortcuts](/file Shortcuts.md) — Complete reference\n\
        - [Graph View](/file onboarding/Graph.md) — Knowledge graph visualization\n\
        - [AI Features](/file onboarding/AI.md) — Configuration and usage\n\
        - [Tasks & Timers](/file onboarding/Tasks.md) — Task management and countdowns\n\
        - [Customization & System](/file onboarding/Customization.md) — Themes, settings, system features\n\n\
        Press **{0} + Click** on any link above to jump to that note. \
        Or start typing to edit this one!",
        mk
    ))?;

    visit("onboarding/Editor.md", &format!(
        "# Editor Features\n\n\
        PaperCache uses a full-featured markdown editor with these capabilities:\n\n\
        ## Markdown\n\n\
        Headings (H1-H6), bold, italic, strikethrough, lists, horizontal rules (`---`), \
        and fenced code blocks with language labels and one-click copy.\n\n\
        ## Highlights\n\n\
        Select text and press **{0} + H** to wrap it in `==text==` which renders as a visual highlight.\n\n\
        ## Tags\n\n\
        Type `!tagname` anywhere in your note. Tags appear as clickable pills \
        in the search view — right-click for bulk delete or export.\n\n\
        ## Color Pills\n\n\
        Hex colors like `#D97757` auto-render as a colored swatch. Click the circle to copy the hex code.\n\n\
        ## Date & Time Pills\n\n\
        `DD-MM-YYYY` and `HH:MM` formats auto-highlight for easy scanning.\n\n\
        ## Currency Pills\n\n\
        `$100`, `€50`, `£20`, `¥1000`, `₹500` auto-detect.\n\n\
        ## Reactive Math\n\n\
        Type an equation ending with `=` like `2+2=` and the result appears instantly. \
        Supports any arithmetic expression via `expr-eval`.\n\n\
        ## Variables\n\n\
        - `/var name = value` defines a note-scoped variable. Refer to it elsewhere and it auto-updates.\n\
        - `/globvar name = value` defines a cross-note global variable visible in all notes.\n\
        - Changing any variable re-evaluates all dependent math expressions.\n\n\
        ## Note Management\n\n\
        - **Auto-title** — The first `# Header` in a note becomes its display title\n\
        - **Rename** — Click the title bar to rename; changes the file ID\n\
        - **Internal links** — `[text](/file NoteTitle.md)` — {0} + Click to jump\n\
        - **External links** — `[text](url)` — {0} + Click to open in browser\n\
        - **Folders** — Use `/` in note names (e.g. `projects/my-note.md`) for nested folders with distinct colors\n\
        - **Delete** — {0} + Backspace with confirmation\n\n\
        ---\n\
        ↑ [Welcome](/file Welcome.md) → [Slash Commands](/file onboarding/Commands.md)",
        mk
    ))?;

    visit("onboarding/Commands.md",
        "# Slash Commands\n\n\
        Type `/` in the editor to trigger autocomplete, then press Tab to accept. \
        Press Enter to execute.\n\n\
        ## Available Commands\n\n\
        - `/ai <prompt>` — Inline AI completion. Makes an API call and inserts the response.\n\
        - `/ctx <prompt>` — AI with full note context (up to 50,000 chars). Same as `/context`.\n\
        - `/context <prompt>` — Alias for `/ctx`.\n\
        - `/task <label> @ <due>` — Creates a task with optional due date. Due formats: `@ 1d2h`, `@ tmrw`, or `DD-MM-YYYY HH:MM`.\n\
        - `/check` — Creates an interactive checkbox. Click to toggle.\n\
        - `/timer` — Opens the countdown timer panel.\n\
        - `/var name = value` — Defines a note-scoped variable.\n\
        - `/globvar name = value` — Defines a cross-note global variable.\n\n\
        ## Tutorial Command Files\n\n\
        The `commands/` folder contains template files used by some slash commands:\n\
        - [summarize.md](/file commands/summarize.md) — Summarization prompt template\n\
        - [translate.md](/file commands/translate.md) — Translation prompt template\n\n\
        These are safe to edit if you want to customize the prompts.\n\n\
        ---\n\
        ← [Editor Features](/file onboarding/Editor.md) ↑ [Welcome](/file Welcome.md) → [Graph View](/file onboarding/Graph.md)"
    )?;

    visit("onboarding/Graph.md", &format!(
        "# Graph View\n\n\
        Press **{0} + G** to open the interactive 3D knowledge graph.\n\n\
        ## Features\n\n\
        - Every note is a flat circle node; internal links become edges between nodes\n\
        - Nodes cluster by folder with distinct HSL colors\n\
        - Drag nodes to rearrange — positions persist across sessions\n\
        - Press **{0} + F** inside the graph for fuzzy search — arrow keys to navigate, Enter to fly to the matched node\n\
        - Scroll to zoom, drag to pan (rotation is locked)\n\
        - Nodes physically occlude edges passing through them\n\
        - All labels are always visible (no hover required)\n\n\
        ---\n\
        ← [Slash Commands](/file onboarding/Commands.md) ↑ [Welcome](/file Welcome.md) → [AI Features](/file onboarding/AI.md)",
        mk
    ))?;

    visit("onboarding/AI.md", &format!(
        "# AI Features\n\n\
        PaperCache integrates with OpenAI-compatible APIs for inline AI assistance.\n\n\
        ## Configuration\n\n\
        Open **Settings ({0} + Shift + S)** to configure:\n\
        - **API Base URL** — Defaults to OpenRouter's free tier\n\
        - **Model** — Default: `nvidia/nemotron-3-super-120b-a12b:free`\n\
        - **API Key** — Stored securely via OS keychain\n\
        - **System Prompt** — Custom instructions sent with every AI request\n\n\
        ## Usage\n\n\
        - `/ai <prompt>` — Inline completion. Type your prompt and press Enter.\n\
        - `/ctx <prompt>` — Same, but includes the entire current note as context.\n\n\
        ## Providers\n\n\
        Works with OpenAI, OpenRouter, Ollama, or any OpenAI-compatible endpoint.\n\n\
        ---\n\
        ← [Graph View](/file onboarding/Graph.md) ↑ [Welcome](/file Welcome.md) → [Tasks & Timers](/file onboarding/Tasks.md)",
        mk
    ))?;

    visit("onboarding/Tasks.md", &format!(
        "# Tasks & Timers\n\n\
        ## Tasks\n\n\
        Create a task by typing `/task Buy groceries @ tmrw` anywhere in a note.\n\n\
        - Due date formats: `@ 1d2h` (relative), `@ tmrw`, or `DD-MM-YYYY HH:MM`\n\
        - Tasks with due dates fire native OS notifications at the right time\n\
        - Press **{0} + T** to open the unified tasks view\n\
        - Overdue tasks appear in red, imminent ones in orange\n\
        - Click the circle to toggle complete\n\n\
        ## Timers\n\n\
        - Type `/timer` or use the action menu ({0} + K) to open the timer panel\n\
        - Quick presets: 5min, 10min, 25min, 1hr — or set custom hours/minutes/seconds\n\
        - Live countdown with progress bar\n\
        - Native OS notification + in-app toast on completion\n\
        - Timer runs on the Rust backend so it fires even when minimized\n\n\
        ---\n\
        ← [AI Features](/file onboarding/AI.md) ↑ [Welcome](/file Welcome.md) → [Customization & System](/file onboarding/Customization.md)",
        mk
    ))?;

    visit("onboarding/Customization.md", &format!(
        "# Customization & System\n\n\
        ## Themes\n\n\
        Three built-in presets: `paper-light`, `grid-dark`, `blueprint`. \
        Switch in Settings ({0} + Shift + S).\n\n\
        ## Fonts\n\n\
        JetBrains Mono (default), Monospace, Sans-serif, System Default, or Serif.\n\n\
        ## Background\n\n\
        Preset theme, solid color (pick any color), or custom image URL.\n\n\
        ## Colors\n\n\
        Individually customize: main text, numbers, math symbols, math results, and AI response colors.\n\n\
        ## Shortcut Recording\n\n\
        Record custom global shortcuts in Settings. \
        To avoid conflicts, global shortcuts are paused during recording.\n\n\
        ## System Features\n\n\
        - **Background mode** — No dock icon on macOS; hotkey toggles window\n\
        - **Auto-hide** — Window hides on focus loss (200ms debounce on Windows/Linux)\n\
        - **Multi-monitor** — Opens on the monitor under your cursor\n\
        - **Launch on startup** — Optional toggle in Settings\n\
        - **Auto-updates** — Silent background check on startup; manual check in Settings\n\
        - **Export** — {0} + E saves any note as `.md`; right-click a tag for bulk export of all tagged notes\n\
        - **State persistence** — Window position, size, zoom, and last-opened note are all remembered\n\n\
        ---\n\
        ← [Tasks & Timers](/file onboarding/Tasks.md) ↑ [Welcome](/file Welcome.md)",
        mk
    ))?;

    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    struct Scratch(PathBuf);

    impl Scratch {
        fn new(label: &str) -> Self {
            let root = std::env::temp_dir().join(format!(
                "papercache-onboarding-{label}-{}", std::process::id()
            ));
            fs::create_dir(&root).unwrap();
            Self(root)
        }
    }

    impl Drop for Scratch {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn upgrades_preserve_edits_and_keep_prior_release_notes() {
        let vault = Scratch::new("upgrade");
        let bundle = Scratch::new("bundle");
        let base = &vault.0;
        let resources = bundle.0.join("notes");
        fs::create_dir(&resources).unwrap();
        fs::write(resources.join("New Features in v2.md"), "release 2").unwrap();
        install(base, "1", Some(&bundle.0)).unwrap();
        let edited = [
            "Welcome.md", "onboarding/Editor.md", "commands/summarize.md",
            "commands/translate.md", "New Features in v1.md", "New Features in vacation.md",
        ];
        for file in edited {
            fs::write(base.join(file), "my changes").unwrap();
        }

        install(base, "2", Some(&bundle.0)).unwrap();
        for file in edited {
            assert_eq!(fs::read_to_string(base.join(file)).unwrap(), "my changes");
        }
        let release = base.join("New Features in v2.md");
        assert_eq!(fs::read_to_string(&release).unwrap(), "release 2");
        fs::write(&release, "my additions").unwrap();
        fs::write(base.join(".onboarding_version"), "1").unwrap();
        install(base, "2", Some(&bundle.0)).unwrap();
        assert_eq!(fs::read_to_string(release).unwrap(), "my additions");
    }

    #[test]
    fn reset_only_removes_unchanged_bundled_guides() {
        let vault = Scratch::new("reset");
        let base = &vault.0;
        install(base, "1", None).unwrap();
        assert!(base.join("onboarding/Commands.md").is_file());
        fs::create_dir(base.join("onboarding/personal")).unwrap();
        let owned = ["onboarding/Editor.md", "onboarding/personal/memo.md"];
        for name in owned {
            fs::write(base.join(name), "personal note").unwrap();
        }
        remove_unmodified(base).unwrap();
        assert!(!base.join("onboarding/Commands.md").exists());
        assert!(base.join("Welcome.md").is_file());
        assert!(base.join("commands/summarize.md").is_file());
        assert!(!base.join(".onboarding_version").exists());
        install(base, "1", None).unwrap();
        assert!(base.join("onboarding/Commands.md").is_file());
        for name in owned {
            assert_eq!(fs::read_to_string(base.join(name)).unwrap(), "personal note");
        }
    }
}
