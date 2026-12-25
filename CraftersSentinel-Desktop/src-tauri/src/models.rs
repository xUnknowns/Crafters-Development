use serde::{Deserialize, Serialize};

/// Player state as broadcast by the CraftersLogin plugin. Every field keeps the
/// snake_case name used on the wire so the JSON payload can be re-emitted to the
/// frontend without any translation layer.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlayerData {
    #[serde(default)]
    pub username: String,
    #[serde(default)]
    pub uuid: String,
    #[serde(default)]
    pub is_premium: bool,
    #[serde(default)]
    pub is_bedrock: bool,
    #[serde(default)]
    pub is_authenticated: bool,
    #[serde(default)]
    pub first_played_ms: u64,
    #[serde(default)]
    pub total_playtime_sec: u64,
    #[serde(default)]
    pub session_start_ms: u64,
    #[serde(default)]
    pub ip_address: String,
    #[serde(default)]
    pub country_code: Option<String>,
    #[serde(default)]
    pub alt_accounts: Vec<String>,
}

impl PlayerData {
    /// Normalizes untrusted plugin data before it is stored or forwarded.
    pub fn sanitized(mut self) -> Self {
        self.username = self.username.trim().to_string();
        self.uuid = self.uuid.trim().to_string();
        self.ip_address = self.ip_address.trim().to_string();
        self.country_code = self.country_code.and_then(|code| {
            let normalized = code.trim().to_uppercase();
            if normalized.len() == 2 && normalized.chars().all(|c| c.is_ascii_alphabetic()) {
                Some(normalized)
            } else {
                None
            }
        });
        self.alt_accounts = self
            .alt_accounts
            .into_iter()
            .map(|alt| alt.trim().to_string())
            .filter(|alt| !alt.is_empty())
            .take(32)
            .collect();
        self
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ServerProfile {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub name: String,
    pub host: String,
    pub port: u16,
    #[serde(default)]
    pub token: String,
    #[serde(default)]
    pub secure: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ConnectionStatus {
    Disconnected,
    Connecting,
    Connected,
    Reconnecting,
    Error,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ConnectionState {
    pub status: ConnectionStatus,
    pub host: Option<String>,
    pub port: Option<u16>,
    pub attempt: u32,
    pub retry_in_ms: Option<u64>,
    pub message: Option<String>,
}

impl Default for ConnectionState {
    fn default() -> Self {
        Self::disconnected()
    }
}

impl ConnectionState {
    pub fn disconnected() -> Self {
        Self {
            status: ConnectionStatus::Disconnected,
            host: None,
            port: None,
            attempt: 0,
            retry_in_ms: None,
            message: None,
        }
    }

    pub fn connecting(profile: &ServerProfile) -> Self {
        Self {
            status: ConnectionStatus::Connecting,
            host: Some(profile.host.clone()),
            port: Some(profile.port),
            attempt: 0,
            retry_in_ms: None,
            message: None,
        }
    }

    pub fn connected(profile: &ServerProfile) -> Self {
        Self {
            status: ConnectionStatus::Connected,
            host: Some(profile.host.clone()),
            port: Some(profile.port),
            attempt: 0,
            retry_in_ms: None,
            message: None,
        }
    }

    pub fn reconnecting(profile: &ServerProfile, attempt: u32, retry_in_ms: u64) -> Self {
        Self {
            status: ConnectionStatus::Reconnecting,
            host: Some(profile.host.clone()),
            port: Some(profile.port),
            attempt,
            retry_in_ms: Some(retry_in_ms),
            message: None,
        }
    }

    pub fn error(profile: Option<&ServerProfile>, message: impl Into<String>) -> Self {
        Self {
            status: ConnectionStatus::Error,
            host: profile.map(|item| item.host.clone()),
            port: profile.map(|item| item.port),
            attempt: 0,
            retry_in_ms: None,
            message: Some(message.into()),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum AdminAction {
    Forcelogin,
    Kick,
    Unregister,
    BanIp,
}

#[derive(Debug, Clone, Serialize)]
pub struct QuitPayload {
    pub uuid: String,
    pub username: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct AuthUpdatePayload {
    pub uuid: String,
    pub is_authenticated: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct SessionSnapshot {
    pub connection: ConnectionState,
    pub players: Vec<PlayerData>,
}

#[derive(Debug, Clone, Serialize)]
pub struct CachedAvatar {
    pub head_path: String,
    pub skin_path: String,
    pub skin_data_url: String,
}

/// Messages the CraftersLogin plugin may push over the WebSocket.
#[derive(Debug, Deserialize)]
#[serde(tag = "type", rename_all = "snake_case")]
pub enum ServerMessage {
    Snapshot {
        #[serde(default)]
        players: Vec<PlayerData>,
        #[serde(default)]
        server: Option<String>,
    },
    PlayersSync {
        #[serde(default)]
        players: Vec<PlayerData>,
    },
    PlayerJoin {
        player: PlayerData,
    },
    PlayerQuit {
        uuid: String,
        #[serde(default)]
        username: Option<String>,
    },
    PlayerAuthUpdate {
        uuid: String,
        is_authenticated: bool,
    },
    AuthResult {
        #[serde(default)]
        ok: bool,
        #[serde(default)]
        message: Option<String>,
    },
    Error {
        #[serde(default)]
        message: Option<String>,
    },
    Pong {
        #[serde(default)]
        ts: Option<u64>,
    },
    #[serde(other)]
    Unknown,
}
