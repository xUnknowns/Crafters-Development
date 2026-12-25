use std::{
    path::{Path, PathBuf},
    time::{Duration, SystemTime},
};

use base64::Engine;
use tauri::{AppHandle, Manager};

use crate::models::CachedAvatar;

/// mc-heads.net renders heads at the requested size; 128 keeps them crisp on HiDPI.
const HEAD_RENDER_SIZE: u32 = 128;
const CACHE_TTL: Duration = Duration::from_secs(7 * 24 * 60 * 60);
const CACHE_SUBDIR: &str = "crafterssentinel-cache";
const MAX_TEXTURE_BYTES: usize = 2 * 1024 * 1024;

/// Keeps only filename-safe characters so plugin-provided identifiers can never
/// escape the cache directory.
fn sanitize_identifier(raw: &str, keep_dashes: bool) -> Option<String> {
    let cleaned: String = raw
        .chars()
        .filter(|character| {
            character.is_ascii_alphanumeric()
                || *character == '_'
                || (keep_dashes && *character == '-')
        })
        .take(64)
        .collect();

    if cleaned.is_empty() {
        None
    } else {
        Some(cleaned)
    }
}

/// Premium players are looked up by Mojang UUID; offline/Bedrock players fall
/// back to their username (mc-heads.net resolves the default texture).
fn resolve_identifier(
    uuid: &str,
    username: &str,
    is_premium: bool,
    is_bedrock: bool,
) -> Option<(String, String)> {
    if is_premium && !is_bedrock {
        if let Some(cleaned_uuid) = sanitize_identifier(uuid, true) {
            let compact: String = cleaned_uuid.chars().filter(|c| *c != '-').collect();
            if !compact.is_empty() {
                return Some((compact.clone(), compact));
            }
        }
    }

    sanitize_identifier(username, false).map(|name| {
        let key = name.to_lowercase();
        (name, key)
    })
}

fn cache_dir(app: &AppHandle) -> Result<PathBuf, String> {
    let base = app
        .path()
        .app_cache_dir()
        .map_err(|error| format!("Could not resolve the cache folder: {error}"))?;
    Ok(base.join(CACHE_SUBDIR))
}

async fn is_fresh(path: &Path) -> bool {
    match tokio::fs::metadata(path).await {
        Ok(metadata) => match metadata.modified() {
            Ok(modified) => SystemTime::now()
                .duration_since(modified)
                .map(|age| age < CACHE_TTL)
                .unwrap_or(false),
            Err(_) => true,
        },
        Err(_) => false,
    }
}

async fn ensure_cached_file(
    http: &reqwest::Client,
    url: &str,
    destination: &Path,
) -> Result<(), String> {
    if is_fresh(destination).await {
        return Ok(());
    }

    let response = http
        .get(url)
        .send()
        .await
        .map_err(|error| format!("Could not download {url}: {error}"))?;

    if !response.status().is_success() {
        return Err(format!(
            "mc-heads.net returned {} when requesting {url}",
            response.status().as_u16()
        ));
    }

    let bytes = response
        .bytes()
        .await
        .map_err(|error| format!("The download of {url} was interrupted: {error}"))?;

    if bytes.is_empty() {
        return Err(format!("mc-heads.net returned an empty response for {url}"));
    }
    if bytes.len() > MAX_TEXTURE_BYTES {
        return Err("The downloaded texture exceeds the allowed size.".to_string());
    }

    // Write to a temporary file first so readers never observe a partial PNG.
    let temporary = destination.with_extension("part");
    tokio::fs::write(&temporary, &bytes)
        .await
        .map_err(|error| format!("Could not write to the cache: {error}"))?;
    tokio::fs::rename(&temporary, destination)
        .await
        .map_err(|error| format!("Could not move the texture to its destination: {error}"))?;

    Ok(())
}

/// Downloads (once) and returns the player head and skin textures from disk.
pub async fn ensure_avatar(
    app: &AppHandle,
    http: &reqwest::Client,
    uuid: &str,
    username: &str,
    is_premium: bool,
    is_bedrock: bool,
) -> Result<CachedAvatar, String> {
    let (identifier, cache_key) = resolve_identifier(uuid, username, is_premium, is_bedrock)
        .ok_or_else(|| "The player has no valid UUID or name to look up their skin.".to_string())?;

    let dir = cache_dir(app)?;
    tokio::fs::create_dir_all(&dir)
        .await
        .map_err(|error| format!("Could not create the cache folder: {error}"))?;

    let head_path = dir.join(format!("{cache_key}_head.png"));
    let skin_path = dir.join(format!("{cache_key}_skin.png"));

    let head_url = format!("https://mc-heads.net/avatar/{identifier}/{HEAD_RENDER_SIZE}");
    let skin_url = format!("https://mc-heads.net/skin/{identifier}");

    ensure_cached_file(http, &head_url, &head_path).await?;
    ensure_cached_file(http, &skin_url, &skin_path).await?;

    let skin_bytes = tokio::fs::read(&skin_path)
        .await
        .map_err(|error| format!("Could not read the skin from the cache: {error}"))?;
    let skin_data_url = format!(
        "data:image/png;base64,{}",
        base64::engine::general_purpose::STANDARD.encode(skin_bytes)
    );

    Ok(CachedAvatar {
        head_path: head_path.to_string_lossy().into_owned(),
        skin_path: skin_path.to_string_lossy().into_owned(),
        skin_data_url,
    })
}
