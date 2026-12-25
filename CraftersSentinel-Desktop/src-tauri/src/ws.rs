use std::time::Duration;

use futures_util::{SinkExt, StreamExt};
use tauri::{AppHandle, Emitter, Manager};
use tokio::sync::mpsc;
use tokio_tungstenite::{
    connect_async,
    tungstenite::{client::IntoClientRequest, handshake::client::Request, http::HeaderValue, Message},
};
use tokio_util::sync::CancellationToken;

use crate::models::{
    AuthUpdatePayload, ConnectionState, PlayerData, QuitPayload, ServerMessage, ServerProfile,
};
use crate::state::{AppState, WsHandle};

const CLIENT_NAME: &str = "crafterslogin-desktop";
const BASE_BACKOFF_MS: u64 = 1_000;
const MAX_BACKOFF_MS: u64 = 30_000;

fn build_ws_url(profile: &ServerProfile) -> Result<String, String> {
    let host = profile.host.trim();
    if host.is_empty() {
        return Err("The server host cannot be empty.".to_string());
    }
    // Raw IPv6 literals need brackets inside a URL authority.
    let authority = if host.contains(':') && !host.starts_with('[') {
        format!("[{host}]")
    } else {
        host.to_string()
    };
    let scheme = if profile.secure { "wss" } else { "ws" };
    Ok(format!("{scheme}://{authority}:{}", profile.port))
}

fn backoff_delay(attempt: u32) -> Duration {
    let exponent = attempt.min(5);
    Duration::from_millis((BASE_BACKOFF_MS << exponent).min(MAX_BACKOFF_MS))
}

fn publish_status(app: &AppHandle, next: ConnectionState) {
    app.state::<AppState>().store_status(&next);
    let _ = app.emit("connection-status", next);
}

fn fail_session(app: &AppHandle, profile: &ServerProfile, message: String) {
    app.state::<AppState>().replace_players(Vec::new());
    publish_status(app, ConnectionState::error(Some(profile), message));
}

/// Cancels any running session and spawns a fresh WebSocket task.
pub fn start(app: &AppHandle, profile: ServerProfile) -> Result<(), String> {
    let url = build_ws_url(&profile)?;
    if profile.token.trim().is_empty() {
        return Err("The plugin token cannot be empty.".to_string());
    }

    stop(app);

    let cancel = CancellationToken::new();
    let (outbound_tx, outbound_rx) = mpsc::unbounded_channel();

    {
        let state = app.state::<AppState>();
        let mut guard = state
            .ws
            .lock()
            .map_err(|_| "The connection state is locked.".to_string())?;
        *guard = Some(WsHandle {
            cancel: cancel.clone(),
            outbound: outbound_tx,
        });
        state.replace_players(Vec::new());
    }

    publish_status(app, ConnectionState::connecting(&profile));

    let app_handle = app.clone();
    tauri::async_runtime::spawn(async move {
        run_connection(app_handle, url, profile, cancel, outbound_rx).await;
    });

    Ok(())
}

/// Signals the running task to stop. Returns `true` when a session existed.
pub fn stop(app: &AppHandle) -> bool {
    let handle = {
        let state = app.state::<AppState>();
        match state.ws.lock() {
            Ok(mut guard) => guard.take(),
            Err(_) => None,
        }
    };

    match handle {
        Some(handle) => {
            handle.cancel.cancel();
            true
        }
        None => false,
    }
}

pub fn disconnect(app: &AppHandle) {
    stop(app);
    let state = app.state::<AppState>();
    state.replace_players(Vec::new());
    publish_status(app, ConnectionState::disconnected());
}

fn build_request(url: &str, token: &str) -> Result<Request, String> {
    let mut request = url
        .into_client_request()
        .map_err(|error| format!("The WebSocket URL is not valid: {error}"))?;

    let headers = request.headers_mut();
    let bearer = HeaderValue::from_str(&format!("Bearer {token}"))
        .map_err(|_| "The token contains invalid characters.".to_string())?;
    let token_header = HeaderValue::from_str(token)
        .map_err(|_| "The token contains invalid characters.".to_string())?;

    headers.insert("Authorization", bearer);
    headers.insert("X-CraftersLogin-Token", token_header);
    headers.insert(
        "User-Agent",
        HeaderValue::from_static(concat!("CraftersSentinel-Desktop/", env!("CARGO_PKG_VERSION"))),
    );
    Ok(request)
}

async fn wait_before_retry(
    app: &AppHandle,
    profile: &ServerProfile,
    attempt: u32,
    cancel: &CancellationToken,
) -> bool {
    let delay = backoff_delay(attempt);
    publish_status(
        app,
        ConnectionState::reconnecting(profile, attempt, delay.as_millis() as u64),
    );

    tokio::select! {
        _ = cancel.cancelled() => false,
        _ = tokio::time::sleep(delay) => true,
    }
}

async fn run_connection(
    app: AppHandle,
    url: String,
    profile: ServerProfile,
    cancel: CancellationToken,
    mut outbound_rx: mpsc::UnboundedReceiver<Message>,
) {
    let mut attempt: u32 = 0;

    loop {
        if cancel.is_cancelled() {
            break;
        }

        let request = match build_request(&url, &profile.token) {
            Ok(request) => request,
            Err(error) => {
                fail_session(&app, &profile, error);
                break;
            }
        };

        let connection = tokio::select! {
            _ = cancel.cancelled() => break,
            result = connect_async(request) => result,
        };

        let (stream, _response) = match connection {
            Ok(pair) => pair,
            Err(_) => {
                attempt = attempt.saturating_add(1);
                if !wait_before_retry(&app, &profile, attempt, &cancel).await {
                    break;
                }
                continue;
            }
        };

        attempt = 0;
        publish_status(&app, ConnectionState::connected(&profile));

        let (mut writer, mut reader) = stream.split();

        // The token travels both in the upgrade headers and in the first frame so
        // plugins can validate it either way.
        let hello = serde_json::json!({
            "type": "auth",
            "token": profile.token,
            "client": CLIENT_NAME,
            "version": env!("CARGO_PKG_VERSION"),
        });
        if writer
            .send(Message::Text(hello.to_string().into()))
            .await
            .is_err()
        {
            attempt = attempt.saturating_add(1);
            if !wait_before_retry(&app, &profile, attempt, &cancel).await {
                break;
            }
            continue;
        }

        let mut fatal_error: Option<String> = None;

        loop {
            tokio::select! {
                _ = cancel.cancelled() => {
                    let _ = writer.send(Message::Close(None)).await;
                    break;
                }
                outgoing = outbound_rx.recv() => {
                    match outgoing {
                        Some(message) => {
                            if let Err(error) = writer.send(message).await {
                                eprintln!("[crafterssentinel] Could not send the action: {error}");
                                break;
                            }
                        }
                        // All senders were dropped: the session handle is gone.
                        None => break,
                    }
                }
                incoming = reader.next() => {
                    match incoming {
                        Some(Ok(Message::Text(text))) => {
                            if let Some(error) = handle_server_message(&app, text.as_str()) {
                                fatal_error = Some(error);
                                break;
                            }
                        }
                        Some(Ok(Message::Ping(payload))) => {
                            let _ = writer.send(Message::Pong(payload)).await;
                        }
                        Some(Ok(Message::Close(_))) | None => break,
                        Some(Ok(_)) => {}
                        Some(Err(_)) => break,
                    }
                }
            }
        }

        if cancel.is_cancelled() {
            break;
        }

        if let Some(message) = fatal_error {
            fail_session(&app, &profile, message);
            break;
        }

        attempt = attempt.saturating_add(1);
        if !wait_before_retry(&app, &profile, attempt, &cancel).await {
            break;
        }
    }

    // Forget the handle only if it still belongs to this task (a newer session
    // installs its own sender, which stays open).
    let state = app.state::<AppState>();
    if let Ok(mut guard) = state.ws.lock() {
        let owned_by_this_task = guard
            .as_ref()
            .map(|handle| handle.outbound.is_closed())
            .unwrap_or(false);
        if owned_by_this_task {
            *guard = None;
        }
    }
}

fn sanitize_players(players: Vec<PlayerData>) -> Vec<PlayerData> {
    players
        .into_iter()
        .map(PlayerData::sanitized)
        .filter(|player| !player.uuid.is_empty() && !player.username.is_empty())
        .collect()
}

/// Applies a server frame. Returns `Some(message)` when the session must end.
fn handle_server_message(app: &AppHandle, raw: &str) -> Option<String> {
    let message: ServerMessage = match serde_json::from_str(raw) {
        Ok(message) => message,
        Err(error) => {
            eprintln!("[crafterssentinel] Plugin message ignored: {error}");
            return None;
        }
    };

    match message {
        ServerMessage::Snapshot { players, .. } | ServerMessage::PlayersSync { players } => {
            let players = sanitize_players(players);
            app.state::<AppState>().replace_players(players.clone());
            let _ = app.emit("players-sync", players);
            None
        }
        ServerMessage::PlayerJoin { player } => {
            let player = player.sanitized();
            if player.uuid.is_empty() || player.username.is_empty() {
                return None;
            }
            app.state::<AppState>().upsert_player(player.clone());
            let _ = app.emit("player-join", player);
            None
        }
        ServerMessage::PlayerQuit { uuid, username } => {
            app.state::<AppState>().remove_player(&uuid);
            let _ = app.emit("player-quit", QuitPayload { uuid, username });
            None
        }
        ServerMessage::PlayerAuthUpdate {
            uuid,
            is_authenticated,
        } => {
            app.state::<AppState>()
                .set_authenticated(&uuid, is_authenticated);
            let _ = app.emit(
                "player-auth-update",
                AuthUpdatePayload {
                    uuid,
                    is_authenticated,
                },
            );
            None
        }
        ServerMessage::AuthResult { ok, message } => {
            if ok {
                None
            } else {
                Some(
                    message
                        .unwrap_or_else(|| "The plugin rejected the authentication token.".to_string()),
                )
            }
        }
        ServerMessage::Error { message } => {
            eprintln!(
                "[crafterssentinel] The plugin reported an error: {}",
                message.unwrap_or_else(|| "no details".to_string())
            );
            None
        }
        ServerMessage::Pong { .. } | ServerMessage::Unknown => None,
    }
}
