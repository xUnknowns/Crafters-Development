//! Asynchronous native Discord Bot integration for CraftersBan.
//!
//! Runs completely off the Minecraft main thread inside `ban_store_slot()`'s Tokio runtime
//! using Discord Gateway v10 (WebSocket with zero privileged intents) + REST v10.

use std::collections::{HashMap, VecDeque};
use std::sync::atomic::{AtomicI64, AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use futures_util::{SinkExt, StreamExt};
use gate_protocol::ban::{self, event, parse_duration, punishment_type, PunishmentSnapshot};
use gate_protocol::wire::{Arg, Decision, Effect, Envelope, Subject};
use gate_store::Store;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use tokio::sync::watch;
use tokio_tungstenite::{connect_async, tungstenite::Message};
use uuid::Uuid;

const DISCORD_API_BASE: &str = "https://discord.com/api/v10";
const DEFAULT_GATEWAY_URL: &str = "wss://gateway.discord.gg/?v=10&encoding=json";
const MAX_PENDING_ACTIONS: usize = 256;
const MAX_PLAYER_CACHE: usize = 4096;

static LIVE_ONLINE_PLAYERS: AtomicI64 = AtomicI64::new(0);
static LIVE_MAX_PLAYERS: AtomicI64 = AtomicI64::new(0);
static LIVE_TOTAL_BANS: AtomicI64 = AtomicI64::new(0);
static LIVE_ACTIVE_BANS: AtomicI64 = AtomicI64::new(0);
static LIVE_TOTAL_SANCTIONS: AtomicI64 = AtomicI64::new(0);
static CONFIG_GENERATION: AtomicU64 = AtomicU64::new(0);

fn normalize_bot_token(raw: &str) -> String {
    let trimmed = raw.trim();
    if trimmed.len() >= 4 && trimmed[..4].eq_ignore_ascii_case("Bot ") {
        trimmed[4..].trim().to_owned()
    } else {
        trimmed.to_owned()
    }
}

fn has_valid_guild_id(raw: &str) -> bool {
    let trimmed = raw.trim();
    !trimmed.is_empty() && !trimmed.contains("YOUR_SERVER_ID")
}

fn last_reported_status() -> &'static Mutex<String> {
    static LAST: OnceLock<Mutex<String>> = OnceLock::new();
    LAST.get_or_init(|| Mutex::new(String::new()))
}

fn push_status_action(state: &str, bot_tag: &str, detail: &str) {
    let signature = format!("{state}|{bot_tag}|{detail}");
    {
        let mut guard = last_reported_status()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if state != "ONLINE" && *guard == signature {
            return;
        }
        *guard = signature;
    }
    push_action(&QueuedDiscordAction {
        action: "bot_status".to_owned(),
        id: 0,
        type_id: 0,
        punishment_type: state.to_owned(),
        uuid: String::new(),
        name: state.to_owned(),
        ip: String::new(),
        reason: detail.to_owned(),
        staff_name: String::new(),
        server: bot_tag.to_owned(),
        duration: 0,
        start: 0,
        end: 0,
    });
}

fn default_true() -> bool {
    true
}

#[derive(Clone, Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct DiscordBotConfig {
    #[serde(default)]
    pub enabled: bool,
    #[serde(default)]
    pub token: String,
    #[serde(default)]
    pub guild_id: String,
    #[serde(default)]
    pub server_name: String,
    #[serde(default)]
    pub default_reason: String,
    #[serde(default)]
    pub max_duration_ms: i64,
    #[serde(default)]
    pub permanent_label: String,
    #[serde(default)]
    pub active_label: String,
    #[serde(default)]
    pub inactive_label: String,
    #[serde(default = "default_true")]
    pub resolve_mojang_fallback: bool,
    #[serde(default)]
    pub protected_players: Vec<String>,
    #[serde(default)]
    pub protection: ProtectionConfig,
    #[serde(default)]
    pub status: StatusConfig,
    #[serde(default)]
    pub commands: HashMap<String, CommandConfig>,
    #[serde(default)]
    pub messages: HashMap<String, String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProtectionConfig {
    #[serde(default = "default_true")]
    pub respect_protected_players: bool,
    #[serde(default = "default_true")]
    pub protect_op_and_permission: bool,
    #[serde(default)]
    pub allow_discord_admin_bypass: bool,
    #[serde(default)]
    pub bypass_roles: Vec<String>,
}

impl Default for ProtectionConfig {
    fn default() -> Self {
        Self {
            respect_protected_players: true,
            protect_op_and_permission: true,
            allow_discord_admin_bypass: false,
            bypass_roles: Vec::new(),
        }
    }
}

#[derive(Clone, Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct StatusConfig {
    #[serde(default)]
    pub enabled: bool,
    #[serde(default)]
    pub r#type: String,
    #[serde(default)]
    pub text: String,
    #[serde(default)]
    pub update_interval_seconds: u64,
}

#[derive(Clone, Debug, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct CommandConfig {
    #[serde(default)]
    pub enabled: bool,
    #[serde(default)]
    pub name: String,
    #[serde(default)]
    pub description: String,
    #[serde(default)]
    pub allowed_roles: Vec<String>,
    #[serde(default)]
    pub allowed_channels: Vec<String>,
    #[serde(default)]
    pub ephemeral: bool,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
struct QueuedDiscordAction {
    action: String,
    id: i64,
    type_id: i64,
    punishment_type: String,
    uuid: String,
    name: String,
    ip: String,
    reason: String,
    staff_name: String,
    server: String,
    duration: i64,
    start: i64,
    end: i64,
}

struct BotController {
    shutdown_tx: Option<watch::Sender<bool>>,
}

#[derive(Clone, Debug)]
struct CachedPlayer {
    uuid: Option<Uuid>,
    name: String,
    online: bool,
    protected: bool,
    updated_at: i64,
}

fn player_cache() -> &'static Mutex<HashMap<String, CachedPlayer>> {
    static CACHE: OnceLock<Mutex<HashMap<String, CachedPlayer>>> = OnceLock::new();
    CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn cache_player_entry(
    uuid: Option<Uuid>,
    name: &str,
    online: Option<bool>,
    protected: Option<bool>,
) {
    let clean = name.trim();
    if clean.is_empty() {
        return;
    }
    let key = clean.to_lowercase();
    let now = now_ms();
    let mut guard = player_cache()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let needs_evict = !guard.contains_key(&key) && guard.len() >= MAX_PLAYER_CACHE;
    let evict_key = if needs_evict {
        guard
            .iter()
            .filter(|(_, v)| !v.online)
            .min_by_key(|(_, v)| v.updated_at)
            .map(|(k, _)| k.clone())
    } else {
        None
    };
    if let Some(oldest_key) = evict_key {
        guard.remove(&oldest_key);
    }
    let entry = guard.entry(key).or_insert_with(|| CachedPlayer {
        uuid,
        name: clean.to_owned(),
        online: online.unwrap_or(false),
        protected: protected.unwrap_or(false),
        updated_at: now,
    });
    if let Some(id) = uuid {
        entry.uuid = Some(id);
    }
    entry.name = clean.to_owned();
    if let Some(is_on) = online {
        entry.online = is_on;
    }
    if let Some(is_prot) = protected {
        entry.protected = is_prot;
    }
    entry.updated_at = now;
}

fn collect_autocomplete_choices(query: &str) -> Vec<Value> {
    let needle = query.trim().to_lowercase();
    let guard = player_cache()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let mut items: Vec<&CachedPlayer> = guard
        .values()
        .filter(|p| needle.is_empty() || p.name.to_lowercase().contains(&needle))
        .collect();
    items.sort_by(|a, b| {
        let a_pref = !needle.is_empty() && a.name.to_lowercase().starts_with(&needle);
        let b_pref = !needle.is_empty() && b.name.to_lowercase().starts_with(&needle);
        b.online
            .cmp(&a.online)
            .then_with(|| b_pref.cmp(&a_pref))
            .then_with(|| b.updated_at.cmp(&a.updated_at))
            .then_with(|| a.name.cmp(&b.name))
    });
    items
        .into_iter()
        .take(25)
        .map(|p| json!({ "name": p.name, "value": p.name }))
        .collect()
}

pub(crate) fn record_player_seen(envelope: &Envelope) -> Decision {
    let name = ban::arg_text(&envelope.args, 0);
    let online = ban::arg_int(&envelope.args, 1) != 0;
    let protected = ban::arg_int(&envelope.args, 2) != 0;
    let uuid = if envelope.subject == Subject::ZERO {
        None
    } else {
        Uuid::parse_str(&envelope.subject.to_string()).ok()
    };
    cache_player_entry(uuid, name, Some(online), Some(protected));
    Decision::allow(envelope.seq)
}

fn controller() -> &'static Mutex<BotController> {
    static CTRL: OnceLock<Mutex<BotController>> = OnceLock::new();
    CTRL.get_or_init(|| Mutex::new(BotController { shutdown_tx: None }))
}

fn pending_actions() -> &'static Mutex<VecDeque<String>> {
    static QUEUE: OnceLock<Mutex<VecDeque<String>>> = OnceLock::new();
    QUEUE.get_or_init(|| Mutex::new(VecDeque::with_capacity(MAX_PENDING_ACTIONS)))
}

fn push_action(action: &QueuedDiscordAction) {
    if let Ok(json_str) = serde_json::to_string(action) {
        let mut guard = pending_actions()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        while guard.len() >= MAX_PENDING_ACTIONS {
            guard.pop_front();
        }
        guard.push_back(json_str);
    }
}

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| i64::try_from(d.as_millis()).unwrap_or(i64::MAX))
        .unwrap_or(0)
}

pub(crate) fn update_stats(envelope: &Envelope) -> Decision {
    let online = ban::arg_int(&envelope.args, 0).max(0);
    let max_players = ban::arg_int(&envelope.args, 1).max(0);
    let total_bans = ban::arg_int(&envelope.args, 2).max(0);
    let active_bans = ban::arg_int(&envelope.args, 3).max(0);
    let total_sanctions = ban::arg_int(&envelope.args, 4).max(0);

    LIVE_ONLINE_PLAYERS.store(online, Ordering::Relaxed);
    LIVE_MAX_PLAYERS.store(max_players, Ordering::Relaxed);
    LIVE_TOTAL_BANS.store(total_bans, Ordering::Relaxed);
    LIVE_ACTIVE_BANS.store(active_bans, Ordering::Relaxed);
    LIVE_TOTAL_SANCTIONS.store(total_sanctions, Ordering::Relaxed);

    Decision::allow(envelope.seq)
}

pub(crate) fn poll_actions(seq: u64) -> Decision {
    let mut guard = pending_actions()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let mut decision = Decision::allow(seq);
    while let Some(item) = guard.pop_front() {
        let arg = Arg::Text(item);
        let eff = Effect::new(ban::effect::DISCORD_ACTION).with_arg(arg);
        decision = decision.with_effect(eff);
    }
    decision
}

pub(crate) fn shutdown(seq: u64) -> Decision {
    CONFIG_GENERATION.fetch_add(1, Ordering::SeqCst);
    let tx_opt = {
        let mut guard = controller()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        guard.shutdown_tx.take()
    };
    if let Some(tx) = tx_opt {
        let _ = tx.send(true);
    }
    let (handle, _) = crate::ban_runtime_and_store();
    handle.block_on(async {
        tokio::time::sleep(Duration::from_millis(120)).await;
    });
    Decision::allow(seq)
}

pub(crate) fn configure_from_envelope(envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let first_chunk = ban::arg_text(&envelope.args, 0);
    let server_name = ban::arg_text(&envelope.args, 1);
    let mut raw_json = String::from(first_chunk);
    for extra in envelope.args.iter().skip(2) {
        if let Some(chunk) = extra.as_text() {
            raw_json.push_str(chunk);
        }
    }

    let mut cfg: DiscordBotConfig = match serde_json::from_str(&raw_json) {
        Ok(parsed) => parsed,
        Err(err) => {
            let fail = ban::failure(
                "ban.discord-invalid-config",
                &format!("Invalid discord-bot config JSON: {err}"),
            );
            return Decision::deny(seq, "ban.discord-invalid-config").with_effect(fail);
        }
    };
    if cfg.server_name.trim().is_empty() && !server_name.trim().is_empty() {
        cfg.server_name = server_name.trim().to_owned();
    }
    if cfg.default_reason.trim().is_empty() {
        cfg.default_reason = "No reason specified".to_owned();
    }
    if cfg.permanent_label.trim().is_empty() {
        cfg.permanent_label = "Permanent".to_owned();
    }
    if cfg.active_label.trim().is_empty() {
        cfg.active_label = "ACTIVE".to_owned();
    }
    if cfg.inactive_label.trim().is_empty() {
        cfg.inactive_label = "INACTIVE".to_owned();
    }

    let generation = CONFIG_GENERATION.fetch_add(1, Ordering::SeqCst) + 1;
    let prev_tx = {
        let mut guard = controller()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        guard.shutdown_tx.take()
    };
    if let Some(tx) = prev_tx {
        let _ = tx.send(true);
    }

    let clean_token = normalize_bot_token(&cfg.token);
    cfg.token = clean_token.clone();

    let has_token = !clean_token.is_empty() && !clean_token.contains("YOUR_BOT_TOKEN");
    let token_valid = cfg.enabled && has_token;

    if !token_valid {
        let mut guard = last_reported_status()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        guard.clear();
        let ack = ban::ack("ban.discord-bot-disabled", 0, 0);
        return Decision::allow(seq).with_effect(ack);
    }

    {
        let mut guard = last_reported_status()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        guard.clear();
    }

    let (tx, rx) = watch::channel(false);
    {
        let mut guard = controller()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        guard.shutdown_tx = Some(tx);
    }

    let (handle, _) = crate::ban_runtime_and_store();
    handle.spawn(async move {
        run_bot_supervisor(cfg, generation, rx).await;
    });

    let ack = ban::ack("ban.discord-bot-started", 1, 0);
    Decision::allow(seq).with_effect(ack)
}

fn sanitize_cmd_name(raw: &str, fallback: &str) -> String {
    let trimmed = raw.trim();
    let source = if trimmed.is_empty() {
        fallback
    } else {
        trimmed
    };
    let cleaned: String = source
        .to_lowercase()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .take(32)
        .collect();
    if cleaned.is_empty() {
        fallback.to_owned()
    } else {
        cleaned
    }
}

fn truncate_str(input: &str, max_len: usize) -> String {
    if input.chars().count() <= max_len {
        input.to_owned()
    } else {
        input.chars().take(max_len).collect()
    }
}

fn msg_template<'a>(cfg: &'a DiscordBotConfig, key: &str, fallback: &'a str) -> &'a str {
    cfg.messages
        .get(key)
        .map(String::as_str)
        .filter(|s| !s.trim().is_empty())
        .unwrap_or(fallback)
}

fn render_placeholders(template: &str, pairs: &[(&str, String)]) -> String {
    let mut out = template.to_owned();
    for (k, v) in pairs {
        out = out.replace(k, v);
    }
    out
}

fn render_msg(
    cfg: &DiscordBotConfig,
    key: &str,
    fallback: &str,
    pairs: &[(&str, String)],
) -> String {
    let tpl = msg_template(cfg, key, fallback);
    render_placeholders(tpl, pairs)
}

fn first_snap(dec: &Decision) -> Option<PunishmentSnapshot> {
    dec.effects.iter().find_map(PunishmentSnapshot::from_effect)
}

fn render_status_text(cfg: &DiscordBotConfig) -> String {
    let raw = if cfg.status.text.trim().is_empty() {
        "%online% players"
    } else {
        cfg.status.text.trim()
    };
    let server = if cfg.server_name.is_empty() {
        "Server"
    } else {
        cfg.server_name.as_str()
    };
    let online = LIVE_ONLINE_PLAYERS.load(Ordering::Relaxed).to_string();
    let max_p = LIVE_MAX_PLAYERS.load(Ordering::Relaxed).to_string();
    let total_b = LIVE_TOTAL_BANS.load(Ordering::Relaxed).to_string();
    let active_b = LIVE_ACTIVE_BANS.load(Ordering::Relaxed).to_string();
    let total_s = LIVE_TOTAL_SANCTIONS.load(Ordering::Relaxed).to_string();
    render_placeholders(
        raw,
        &[
            ("%online%", online),
            ("%max_players%", max_p),
            ("%total_bans%", total_b),
            ("%active_bans%", active_b),
            ("%total_sanctions%", total_s),
            ("%server%", server.to_owned()),
        ],
    )
}

fn activity_type_code(raw: &str) -> u8 {
    match raw.trim().to_uppercase().as_str() {
        "STREAMING" => 1,
        "LISTENING" => 2,
        "WATCHING" => 3,
        "COMPETING" => 5,
        _ => 0, // PLAYING
    }
}

fn presence_payload(cfg: &DiscordBotConfig) -> Value {
    if !cfg.status.enabled {
        return json!({
            "since": Value::Null,
            "activities": [],
            "status": "online",
            "afk": false
        });
    }
    let text = truncate_str(&render_status_text(cfg), 128);
    let kind = activity_type_code(&cfg.status.r#type);
    json!({
        "since": Value::Null,
        "activities": [{
            "name": text,
            "type": kind
        }],
        "status": "online",
        "afk": false
    })
}

fn build_guild_commands(cfg: &DiscordBotConfig) -> Vec<(String, String, Value)> {
    let mut entries = Vec::new();
    let specs: [(&str, &str, Value); 6] = [
        (
            "status",
            "Check punishment status and ban summary for a player",
            json!([
                { "name": "player", "description": "Minecraft username or UUID", "type": 3, "required": true, "autocomplete": true }
            ]),
        ),
        (
            "history",
            "Check a player's punishment history",
            json!([
                { "name": "player", "description": "Minecraft username or UUID", "type": 3, "required": true, "autocomplete": true },
                { "name": "page", "description": "History page number", "type": 4, "required": false }
            ]),
        ),
        (
            "checkban",
            "Check active ban status for a player or IP",
            json!([
                { "name": "target", "description": "Minecraft username, UUID, or IP", "type": 3, "required": true, "autocomplete": true }
            ]),
        ),
        (
            "alts",
            "Find alternate accounts sharing an IP address",
            json!([
                { "name": "player", "description": "Minecraft username or IP", "type": 3, "required": true, "autocomplete": true }
            ]),
        ),
        (
            "ban",
            "Ban a player on the Minecraft server",
            json!([
                { "name": "player", "description": "Minecraft username or UUID", "type": 3, "required": true, "autocomplete": true },
                { "name": "duration", "description": "Duration (e.g. 7d, 12h, perm)", "type": 3, "required": false },
                { "name": "reason", "description": "Reason for the ban", "type": 3, "required": false }
            ]),
        ),
        (
            "unban",
            "Revoke an active ban for a player or IP",
            json!([
                { "name": "target", "description": "Minecraft username, UUID, or IP", "type": 3, "required": true, "autocomplete": true }
            ]),
        ),
    ];

    for (key, default_desc, options) in specs {
        let Some(cmd_cfg) = cfg.commands.get(key) else {
            continue;
        };
        if !cmd_cfg.enabled {
            continue;
        }
        let name = sanitize_cmd_name(&cmd_cfg.name, key);
        let desc = truncate_str(
            if cmd_cfg.description.trim().is_empty() {
                default_desc
            } else {
                cmd_cfg.description.trim()
            },
            100,
        );
        let payload = json!({
            "name": name,
            "type": 1,
            "description": desc,
            "options": options
        });
        entries.push((name, key.to_owned(), payload));
    }
    entries
}

async fn run_bot_supervisor(
    cfg: DiscordBotConfig,
    generation: u64,
    mut shutdown_rx: watch::Receiver<bool>,
) {
    let client = match reqwest::Client::builder()
        .timeout(Duration::from_secs(12))
        .user_agent("CraftersGate-DiscordBot/2.1")
        .build()
    {
        Ok(c) => c,
        Err(err) => {
            let msg = format!("HTTP client initialization failed: {err}");
            push_status_action("ERROR", "", &msg);
            return;
        }
    };

    let auth_header = format!("Bot {}", cfg.token.trim());
    let registered_specs = build_guild_commands(&cfg);
    let mut name_to_action: HashMap<String, String> = HashMap::new();
    let mut command_payloads: Vec<Value> = Vec::new();
    for (cmd_name, action_key, payload) in registered_specs {
        name_to_action.insert(cmd_name, action_key);
        command_payloads.push(payload);
    }

    let (_, store_opt) = crate::ban_runtime_and_store();
    if let Some(store) = store_opt {
        let known = gate_store::ban::recent_known_players(&store, 2000).await;
        for (uuid_str, name) in known {
            let parsed = Uuid::parse_str(&uuid_str).ok();
            cache_player_entry(parsed, &name, None, None);
        }
    }

    let (app_id, app_fatal) = fetch_application_id(&client, &auth_header).await;
    if app_fatal {
        return;
    }

    let mut initial_sync_ok = false;
    if let Some(ref aid) = app_id {
        let auth = auth_header.as_str();
        let gid = &cfg.guild_id;
        let cmds = &command_payloads;
        initial_sync_ok = register_slash_commands(&client, auth, aid, gid, cmds).await;
    }

    let mut backoff_secs = 3u64;
    while !*shutdown_rx.borrow() && CONFIG_GENERATION.load(Ordering::SeqCst) == generation {
        let (gateway_opt, gw_fatal) = fetch_gateway_url(&client, &auth_header).await;
        if gw_fatal {
            break;
        }
        let gateway_url = gateway_opt.unwrap_or_else(|| DEFAULT_GATEWAY_URL.to_owned());

        let result = run_gateway_session(
            &client,
            &auth_header,
            &gateway_url,
            &cfg,
            app_id.as_deref(),
            initial_sync_ok,
            &name_to_action,
            &command_payloads,
            generation,
            &mut shutdown_rx,
        )
        .await;

        if *shutdown_rx.borrow() || CONFIG_GENERATION.load(Ordering::SeqCst) != generation {
            break;
        }
        if result.stop_permanently {
            break;
        }
        if result.clean_exit {
            backoff_secs = 3;
        } else {
            backoff_secs = (backoff_secs * 2).min(60);
        }

        tokio::select! {
            _ = tokio::time::sleep(Duration::from_secs(backoff_secs)) => {}
            _ = shutdown_rx.changed() => break,
        }
    }
}

async fn fetch_application_id(client: &reqwest::Client, auth: &str) -> (Option<String>, bool) {
    let url = format!("{DISCORD_API_BASE}/oauth2/applications/@me");
    let resp = match client.get(url).header("Authorization", auth).send().await {
        Ok(r) => r,
        Err(err) => {
            let msg = format!("Failed to reach Discord API: {err}");
            push_status_action("ERROR", "", &msg);
            return (None, false);
        }
    };
    let status = resp.status();
    if status.as_u16() == 401 {
        let msg = "Invalid bot token rejected by Discord (HTTP 401 Unauthorized).";
        push_status_action("ERROR", "", msg);
        return (None, true);
    }
    if !status.is_success() {
        let msg = format!("Discord /applications/@me returned HTTP {status}");
        push_status_action("WARN", "", &msg);
        return (None, false);
    }
    let body: Value = match resp.json().await {
        Ok(v) => v,
        Err(_) => return (None, false),
    };
    let id = body.get("id").and_then(Value::as_str).map(str::to_owned);
    (id, false)
}

async fn fetch_gateway_url(client: &reqwest::Client, auth: &str) -> (Option<String>, bool) {
    let url = format!("{DISCORD_API_BASE}/gateway/bot");
    let resp = match client.get(url).header("Authorization", auth).send().await {
        Ok(r) => r,
        Err(err) => {
            let msg = format!("Failed to fetch Discord Gateway: {err}");
            push_status_action("ERROR", "", &msg);
            return (None, false);
        }
    };
    let status = resp.status();
    if status.as_u16() == 401 {
        let msg = "Invalid bot token rejected by Discord Gateway (HTTP 401).";
        push_status_action("ERROR", "", msg);
        return (None, true);
    }
    if !status.is_success() {
        return (None, false);
    }
    let body: Value = match resp.json().await {
        Ok(v) => v,
        Err(_) => return (None, false),
    };
    let gw = body
        .get("url")
        .and_then(Value::as_str)
        .map(|base| format!("{}/?v=10&encoding=json", base.trim_end_matches('/')));
    (gw, false)
}

async fn register_slash_commands(
    client: &reqwest::Client,
    auth: &str,
    app_id: &str,
    guild_id: &str,
    commands: &[Value],
) -> bool {
    let trimmed_guild = guild_id.trim();
    let url = if has_valid_guild_id(trimmed_guild) {
        format!("{DISCORD_API_BASE}/applications/{app_id}/guilds/{trimmed_guild}/commands")
    } else {
        format!("{DISCORD_API_BASE}/applications/{app_id}/commands")
    };
    match client
        .put(url)
        .header("Authorization", auth)
        .json(commands)
        .send()
        .await
    {
        Ok(resp) if resp.status().is_success() => true,
        Ok(resp) => {
            let status = resp.status();
            let text = resp.text().await.unwrap_or_default();
            let msg = format!(
                "Slash command sync returned HTTP {status} (check guild-id & applications.commands scope): {text}"
            );
            push_status_action("WARN", "", &msg);
            false
        }
        Err(err) => {
            let msg = format!("Slash command sync error: {err}");
            push_status_action("WARN", "", &msg);
            false
        }
    }
}

struct GatewayOutcome {
    clean_exit: bool,
    stop_permanently: bool,
}

struct GatewayShared<'a> {
    client: &'a reqwest::Client,
    auth: &'a str,
    cfg: &'a DiscordBotConfig,
    routing: &'a HashMap<String, String>,
    commands: &'a [Value],
}

async fn send_ws_json<S: SinkExt<Message> + Unpin>(write: &mut S, payload: &Value) -> bool {
    let frame = Message::Text(payload.to_string());
    write.send(frame).await.is_ok()
}

async fn on_gateway_dispatch(
    shared: &GatewayShared<'_>,
    payload: &Value,
    active_app_id: &mut Option<String>,
    commands_synced: &mut bool,
) {
    let event_name = payload.get("t").and_then(Value::as_str).unwrap_or("");
    if event_name == "READY" {
        if active_app_id.is_none() {
            *active_app_id = payload
                .get("d")
                .and_then(|d| d.get("application"))
                .and_then(|a| a.get("id"))
                .and_then(Value::as_str)
                .map(str::to_owned);
        }
        if let Some(aid) = active_app_id.as_deref().filter(|_| !*commands_synced) {
            let (c, a, cmds) = (shared.client, shared.auth, shared.commands);
            let gid = &shared.cfg.guild_id;
            *commands_synced = register_slash_commands(c, a, aid, gid, cmds).await;
        }
        let user_obj = payload.get("d").and_then(|d| d.get("user"));
        let uname = user_obj
            .and_then(|u| u.get("username"))
            .and_then(Value::as_str)
            .unwrap_or("CraftersBanBot");
        let disc = user_obj
            .and_then(|u| u.get("discriminator"))
            .and_then(Value::as_str)
            .unwrap_or("0");
        let bot_tag = if disc == "0" || disc.is_empty() {
            uname.to_owned()
        } else {
            format!("{uname}#{disc}")
        };
        let scope = if has_valid_guild_id(&shared.cfg.guild_id) {
            "guild"
        } else {
            "global"
        };
        let detail = format!(
            "Connected to Discord Gateway | {} {scope} slash command(s) active",
            shared.commands.len()
        );
        push_status_action("ONLINE", &bot_tag, &detail);
        return;
    }

    if event_name == "INTERACTION_CREATE" {
        let Some(data) = payload.get("d").cloned() else {
            return;
        };
        let c = shared.client.clone();
        let bot_cfg = shared.cfg.clone();
        let routing = shared.routing.clone();
        let fallback_aid = active_app_id.clone();
        tokio::spawn(async move {
            handle_interaction(c, bot_cfg, routing, fallback_aid, data).await;
        });
    }
}

#[allow(clippy::too_many_arguments)]
async fn run_gateway_session(
    client: &reqwest::Client,
    auth: &str,
    gateway_url: &str,
    cfg: &DiscordBotConfig,
    initial_app_id: Option<&str>,
    initial_synced: bool,
    name_to_action: &HashMap<String, String>,
    command_payloads: &[Value],
    generation: u64,
    shutdown_rx: &mut watch::Receiver<bool>,
) -> GatewayOutcome {
    let fail = GatewayOutcome {
        clean_exit: false,
        stop_permanently: false,
    };
    let clean = GatewayOutcome {
        clean_exit: true,
        stop_permanently: false,
    };
    let fatal = GatewayOutcome {
        clean_exit: false,
        stop_permanently: true,
    };

    let (ws_stream, _) = match connect_async(gateway_url).await {
        Ok(pair) => pair,
        Err(err) => {
            let msg = format!("WebSocket connect failed: {err}");
            push_status_action("ERROR", "", &msg);
            return fail;
        }
    };
    let (mut write, mut read) = ws_stream.split();

    let first_frame = tokio::time::timeout(Duration::from_secs(10), read.next()).await;
    let hello_interval_ms = match first_frame {
        Ok(Some(Ok(Message::Text(txt)))) => serde_json::from_str::<Value>(&txt)
            .ok()
            .and_then(|v| v.get("d")?.get("heartbeat_interval")?.as_u64())
            .unwrap_or(41_250),
        Ok(Some(Ok(Message::Close(frame)))) => {
            let code = frame.as_ref().map(|f| u16::from(f.code)).unwrap_or(0);
            let reason = frame.as_ref().map(|f| f.reason.as_ref()).unwrap_or("");
            let msg = format!("Gateway closed during handshake (code {code}: {reason})");
            push_status_action("ERROR", "", &msg);
            return if code == 4004 { fatal } else { fail };
        }
        _ => {
            let msg = "Timed out waiting for Discord Gateway HELLO.";
            push_status_action("ERROR", "", msg);
            return fail;
        }
    };

    let identify = json!({
        "op": 2,
        "d": {
            "token": cfg.token.trim(),
            "intents": 0,
            "properties": {
                "os": std::env::consts::OS,
                "browser": "CraftersGate",
                "device": "CraftersGate"
            },
            "presence": presence_payload(cfg)
        }
    });
    if !send_ws_json(&mut write, &identify).await {
        push_status_action(
            "ERROR",
            "",
            "Failed sending IDENTIFY frame to Discord Gateway.",
        );
        return fail;
    }

    let mut seq: Option<i64> = None;
    let mut acked = true;
    let mut active_app_id = initial_app_id.map(str::to_owned);
    let mut commands_synced = initial_synced;

    let hb_ms = hello_interval_ms.max(5_000);
    let mut heartbeat_tick = tokio::time::interval(Duration::from_millis(hb_ms));
    heartbeat_tick.tick().await;

    let status_secs = cfg.status.update_interval_seconds.max(15);
    let mut status_tick = tokio::time::interval(Duration::from_secs(status_secs));
    status_tick.tick().await;

    loop {
        if *shutdown_rx.borrow() || CONFIG_GENERATION.load(Ordering::SeqCst) != generation {
            let _ = write.send(Message::Close(None)).await;
            return clean;
        }

        tokio::select! {
            _ = shutdown_rx.changed() => {
                let _ = write.send(Message::Close(None)).await;
                return clean;
            }
            _ = heartbeat_tick.tick() => {
                if !acked {
                    return fail;
                }
                acked = false;
                let hb = json!({ "op": 1, "d": seq });
                if !send_ws_json(&mut write, &hb).await {
                    return fail;
                }
            }
            _ = status_tick.tick(), if cfg.status.enabled => {
                let presence = presence_payload(cfg);
                let frame = json!({ "op": 3, "d": presence });
                if !send_ws_json(&mut write, &frame).await {
                    return fail;
                }
            }
            incoming = read.next() => {
                match incoming {
                    Some(Ok(Message::Text(raw))) => {
                        let Ok(payload) = serde_json::from_str::<Value>(&raw) else {
                            continue;
                        };
                        if let Some(s) = payload.get("s").and_then(Value::as_i64) {
                            seq = Some(s);
                        }
                        let op = payload.get("op").and_then(Value::as_u64).unwrap_or(0);
                        match op {
                            1 => {
                                let hb = json!({ "op": 1, "d": seq });
                                if !send_ws_json(&mut write, &hb).await {
                                    return fail;
                                }
                            }
                            7 | 9 => return fail,
                            11 => {
                                acked = true;
                            }
                            0 => {
                                let shared = GatewayShared {
                                    client,
                                    auth,
                                    cfg,
                                    routing: name_to_action,
                                    commands: command_payloads,
                                };
                                on_gateway_dispatch(
                                    &shared,
                                    &payload,
                                    &mut active_app_id,
                                    &mut commands_synced,
                                )
                                .await;
                            }
                            _ => {}
                        }
                    }
                    Some(Ok(Message::Close(frame))) => {
                        let code = frame.as_ref().map(|f| u16::from(f.code)).unwrap_or(0);
                        let reason = frame.as_ref().map(|f| f.reason.as_ref()).unwrap_or("");
                        if code == 4004 {
                            let msg = format!("Invalid bot token (Discord close 4004: {reason})");
                            push_status_action("ERROR", "", &msg);
                            return fatal;
                        }
                        let msg = format!("Discord Gateway closed (code {code}: {reason}); reconnecting...");
                        push_status_action("WARN", "", &msg);
                        return fail;
                    }
                    None | Some(Err(_)) => return fail,
                    _ => {}
                }
            }
        }
    }
}

fn is_public_action(action_key: &str) -> bool {
    action_key == "status"
}

fn has_command_permission(
    cfg: &CommandConfig,
    action_key: &str,
    member_roles: &[String],
    member_perms: u64,
) -> bool {
    let is_discord_admin = (member_perms & 0x8) == 0x8;
    if is_public_action(action_key) && cfg.allowed_roles.is_empty() {
        return true;
    }
    if is_discord_admin {
        return true;
    }
    member_roles.iter().any(|r| cfg.allowed_roles.contains(r))
}

struct DiscordExecutor<'a> {
    name: &'a str,
    roles: &'a [String],
    perms: u64,
}

fn is_target_protected(
    cfg: &DiscordBotConfig,
    target_name: &str,
    exec: &DiscordExecutor<'_>,
) -> bool {
    if !cfg.protection.respect_protected_players {
        return false;
    }
    let is_admin = (exec.perms & 0x8) == 0x8;
    if cfg.protection.allow_discord_admin_bypass && is_admin {
        return false;
    }
    let has_bypass_role = exec
        .roles
        .iter()
        .any(|r| cfg.protection.bypass_roles.contains(r));
    if has_bypass_role {
        return false;
    }
    let in_list = cfg
        .protected_players
        .iter()
        .any(|p| p.eq_ignore_ascii_case(target_name));
    if in_list {
        return true;
    }
    if !cfg.protection.protect_op_and_permission {
        return false;
    }
    let guard = player_cache()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    guard
        .get(&target_name.to_lowercase())
        .is_some_and(|e| e.protected)
}

async fn send_immediate_ephemeral(
    client: &reqwest::Client,
    interaction_id: &str,
    interaction_token: &str,
    content: &str,
) {
    let url =
        format!("{DISCORD_API_BASE}/interactions/{interaction_id}/{interaction_token}/callback");
    let body = json!({
        "type": 4,
        "data": {
            "content": content,
            "flags": 64
        }
    });
    let _ = client.post(url).json(&body).send().await;
}

async fn send_deferred_ack(
    client: &reqwest::Client,
    interaction_id: &str,
    interaction_token: &str,
    ephemeral: bool,
) -> bool {
    let url =
        format!("{DISCORD_API_BASE}/interactions/{interaction_id}/{interaction_token}/callback");
    let flags = if ephemeral { 64 } else { 0 };
    let body = json!({
        "type": 5,
        "data": {
            "flags": flags
        }
    });
    match client.post(url).json(&body).send().await {
        Ok(resp) => resp.status().is_success(),
        Err(_) => false,
    }
}

async fn edit_interaction_embed(
    client: &reqwest::Client,
    app_id: &str,
    interaction_token: &str,
    embed: Value,
) {
    let url =
        format!("{DISCORD_API_BASE}/webhooks/{app_id}/{interaction_token}/messages/@original");
    let body = json!({ "embeds": [embed] });
    let _ = client.patch(url).json(&body).send().await;
}

fn extract_option_str<'a>(data: &'a Value, name: &str) -> &'a str {
    data.get("options")
        .and_then(Value::as_array)
        .and_then(|opts| {
            opts.iter()
                .find(|o| o.get("name").and_then(Value::as_str) == Some(name))
        })
        .and_then(|o| o.get("value").and_then(Value::as_str))
        .unwrap_or("")
        .trim()
}

fn extract_option_int(data: &Value, name: &str, default_val: i64) -> i64 {
    data.get("options")
        .and_then(Value::as_array)
        .and_then(|opts| {
            opts.iter()
                .find(|o| o.get("name").and_then(Value::as_str) == Some(name))
        })
        .and_then(|o| o.get("value").and_then(Value::as_i64))
        .unwrap_or(default_val)
}

async fn send_autocomplete_choices(
    client: &reqwest::Client,
    interaction_id: &str,
    interaction_token: &str,
    cmd_data: &Value,
) {
    let query = cmd_data
        .get("options")
        .and_then(Value::as_array)
        .and_then(|opts| {
            opts.iter()
                .find(|o| o.get("focused").and_then(Value::as_bool) == Some(true))
        })
        .and_then(|o| o.get("value").and_then(Value::as_str))
        .unwrap_or("");
    let choices = collect_autocomplete_choices(query);
    let url =
        format!("{DISCORD_API_BASE}/interactions/{interaction_id}/{interaction_token}/callback");
    let body = json!({
        "type": 8,
        "data": {
            "choices": choices
        }
    });
    let _ = client.post(url).json(&body).send().await;
}

async fn handle_interaction(
    client: reqwest::Client,
    cfg: DiscordBotConfig,
    routing: HashMap<String, String>,
    fallback_app_id: Option<String>,
    payload: Value,
) {
    let interaction_type = payload.get("type").and_then(Value::as_u64).unwrap_or(0);
    if interaction_type == 4 {
        let id = payload.get("id").and_then(Value::as_str).unwrap_or("");
        let tok = payload.get("token").and_then(Value::as_str).unwrap_or("");
        if let Some(cmd_data) = payload
            .get("data")
            .filter(|_| !id.is_empty() && !tok.is_empty())
        {
            send_autocomplete_choices(&client, id, tok, cmd_data).await;
        }
        return;
    }
    if interaction_type != 2 {
        return;
    }

    let Some(interaction_id) = payload.get("id").and_then(Value::as_str) else {
        return;
    };
    let Some(interaction_token) = payload.get("token").and_then(Value::as_str) else {
        return;
    };
    let app_id = payload
        .get("application_id")
        .and_then(Value::as_str)
        .map(str::to_owned)
        .or(fallback_app_id);
    let Some(app_id) = app_id else {
        return;
    };

    let guild_id = payload
        .get("guild_id")
        .and_then(Value::as_str)
        .unwrap_or("");
    if guild_id != cfg.guild_id.trim() {
        return;
    }

    let channel_id = payload
        .get("channel_id")
        .and_then(Value::as_str)
        .unwrap_or("");
    let Some(cmd_data) = payload.get("data") else {
        return;
    };
    let cmd_name = cmd_data
        .get("name")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_lowercase();
    let Some(action_key) = routing.get(&cmd_name) else {
        return;
    };
    let Some(cmd_cfg) = cfg.commands.get(action_key) else {
        return;
    };
    if !cmd_cfg.enabled {
        return;
    }

    if !is_public_action(action_key)
        && (cmd_cfg.allowed_channels.is_empty() || cmd_cfg.allowed_roles.is_empty())
    {
        let fb = concat!(
            "This staff command requires allowed-roles and allowed-channels ",
            "to be configured in discord-bot.yml."
        );
        let msg = msg_template(&cfg, "staff-config-required", fb);
        send_immediate_ephemeral(&client, interaction_id, interaction_token, msg).await;
        return;
    }

    if !cmd_cfg.allowed_channels.is_empty()
        && !cmd_cfg.allowed_channels.iter().any(|c| c == channel_id)
    {
        let fb = "This command cannot be used in this channel.";
        let pairs = [("%channel%", channel_id.to_owned())];
        let msg = render_msg(&cfg, "channel-not-allowed", fb, &pairs);
        send_immediate_ephemeral(&client, interaction_id, interaction_token, &msg).await;
        return;
    }

    let member = payload.get("member");
    let roles: Vec<String> = member
        .and_then(|m| m.get("roles"))
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(Value::as_str)
                .map(str::to_owned)
                .collect()
        })
        .unwrap_or_default();
    let member_perms: u64 = member
        .and_then(|m| m.get("permissions"))
        .and_then(Value::as_str)
        .and_then(|s| s.parse::<u64>().ok())
        .unwrap_or(0);

    if !has_command_permission(cmd_cfg, action_key, &roles, member_perms) {
        let fb = "You do not have permission to use this command.";
        let msg = msg_template(&cfg, "no-permission", fb);
        send_immediate_ephemeral(&client, interaction_id, interaction_token, msg).await;
        return;
    }

    let executor_name = member
        .and_then(|m| m.get("user"))
        .or_else(|| payload.get("user"))
        .and_then(|u| u.get("username"))
        .and_then(Value::as_str)
        .unwrap_or("DiscordUser");

    let (id, tok, eph) = (interaction_id, interaction_token, cmd_cfg.ephemeral);
    let deferred = send_deferred_ack(&client, id, tok, eph).await;
    if !deferred {
        return;
    }

    let (_, store_opt) = crate::ban_runtime_and_store();
    let Some(store) = store_opt else {
        edit_db_offline(&client, &app_id, interaction_token, &cfg).await;
        return;
    };

    let exec = DiscordExecutor {
        name: executor_name,
        roles: &roles,
        perms: member_perms,
    };
    let reply_embed = match action_key.as_str() {
        "status" => execute_status(&store, &cfg, &client, cmd_data).await,
        "checkban" => execute_checkban(&store, &cfg, &client, cmd_data).await,
        "history" => execute_history(&store, &cfg, &client, cmd_data).await,
        "alts" => execute_alts(&store, &cfg, &client, cmd_data).await,
        "ban" => execute_ban(&store, &cfg, &client, cmd_data, &exec).await,
        "unban" => execute_unban(&store, &cfg, &client, cmd_data, executor_name).await,
        _ => msg_error(&cfg, "unknown-command", "Unknown command."),
    };

    edit_interaction_embed(&client, &app_id, interaction_token, reply_embed).await;
}

async fn edit_db_offline(
    client: &reqwest::Client,
    app_id: &str,
    tok: &str,
    cfg: &DiscordBotConfig,
) {
    let offline_msg = msg_template(cfg, "database-offline", "Database is offline.");
    let err_embed = error_embed(cfg, offline_msg);
    edit_interaction_embed(client, app_id, tok, err_embed).await;
}

fn player_not_found_embed(cfg: &DiscordBotConfig, target: &str) -> Value {
    let fb = "Player `%player%` was not found in the database.";
    let pairs = [("%player%", target.to_owned())];
    let msg = render_msg(cfg, "player-not-found", fb, &pairs);
    error_embed(cfg, &msg)
}

fn error_embed(cfg: &DiscordBotConfig, message: &str) -> Value {
    let title = msg_template(cfg, "error-title", "CraftersBan");
    json!({
        "title": title,
        "description": message,
        "color": 0xE74C3C
    })
}

fn msg_error(cfg: &DiscordBotConfig, key: &str, fallback: &str) -> Value {
    let msg = msg_template(cfg, key, fallback);
    error_embed(cfg, msg)
}

fn format_duration_text(cfg: &DiscordBotConfig, duration: i64) -> String {
    if duration == -1 {
        cfg.permanent_label.clone()
    } else {
        ban::format_duration(duration)
    }
}

async fn fetch_mojang_profile(client: &reqwest::Client, name: &str) -> Option<(Uuid, String)> {
    let valid_mc = !name.is_empty()
        && name.len() <= 16
        && name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_');
    if !valid_mc {
        return None;
    }
    let url = format!("https://api.mojang.com/users/profiles/minecraft/{name}");
    let resp = client.get(url).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let body: Value = resp.json().await.ok()?;
    let raw_id = body.get("id").and_then(Value::as_str)?;
    let uuid = Uuid::parse_str(raw_id).ok()?;
    let real_name = body
        .get("name")
        .and_then(Value::as_str)
        .unwrap_or(name)
        .to_owned();
    cache_player_entry(Some(uuid), &real_name, None, None);
    Some((uuid, real_name))
}

async fn resolve_player_uuid(
    store: &Store,
    cfg: &DiscordBotConfig,
    client: &reqwest::Client,
    target: &str,
) -> Option<(Uuid, String, String)> {
    if let Ok(uuid) = Uuid::parse_str(target) {
        let subject = Subject::from_bytes(*uuid.as_bytes());
        let env =
            Envelope::new(0, event::PLAYER_GET_DATA, subject).with_arg(Arg::Text(String::new()));
        let dec = gate_store::ban::handle(store, &env).await;
        let name = dec
            .effects
            .first()
            .and_then(|e| e.args.get(1))
            .and_then(Arg::as_text)
            .filter(|s| !s.is_empty())
            .unwrap_or(target)
            .to_owned();
        let ip = dec
            .effects
            .first()
            .and_then(|e| e.args.get(2))
            .and_then(Arg::as_text)
            .unwrap_or("")
            .to_owned();
        cache_player_entry(Some(uuid), &name, None, None);
        return Some((uuid, name, ip));
    }

    let env = Envelope::new(0, event::PLAYER_GET_DATA, Subject::ZERO)
        .with_arg(Arg::Text(target.to_owned()));
    let dec = gate_store::ban::handle(store, &env).await;
    if let Some(uuid) = dec
        .effects
        .first()
        .and_then(|e| e.args.first())
        .and_then(Arg::as_text)
        .and_then(|s| Uuid::parse_str(s).ok())
    {
        let eff = &dec.effects[0];
        let name = eff
            .args
            .get(1)
            .and_then(Arg::as_text)
            .filter(|s| !s.is_empty())
            .unwrap_or(target)
            .to_owned();
        let ip = eff
            .args
            .get(2)
            .and_then(Arg::as_text)
            .unwrap_or("")
            .to_owned();
        cache_player_entry(Some(uuid), &name, None, None);
        return Some((uuid, name, ip));
    }

    let cached = {
        let guard = player_cache()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        guard
            .get(&target.to_lowercase())
            .and_then(|c| c.uuid.map(|u| (u, c.name.clone())))
    };
    if let Some((uuid, name)) = cached {
        return Some((uuid, name, String::new()));
    }

    if !cfg.resolve_mojang_fallback {
        return None;
    }
    fetch_mojang_profile(client, target)
        .await
        .map(|(uuid, real_name)| (uuid, real_name, String::new()))
}

async fn execute_status(
    store: &Store,
    cfg: &DiscordBotConfig,
    client: &reqwest::Client,
    data: &Value,
) -> Value {
    let target = extract_option_str(data, "player");
    if target.is_empty() {
        return msg_error(cfg, "player-required", "Player name or UUID is required.");
    }

    let Some((uuid, real_name, _)) = resolve_player_uuid(store, cfg, client, target).await else {
        return player_not_found_embed(cfg, target);
    };

    let subject = Subject::from_bytes(*uuid.as_bytes());
    let now = now_ms();
    let ban_env = Envelope::new(0, event::PUNISH_GET_ACTIVE, subject)
        .with_arg(Arg::Int(punishment_type::BAN))
        .with_arg(Arg::Text(String::new()))
        .with_arg(Arg::Int(now));
    let ban_dec = gate_store::ban::handle(store, &ban_env).await;
    let active_snap = match first_snap(&ban_dec) {
        Some(s) => Some(s),
        None => {
            let ip_env = Envelope::new(0, event::PUNISH_GET_ACTIVE, subject)
                .with_arg(Arg::Int(punishment_type::IP_BAN))
                .with_arg(Arg::Text(String::new()))
                .with_arg(Arg::Int(now));
            let ip_dec = gate_store::ban::handle(store, &ip_env).await;
            first_snap(&ip_dec)
        }
    };

    let stats_env =
        Envelope::new(0, event::PUNISH_STATS, Subject::ZERO).with_arg(Arg::Text(uuid.to_string()));
    let stats_dec = gate_store::ban::handle(store, &stats_env).await;
    let stats_eff = stats_dec
        .effects
        .iter()
        .find(|e| e.kind == ban::effect::BAN_STATS);
    let stat_at = |idx: usize| -> i64 {
        stats_eff
            .and_then(|e| e.args.get(idx))
            .and_then(Arg::as_int)
            .unwrap_or(0)
    };
    let total_sanctions = stat_at(0);
    let perm_bans = stat_at(1);
    let temp_bans = stat_at(2);
    let ip_bans = stat_at(3);
    let warns = stat_at(4);
    let mutes = stat_at(5);
    let total_bans = perm_bans + temp_bans + ip_bans;

    match active_snap {
        Some(snap) => {
            let dur = format_duration_text(cfg, snap.duration);
            let fb = concat!(
                "**Player:** %player%\n**Status:** Banned (#%id%)\n",
                "**Reason:** %reason%\n**Duration:** %duration%\n",
                "**Total Bans:** %total_bans% | **Total Sanctions:** %total_sanctions%\n",
                "**Mutes:** %mutes% | **Warns:** %warns%"
            );
            let pairs = [
                ("%player%", real_name.clone()),
                ("%id%", snap.type_id.to_string()),
                ("%reason%", snap.reason),
                ("%duration%", dur),
                ("%total_bans%", total_bans.to_string()),
                ("%perm_bans%", perm_bans.to_string()),
                ("%temp_bans%", temp_bans.to_string()),
                ("%total_sanctions%", total_sanctions.to_string()),
                ("%mutes%", mutes.to_string()),
                ("%warns%", warns.to_string()),
            ];
            let desc = render_msg(cfg, "status-banned", fb, &pairs);
            let title_pairs = [("%player%", real_name)];
            let title = render_msg(cfg, "status-title", "Player Status", &title_pairs);
            json!({
                "title": title,
                "description": desc,
                "color": 0xE74C3C
            })
        }
        None => {
            let fb = concat!(
                "**Player:** %player%\n**Status:** Clean (Not Banned)\n",
                "**Total Bans:** %total_bans% | **Total Sanctions:** %total_sanctions%\n",
                "**Mutes:** %mutes% | **Warns:** %warns%"
            );
            let pairs = [
                ("%player%", real_name.clone()),
                ("%total_bans%", total_bans.to_string()),
                ("%perm_bans%", perm_bans.to_string()),
                ("%temp_bans%", temp_bans.to_string()),
                ("%total_sanctions%", total_sanctions.to_string()),
                ("%mutes%", mutes.to_string()),
                ("%warns%", warns.to_string()),
            ];
            let desc = render_msg(cfg, "status-clean", fb, &pairs);
            let title_pairs = [("%player%", real_name)];
            let title = render_msg(cfg, "status-title", "Player Status", &title_pairs);
            json!({
                "title": title,
                "description": desc,
                "color": 0x2ECC71
            })
        }
    }
}

async fn execute_checkban(
    store: &Store,
    cfg: &DiscordBotConfig,
    client: &reqwest::Client,
    data: &Value,
) -> Value {
    let target = extract_option_str(data, "target");
    if target.is_empty() {
        return msg_error(cfg, "target-required", "Target player or IP is required.");
    }

    let now = now_ms();
    let is_ip = ban::is_valid_ip(target);

    let (display_target, active_snap) = if is_ip {
        let env = Envelope::new(0, event::PUNISH_GET_ACTIVE, Subject::ZERO)
            .with_arg(Arg::Int(punishment_type::IP_BAN))
            .with_arg(Arg::Text(target.to_owned()))
            .with_arg(Arg::Int(now));
        let dec = gate_store::ban::handle(store, &env).await;
        (target.to_owned(), first_snap(&dec))
    } else {
        let Some((uuid, real_name, _)) = resolve_player_uuid(store, cfg, client, target).await
        else {
            return player_not_found_embed(cfg, target);
        };
        let subject = Subject::from_bytes(*uuid.as_bytes());
        let ban_env = Envelope::new(0, event::PUNISH_GET_ACTIVE, subject)
            .with_arg(Arg::Int(punishment_type::BAN))
            .with_arg(Arg::Text(String::new()))
            .with_arg(Arg::Int(now));
        let ban_dec = gate_store::ban::handle(store, &ban_env).await;
        let found = first_snap(&ban_dec);
        let resolved = if found.is_some() {
            found
        } else {
            let ip_env = Envelope::new(0, event::PUNISH_GET_ACTIVE, subject)
                .with_arg(Arg::Int(punishment_type::IP_BAN))
                .with_arg(Arg::Text(String::new()))
                .with_arg(Arg::Int(now));
            let ip_dec = gate_store::ban::handle(store, &ip_env).await;
            first_snap(&ip_dec)
        };
        (real_name, resolved)
    };

    match active_snap {
        Some(snap) => {
            let duration_txt = format_duration_text(cfg, snap.duration);
            let default_tpl = concat!(
                "**Player:** %player%\n**Status:** Banned (#%id%)\n",
                "**Reason:** %reason%\n**Staff:** %staff%\n",
                "**Duration:** %duration%\n**Server:** %server%"
            );
            let desc = render_placeholders(
                msg_template(cfg, "checkban-banned", default_tpl),
                &[
                    ("%player%", display_target.clone()),
                    ("%id%", snap.type_id.to_string()),
                    ("%reason%", snap.reason),
                    ("%staff%", snap.staff_name),
                    ("%duration%", duration_txt),
                    ("%server%", snap.server),
                ],
            );
            let title_pairs = [("%player%", display_target)];
            let title = render_msg(cfg, "checkban-title", "Ban Status", &title_pairs);
            json!({
                "title": title,
                "description": desc,
                "color": 0xE74C3C
            })
        }
        None => {
            let fb = "**%player%** is not currently banned.";
            let pairs = [("%player%", display_target.clone())];
            let desc = render_msg(cfg, "checkban-clean", fb, &pairs);
            let title_pairs = [("%player%", display_target)];
            let title = render_msg(cfg, "checkban-title", "Ban Status", &title_pairs);
            json!({
                "title": title,
                "description": desc,
                "color": 0x2ECC71
            })
        }
    }
}

async fn execute_history(
    store: &Store,
    cfg: &DiscordBotConfig,
    client: &reqwest::Client,
    data: &Value,
) -> Value {
    let target = extract_option_str(data, "player");
    let page = extract_option_int(data, "page", 1).max(1);
    if target.is_empty() {
        return msg_error(cfg, "player-required", "Player name is required.");
    }

    let Some((uuid, real_name, _)) = resolve_player_uuid(store, cfg, client, target).await else {
        return player_not_found_embed(cfg, target);
    };

    let subject = Subject::from_bytes(*uuid.as_bytes());
    let zero_page = page.saturating_sub(1);
    let env = Envelope::new(0, event::PUNISH_HISTORY, subject)
        .with_arg(Arg::Int(0))
        .with_arg(Arg::Int(zero_page))
        .with_arg(Arg::Int(5));
    let dec = gate_store::ban::handle(store, &env).await;

    let (total_pages, total_items) = dec
        .effects
        .iter()
        .find(|e| e.kind == ban::effect::BAN_PAGE)
        .map(|e| {
            (
                e.args.get(1).and_then(Arg::as_int).unwrap_or(1),
                e.args.get(2).and_then(Arg::as_int).unwrap_or(0),
            )
        })
        .unwrap_or((1, 0));

    let entries: Vec<PunishmentSnapshot> = dec
        .effects
        .iter()
        .filter_map(PunishmentSnapshot::from_effect)
        .collect();

    if entries.is_empty() {
        let fb = "No punishment records found for **%player%**.";
        let pairs = [("%player%", real_name.clone())];
        let desc = render_msg(cfg, "history-empty", fb, &pairs);
        let title_pairs = [("%player%", real_name)];
        let title = render_msg(
            cfg,
            "history-empty-title",
            "Punishment History",
            &title_pairs,
        );
        return json!({
            "title": title,
            "description": desc,
            "color": 0x3498DB
        });
    }

    let now = now_ms();
    let entry_fb = "`#%id%` **[%type%]** (%status%) — %reason% | %duration% | Staff: **%staff%**";
    let mut lines = Vec::new();
    for snap in entries {
        let kind_str = punishment_type::as_str(snap.type_code).unwrap_or("OTHER");
        let is_expired = snap.duration > 0 && snap.end_time > 0 && snap.end_time <= now;
        let status = if snap.removed_at > 0 {
            "REVOKED"
        } else if snap.active != 0 && !is_expired {
            &cfg.active_label
        } else if is_expired {
            "EXPIRED"
        } else {
            &cfg.inactive_label
        };
        let duration_txt = format_duration_text(cfg, snap.duration);
        let pairs = [
            ("%id%", snap.id.to_string()),
            ("%type_id%", snap.type_id.to_string()),
            ("%type%", kind_str.to_owned()),
            ("%status%", status.to_owned()),
            ("%reason%", snap.reason),
            ("%duration%", duration_txt),
            ("%staff%", snap.staff_name),
            ("%server%", snap.server),
        ];
        lines.push(render_msg(cfg, "history-entry", entry_fb, &pairs));
    }

    let title_pairs = [("%player%", real_name)];
    let title = render_msg(cfg, "history-title", "History: %player%", &title_pairs);
    let footer_pairs = [
        ("%page%", page.to_string()),
        ("%total_pages%", total_pages.to_string()),
        ("%total%", total_items.to_string()),
    ];
    let footer = render_msg(
        cfg,
        "history-footer",
        "Page %page%/%total_pages% | Total: %total%",
        &footer_pairs,
    );

    json!({
        "title": title,
        "description": lines.join("\n"),
        "color": 0x3498DB,
        "footer": { "text": footer }
    })
}

async fn execute_alts(
    store: &Store,
    cfg: &DiscordBotConfig,
    client: &reqwest::Client,
    data: &Value,
) -> Value {
    let target = extract_option_str(data, "player");
    if target.is_empty() {
        return msg_error(cfg, "target-required", "Player name or IP is required.");
    }

    let (display_target, ip_opt) = if ban::is_valid_ip(target) {
        (target.to_owned(), Some(target.to_owned()))
    } else if let Some((_, real_name, last_ip)) =
        resolve_player_uuid(store, cfg, client, target).await
    {
        let ip = if last_ip.is_empty() {
            None
        } else {
            Some(last_ip)
        };
        (real_name, ip)
    } else {
        return player_not_found_embed(cfg, target);
    };

    let Some(ip) = ip_opt else {
        let fb = "No alternate accounts found for **%player%**.";
        let pairs = [("%player%", display_target.clone())];
        let desc = render_msg(cfg, "alts-empty", fb, &pairs);
        let title_pairs = [("%player%", display_target)];
        let title = render_msg(cfg, "alts-title", "Alternate Accounts", &title_pairs);
        return json!({
            "title": title,
            "description": desc,
            "color": 0x95A5A6
        });
    };

    let subj = Subject::ZERO;
    let env = Envelope::new(0, event::PLAYER_ALTS, subj).with_arg(Arg::Text(ip));
    let dec = gate_store::ban::handle(store, &env).await;
    let mut accounts: Vec<String> = dec
        .effects
        .iter()
        .filter(|e| e.kind == ban::effect::PLAYER_DATA)
        .filter_map(|e| e.args.get(1).and_then(Arg::as_text).map(str::to_owned))
        .filter(|name| !name.is_empty())
        .collect();
    accounts.sort();
    accounts.dedup();

    if accounts.is_empty() {
        let fb = "No alternate accounts found for **%player%**.";
        let pairs = [("%player%", display_target.clone())];
        let desc = render_msg(cfg, "alts-empty", fb, &pairs);
        let title_pairs = [("%player%", display_target)];
        let title = render_msg(cfg, "alts-title", "Alternate Accounts", &title_pairs);
        return json!({
            "title": title,
            "description": desc,
            "color": 0x95A5A6
        });
    }

    let list_str = accounts.join(", ");
    let desc = render_placeholders(
        msg_template(
            cfg,
            "alts-found",
            "Accounts associated with **%player%** (%count%):\n`%alts%`",
        ),
        &[
            ("%player%", display_target.clone()),
            ("%count%", accounts.len().to_string()),
            ("%alts%", list_str),
        ],
    );
    let title_pairs = [("%player%", display_target)];
    let title = render_msg(cfg, "alts-title", "Alternate Accounts", &title_pairs);

    json!({
        "title": title,
        "description": desc,
        "color": 0xF39C12
    })
}

async fn execute_ban(
    store: &Store,
    cfg: &DiscordBotConfig,
    client: &reqwest::Client,
    data: &Value,
    exec: &DiscordExecutor<'_>,
) -> Value {
    let target = extract_option_str(data, "player");
    let raw_duration = extract_option_str(data, "duration");
    let raw_reason = extract_option_str(data, "reason");

    if target.is_empty() {
        return msg_error(cfg, "player-required", "Target player is required.");
    }

    let duration_ms = if raw_duration.is_empty() {
        -1
    } else {
        let parsed = parse_duration(raw_duration);
        if parsed == -2 {
            let fb = "Invalid duration `%duration%`. Example: 30m, 7d, perm.";
            let pairs = [("%duration%", raw_duration.to_owned())];
            let msg = render_msg(cfg, "invalid-duration", fb, &pairs);
            return error_embed(cfg, &msg);
        }
        parsed
    };

    if duration_ms > 0 && cfg.max_duration_ms > 0 && duration_ms > cfg.max_duration_ms {
        let max_txt = format_duration_text(cfg, cfg.max_duration_ms);
        let fb = "Duration exceeds maximum allowed limit (%max_duration%).";
        let pairs = [("%max_duration%", max_txt)];
        let msg = render_msg(cfg, "duration-too-long", fb, &pairs);
        return error_embed(cfg, &msg);
    }

    let Some((uuid, real_name, known_ip)) = resolve_player_uuid(store, cfg, client, target).await
    else {
        return player_not_found_embed(cfg, target);
    };

    if is_target_protected(cfg, &real_name, exec) {
        let fb = "You cannot punish **%player%** because they are protected.";
        let pairs = [("%player%", real_name)];
        let msg = render_msg(cfg, "protected-player", fb, &pairs);
        return error_embed(cfg, &msg);
    }

    let subject = Subject::from_bytes(*uuid.as_bytes());
    let now = now_ms();

    let check_env = Envelope::new(0, event::PUNISH_GET_ACTIVE, subject)
        .with_arg(Arg::Int(punishment_type::BAN))
        .with_arg(Arg::Text(String::new()))
        .with_arg(Arg::Int(now));
    let existing = gate_store::ban::handle(store, &check_env).await;
    if existing
        .effects
        .iter()
        .any(|e| e.kind == ban::effect::PUNISHMENT_RECORD)
    {
        let fb = "Player **%player%** is already banned.";
        let pairs = [("%player%", real_name)];
        let msg = render_msg(cfg, "already-banned", fb, &pairs);
        return error_embed(cfg, &msg);
    }

    let reason = if raw_reason.is_empty() {
        cfg.default_reason.clone()
    } else {
        raw_reason.to_owned()
    };
    let staff_name = format!("Discord:{}", exec.name);
    let server = if cfg.server_name.is_empty() {
        "Discord".to_owned()
    } else {
        cfg.server_name.clone()
    };

    let apply_env = Envelope::new(0, event::PUNISH_APPLY, subject)
        .with_arg(Arg::Int(punishment_type::BAN))
        .with_arg(Arg::Text(real_name.clone()))
        .with_arg(Arg::Text(known_ip))
        .with_arg(Arg::Text(reason.clone()))
        .with_arg(Arg::Text(Uuid::nil().to_string()))
        .with_arg(Arg::Text(staff_name.clone()))
        .with_arg(Arg::Text(server.clone()))
        .with_arg(Arg::Int(duration_ms))
        .with_arg(Arg::Int(now))
        .with_arg(Arg::Int(0));

    let applied = gate_store::ban::handle(store, &apply_env).await;
    if !applied.is_allowed() {
        return msg_error(cfg, "ban-failed", "Failed to save ban to the database.");
    }
    crate::invalidate_ban_caches();

    let Some(snap) = first_snap(&applied) else {
        return msg_error(cfg, "ban-no-payload", "Ban applied without record payload.");
    };

    push_action(&QueuedDiscordAction {
        action: "ban".to_owned(),
        id: snap.id,
        type_id: snap.type_id,
        punishment_type: "BAN".to_owned(),
        uuid: uuid.to_string(),
        name: real_name.clone(),
        ip: snap.ip.clone(),
        reason: reason.clone(),
        staff_name: staff_name.clone(),
        server: server.clone(),
        duration: duration_ms,
        start: snap.start_time,
        end: snap.end_time,
    });

    let duration_txt = format_duration_text(cfg, duration_ms);
    let default_ban_tpl = concat!(
        "**Player:** %player%\n**Reason:** %reason%\n",
        "**Duration:** %duration%\n**Staff:** %staff%\n**ID:** #%id%"
    );
    let desc = render_placeholders(
        msg_template(cfg, "ban-success", default_ban_tpl),
        &[
            ("%player%", real_name.clone()),
            ("%reason%", reason),
            ("%duration%", duration_txt),
            ("%staff%", staff_name),
            ("%id%", snap.type_id.to_string()),
            ("%server%", server),
        ],
    );
    let title_pairs = [("%player%", real_name)];
    let title = render_msg(cfg, "ban-title", "Player Banned", &title_pairs);

    json!({
        "title": title,
        "description": desc,
        "color": 0xE74C3C
    })
}

async fn execute_unban(
    store: &Store,
    cfg: &DiscordBotConfig,
    client: &reqwest::Client,
    data: &Value,
    discord_staff: &str,
) -> Value {
    let target = extract_option_str(data, "target");
    if target.is_empty() {
        return msg_error(cfg, "target-required", "Target player or IP is required.");
    }

    let now = now_ms();
    let is_ip = ban::is_valid_ip(target);
    let (display_name, subject, found) = if is_ip {
        let env = Envelope::new(0, event::PUNISH_GET_ACTIVE, Subject::ZERO)
            .with_arg(Arg::Int(punishment_type::IP_BAN))
            .with_arg(Arg::Text(target.to_owned()))
            .with_arg(Arg::Int(now));
        let dec = gate_store::ban::handle(store, &env).await;
        (target.to_owned(), Subject::ZERO, first_snap(&dec))
    } else {
        let Some((uuid, real_name, _)) = resolve_player_uuid(store, cfg, client, target).await
        else {
            return player_not_found_embed(cfg, target);
        };
        let subj = Subject::from_bytes(*uuid.as_bytes());
        let ban_env = Envelope::new(0, event::PUNISH_GET_ACTIVE, subj)
            .with_arg(Arg::Int(punishment_type::BAN))
            .with_arg(Arg::Text(String::new()))
            .with_arg(Arg::Int(now));
        let ban_dec = gate_store::ban::handle(store, &ban_env).await;
        let active_ban = first_snap(&ban_dec);
        let resolved = if active_ban.is_some() {
            active_ban
        } else {
            let ip_env = Envelope::new(0, event::PUNISH_GET_ACTIVE, subj)
                .with_arg(Arg::Int(punishment_type::IP_BAN))
                .with_arg(Arg::Text(String::new()))
                .with_arg(Arg::Int(now));
            let ip_dec = gate_store::ban::handle(store, &ip_env).await;
            first_snap(&ip_dec)
        };
        (real_name, subj, resolved)
    };

    let Some(active) = found else {
        let fb = "**%player%** is not currently banned.";
        let pairs = [("%player%", display_name)];
        let msg = render_msg(cfg, "not-banned", fb, &pairs);
        return error_embed(cfg, &msg);
    };

    let staff_name = format!("Discord:{discord_staff}");
    let deact_env = Envelope::new(0, event::PUNISH_DEACTIVATE, subject)
        .with_arg(Arg::Int(active.id))
        .with_arg(Arg::Text(Uuid::nil().to_string()))
        .with_arg(Arg::Text(staff_name.clone()))
        .with_arg(Arg::Int(now));
    let dec = gate_store::ban::handle(store, &deact_env).await;
    if !dec.is_allowed() {
        return msg_error(cfg, "unban-failed", "Failed to remove ban in the database.");
    }
    crate::invalidate_ban_caches();

    let rev_id = dec
        .effects
        .iter()
        .find(|e| e.kind == ban::effect::ACK)
        .and_then(|e| e.args.get(2))
        .and_then(Arg::as_int)
        .filter(|id| *id > 0)
        .unwrap_or(active.id);

    let kind_str = punishment_type::as_str(active.type_code)
        .unwrap_or("BAN")
        .to_owned();
    let server = if cfg.server_name.is_empty() {
        active.server.clone()
    } else {
        cfg.server_name.clone()
    };

    push_action(&QueuedDiscordAction {
        action: "unban".to_owned(),
        id: active.id,
        type_id: rev_id,
        punishment_type: kind_str,
        uuid: active.uuid.clone(),
        name: display_name.clone(),
        ip: active.ip.clone(),
        reason: active.reason.clone(),
        staff_name: staff_name.clone(),
        server: server.clone(),
        duration: active.duration,
        start: active.start_time,
        end: active.end_time,
    });

    let fb = "**Player:** %player%\n**Pardoned by:** %staff%\n**Unban ID:** #%id%";
    let pairs = [
        ("%player%", display_name.clone()),
        ("%staff%", staff_name),
        ("%id%", rev_id.to_string()),
        ("%server%", server),
    ];
    let desc = render_msg(cfg, "unban-success", fb, &pairs);
    let title_pairs = [("%player%", display_name)];
    let title = render_msg(cfg, "unban-title", "Player Unbanned", &title_pairs);

    json!({
        "title": title,
        "description": desc,
        "color": 0x2ECC71
    })
}
