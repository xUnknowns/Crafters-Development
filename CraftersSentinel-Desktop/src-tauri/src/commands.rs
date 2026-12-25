use tauri::{AppHandle, Manager};

use crate::cache;
use crate::models::{
    AdminAction, CachedAvatar, ServerProfile, SessionSnapshot,
};
use crate::state::{next_request_id, now_ms, AppState};
use crate::ws;

fn sanitize_profile(mut profile: ServerProfile) -> Result<ServerProfile, String> {
    let trimmed = profile.host.trim().trim_end_matches('/').to_string();

    profile.host = if let Some(rest) = trimmed.strip_prefix("wss://") {
        profile.secure = true;
        rest.to_string()
    } else if let Some(rest) = trimmed.strip_prefix("ws://") {
        rest.to_string()
    } else {
        trimmed
    };

    if profile.host.is_empty() {
        return Err("The server host cannot be empty.".to_string());
    }
    if profile.host.chars().any(char::is_whitespace) {
        return Err("The host contains invalid spaces.".to_string());
    }
    if profile.host.contains('/') {
        return Err("The host must not include paths or schemes.".to_string());
    }
    // Catch "host:port" typed in the host field (IPv6 literals start with '[').
    if !profile.host.starts_with('[') {
        if let Some((_, port_part)) = profile.host.rsplit_once(':') {
            if !port_part.is_empty() && port_part.chars().all(|c| c.is_ascii_digit()) {
                return Err("Enter the host without the port; use the Port field.".to_string());
            }
        }
    }
    if profile.port == 0 {
        return Err("The port must be between 1 and 65535.".to_string());
    }

    profile.token = profile.token.trim().to_string();
    if profile.token.is_empty() {
        return Err("The plugin token cannot be empty.".to_string());
    }

    profile.name = profile.name.trim().to_string();
    if profile.name.is_empty() {
        profile.name = profile.host.clone();
    }

    Ok(profile)
}

#[tauri::command]
pub fn connect_server(app: AppHandle, profile: ServerProfile) -> Result<(), String> {
    let profile = sanitize_profile(profile)?;
    ws::start(&app, profile)
}

#[tauri::command]
pub fn disconnect_server(app: AppHandle) -> Result<(), String> {
    ws::disconnect(&app);
    Ok(())
}

#[tauri::command]
pub fn send_admin_action(
    app: AppHandle,
    action: AdminAction,
    target_uuid: String,
) -> Result<(), String> {
    let target_uuid = target_uuid.trim().to_string();
    if target_uuid.is_empty() {
        return Err("The target player is not valid.".to_string());
    }

    let payload = serde_json::json!({
        "type": "admin_action",
        "action": action,
        "target_uuid": target_uuid,
        "request_id": next_request_id(),
        "sent_at_ms": now_ms(),
    });

    let message = tokio_tungstenite::tungstenite::Message::Text(payload.to_string().into());

    let state = app.state::<AppState>();
    let guard = state
        .ws
        .lock()
        .map_err(|_| "The connection state is locked.".to_string())?;
    let handle = guard
        .as_ref()
        .ok_or_else(|| "There is no active connection to the plugin.".to_string())?;

    handle
        .outbound
        .send(message)
        .map_err(|_| "The WebSocket channel is closed.".to_string())
}

#[tauri::command]
pub fn get_session(app: AppHandle) -> SessionSnapshot {
    let state = app.state::<AppState>();
    SessionSnapshot {
        connection: state.status_snapshot(),
        players: state.players_snapshot(),
    }
}

#[tauri::command]
pub async fn get_cached_avatar(
    app: AppHandle,
    uuid: String,
    username: String,
    is_premium: bool,
    is_bedrock: bool,
) -> Result<CachedAvatar, String> {
    let http = {
        let state = app.state::<AppState>();
        state.http_client().await?
    };

    cache::ensure_avatar(&app, &http, &uuid, &username, is_premium, is_bedrock).await
}

#[tauri::command]
pub fn load_profiles(app: AppHandle) -> Result<Vec<ServerProfile>, String> {
    crate::profiles::read_profiles(&app)
}

#[tauri::command]
pub fn save_profiles(app: AppHandle, profiles: Vec<ServerProfile>) -> Result<(), String> {
    crate::profiles::write_profiles(&app, &profiles)
}
