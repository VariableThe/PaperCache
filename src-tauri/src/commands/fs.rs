use base64::{engine::general_purpose::STANDARD as BASE64, Engine as _};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use tauri::{AppHandle, Manager};
use tauri_plugin_dialog::DialogExt;

#[derive(Serialize, Deserialize, Clone)]
pub struct Note {
    pub id: String,
    pub content: String,
    pub mtime: u64,
}

pub fn get_papercache_dir() -> Result<PathBuf, String> {
    let mut path = dirs::home_dir().ok_or("Could not find home directory")?;
    path.push(".papercache");
    if !path.exists() {
        fs::create_dir_all(&path).map_err(|e| e.to_string())?;
    }
    path.canonicalize().map_err(|e| e.to_string())
}

pub fn get_safe_path(id: &str) -> Result<PathBuf, String> {
    let base = get_papercache_dir()?;
    let clean_id = id.replace('\\', "/");
    let mut target = base.clone();
    for comp in clean_id.split('/') {
        if !comp.is_empty() && comp != "." && comp != ".." {
            target.push(comp);
        } else if comp == ".." {
            return Err("Path traversal detected".to_string());
        }
    }

    let parent = target.parent().ok_or("Invalid path parent")?;
    if !parent.exists() {
        fs::create_dir_all(parent).map_err(|e| e.to_string())?;
    }
    let canonical_parent = parent.canonicalize().map_err(|e| e.to_string())?;

    if !canonical_parent.starts_with(&base) {
        return Err("Path traversal detected".to_string());
    }

    if target.exists() {
        let canonical_target = target.canonicalize().map_err(|e| e.to_string())?;
        if !canonical_target.starts_with(&base) {
            return Err("Path traversal detected".to_string());
        }
        Ok(canonical_target)
    } else {
        let file_name = target.file_name().ok_or("Invalid file name")?;
        Ok(canonical_parent.join(file_name))
    }
}

fn walk_dir(dir: &Path, notes: &mut Vec<Note>, base_path: &Path) -> Result<(), String> {
    let entries = fs::read_dir(dir).map_err(|e| e.to_string())?;
    for entry in entries {
        let entry = entry.map_err(|e| e.to_string())?;
        let path = entry.path();
        if path.is_dir() {
            let dir_name = path.file_name().and_then(|n| n.to_str()).unwrap_or("");
            if dir_name == ".images" || dir_name == ".audio" {
                continue;
            }
            walk_dir(&path, notes, base_path)?;
        } else if path.is_file() {
            let file_name = path.file_name().and_then(|n| n.to_str()).unwrap_or("");
            if file_name == "window-state.json" || file_name == ".window-state" {
                continue;
            }
            let ext = path.extension().and_then(|e| e.to_str()).unwrap_or("");
            if ext == "md" || ext == "json" {
                let content = fs::read_to_string(&path)
                    .map_err(|e| format!("Failed to read {}: {}", path.display(), e))?;
                
                let metadata = fs::metadata(&path).ok();
                let mtime = metadata
                    .and_then(|m| m.modified().ok())
                    .and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok())
                    .map(|d| d.as_millis() as u64)
                    .unwrap_or_default();
                    
                let id = path
                    .strip_prefix(base_path)
                    .unwrap_or(&path)
                    .to_string_lossy()
                    .replace('\\', "/");
                notes.push(Note { id, content, mtime });
            }
        }
    }
    Ok(())
}

fn clean_empty_parents(file_path: &Path, base: &Path) {
    let mut current = file_path.parent();
    while let Some(parent) = current {
        if parent == base || !parent.starts_with(base) {
            break;
        }
        if fs::read_dir(parent)
            .map(|mut i| i.next().is_none())
            .unwrap_or(false)
        {
            if fs::remove_dir(parent).is_err() {
                break;
            }
            current = parent.parent();
        } else {
            break;
        }
    }
}

#[tauri::command]
pub fn get_notes() -> Result<Vec<Note>, String> {
    let base = get_papercache_dir()?;
    let mut notes = Vec::new();
    walk_dir(&base, &mut notes, &base)?;
    Ok(notes)
}

#[tauri::command]
pub fn save_note(id: String, content: String) -> Result<bool, String> {
    let path = get_safe_path(&id)?;
    fs::write(path, content).map_err(|e| e.to_string())?;
    Ok(true)
}

#[tauri::command]
pub fn read_note(id: String) -> Result<String, String> {
    let path = get_safe_path(&id)?;
    fs::read_to_string(path).map_err(|e| e.to_string())
}

#[tauri::command]
pub fn delete_note(id: String) -> Result<bool, String> {
    if id.replace('\\', "/").starts_with("commands/") {
        return Err("Cannot delete protected command files".into());
    }
    let path = get_safe_path(&id)?;
    fs::remove_file(&path).map_err(|e| e.to_string())?;

    if let Ok(base) = get_papercache_dir() {
        clean_empty_parents(&path, &base);
    }

    Ok(true)
}

#[tauri::command]
pub fn rename_note(old_id: String, new_id: String) -> Result<bool, String> {
    let old_path = get_safe_path(&old_id)?;
    let new_path = get_safe_path(&new_id)?;
    rename_without_replacing(&old_path, &new_path)?;

    if let Ok(base) = get_papercache_dir() {
        clean_empty_parents(&old_path, &base);
    }

    Ok(true)
}

/// `fs::rename` silently replaces an existing destination, which would destroy another
/// note. An existing destination is only accepted when it canonicalizes to the same path
/// as the source. On macOS and Windows that covers a case-only rename on a case-insensitive
/// filesystem, because `canonicalize` returns the on-disk case. On Linux it keeps the
/// requested case, so a case-only rename in a case-insensitive directory is refused.
fn rename_without_replacing(old_path: &Path, new_path: &Path) -> Result<(), String> {
    // Both paths canonicalize only when both files exist.
    if let (Ok(old), Ok(new)) = (old_path.canonicalize(), new_path.canonicalize()) {
        if old != new {
            return Err("A note with that name already exists".to_string());
        }
    }
    fs::rename(old_path, new_path).map_err(|e| e.to_string())
}

#[tauri::command]
pub async fn export_note(
    app: AppHandle,
    state: tauri::State<'_, crate::DialogState>,
    filename: String,
    content: String,
) -> Result<bool, String> {
    use std::sync::atomic::Ordering;
    state.is_open.store(true, Ordering::SeqCst);

    let state_clone = state.is_open.clone();
    let (tx, rx) = tokio::sync::oneshot::channel();

    app.dialog()
        .file()
        .set_file_name(&filename)
        .save_file(move |file_path| {
            state_clone.store(false, Ordering::SeqCst);
            let res = if let Some(path) = file_path {
                let sys_path = path
                    .into_path()
                    .map_err(|_| "Invalid path from dialog".to_string());
                match sys_path {
                    Ok(p) => fs::write(p, content)
                        .map(|_| true)
                        .map_err(|e| e.to_string()),
                    Err(e) => Err(e),
                }
            } else {
                Ok(false)
            };
            let _ = tx.send(res);
        });

    rx.await.unwrap_or_else(|_| {
        state.is_open.store(false, Ordering::SeqCst);
        Err("Dialog was closed unexpectedly".to_string())
    })
}

#[tauri::command]
pub fn set_dialog_open(state: tauri::State<'_, crate::DialogState>, open: bool) {
    use std::sync::atomic::Ordering;
    state.is_open.store(open, Ordering::SeqCst);
}

#[tauri::command]
pub fn remove_onboarding_files() -> Result<(), String> {
    super::onboarding::remove_unmodified(&get_papercache_dir()?).map_err(|e| e.to_string())
}

pub fn run_onboarding(app: &AppHandle) {
    if let Ok(base) = get_papercache_dir() {
        let version = app.package_info().version.to_string();
        let resources = app.path().resource_dir().ok();
        if let Err(error) = super::onboarding::install(&base, &version, resources.as_deref()) {
            eprintln!("Could not prepare starter notes: {error}");
        }
    }
}

#[tauri::command(async)]
pub async fn save_asset(data_base64: String, ext: String, folder: String) -> Result<String, String> {
    if folder.contains("..") || folder.contains('/') || folder.contains('\\') {
        return Err("Invalid folder name".to_string());
    }
    let folder_name = if folder.starts_with('.') {
        folder.clone()
    } else {
        format!(".{}", folder)
    };
    if folder_name != ".images" && folder_name != ".audio" {
        return Err("Unsupported asset folder".to_string());
    }

    let base = get_papercache_dir()?;
    let asset_dir = base.join(&folder_name);
    if !asset_dir.exists() {
        tokio::fs::create_dir_all(&asset_dir).await.map_err(|e| e.to_string())?;
    }

    let clean_ext: String = ext
        .trim_start_matches('.')
        .chars()
        .filter(|c| c.is_alphanumeric())
        .collect();
    let timestamp = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_err(|e| e.to_string())?
        .as_millis();
    let prefix = folder_name.trim_start_matches('.');

    // Generate unique filename with random suffix to avoid collisions
    let random_suffix: u32 = {
        use rand::Rng;
        rand::thread_rng().gen()
    };
    let filename = format!("{}_{}_{:08x}.{}", prefix, timestamp, random_suffix, clean_ext);
    let file_path = asset_dir.join(&filename);

    let b64_str = if let Some(idx) = data_base64.find(',') {
        &data_base64[idx + 1..]
    } else {
        &data_base64
    };

    let decoded = BASE64.decode(b64_str).map_err(|e| format!("Failed to decode base64: {}", e))?;
    tokio::fs::write(&file_path, &decoded).await.map_err(|e| e.to_string())?;

    Ok(format!("/{}/{}", folder_name, filename))
}

#[tauri::command(async)]
pub async fn read_asset(path: String) -> Result<String, String> {
    let clean_path = path.trim_start_matches('/');
    if clean_path.contains("..") {
        return Err("Invalid asset path".to_string());
    }

    // Read-only validation: ensure path is within allowed asset folders
    let path_parts: Vec<&str> = clean_path.split('/').collect();
    if path_parts.is_empty() {
        return Err("Invalid asset path".to_string());
    }
    let first_component = path_parts[0];
    if first_component != ".images" && first_component != ".audio" {
        return Err("Asset path must start with .images or .audio".to_string());
    }

    let base = get_papercache_dir()?;
    let mut target = base.clone();
    for comp in clean_path.split('/') {
        if !comp.is_empty() && comp != "." && comp != ".." {
            target.push(comp);
        } else if comp == ".." {
            return Err("Path traversal detected".to_string());
        }
    }

    // Verify the resolved path is within base without creating any directories
    let canonical_base = base.canonicalize().map_err(|e| e.to_string())?;
    if !target.exists() {
        return Err("Asset file not found".to_string());
    }
    let canonical_target = target.canonicalize().map_err(|e| e.to_string())?;
    if !canonical_target.starts_with(&canonical_base) {
        return Err("Path traversal detected".to_string());
    }

    let file_path = canonical_target;
    let bytes = tokio::fs::read(&file_path).await.map_err(|e| e.to_string())?;

    let ext = file_path
        .extension()
        .and_then(|e| e.to_str())
        .unwrap_or("")
        .to_lowercase();
    let mime = match ext.as_str() {
        "png" => "image/png",
        "jpg" | "jpeg" => "image/jpeg",
        "gif" => "image/gif",
        "webp" => "image/webp",
        "svg" => "image/svg+xml",
        "webm" => "audio/webm",
        "m4a" | "mp4" => "audio/mp4",
        "aac" => "audio/aac",
        "wav" => "audio/wav",
        "mp3" => "audio/mpeg",
        "ogg" => "audio/ogg",
        _ => "application/octet-stream",
    };

    let encoded = BASE64.encode(&bytes);
    Ok(format!("data:{};base64,{}", mime, encoded))
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A directory under the system temp dir, removed when dropped.
    struct ScratchDir(PathBuf);

    impl ScratchDir {
        fn new(name: &str) -> Self {
            let unique = format!("papercache-test-{}-{}", name, std::process::id());
            let dir = std::env::temp_dir().join(unique);
            let _ = fs::remove_dir_all(&dir);
            fs::create_dir_all(&dir).unwrap();
            ScratchDir(dir)
        }

        fn note(&self, name: &str, content: &str) -> PathBuf {
            let path = self.0.join(name);
            fs::write(&path, content).unwrap();
            path
        }
    }

    impl Drop for ScratchDir {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn rename_refuses_to_replace_another_note() {
        let dir = ScratchDir::new("rename-collision");
        let ideas = dir.note("ideas.md", "ideas");
        let todo = dir.note("todo.md", "todo");

        assert!(rename_without_replacing(&ideas, &todo).is_err());
        assert_eq!(fs::read_to_string(&ideas).unwrap(), "ideas");
        assert_eq!(fs::read_to_string(&todo).unwrap(), "todo");
    }

    #[test]
    fn rename_moves_a_note_to_a_free_name() {
        let dir = ScratchDir::new("rename-free");
        let ideas = dir.note("ideas.md", "ideas");
        let plans = dir.0.join("plans.md");

        rename_without_replacing(&ideas, &plans).unwrap();
        assert!(!ideas.exists());
        assert_eq!(fs::read_to_string(&plans).unwrap(), "ideas");
    }

    #[test]
    fn rename_allows_a_case_only_change() {
        // On case-insensitive filesystems the new name already exists as the same file.
        let dir = ScratchDir::new("rename-case");
        let lower = dir.note("todo.md", "todo");
        let upper = dir.0.join("Todo.md");

        rename_without_replacing(&lower, &upper).unwrap();
        assert_eq!(fs::read_to_string(&upper).unwrap(), "todo");
    }
}
