use std::{
    collections::HashMap,
    sync::{
        atomic::{AtomicU64, Ordering},
        Mutex,
    },
    time::{SystemTime, UNIX_EPOCH},
};

use tokio::sync::{mpsc::UnboundedSender, OnceCell};
use tokio_tungstenite::tungstenite::Message;
use tokio_util::sync::CancellationToken;

use crate::models::{ConnectionState, PlayerData};

static REQUEST_COUNTER: AtomicU64 = AtomicU64::new(0);

pub fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|elapsed| elapsed.as_millis() as u64)
        .unwrap_or(0)
}

pub fn next_request_id() -> String {
    let sequence = REQUEST_COUNTER.fetch_add(1, Ordering::Relaxed);
    format!("req-{}-{}", now_ms(), sequence)
}

/// Handle to the WebSocket task that is currently running (if any).
pub struct WsHandle {
    pub cancel: CancellationToken,
    pub outbound: UnboundedSender<Message>,
}

/// Shared backend state: the active connection, the latest player snapshot and
/// a lazily built HTTP client for the texture cache.
pub struct AppState {
    pub ws: Mutex<Option<WsHandle>>,
    pub players: Mutex<HashMap<String, PlayerData>>,
    pub status: Mutex<ConnectionState>,
    pub http: OnceCell<reqwest::Client>,
}

impl Default for AppState {
    fn default() -> Self {
        Self {
            ws: Mutex::new(None),
            players: Mutex::new(HashMap::new()),
            status: Mutex::new(ConnectionState::disconnected()),
            http: OnceCell::new(),
        }
    }
}

impl AppState {
    pub async fn http_client(&self) -> Result<reqwest::Client, String> {
        self.http
            .get_or_try_init(|| async {
                reqwest::Client::builder()
                    .user_agent(format!("CraftersSentinel-Desktop/{}", env!("CARGO_PKG_VERSION")))
                    .connect_timeout(std::time::Duration::from_secs(10))
                    .timeout(std::time::Duration::from_secs(20))
                    .build()
                    .map_err(|error| format!("Could not initialize the HTTP client: {error}"))
            })
            .await
            .cloned()
    }

    pub fn replace_players(&self, players: Vec<PlayerData>) {
        if let Ok(mut guard) = self.players.lock() {
            guard.clear();
            for player in players {
                guard.insert(player.uuid.clone(), player);
            }
        }
    }

    pub fn upsert_player(&self, player: PlayerData) {
        if let Ok(mut guard) = self.players.lock() {
            guard.insert(player.uuid.clone(), player);
        }
    }

    pub fn remove_player(&self, uuid: &str) {
        if let Ok(mut guard) = self.players.lock() {
            guard.remove(uuid);
        }
    }

    pub fn set_authenticated(&self, uuid: &str, is_authenticated: bool) {
        if let Ok(mut guard) = self.players.lock() {
            if let Some(player) = guard.get_mut(uuid) {
                player.is_authenticated = is_authenticated;
            }
        }
    }

    pub fn players_snapshot(&self) -> Vec<PlayerData> {
        self.players
            .lock()
            .map(|guard| guard.values().cloned().collect())
            .unwrap_or_default()
    }

    pub fn status_snapshot(&self) -> ConnectionState {
        self.status
            .lock()
            .map(|guard| guard.clone())
            .unwrap_or_default()
    }

    pub fn store_status(&self, next: &ConnectionState) {
        if let Ok(mut guard) = self.status.lock() {
            *guard = next.clone();
        }
    }
}
