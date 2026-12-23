use std::fs;
use std::path::Path;
use std::sync::atomic::Ordering;
use tauri::{path::BaseDirectory, AppHandle, Manager, State};
use tauri_plugin_dialog::DialogExt;

const MCP_RESOURCE: &str = "mcp/papercache-mcp.cjs";
const VAULT_FORMAT: &str =
    "Choose a local folder with an absolute path and no environment placeholders.";
const VAULT_SCOPE: &str =
    "Choose a dedicated folder, not your home, a parent of home, the filesystem root or a link.";
const VAULT_UNAVAILABLE: &str = "PaperCache could not verify that folder. Choose another folder.";

#[derive(serde::Serialize)]
#[serde(tag = "status", rename_all = "camelCase")]
pub enum McpBundleInfo {
    Available { path: String },
    AppImage,
    Missing,
    UnsupportedPath,
}

fn literal_path(path: &Path) -> Option<&str> {
    let value = path.to_str()?;
    if !path.is_absolute()
        || ["${", "{env:", "{file:"]
            .iter()
            .any(|part| value.contains(*part))
        || value.chars().any(char::is_control)
    {
        return None;
    }
    // The bundled server accepts drive-letter paths, not UNC or device paths.
    #[cfg(windows)]
    if !matches!(
        path.components().next(),
        Some(std::path::Component::Prefix(prefix))
            if matches!(prefix.kind(), std::path::Prefix::Disk(_))
    ) {
        return None;
    }
    #[cfg(not(windows))]
    if value.starts_with("//") {
        return None;
    }
    Some(value)
}

fn bundle_info(path: &Path) -> McpBundleInfo {
    let Some(value) = literal_path(path) else {
        return McpBundleInfo::UnsupportedPath;
    };
    if !fs::symlink_metadata(path).is_ok_and(|metadata| metadata.is_file()) {
        return McpBundleInfo::Missing;
    }
    McpBundleInfo::Available {
        path: value.to_owned(),
    }
}

#[tauri::command]
pub async fn get_mcp_bundle(app: AppHandle) -> McpBundleInfo {
    // An AppImage mount goes away when the app exits. Never offer it as a
    // persistent client command, even if the file is present right now.
    #[cfg(target_os = "linux")]
    if app.env().appimage.is_some() || app.env().appdir.is_some() {
        return McpBundleInfo::AppImage;
    }

    app.path()
        .resolve(MCP_RESOURCE, BaseDirectory::Resource)
        .map_or(McpBundleInfo::Missing, |path| bundle_info(&path))
}

fn approved_folder(path: &Path, home: Option<&Path>) -> Result<String, &'static str> {
    let value = literal_path(path).ok_or(VAULT_FORMAT)?;
    let metadata = fs::symlink_metadata(path).map_err(|_| VAULT_UNAVAILABLE)?;
    // File/dir metadata only. Never enumerate or open any note during setup.
    if !metadata.is_dir() || path.parent().is_none() {
        return Err(VAULT_SCOPE);
    }
    let canonical = fs::canonicalize(path).map_err(|_| VAULT_UNAVAILABLE)?;
    let home = home
        .and_then(|path| fs::canonicalize(path).ok())
        .ok_or(VAULT_UNAVAILABLE)?;
    if canonical.parent().is_none() || home.starts_with(&canonical) {
        return Err(VAULT_SCOPE);
    }
    // Preserve the user-selected spelling, particularly on Windows where
    // canonicalize adds a verbatim path prefix that the MCP server rejects.
    Ok(value.to_owned())
}

#[tauri::command]
pub async fn choose_mcp_folder(
    app: AppHandle,
    state: State<'_, crate::DialogState>,
) -> Result<Option<String>, &'static str> {
    if state.is_open.swap(true, Ordering::SeqCst) {
        return Err("Close the other PaperCache dialog and try again.");
    }
    let home = dirs::home_dir();
    let mut picker = app
        .dialog()
        .file()
        .set_title("Choose notes for PaperCache MCP")
        .set_can_create_directories(false);
    if let Some(home) = home.as_deref() {
        let vault = home.join(".papercache");
        if approved_folder(&vault, Some(home)).is_ok() {
            picker = picker.set_directory(vault);
        }
    }
    // Starting in the existing vault is only a convenience. A user selection is required.
    let selected = picker.blocking_pick_folder();
    state.is_open.store(false, Ordering::SeqCst);

    let Some(selected) = selected else {
        return Ok(None);
    };
    let selected = selected.into_path().map_err(|_| VAULT_FORMAT)?;
    approved_folder(&selected, home.as_deref()).map(Some)
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    struct Fixture(PathBuf);
    impl Fixture {
        fn new() -> Self {
            let path = std::env::temp_dir().join(format!(
                "papercache-mcp-settings-{}-{}",
                std::process::id(),
                rand::random::<u64>()
            ));
            fs::create_dir(&path).unwrap();
            Self(path)
        }
    }
    impl Drop for Fixture {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn bundle_lookup_reports_only_an_existing_regular_resource() {
        let fixture = Fixture::new();
        let path = fixture.0.join("PaperCache bundle").join(MCP_RESOURCE);
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        assert!(matches!(bundle_info(&path), McpBundleInfo::Missing));
        fs::write(&path, b"synthetic helper").unwrap();
        assert!(matches!(bundle_info(&path), McpBundleInfo::Available { path: actual }
            if actual == path.to_str().unwrap()));
        assert!(matches!(bundle_info(&fixture.0), McpBundleInfo::Missing));
        assert!(matches!(
            bundle_info(Path::new("relative.cjs")),
            McpBundleInfo::UnsupportedPath
        ));
    }

    #[test]
    fn only_a_user_selected_dedicated_directory_is_returned() {
        let fixture = Fixture::new();
        let home = fixture.0.join("home");
        let vault = home.join("Share O'Brien notes");
        fs::create_dir_all(&vault).unwrap();
        let note = vault.join("demo.md");
        fs::write(&note, b"fixture\n").unwrap();

        assert_eq!(
            approved_folder(&vault, Some(&home)),
            Ok(vault.to_str().unwrap().to_owned())
        );
        assert_eq!(approved_folder(&home, Some(&home)), Err(VAULT_SCOPE));
        assert_eq!(approved_folder(&fixture.0, Some(&home)), Err(VAULT_SCOPE));
        assert_eq!(approved_folder(&note, Some(&home)), Err(VAULT_SCOPE));
        let root = fixture.0.ancestors().last().unwrap();
        assert_eq!(approved_folder(root, Some(&home)), Err(VAULT_SCOPE));
        assert_eq!(
            approved_folder(&home.join("missing"), Some(&home)),
            Err(VAULT_UNAVAILABLE)
        );
        assert_eq!(
            approved_folder(Path::new("relative"), Some(&home)),
            Err(VAULT_FORMAT)
        );
        assert_eq!(
            approved_folder(&home.join("${HOME}"), Some(&home)),
            Err(VAULT_FORMAT)
        );
        assert_eq!(fs::read(&note).unwrap(), b"fixture\n");
    }

    #[cfg(unix)]
    #[test]
    fn direct_directory_links_are_not_offered_to_the_client() {
        let fixture = Fixture::new();
        let target = fixture.0.join("target");
        let link = fixture.0.join("alias");
        fs::create_dir(&target).unwrap();
        std::os::unix::fs::symlink(&target, &link).unwrap();
        assert_eq!(approved_folder(&link, Some(&fixture.0)), Err(VAULT_SCOPE));
    }
}
