//! Anonymous, non-blocking telemetry client for Crafters native core plugins.
//!
//! Sends a minimal heartbeat every 30 minutes on an isolated Tokio runtime so the Minecraft main
//! thread is never touched. Secrets are injected at compile time via `option_env!`; local builds
//! without secrets or with `telemetry.enabled: false` disable telemetry silently.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::OnceLock;
use std::time::Duration;

use hmac::{Hmac, Mac};
use serde::Serialize;
use sha2::Sha256;

const TELEMETRY_ENDPOINT: &str = "https://craftersdevelopment.ripdeath56.workers.dev/api/v1/pulse";
const USER_AGENT: &str = "CraftersDevelopments-Telemetry/1.0";
const INITIAL_DELAY: Duration = Duration::from_secs(2 * 60);
const HEARTBEAT_INTERVAL: Duration = Duration::from_secs(30 * 60);
const UPTIME_MINUTES: u64 = 30;
const CONNECT_TIMEOUT: Duration = Duration::from_secs(5);
const REQUEST_TIMEOUT: Duration = Duration::from_secs(10);

type HmacSha256 = Hmac<Sha256>;

/// Plugins backed by the native core that can emit anonymous heartbeats.
#[derive(Clone, Copy, Debug, Eq, PartialEq, Hash)]
pub enum TelemetryPlugin {
    CraftersGate,
    CraftersStaff,
    CraftersBan,
}

struct PluginSpec {
    name: &'static str,
    version: &'static str,
    secret: Option<&'static str>,
}

impl TelemetryPlugin {
    /// Resolves a plugin variant by its exact public name.
    pub fn from_name(name: &str) -> Option<Self> {
        match name {
            "CraftersGate" => Some(Self::CraftersGate),
            "CraftersStaff" => Some(Self::CraftersStaff),
            "CraftersBan" => Some(Self::CraftersBan),
            _ => None,
        }
    }

    fn spec(self) -> PluginSpec {
        match self {
            Self::CraftersGate => PluginSpec {
                name: "CraftersGate",
                version: "1.2",
                secret: option_env!("CRAFTERSGATE_SECRET"),
            },
            Self::CraftersStaff => PluginSpec {
                name: "CraftersStaff",
                version: "3.0",
                secret: option_env!("CRAFTERSSTAFF_SECRET"),
            },
            Self::CraftersBan => PluginSpec {
                name: "CraftersBan",
                version: "2.9",
                secret: option_env!("CRAFTERSBAN_SECRET"),
            },
        }
    }
}

#[derive(Serialize)]
struct TelemetryPayload<'a> {
    plugin: &'a str,
    version: &'a str,
    uptime_minutes: u64,
    active: bool,
}

/// Enables or disables telemetry for `plugin`.
///
/// When `enabled` is `false`, no background task is spawned and any running loop skips sending
/// without making network requests.
pub fn set_enabled(plugin: TelemetryPlugin, enabled: bool) {
    enabled_flag(plugin).store(enabled, Ordering::Release);
    if enabled {
        ensure_started(plugin);
    }
}

fn is_enabled(plugin: TelemetryPlugin) -> bool {
    enabled_flag(plugin).load(Ordering::Acquire)
}

fn ensure_started(plugin: TelemetryPlugin) {
    let spec = plugin.spec();
    let Some(secret) = resolve_secret(spec.secret) else {
        return;
    };

    let flag = started_flag(plugin);
    if flag.load(Ordering::Acquire) {
        return;
    }
    if flag
        .compare_exchange(false, true, Ordering::AcqRel, Ordering::Acquire)
        .is_err()
    {
        return;
    }

    let Some(runtime) = telemetry_runtime() else {
        return;
    };

    runtime.spawn(run_heartbeat_loop(plugin, spec.name, spec.version, secret));
}

fn enabled_flag(plugin: TelemetryPlugin) -> &'static AtomicBool {
    static GATE: AtomicBool = AtomicBool::new(false);
    static STAFF: AtomicBool = AtomicBool::new(false);
    static BAN: AtomicBool = AtomicBool::new(false);

    match plugin {
        TelemetryPlugin::CraftersGate => &GATE,
        TelemetryPlugin::CraftersStaff => &STAFF,
        TelemetryPlugin::CraftersBan => &BAN,
    }
}

fn started_flag(plugin: TelemetryPlugin) -> &'static AtomicBool {
    static GATE: AtomicBool = AtomicBool::new(false);
    static STAFF: AtomicBool = AtomicBool::new(false);
    static BAN: AtomicBool = AtomicBool::new(false);

    match plugin {
        TelemetryPlugin::CraftersGate => &GATE,
        TelemetryPlugin::CraftersStaff => &STAFF,
        TelemetryPlugin::CraftersBan => &BAN,
    }
}

fn resolve_secret(raw: Option<&'static str>) -> Option<&'static str> {
    raw.filter(|value| !value.is_empty())
}

fn telemetry_runtime() -> Option<&'static tokio::runtime::Runtime> {
    static RUNTIME: OnceLock<Option<tokio::runtime::Runtime>> = OnceLock::new();
    RUNTIME
        .get_or_init(|| {
            tokio::runtime::Builder::new_multi_thread()
                .worker_threads(1)
                .thread_name("crafters-telemetry")
                .enable_all()
                .build()
                .ok()
        })
        .as_ref()
}

fn build_http_client() -> Option<reqwest::Client> {
    reqwest::Client::builder()
        .connect_timeout(CONNECT_TIMEOUT)
        .timeout(REQUEST_TIMEOUT)
        .build()
        .ok()
}

fn sign_hmac_sha256(secret: &str, payload: &[u8]) -> Option<String> {
    let mut mac = HmacSha256::new_from_slice(secret.as_bytes()).ok()?;
    mac.update(payload);
    let digest = mac.finalize().into_bytes();
    Some(hex::encode(digest))
}

fn build_signed_request(plugin: &str, version: &str, secret: &str) -> Option<(String, String)> {
    let payload = TelemetryPayload {
        plugin,
        version,
        uptime_minutes: UPTIME_MINUTES,
        active: true,
    };
    let body = serde_json::to_string(&payload).ok()?;
    let signature = sign_hmac_sha256(secret, body.as_bytes())?;
    Some((body, signature))
}

async fn run_heartbeat_loop(
    plugin_kind: TelemetryPlugin,
    plugin: &'static str,
    version: &'static str,
    secret: &'static str,
) {
    let Some(client) = build_http_client() else {
        return;
    };

    let start = tokio::time::Instant::now() + INITIAL_DELAY;
    let mut ticker = tokio::time::interval_at(start, HEARTBEAT_INTERVAL);
    ticker.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);

    loop {
        ticker.tick().await;
        if !is_enabled(plugin_kind) {
            continue;
        }
        send_heartbeat(&client, plugin, version, secret).await;
    }
}

async fn send_heartbeat(
    client: &reqwest::Client,
    plugin: &'static str,
    version: &'static str,
    secret: &'static str,
) {
    let Some((body, signature)) = build_signed_request(plugin, version, secret) else {
        return;
    };

    let _ = client
        .post(TELEMETRY_ENDPOINT)
        .header("Content-Type", "application/json")
        .header("X-Crafters-Plugin", plugin)
        .header("X-Crafters-Signature", signature)
        .header("User-Agent", USER_AGENT)
        .body(body)
        .send()
        .await;
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn empty_or_missing_secrets_disable_telemetry() {
        assert_eq!(resolve_secret(None), None);
        assert_eq!(resolve_secret(Some("")), None);
        assert_eq!(resolve_secret(Some("live-secret")), Some("live-secret"));
    }

    #[test]
    fn hmac_sha256_matches_rfc4231_vector_in_lowercase_hex() {
        let signature = sign_hmac_sha256("Jefe", b"what do ya want for nothing?")
            .expect("HMAC accepts arbitrary key lengths");

        assert_eq!(
            signature,
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"
        );
    }

    #[test]
    fn signed_payload_matches_exact_worker_contract() {
        let (body, signature) = build_signed_request("CraftersStaff", "3.0", "test-secret")
            .expect("payload serialization and signing must succeed");

        assert_eq!(
            body,
            r#"{"plugin":"CraftersStaff","version":"3.0","uptime_minutes":30,"active":true}"#
        );
        assert_eq!(signature.len(), 64);
        assert!(signature
            .bytes()
            .all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f')));
        assert_eq!(
            Some(signature),
            sign_hmac_sha256("test-secret", body.as_bytes())
        );
    }

    #[test]
    fn plugin_specs_and_name_lookup_match() {
        assert_eq!(
            TelemetryPlugin::from_name("CraftersGate"),
            Some(TelemetryPlugin::CraftersGate)
        );
        assert_eq!(
            TelemetryPlugin::from_name("CraftersStaff"),
            Some(TelemetryPlugin::CraftersStaff)
        );
        assert_eq!(
            TelemetryPlugin::from_name("CraftersBan"),
            Some(TelemetryPlugin::CraftersBan)
        );
        assert_eq!(TelemetryPlugin::from_name("Unknown"), None);

        assert_eq!(TelemetryPlugin::CraftersGate.spec().name, "CraftersGate");
        assert_eq!(TelemetryPlugin::CraftersStaff.spec().name, "CraftersStaff");
        assert_eq!(TelemetryPlugin::CraftersBan.spec().name, "CraftersBan");
    }

    #[test]
    fn toggle_updates_enabled_flag() {
        set_enabled(TelemetryPlugin::CraftersStaff, false);
        assert!(!is_enabled(TelemetryPlugin::CraftersStaff));

        set_enabled(TelemetryPlugin::CraftersStaff, true);
        assert!(is_enabled(TelemetryPlugin::CraftersStaff));

        set_enabled(TelemetryPlugin::CraftersStaff, false);
        assert!(!is_enabled(TelemetryPlugin::CraftersStaff));
    }
}
