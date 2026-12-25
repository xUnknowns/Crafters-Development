use std::path::{Path, PathBuf};

use tauri::{AppHandle, Manager};

use crate::models::ServerProfile;

const MAX_PROFILES: usize = 50;
const MAX_HOST_LEN: usize = 255;
const MAX_TOKEN_LEN: usize = 4096;

fn profiles_file(app: &AppHandle) -> Result<PathBuf, String> {
    let dir = app
        .path()
        .app_config_dir()
        .map_err(|error| format!("Could not resolve the config folder: {error}"))?;
    Ok(dir.join("servers.json"))
}

/// Saved profiles live in `servers.json` inside the app config directory.
pub fn read_profiles(app: &AppHandle) -> Result<Vec<ServerProfile>, String> {
    let path = profiles_file(app)?;
    if !path.exists() {
        return Ok(Vec::new());
    }

    let raw = std::fs::read_to_string(&path)
        .map_err(|error| format!("Could not read {}: {error}", path.display()))?;

    if raw.trim().is_empty() {
        return Ok(Vec::new());
    }

    serde_json::from_str(&raw)
        .map_err(|error| format!("The profiles file is corrupted: {error}"))
}

pub fn write_profiles(app: &AppHandle, profiles: &[ServerProfile]) -> Result<(), String> {
    if profiles.len() > MAX_PROFILES {
        return Err(format!(
            "You can save at most {MAX_PROFILES} profiles."
        ));
    }

    for profile in profiles {
        if profile.host.trim().is_empty() {
            return Err("A saved profile is missing its host.".to_string());
        }
        if profile.host.len() > MAX_HOST_LEN {
            return Err("The host of a saved profile is too long.".to_string());
        }
        if profile.token.len() > MAX_TOKEN_LEN {
            return Err("The token of a saved profile is too long.".to_string());
        }
    }

    let path = profiles_file(app)?;
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)
            .map_err(|error| format!("Could not create the config folder: {error}"))?;
    }

    let json = serde_json::to_string_pretty(profiles)
        .map_err(|error| format!("Could not serialize the profiles: {error}"))?;

    // Atomic write: a crash can never leave a half-written servers.json behind.
    let temporary = path.with_extension("json.tmp");
    std::fs::write(&temporary, json)
        .map_err(|error| format!("Could not write {}: {error}", temporary.display()))?;
    restrict_permissions(&temporary);
    std::fs::rename(&temporary, &path)
        .map_err(|error| format!("Could not save {}: {error}", path.display()))?;

    Ok(())
}

/// The file holds plugin tokens, so keep it readable only by the current user.
#[cfg(unix)]
fn restrict_permissions(path: &Path) {
    use std::os::unix::fs::PermissionsExt;
    let _ = std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o600));
}

#[cfg(not(unix))]
fn restrict_permissions(_path: &Path) {}
