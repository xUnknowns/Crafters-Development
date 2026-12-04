//! Consolidated, anonymous telemetry client for the Crafters ecosystem.
//!
//! Only `CraftersGate` performs outbound HTTP requests. Satellite plugins (`CraftersStaff`,
//! `CraftersBan`, `CraftersLogin`) report their state internally so the Worker receives one
//! consolidated installation heartbeat and never double-counts installations, regions, or uptime.

use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use hmac::{Hmac, Mac};
use serde::{Deserialize, Serialize};
use sha2::Sha256;
use uuid::Uuid;

const TELEMETRY_ENDPOINT: &str = "https://craftersdevelopment.ripdeath56.workers.dev/api/v1/pulse";
const USER_AGENT: &str = "CraftersDevelopments-Telemetry/1.0";
const TELEMETRY_VERSION: u8 = 2;

const INITIAL_DELAY: Duration = Duration::from_secs(60);
const DEFAULT_INTERVAL_MINUTES: u64 = 5;
const MIN_INTERVAL_MINUTES: u64 = 1;
const MAX_INTERVAL_MINUTES: u64 = 15;
const PLUGIN_CONFIRM_TTL: Duration = Duration::from_secs(15 * 60);
const ALERT_COOLDOWN: Duration = Duration::from_secs(20 * 60);
const MAX_PENDING_NOTICES: usize = 16;

const CONNECT_TIMEOUT: Duration = Duration::from_secs(5);
const REQUEST_TIMEOUT: Duration = Duration::from_secs(10);
const SHUTDOWN_TIMEOUT: Duration = Duration::from_secs(3);
const RETRY_BACKOFFS: [Duration; 2] = [Duration::from_secs(5), Duration::from_secs(15)];

const MSG_DISABLED: &str =
    "Telemetry is disabled in CraftersGate configuration. No data was sent or stored.";
const MSG_UNREACHABLE: &str = "The Server could not be reached. Telemetry will retry later.";

type HmacSha256 = Hmac<Sha256>;

static ONLINE_PLAYERS: AtomicU64 = AtomicU64::new(0);
static GATE_ENABLED: AtomicBool = AtomicBool::new(false);
static LOOP_STARTED: AtomicBool = AtomicBool::new(false);

/// Runtime settings pushed from `CraftersGate`'s `config.yml`.
#[derive(Clone, Debug)]
pub struct GateTelemetrySettings {
    pub enabled: bool,
    pub interval_minutes: u64,
    pub installation_id: String,
    pub gate_version: String,
    pub installation_type: String,
    pub share_server_name: bool,
    pub display_name: Option<String>,
    pub region_enabled: bool,
    pub region_code: Option<String>,
    pub share_server_address: bool,
    pub server_address: Option<String>,
}

#[derive(Clone, Default)]
struct SatelliteSlot {
    installed: bool,
    enabled: bool,
    version: String,
    last_confirmed: Option<Instant>,
}

#[derive(Clone, Debug, Deserialize, Default)]
struct RawWorkerResponse {
    #[serde(default)]
    ok: bool,
    #[serde(default)]
    accepted: bool,
    #[serde(default)]
    duplicate: bool,
    #[serde(default)]
    stale: bool,
    #[serde(default)]
    code: String,
    #[serde(default)]
    field: Option<String>,
    #[serde(default)]
    message: String,
    #[serde(default)]
    action: Option<String>,
    #[serde(default)]
    display_name: Option<String>,
    #[serde(default)]
    server_address: Option<String>,
    #[serde(default)]
    server_status: Option<String>,
    #[serde(default)]
    installation_type: Option<String>,
    #[serde(default)]
    pulse_processed: bool,
    #[serde(default)]
    uptime_added_minutes: u64,
}

#[derive(Clone, Debug)]
struct WorkerVerdict {
    worker_reachable: bool,
    retryable: bool,
    code: String,
    field: Option<String>,
    message: String,
    action: Option<String>,
    display_name: Option<String>,
    server_address: Option<String>,
    server_status: Option<String>,
    installation_type: Option<String>,
    pulse_processed: bool,
    uptime_added_minutes: u64,
}

#[derive(Clone, Debug, Serialize)]
struct TelemetryNotice {
    level: &'static str,
    code: String,
    field: Option<String>,
    message: String,
    action: Option<String>,
    share_server_name: bool,
    display_name: Option<String>,
    share_server_address: bool,
    server_address: Option<String>,
    server_status: String,
    installation_type: String,
    pulse_processed: bool,
    uptime_added_minutes: u64,
    worker_reachable: bool,
}

#[derive(Clone, Debug, Serialize)]
struct TelemetryStatusView {
    enabled: bool,
    worker_reachable: bool,
    code: String,
    field: Option<String>,
    message: String,
    action: Option<String>,
    share_server_name: bool,
    display_name: Option<String>,
    share_server_address: bool,
    server_address: Option<String>,
    server_status: String,
    installation_type: String,
    pulse_processed: bool,
    uptime_added_minutes: u64,
    last_attempt_unix_secs: Option<u64>,
    last_success_unix_secs: Option<u64>,
    suppressed_repeats: u64,
}

struct TelemetryState {
    session_id: String,
    enabled: bool,
    interval_minutes: u64,
    installation_id: String,
    gate_version: String,
    installation_type: String,
    share_server_name: bool,
    display_name: Option<String>,
    region_enabled: bool,
    region_code: Option<String>,
    share_server_address: bool,
    server_address: Option<String>,
    started_at: Instant,
    staff: SatelliteSlot,
    ban: SatelliteSlot,
    login: SatelliteSlot,
    config_revision: u64,
    worker_reachable: bool,
    last_code: String,
    last_field: Option<String>,
    last_message: String,
    last_action: Option<String>,
    last_display_name: Option<String>,
    last_server_address: Option<String>,
    last_server_status: String,
    last_installation_type: Option<String>,
    last_pulse_processed: bool,
    last_uptime_added_minutes: u64,
    last_attempt_unix_secs: Option<u64>,
    last_success_unix_secs: Option<u64>,
    last_alert_code: Option<String>,
    last_alert_message: Option<String>,
    last_alert_config_rev: u64,
    last_alert_at: Option<Instant>,
    accepted_logged_rev: Option<u64>,
    suppressed_repeats: u64,
    pending_notices: VecDeque<TelemetryNotice>,
}

impl Default for TelemetryState {
    fn default() -> Self {
        Self {
            session_id: Uuid::new_v4().to_string(),
            enabled: false,
            interval_minutes: DEFAULT_INTERVAL_MINUTES,
            installation_id: Uuid::new_v4().to_string(),
            gate_version: "1.8".to_owned(),
            installation_type: "Network".to_owned(),
            share_server_name: false,
            display_name: None,
            region_enabled: false,
            region_code: None,
            share_server_address: false,
            server_address: None,
            started_at: Instant::now(),
            staff: SatelliteSlot::default(),
            ban: SatelliteSlot::default(),
            login: SatelliteSlot::default(),
            config_revision: 1,
            worker_reachable: false,
            last_code: "PENDING".to_owned(),
            last_field: None,
            last_message: "Telemetry has not sent a pulse yet.".to_owned(),
            last_action: None,
            last_display_name: None,
            last_server_address: None,
            last_server_status: "online".to_owned(),
            last_installation_type: None,
            last_pulse_processed: false,
            last_uptime_added_minutes: 0,
            last_attempt_unix_secs: None,
            last_success_unix_secs: None,
            last_alert_code: None,
            last_alert_message: None,
            last_alert_config_rev: 0,
            last_alert_at: None,
            accepted_logged_rev: None,
            suppressed_repeats: 0,
            pending_notices: VecDeque::new(),
        }
    }
}

#[derive(Serialize)]
struct ConsolidatedPayload {
    plugin: &'static str,
    version: String,
    telemetry_version: u8,
    installation_id: String,
    session_id: String,
    pulse_id: String,
    timestamp: u64,
    uptime_total_minutes: u64,
    uptime_interval_minutes: u64,
    installation_type: String,
    server_status: &'static str,
    region: RegionPayload,
    share_server_name: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    display_name: Option<String>,
    server_address: AddressPayload,
    online_players: u64,
    ecosystem: EcosystemPayload,
}

#[derive(Serialize)]
struct RegionPayload {
    enabled: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    code: Option<String>,
}

#[derive(Serialize)]
struct AddressPayload {
    enabled: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    address: Option<String>,
}

#[derive(Serialize)]
struct EcosystemPayload {
    #[serde(rename = "CraftersGate")]
    crafters_gate: PluginStatusPayload,
    #[serde(rename = "CraftersStaff")]
    crafters_staff: PluginStatusPayload,
    #[serde(rename = "CraftersBan")]
    crafters_ban: PluginStatusPayload,
    #[serde(rename = "CraftersLogin")]
    crafters_login: PluginStatusPayload,
}

#[derive(Serialize)]
struct PluginStatusPayload {
    installed: bool,
    enabled: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    version: Option<String>,
}

fn state_lock() -> &'static Mutex<TelemetryState> {
    static STATE: OnceLock<Mutex<TelemetryState>> = OnceLock::new();
    STATE.get_or_init(|| Mutex::new(TelemetryState::default()))
}

/// Applies `CraftersGate` telemetry configuration and starts the background loop when enabled.
pub fn configure_gate(settings: GateTelemetrySettings) {
    {
        let mut state = state_lock()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());

        let interval = clamp_interval(settings.interval_minutes);
        let cleaned_id = settings.installation_id.trim();
        let next_id = if cleaned_id.is_empty() {
            state.installation_id.clone()
        } else {
            cleaned_id.to_owned()
        };
        let cleaned_ver = settings.gate_version.trim();
        let next_ver = if cleaned_ver.is_empty() {
            state.gate_version.clone()
        } else {
            cleaned_ver.to_owned()
        };
        let next_type = preserve_configured_type(&settings.installation_type);
        let next_display = if settings.share_server_name {
            settings
                .display_name
                .map(|raw| raw.trim().to_owned())
                .filter(|cleaned| !cleaned.is_empty())
        } else {
            None
        };
        let next_region = if settings.region_enabled {
            settings
                .region_code
                .map(|raw| raw.trim().to_owned())
                .filter(|cleaned| !cleaned.is_empty())
        } else {
            None
        };
        let next_address = if settings.share_server_address {
            settings
                .server_address
                .map(|raw| raw.trim().to_owned())
                .filter(|cleaned| !cleaned.is_empty())
        } else {
            None
        };

        let changed = state.enabled != settings.enabled
            || state.interval_minutes != interval
            || state.installation_type != next_type
            || state.share_server_name != settings.share_server_name
            || state.display_name != next_display
            || state.region_enabled != settings.region_enabled
            || state.region_code != next_region
            || state.share_server_address != settings.share_server_address
            || state.server_address != next_address;

        state.enabled = settings.enabled;
        state.interval_minutes = interval;
        state.installation_id = next_id;
        state.gate_version = next_ver;
        state.installation_type = next_type;
        state.share_server_name = settings.share_server_name;
        state.display_name = next_display;
        state.region_enabled = settings.region_enabled;
        state.region_code = next_region;
        state.share_server_address = settings.share_server_address;
        state.server_address = next_address;

        if changed {
            state.config_revision = state.config_revision.saturating_add(1);
            reset_cooldown(&mut state);
            state.accepted_logged_rev = None;
        }

        if !settings.enabled {
            state.worker_reachable = false;
            state.last_code = "TELEMETRY_DISABLED".to_owned();
            state.last_field = None;
            state.last_message = MSG_DISABLED.to_owned();
            state.last_action = None;
            state.last_pulse_processed = false;
            state.last_uptime_added_minutes = 0;
        } else if changed && state.last_code == "TELEMETRY_DISABLED" {
            state.last_code = "PENDING".to_owned();
            state.last_message =
                "Telemetry enabled; waiting for next validation or pulse.".to_owned();
        }
    }

    GATE_ENABLED.store(settings.enabled, Ordering::Release);
    if settings.enabled {
        ensure_loop_started();
    }
}

/// Updates the current aggregate online player count without blocking.
pub fn update_online_players(count: i32) {
    let safe_count = u64::try_from(count).unwrap_or(0);
    ONLINE_PLAYERS.store(safe_count, Ordering::Relaxed);
}

/// Records an internal status report from a satellite plugin (`CraftersStaff`, `CraftersBan`,
/// `CraftersLogin`). Never performs network I/O.
pub fn report_satellite(plugin: &str, installed: bool, enabled: bool, version: &str) {
    let mut state = state_lock()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());

    let slot = match plugin {
        "CraftersStaff" => &mut state.staff,
        "CraftersBan" => &mut state.ban,
        "CraftersLogin" => &mut state.login,
        _ => return,
    };

    slot.installed = installed;
    slot.enabled = installed && enabled;
    if !version.trim().is_empty() {
        slot.version = version.trim().to_owned();
    }
    slot.last_confirmed = if slot.enabled {
        Some(Instant::now())
    } else {
        None
    };
}

/// Pops one queued console/admin notice (already filtered by anti-spam cooldown) as JSON.
pub fn poll_notice_json() -> Option<String> {
    let notice = {
        let mut state = state_lock()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        state.pending_notices.pop_front()
    }?;
    serde_json::to_string(&notice).ok()
}

/// Returns the full current telemetry status snapshot as JSON for `/crafters telemetry status`.
pub fn status_json() -> String {
    let view = {
        let state = state_lock()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        snapshot_view(&state)
    };
    serde_json::to_string(&view).unwrap_or_else(|_| "{}".to_owned())
}

/// Immediately dispatches one consolidated pulse and returns the resulting status JSON.
///
/// Intended to be invoked off the server main thread by `/crafters telemetry validate`.
pub fn validate_now_json() -> String {
    if !is_gate_enabled() {
        return status_json();
    }

    let Some(secret) = resolve_secret(option_env!("CRAFTERSGATE_SECRET")) else {
        let verdict = WorkerVerdict {
            worker_reachable: false,
            retryable: false,
            code: "INVALID_SIGNATURE".to_owned(),
            field: None,
            message: "Telemetry signing secret is not embedded in this native binary.".to_owned(),
            action: Some("Use an official CraftersGate build.".to_owned()),
            display_name: None,
            server_address: None,
            server_status: None,
            installation_type: None,
            pulse_processed: false,
            uptime_added_minutes: 0,
        };
        record_verdict(&verdict, false, unix_timestamp_secs());
        return status_json();
    };

    let Some(runtime) = telemetry_runtime() else {
        let verdict = worker_unreachable_verdict();
        record_verdict(&verdict, false, unix_timestamp_secs());
        return status_json();
    };

    let Some(client) = build_http_client() else {
        let verdict = worker_unreachable_verdict();
        record_verdict(&verdict, false, unix_timestamp_secs());
        return status_json();
    };

    let pulse_id = Uuid::new_v4().to_string();
    let now_secs = unix_timestamp_secs();
    let pulse = build_consolidated_pulse(secret, pulse_id, now_secs, "online");
    let Some((body, signature)) = pulse else {
        return status_json();
    };

    let verdict = runtime.block_on(send_once(&client, &body, &signature));
    record_verdict(&verdict, false, now_secs);
    status_json()
}

/// Sends a best-effort `"offline"` shutdown pulse when the server stops cleanly.
pub fn shutdown_telemetry() {
    if !is_gate_enabled() {
        return;
    }
    let Some(secret) = resolve_secret(option_env!("CRAFTERSGATE_SECRET")) else {
        return;
    };
    let Some(runtime) = telemetry_runtime() else {
        return;
    };
    let client = reqwest::Client::builder()
        .connect_timeout(SHUTDOWN_TIMEOUT)
        .timeout(SHUTDOWN_TIMEOUT)
        .build();
    let Ok(client) = client else {
        return;
    };

    let pulse_id = Uuid::new_v4().to_string();
    let now_secs = unix_timestamp_secs();
    let pulse = build_consolidated_pulse(secret, pulse_id, now_secs, "offline");
    let Some((body, signature)) = pulse else {
        return;
    };

    GATE_ENABLED.store(false, Ordering::Release);
    ONLINE_PLAYERS.store(0, Ordering::Relaxed);
    let _ = runtime.block_on(send_once(&client, &body, &signature));
}

fn snapshot_view(state: &TelemetryState) -> TelemetryStatusView {
    let display_name = if state.share_server_name {
        state
            .last_display_name
            .clone()
            .or_else(|| state.display_name.clone())
    } else {
        None
    };
    let server_address = if state.share_server_address {
        state
            .last_server_address
            .clone()
            .or_else(|| state.server_address.clone())
    } else {
        None
    };

    let installation_type = state
        .last_installation_type
        .clone()
        .unwrap_or_else(|| state.installation_type.clone());

    TelemetryStatusView {
        enabled: state.enabled,
        worker_reachable: state.worker_reachable,
        code: state.last_code.clone(),
        field: state.last_field.clone(),
        message: state.last_message.clone(),
        action: state.last_action.clone(),
        share_server_name: state.share_server_name,
        display_name,
        share_server_address: state.share_server_address,
        server_address,
        server_status: state.last_server_status.clone(),
        installation_type,
        pulse_processed: state.last_pulse_processed,
        uptime_added_minutes: state.last_uptime_added_minutes,
        last_attempt_unix_secs: state.last_attempt_unix_secs,
        last_success_unix_secs: state.last_success_unix_secs,
        suppressed_repeats: state.suppressed_repeats,
    }
}

fn is_gate_enabled() -> bool {
    GATE_ENABLED.load(Ordering::Acquire)
}

fn ensure_loop_started() {
    if resolve_secret(option_env!("CRAFTERSGATE_SECRET")).is_none() {
        return;
    }
    if LOOP_STARTED.load(Ordering::Acquire) {
        return;
    }
    if LOOP_STARTED
        .compare_exchange(false, true, Ordering::AcqRel, Ordering::Acquire)
        .is_err()
    {
        return;
    }

    let Some(runtime) = telemetry_runtime() else {
        return;
    };

    runtime.spawn(run_heartbeat_loop());
}

fn clamp_interval(minutes: u64) -> u64 {
    minutes.clamp(MIN_INTERVAL_MINUTES, MAX_INTERVAL_MINUTES)
}

fn preserve_configured_type(raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        "Standalone".to_owned()
    } else {
        trimmed.to_owned()
    }
}

fn reset_cooldown(state: &mut TelemetryState) {
    state.last_alert_code = None;
    state.last_alert_message = None;
    state.last_alert_at = None;
    state.suppressed_repeats = 0;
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

fn satellite_payload(slot: &SatelliteSlot, now: Instant) -> PluginStatusPayload {
    if !slot.installed {
        return PluginStatusPayload {
            installed: false,
            enabled: false,
            version: None,
        };
    }

    let confirmed = slot.enabled
        && slot
            .last_confirmed
            .is_some_and(|seen| now.saturating_duration_since(seen) <= PLUGIN_CONFIRM_TTL);

    PluginStatusPayload {
        installed: true,
        enabled: confirmed,
        version: if slot.version.is_empty() {
            None
        } else {
            Some(slot.version.clone())
        },
    }
}

fn build_consolidated_pulse(
    secret: &str,
    pulse_id: String,
    now_secs: u64,
    server_status: &'static str,
) -> Option<(String, String)> {
    let now_instant = Instant::now();
    let online_players = if server_status == "offline" {
        0
    } else {
        ONLINE_PLAYERS.load(Ordering::Relaxed)
    };

    let payload = {
        let state = state_lock()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        let uptime_total_minutes = now_instant
            .saturating_duration_since(state.started_at)
            .as_secs()
            / 60;

        ConsolidatedPayload {
            plugin: "CraftersGate",
            version: state.gate_version.clone(),
            telemetry_version: TELEMETRY_VERSION,
            installation_id: state.installation_id.clone(),
            session_id: state.session_id.clone(),
            pulse_id,
            timestamp: now_secs,
            uptime_total_minutes,
            uptime_interval_minutes: state.interval_minutes,
            installation_type: state.installation_type.clone(),
            server_status,
            region: RegionPayload {
                enabled: state.region_enabled,
                code: if state.region_enabled {
                    state.region_code.clone()
                } else {
                    None
                },
            },
            share_server_name: state.share_server_name,
            display_name: if state.share_server_name {
                state.display_name.clone()
            } else {
                None
            },
            server_address: AddressPayload {
                enabled: state.share_server_address,
                address: if state.share_server_address {
                    state.server_address.clone()
                } else {
                    None
                },
            },
            online_players,
            ecosystem: EcosystemPayload {
                crafters_gate: PluginStatusPayload {
                    installed: true,
                    enabled: true,
                    version: Some(state.gate_version.clone()),
                },
                crafters_staff: satellite_payload(&state.staff, now_instant),
                crafters_ban: satellite_payload(&state.ban, now_instant),
                crafters_login: satellite_payload(&state.login, now_instant),
            },
        }
    };

    let body = serde_json::to_string(&payload).ok()?;
    let signature = sign_hmac_sha256(secret, body.as_bytes())?;
    Some((body, signature))
}

fn current_interval_duration() -> Duration {
    let mins = state_lock()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
        .interval_minutes;
    Duration::from_secs(mins.saturating_mul(60))
}

fn unix_timestamp_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}

async fn run_heartbeat_loop() {
    let Some(secret) = resolve_secret(option_env!("CRAFTERSGATE_SECRET")) else {
        return;
    };
    let Some(client) = build_http_client() else {
        return;
    };

    tokio::time::sleep(INITIAL_DELAY).await;
    if is_gate_enabled() {
        dispatch_pulse(&client, secret).await;
    }

    loop {
        let interval = current_interval_duration();
        tokio::time::sleep(interval).await;
        if !is_gate_enabled() {
            continue;
        }
        dispatch_pulse(&client, secret).await;
    }
}

async fn dispatch_pulse(client: &reqwest::Client, secret: &'static str) {
    let pulse_id = Uuid::new_v4().to_string();
    let now_secs = unix_timestamp_secs();
    let pulse = build_consolidated_pulse(secret, pulse_id, now_secs, "online");
    let Some((body, signature)) = pulse else {
        return;
    };

    let mut verdict = send_once(client, &body, &signature).await;
    if !verdict.retryable {
        record_verdict(&verdict, true, now_secs);
        return;
    }

    for delay in RETRY_BACKOFFS {
        push_retry_debug();
        tokio::time::sleep(delay).await;
        if !is_gate_enabled() {
            return;
        }
        verdict = send_once(client, &body, &signature).await;
        if !verdict.retryable {
            record_verdict(&verdict, true, now_secs);
            return;
        }
    }

    record_verdict(&verdict, true, now_secs);
}

fn push_retry_debug() {
    let mut state = state_lock()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let notice = TelemetryNotice {
        level: "debug",
        code: "WORKER_RETRY".to_owned(),
        field: None,
        message: "Telemetry Server request failed temporarily; retrying asynchronously.".to_owned(),
        action: None,
        share_server_name: state.share_server_name,
        display_name: state.display_name.clone(),
        share_server_address: state.share_server_address,
        server_address: state.server_address.clone(),
        server_status: state.last_server_status.clone(),
        installation_type: state.installation_type.clone(),
        pulse_processed: false,
        uptime_added_minutes: 0,
        worker_reachable: false,
    };
    push_notice(&mut state, notice);
}

fn push_notice(state: &mut TelemetryState, notice: TelemetryNotice) {
    if state.pending_notices.len() >= MAX_PENDING_NOTICES {
        state.pending_notices.pop_front();
    }
    state.pending_notices.push_back(notice);
}

fn worker_unreachable_verdict() -> WorkerVerdict {
    WorkerVerdict {
        worker_reachable: false,
        retryable: true,
        code: "WORKER_ERROR".to_owned(),
        field: None,
        message: MSG_UNREACHABLE.to_owned(),
        action: Some("Check outbound HTTPS connectivity and try again later.".to_owned()),
        display_name: None,
        server_address: None,
        server_status: None,
        installation_type: None,
        pulse_processed: false,
        uptime_added_minutes: 0,
    }
}

fn parse_worker_response(status: u16, body: &str) -> WorkerVerdict {
    let retryable = status >= 500;
    let Ok(raw) = serde_json::from_str::<RawWorkerResponse>(body) else {
        return WorkerVerdict {
            worker_reachable: true,
            retryable,
            code: "WORKER_ERROR".to_owned(),
            field: None,
            message: if status >= 500 {
                "The telemetry Server is temporarily unavailable.".to_owned()
            } else {
                "The Server returned an unexpected response.".to_owned()
            },
            action: Some("Try again later or inspect Server deployment.".to_owned()),
            display_name: None,
            server_address: None,
            server_status: None,
            installation_type: None,
            pulse_processed: false,
            uptime_added_minutes: 0,
        };
    };

    let code = if !raw.code.trim().is_empty() {
        raw.code.trim().to_owned()
    } else if raw.duplicate {
        "DUPLICATE_PULSE".to_owned()
    } else if raw.stale {
        "STALE_PULSE".to_owned()
    } else if status >= 500 {
        "WORKER_ERROR".to_owned()
    } else if (raw.ok && raw.accepted) || status < 300 {
        "ACCEPTED".to_owned()
    } else {
        "WORKER_ERROR".to_owned()
    };

    let message = if !raw.message.trim().is_empty() {
        raw.message.trim().to_owned()
    } else if code == "ACCEPTED" {
        "Telemetry pulse accepted.".to_owned()
    } else {
        "Telemetry pulse was rejected by the Server.".to_owned()
    };

    WorkerVerdict {
        worker_reachable: true,
        retryable,
        code,
        field: raw.field.filter(|val| !val.trim().is_empty()),
        message,
        action: raw.action.filter(|val| !val.trim().is_empty()),
        display_name: raw.display_name.filter(|val| !val.trim().is_empty()),
        server_address: raw.server_address.filter(|val| !val.trim().is_empty()),
        server_status: raw.server_status.filter(|val| !val.trim().is_empty()),
        installation_type: raw.installation_type.filter(|val| !val.trim().is_empty()),
        pulse_processed: raw.pulse_processed,
        uptime_added_minutes: raw.uptime_added_minutes,
    }
}

fn is_warning_code(code: &str) -> bool {
    !matches!(
        code,
        "ACCEPTED" | "DUPLICATE_PULSE" | "STALE_PULSE" | "TELEMETRY_DISABLED"
    )
}

fn record_verdict(verdict: &WorkerVerdict, enqueue_console_notice: bool, now_secs: u64) {
    record_verdict_at(verdict, enqueue_console_notice, now_secs, Instant::now());
}

fn record_verdict_at(
    verdict: &WorkerVerdict,
    enqueue_console_notice: bool,
    now_secs: u64,
    now_instant: Instant,
) {
    let mut state = state_lock()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());

    state.last_attempt_unix_secs = Some(now_secs);
    state.worker_reachable = verdict.worker_reachable;
    state.last_code = verdict.code.clone();
    state.last_field = verdict.field.clone();
    state.last_message = verdict.message.clone();
    state.last_action = verdict.action.clone();
    state.last_pulse_processed = verdict.pulse_processed;
    state.last_uptime_added_minutes = verdict.uptime_added_minutes;

    if verdict.code == "ACCEPTED" {
        state.last_success_unix_secs = Some(now_secs);
        state.last_display_name = verdict.display_name.clone();
        state.last_server_address = verdict.server_address.clone();
        if let Some(status) = &verdict.server_status {
            state.last_server_status = status.clone();
        }
        state.last_installation_type = verdict.installation_type.clone();
        reset_cooldown(&mut state);
    } else if verdict.code == "INVALID_DISPLAY_NAME" {
        state.last_display_name = None;
    }

    if !enqueue_console_notice {
        return;
    }

    let level = match verdict.code.as_str() {
        "ACCEPTED" => {
            if state.accepted_logged_rev == Some(state.config_revision) {
                "debug"
            } else {
                state.accepted_logged_rev = Some(state.config_revision);
                "info"
            }
        }
        "DUPLICATE_PULSE" | "STALE_PULSE" | "TELEMETRY_DISABLED" => "debug",
        code if is_warning_code(code) => {
            let same_alert = state.last_alert_code.as_deref() == Some(code)
                && state.last_alert_message.as_deref() == Some(verdict.message.as_str())
                && state.last_alert_config_rev == state.config_revision
                && state
                    .last_alert_at
                    .is_some_and(|at| now_instant.saturating_duration_since(at) < ALERT_COOLDOWN);

            if same_alert {
                state.suppressed_repeats = state.suppressed_repeats.saturating_add(1);
                return;
            }

            state.suppressed_repeats = 0;
            state.last_alert_code = Some(code.to_owned());
            state.last_alert_message = Some(verdict.message.clone());
            state.last_alert_config_rev = state.config_revision;
            state.last_alert_at = Some(now_instant);
            "warn"
        }
        _ => "debug",
    };

    let display_name = if state.share_server_name {
        verdict
            .display_name
            .clone()
            .or_else(|| state.display_name.clone())
    } else {
        None
    };

    let server_address = if state.share_server_address {
        verdict
            .server_address
            .clone()
            .or_else(|| state.server_address.clone())
    } else {
        None
    };

    let notice = TelemetryNotice {
        level,
        code: verdict.code.clone(),
        field: verdict.field.clone(),
        message: verdict.message.clone(),
        action: verdict.action.clone(),
        share_server_name: state.share_server_name,
        display_name,
        share_server_address: state.share_server_address,
        server_address,
        server_status: state.last_server_status.clone(),
        installation_type: verdict
            .installation_type
            .clone()
            .unwrap_or_else(|| state.installation_type.clone()),
        pulse_processed: verdict.pulse_processed,
        uptime_added_minutes: verdict.uptime_added_minutes,
        worker_reachable: verdict.worker_reachable,
    };
    push_notice(&mut state, notice);
}

async fn send_once(client: &reqwest::Client, body: &str, signature: &str) -> WorkerVerdict {
    let outcome = client
        .post(TELEMETRY_ENDPOINT)
        .header("Content-Type", "application/json")
        .header("X-Crafters-Plugin", "CraftersGate")
        .header("X-Crafters-Signature", signature)
        .header("User-Agent", USER_AGENT)
        .body(body.to_owned())
        .send()
        .await;

    let response = match outcome {
        Ok(resp) => resp,
        Err(_) => return worker_unreachable_verdict(),
    };

    let status = response.status().as_u16();
    let body_text = response.text().await.unwrap_or_default();
    parse_worker_response(status, &body_text)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn reset_state_for_test() {
        let mut state = state_lock()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        *state = TelemetryState::default();
    }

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
    fn configured_installation_type_is_preserved_for_worker_validation() {
        assert_eq!(preserve_configured_type("Organization"), "Organization");
        assert_eq!(preserve_configured_type(" Network "), "Network");
        assert_eq!(preserve_configured_type("BadType"), "BadType");
        assert_eq!(preserve_configured_type(""), "Standalone");
    }

    #[test]
    fn consolidated_payload_omits_display_name_when_not_shared() {
        reset_state_for_test();
        configure_gate(GateTelemetrySettings {
            enabled: false,
            interval_minutes: 5,
            installation_id: "11111111-2222-4333-8444-555555555555".to_owned(),
            gate_version: "1.8".to_owned(),
            installation_type: "Network".to_owned(),
            share_server_name: false,
            display_name: Some("SecretServer".to_owned()),
            region_enabled: true,
            region_code: Some("CL".to_owned()),
            share_server_address: true,
            server_address: Some("play.example.com:25565".to_owned()),
        });
        update_online_players(42);
        report_satellite("CraftersStaff", true, true, "3.0");

        let (body, signature) = build_consolidated_pulse(
            "test-secret",
            "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee".to_owned(),
            1_796_335_200,
            "online",
        )
        .expect("payload builds");

        assert!(!body.contains("display_name"));
        assert!(!body.contains("SecretServer"));
        assert!(body.contains(r#""telemetry_version":2"#));
        assert!(body.contains(r#""server_status":"online""#));
        assert!(body.contains(r#""code":"CL""#));
        assert!(body.contains(r#""address":"play.example.com:25565""#));
        assert!(body.contains(r#""session_id":"#));
        assert!(body.contains(r#""online_players":42"#));
        let staff_json = r#""CraftersStaff":{"installed":true,"enabled":true,"version":"3.0"}"#;
        let ban_json = r#""CraftersBan":{"installed":false,"enabled":false}"#;
        assert!(body.contains(staff_json));
        assert!(body.contains(ban_json));
        assert_eq!(signature.len(), 64);
    }

    #[test]
    fn parses_invalid_display_name_and_duplicate_worker_responses() {
        let rejected = parse_worker_response(
            400,
            r#"{
                "code": "INVALID_DISPLAY_NAME",
                "field": "display_name",
                "message": "The display name contains a URL or domain address.",
                "action": "Update telemetry.display-name in config.yml and try again."
            }"#,
        );
        assert!(rejected.worker_reachable);
        assert!(!rejected.retryable);
        assert_eq!(rejected.code, "INVALID_DISPLAY_NAME");
        assert_eq!(rejected.field.as_deref(), Some("display_name"));

        let duplicate = parse_worker_response(
            202,
            r#"{
                "duplicate": true,
                "code": "DUPLICATE_PULSE",
                "message": "This telemetry pulse was already processed.",
                "uptime_added_minutes": 0
            }"#,
        );
        assert_eq!(duplicate.code, "DUPLICATE_PULSE");
        assert_eq!(duplicate.uptime_added_minutes, 0);
    }

    #[test]
    fn repeated_identical_warnings_are_suppressed_until_config_changes_or_accepted() {
        reset_state_for_test();
        configure_gate(GateTelemetrySettings {
            enabled: false,
            interval_minutes: 5,
            installation_id: "11111111-2222-4333-8444-555555555555".to_owned(),
            gate_version: "1.8".to_owned(),
            installation_type: "Network".to_owned(),
            share_server_name: true,
            display_name: Some("play.example.com".to_owned()),
            region_enabled: false,
            region_code: None,
            share_server_address: false,
            server_address: None,
        });

        let invalid = WorkerVerdict {
            worker_reachable: true,
            retryable: false,
            code: "INVALID_DISPLAY_NAME".to_owned(),
            field: Some("display_name".to_owned()),
            message: "The display name contains a URL or domain address.".to_owned(),
            action: Some("Update telemetry.display-name in config.yml and try again.".to_owned()),
            display_name: None,
            server_address: None,
            server_status: None,
            installation_type: None,
            pulse_processed: false,
            uptime_added_minutes: 0,
        };

        let t0 = Instant::now();
        record_verdict_at(&invalid, true, 1_796_335_200, t0);
        assert!(poll_notice_json().is_some());

        record_verdict_at(&invalid, true, 1_796_335_500, t0 + Duration::from_secs(300));
        assert!(poll_notice_json().is_none());

        let accepted = WorkerVerdict {
            worker_reachable: true,
            retryable: false,
            code: "ACCEPTED".to_owned(),
            field: None,
            message: "Your server name has been accepted.".to_owned(),
            action: None,
            display_name: Some("MiNetwork".to_owned()),
            server_address: None,
            server_status: Some("online".to_owned()),
            installation_type: Some("Network".to_owned()),
            pulse_processed: true,
            uptime_added_minutes: 5,
        };
        record_verdict_at(
            &accepted,
            true,
            1_796_335_800,
            t0 + Duration::from_secs(600),
        );
        let first_accept = poll_notice_json().expect("accepted notice queued");
        assert!(first_accept.contains(r#""level":"info""#));

        record_verdict_at(&invalid, true, 1_796_336_100, t0 + Duration::from_secs(900));
        let after_reset = poll_notice_json().expect("cooldown reset after ACCEPTED");
        assert!(after_reset.contains(r#""level":"warn""#));
    }
}
