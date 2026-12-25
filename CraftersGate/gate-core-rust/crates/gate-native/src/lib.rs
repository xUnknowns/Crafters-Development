//! `crafters_gate` - flat JNI surface of the CraftersGate native core.
//!
//! Design rules enforced by this crate:
//!
//! * Only primitives, `byte[]` and `jstring` cross the boundary. No Java objects are held,
//!   cached or constructed beyond the return value, so the Java side can be refactored
//!   without touching Rust.
//! * Every export is wrapped in [`std::panic::catch_unwind`]. A panic in the core must
//!   never unwind across the FFI boundary (undefined behaviour, and in practice an aborted
//!   server), so it is converted into a diagnostic value instead.
//! * Export names follow the JNI mangling of `com.craftersgate.plugin.natives.NativeGate`.
//!   Renaming or moving that class requires renaming these functions in the same commit.

mod discord_bot;
mod telemetry;

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Mutex, OnceLock};
use std::time::{SystemTime, UNIX_EPOCH};

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jboolean, jbyteArray, jint, jstring};
use jni::JNIEnv;

use gate_protocol::ban::{self, punishment_type, BanQueryCache, BanState, PunishmentSnapshot};
use gate_protocol::login::{self, LoginState};
use gate_protocol::records;
use gate_protocol::staff::{self, StaffState};
use gate_protocol::wire::{Arg, Decision, Effect, Envelope};
use gate_protocol::{core_failure, engine, evaluate, malformed, ping_message, PROTOCOL_VERSION};
use gate_store::{Store, StoreConfig, StoreError};
use telemetry::GateTelemetrySettings;

/// Returned instead of a real value when the core recovered from a panic.
const PANIC_FALLBACK: &str = "CraftersGate native core recovered from a panic (see server log)";

/// Runs `body`, converting a panic into [`PANIC_FALLBACK`].
fn guarded<F>(body: F) -> String
where
    F: FnOnce() -> String,
{
    match catch_unwind(AssertUnwindSafe(body)) {
        Ok(value) => value,
        Err(_) => PANIC_FALLBACK.to_owned(),
    }
}

/// Converts a Rust string into a JVM string, or null if the JVM refuses the allocation.
fn to_jstring(env: &mut JNIEnv<'_>, value: String) -> jstring {
    match env.new_string(value) {
        Ok(java_string) => java_string.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Converts an encoded decision into a `byte[]`, or null if the JVM refuses the allocation.
fn to_jbytearray(env: &mut JNIEnv<'_>, bytes: &[u8]) -> jbyteArray {
    match env.byte_array_from_slice(bytes) {
        Ok(array) => array.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Reads a `jstring` argument. A null or unreadable argument becomes `None`.
fn read_string(env: &mut JNIEnv<'_>, value: &JString<'_>) -> Option<String> {
    if value.is_null() {
        return None;
    }
    env.get_string(value)
        .ok()
        .map(|java_str| java_str.to_string_lossy().into_owned())
}

/// One-line report of a merge, for the satellite log.
fn merge_summary(path: &str, defaults: &str) -> String {
    match gate_yaml::merge_file(std::path::Path::new(path), defaults) {
        Ok(outcome) if !outcome.changed() => format!("{path}: already current, nothing to add"),
        Ok(outcome) => {
            let backup = gate_yaml::backup_path(std::path::Path::new(path));
            format!(
                "{path}: added {} key(s) [{}], previous file kept at {}",
                outcome.added.len(),
                outcome.added.join(", "),
                backup.display()
            )
        }
        Err(error) => format!("{path}: merge failed: {error}"),
    }
}

/// State owned by the CraftersStaff domain.
///
/// One instance per loaded library, which is one per JVM, which is exactly one per server. The
/// mutex is only taken for Staff kinds: the base engine stays lock free.
fn staff_state() -> &'static Mutex<StaffState> {
    static STATE: OnceLock<Mutex<StaffState>> = OnceLock::new();
    STATE.get_or_init(|| Mutex::new(StaffState::default()))
}

/// State owned by the CraftersBan domain (lockdown, mutechat, shadowban).
fn ban_state() -> &'static Mutex<BanState> {
    static STATE: OnceLock<Mutex<BanState>> = OnceLock::new();
    STATE.get_or_init(|| Mutex::new(BanState::default()))
}

/// State owned by the CraftersLogin domain (brute-force tracking).
fn login_state() -> &'static Mutex<LoginState> {
    static STATE: OnceLock<Mutex<LoginState>> = OnceLock::new();
    STATE.get_or_init(|| Mutex::new(LoginState::default()))
}

/// Runtime and pool of the records domain (CraftersStaff).
///
/// The runtime is built once, on first use, and never dropped: a JVM thread can be inside
/// `block_on` while the plugin disables, and tearing the reactor down mid-query would abort the
/// server. The `Store` is optional because the pool only exists after the satellite forwards the
/// credentials from `config.yml`.
struct StoreSlot {
    runtime: tokio::runtime::Runtime,
    store: Option<Store>,
}

fn store_slot() -> &'static Mutex<StoreSlot> {
    static SLOT: OnceLock<Mutex<StoreSlot>> = OnceLock::new();
    SLOT.get_or_init(|| {
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .thread_name("craftersgate-store")
            .enable_all()
            .build()
            .expect("the store runtime must start");
        Mutex::new(StoreSlot {
            runtime,
            store: None,
        })
    })
}

/// Dedicated runtime and SQL pool for the CraftersBan domain so it never collides with
/// CraftersStaff's database credentials.
fn ban_store_slot() -> &'static Mutex<StoreSlot> {
    static BAN_SLOT: OnceLock<Mutex<StoreSlot>> = OnceLock::new();
    BAN_SLOT.get_or_init(|| {
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .thread_name("craftersgate-ban-store")
            .enable_all()
            .build()
            .expect("the ban store runtime must start");
        Mutex::new(StoreSlot {
            runtime,
            store: None,
        })
    })
}

/// Dedicated runtime and SQL pool for the CraftersLogin domain so it stays isolated from
/// CraftersStaff and CraftersBan credentials.
fn login_store_slot() -> &'static Mutex<StoreSlot> {
    static LOGIN_SLOT: OnceLock<Mutex<StoreSlot>> = OnceLock::new();
    LOGIN_SLOT.get_or_init(|| {
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .thread_name("craftersgate-login-store")
            .enable_all()
            .build()
            .expect("the login store runtime must start");
        Mutex::new(StoreSlot {
            runtime,
            store: None,
        })
    })
}

pub(crate) fn ban_runtime_and_store() -> (tokio::runtime::Handle, Option<Store>) {
    let slot = ban_store_slot()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    (slot.runtime.handle().clone(), slot.store.clone())
}

pub(crate) fn invalidate_ban_caches() {
    let mut guard = ban_state()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    guard.cache.invalidate_all_active();
}

fn wall_clock_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| i64::try_from(d.as_millis()).unwrap_or(i64::MAX))
        .unwrap_or(0)
}

/// Connects or reconnects the pool. The satellite sends this on enable and after every reload.
fn configure_store(envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let config = match StoreConfig::from_args(&envelope.args) {
        Ok(config) => config,
        Err(error) => {
            return Decision::deny(seq, error.code())
                .with_effect(records::failure(error.code(), error.to_string()));
        }
    };

    let mut slot = store_slot()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let outcome = slot.runtime.block_on(async {
        let store = Store::connect(&config).await?;
        store.migrate().await?;
        Ok::<Store, StoreError>(store)
    });

    match outcome {
        Ok(store) => {
            let backend = store.backend();
            slot.store = Some(store);
            Decision::allow(seq).with_effect(records::health(
                true,
                backend.code(),
                &config.describe(),
            ))
        }
        Err(error) => {
            slot.store = None;
            Decision::deny(seq, error.code())
                .with_effect(records::failure(error.code(), error.to_string()))
        }
    }
}

/// Opens or reconnects CraftersBan's dedicated database pool.
fn configure_ban_store(envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let config = match StoreConfig::from_args(&envelope.args) {
        Ok(config) => config,
        Err(error) => {
            return Decision::deny(seq, error.code())
                .with_effect(ban::failure(error.code(), &error.to_string()));
        }
    };

    let mut slot = ban_store_slot()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let outcome = slot.runtime.block_on(async {
        let store = Store::connect(&config).await?;
        store.migrate().await?;
        Ok::<Store, StoreError>(store)
    });

    match outcome {
        Ok(store) => {
            let backend = store.backend();
            slot.store = Some(store);
            let mut state = ban_state()
                .lock()
                .unwrap_or_else(|poisoned| poisoned.into_inner());
            state.cache.clear();
            Decision::allow(seq)
                .with_effect(ban::ack("ban.store-ready", backend.code(), 0))
                .with_effect(ban::notice("ban.store-ready", &config.describe()))
        }
        Err(error) => {
            slot.store = None;
            Decision::deny(seq, error.code())
                .with_effect(ban::failure(error.code(), &error.to_string()))
        }
    }
}

/// Opens or reconnects CraftersLogin's dedicated database pool.
fn configure_login_store(envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let config = match StoreConfig::from_args(&envelope.args) {
        Ok(config) => config,
        Err(error) => {
            return Decision::deny(seq, error.code())
                .with_effect(login::failure(error.code(), &error.to_string()));
        }
    };

    let mut slot = login_store_slot()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let outcome = slot.runtime.block_on(async {
        let store = Store::connect(&config).await?;
        store.migrate().await?;
        gate_store::login::ensure_upgrade_columns(&store).await;
        Ok::<Store, StoreError>(store)
    });

    match outcome {
        Ok(store) => {
            let backend = store.backend();
            slot.store = Some(store);
            Decision::allow(seq)
                .with_effect(login::ack(backend.code(), &config.describe()))
                .with_effect(login::notice("login.store-ready", &config.describe()))
        }
        Err(error) => {
            slot.store = None;
            Decision::deny(seq, error.code())
                .with_effect(login::failure(error.code(), &error.to_string()))
        }
    }
}

/// Evaluates one CraftersLogin database envelope against CraftersLogin's dedicated SQL pool.
fn handle_login_store(envelope: &Envelope) -> Decision {
    if envelope.kind == login::event::STORE_CONFIG {
        return configure_login_store(envelope);
    }

    let (handle, store) = {
        let slot = login_store_slot()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        (slot.runtime.handle().clone(), slot.store.clone())
    };

    let Some(store) = store else {
        return Decision::deny(envelope.seq, "login.store-offline").with_effect(login::failure(
            "login.store-offline",
            "the CraftersLogin database has not been configured yet",
        ));
    };

    match catch_unwind(AssertUnwindSafe(|| {
        handle.block_on(async { gate_store::login::handle(&store, envelope).await })
    })) {
        Ok(decision) => decision,
        Err(_) => core_failure("panic in the login store pass"),
    }
}

fn ban_active_cache_key(envelope: &Envelope) -> String {
    let type_code = ban::arg_int(&envelope.args, 0);
    let ip = ban::arg_text(&envelope.args, 1);
    if !ip.is_empty()
        && matches!(
            type_code,
            punishment_type::IP_BAN | punishment_type::IP_MUTE
        )
    {
        BanQueryCache::active_key(&format!("ip:{ip}"), type_code)
    } else {
        BanQueryCache::active_key(&envelope.subject.to_string(), type_code)
    }
}

/// Evaluates one CraftersBan database envelope using CraftersBan's pool and in-memory negative cache.
fn handle_ban_store(envelope: &Envelope) -> Decision {
    if envelope.kind == ban::event::STORE_CONFIG {
        return configure_ban_store(envelope);
    }

    let (handle, store) = {
        let slot = ban_store_slot()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        (slot.runtime.handle().clone(), slot.store.clone())
    };

    let Some(store) = store else {
        return Decision::deny(envelope.seq, "ban.store-offline").with_effect(ban::failure(
            "ban.store-offline",
            "the CraftersBan database has not been configured yet",
        ));
    };

    let mut active_cache_key: Option<(String, i64)> = None;
    let mut known_ips_key: Option<(String, i64)> = None;

    if envelope.kind == ban::event::PUNISH_GET_ACTIVE {
        let key = ban_active_cache_key(envelope);
        let raw_now = ban::arg_int(&envelope.args, 2);
        let now_ms = if raw_now > 0 {
            raw_now
        } else {
            wall_clock_ms()
        };
        let mut guard = ban_state()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if let Some(hit) = guard.cache.get_active(&key, now_ms) {
            return match hit {
                Some(snap) => Decision::allow(envelope.seq).with_effect(snap.to_effect()),
                None => Decision::allow(envelope.seq),
            };
        }
        active_cache_key = Some((key, now_ms));
    } else if envelope.kind == ban::event::PLAYER_KNOWN_IPS {
        let uuid_key = envelope.subject.to_string();
        let now_ms = wall_clock_ms();
        let mut guard = ban_state()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if let Some(cached) = guard.cache.get_known_ips(&uuid_key, now_ms) {
            let mut decision = Decision::allow(envelope.seq);
            for effect in cached {
                decision = decision.with_effect(effect);
            }
            return decision;
        }
        known_ips_key = Some((uuid_key, now_ms));
    }

    let decision = match catch_unwind(AssertUnwindSafe(|| {
        handle.block_on(async { gate_store::ban::handle(&store, envelope).await })
    })) {
        Ok(decision) => decision,
        Err(_) => return core_failure("panic in the ban store pass"),
    };

    if decision.is_allowed() {
        let mut guard = ban_state()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        if let Some((key, now_ms)) = active_cache_key {
            let snap = decision
                .effects
                .iter()
                .find_map(PunishmentSnapshot::from_effect);
            guard.cache.put_active(key, now_ms, snap);
        } else if let Some((uuid_key, now_ms)) = known_ips_key {
            let effects = decision.effects.clone();
            guard.cache.put_known_ips(uuid_key, now_ms, effects);
        } else {
            let cache = &mut guard.cache;
            match envelope.kind {
                ban::event::PUNISH_APPLY => {
                    for effect in &decision.effects {
                        if let Some(snap) = PunishmentSnapshot::from_effect(effect) {
                            cache.invalidate_active_target(&snap.uuid, snap.type_code);
                            if !snap.ip.is_empty() {
                                let ip_key = format!("ip:{}", snap.ip);
                                cache.invalidate_active_target(&ip_key, snap.type_code);
                            }
                        }
                    }
                }
                ban::event::PUNISH_DEACTIVATE
                | ban::event::PUNISH_DEACTIVATE_ACTIVE
                | ban::event::PUNISH_DEACTIVATE_BY_STAFF
                | ban::event::PUNISH_DELETE_HISTORY
                | ban::event::PUNISH_EXPIRE_SCAN => {
                    cache.invalidate_all_active();
                }
                ban::event::PLAYER_IP_UPSERT => {
                    let subject_uuid = envelope.subject.to_string();
                    cache.invalidate_known_ips(&subject_uuid);
                }
                ban::event::DB_RESET => {
                    cache.clear();
                }
                _ => {}
            }
        }
    }

    decision
}

/// Runs one records envelope against the pool.
///
/// The slot lock is released before blocking, so a slow query cannot stall an unrelated event.
/// A missing pool answers `records.store-offline`; it never silently drops the write.
fn handle_store(envelope: &Envelope) -> Decision {
    if envelope.kind == records::event::STORE_CONFIG {
        return configure_store(envelope);
    }

    let (handle, store) = {
        let slot = store_slot()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        (slot.runtime.handle().clone(), slot.store.clone())
    };

    let Some(store) = store else {
        return Decision::deny(envelope.seq, "records.store-offline").with_effect(
            records::failure(
                "records.store-offline",
                "the database has not been configured yet",
            ),
        );
    };

    match catch_unwind(AssertUnwindSafe(|| {
        handle.block_on(async { gate_store::handle(&store, envelope).await })
    })) {
        Ok(decision) => decision,
        Err(_) => core_failure("panic in the records pass"),
    }
}

fn form_failure(seq: u64, code: &str, detail: &str) -> Decision {
    Decision::deny(seq, code).with_effect(ban::failure(code, detail))
}

fn csv_contains_case_insensitive(csv: &str, needle: &str) -> bool {
    csv.split(',')
        .map(str::trim)
        .filter(|item| !item.is_empty())
        .any(|item| item.eq_ignore_ascii_case(needle))
}

fn evaluate_external_form(envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    if envelope.flags & ban::flags::FORM_API_ENABLED == 0 {
        let detail = "Sanction API is disabled in modules.yml";
        return form_failure(seq, "ban.form.disabled", detail);
    }

    let raw_envelope = ban::arg_text(&envelope.args, 0);
    let raw_now = ban::arg_int(&envelope.args, 1);
    let now_ms = if raw_now > 0 {
        raw_now
    } else {
        wall_clock_ms()
    };
    let allowed_csv = ban::arg_text(&envelope.args, 2);
    let max_hours = ban::arg_int(&envelope.args, 3);
    let authorized_csv = ban::arg_text(&envelope.args, 4);

    let outer: serde_json::Value = match serde_json::from_str(raw_envelope) {
        Ok(val) => val,
        Err(err) => {
            return form_failure(
                seq,
                "ban.form.invalid-json",
                &format!("Invalid JSON format: {err}"),
            );
        }
    };

    let Some(raw_payload) = outer.get("payload").and_then(serde_json::Value::as_str) else {
        return form_failure(
            seq,
            "ban.form.invalid-envelope",
            "Invalid envelope: must contain 'payload' (string) and 'signature' (string).",
        );
    };
    if outer
        .get("signature")
        .and_then(serde_json::Value::as_str)
        .is_none()
    {
        return form_failure(
            seq,
            "ban.form.invalid-envelope",
            "Invalid envelope: must contain 'payload' (string) and 'signature' (string).",
        );
    }

    let data: serde_json::Value = match serde_json::from_str(raw_payload) {
        Ok(val) => val,
        Err(err) => {
            return form_failure(
                seq,
                "ban.form.invalid-json",
                &format!("Invalid JSON format: {err}"),
            );
        }
    };

    let Some(sender) = data.get("sender").and_then(serde_json::Value::as_str) else {
        return form_failure(
            seq,
            "ban.form.missing-sender",
            "Payload missing 'sender' field.",
        );
    };

    let auth_trimmed = authorized_csv.trim();
    if envelope.flags & ban::flags::FORM_SIGNATURE_REQUIRED != 0 {
        if !auth_trimmed.is_empty() && !csv_contains_case_insensitive(auth_trimmed, sender) {
            return form_failure(
                seq,
                "ban.form.unauthorized-sender",
                &format!("Rejected: Sender '{sender}' is not authorized in modules.yml."),
            );
        }
        if envelope.flags & ban::flags::FORM_SIGNATURE_VERIFIED == 0 {
            return form_failure(
                seq,
                "ban.form.signature-failed",
                "Rejected: RSA Signature Verification Failed.",
            );
        }
    }

    let Some(timestamp) = data.get("timestamp").and_then(serde_json::Value::as_i64) else {
        return form_failure(
            seq,
            "ban.form.missing-timestamp",
            "Rejected: Payload missing 'timestamp' (epoch millis) for replay protection.",
        );
    };

    if now_ms.abs_diff(timestamp) > 60_000 {
        return form_failure(
            seq,
            "ban.form.replay",
            "Rejected: Form timestamp is expired or too far in the future (Replay Protection).",
        );
    }

    let Some(username) = data.get("username").and_then(serde_json::Value::as_str) else {
        return form_failure(
            seq,
            "ban.form.missing-username",
            "Missing 'username' in payload.",
        );
    };
    let Some(action_raw) = data.get("action").and_then(serde_json::Value::as_str) else {
        return form_failure(
            seq,
            "ban.form.missing-action",
            "Missing 'action' (e.g. 'ban', 'mute', 'kick') in payload.",
        );
    };

    let action_lower = action_raw.to_ascii_lowercase();
    let type_code = if action_lower.contains("ban") {
        punishment_type::BAN
    } else if action_lower.contains("mute") {
        punishment_type::MUTE
    } else if action_lower.contains("kick") {
        punishment_type::KICK
    } else if action_lower.contains("warn") {
        punishment_type::WARN
    } else {
        return form_failure(
            seq,
            "ban.form.unknown-action",
            &format!("Unknown action type: {action_raw}"),
        );
    };

    let type_name = punishment_type::as_str(type_code).unwrap_or("WARN");
    let allowed_trimmed = allowed_csv.trim();
    if !allowed_trimmed.is_empty() && !csv_contains_case_insensitive(allowed_trimmed, type_name) {
        return form_failure(
            seq,
            "ban.form.action-not-allowed",
            &format!("Rejected: Sender '{sender}' is not allowed to issue {type_name}s."),
        );
    }

    let mut duration: i64 = -1;
    if matches!(type_code, punishment_type::BAN | punishment_type::MUTE) {
        if let Some(dur_str) = data.get("duration").and_then(serde_json::Value::as_str) {
            let parsed = ban::parse_duration(dur_str);
            if parsed != -2 {
                duration = parsed;
            }
        }
        if max_hours > 0 {
            let max_millis = max_hours.saturating_mul(3_600_000);
            if duration == -1 || duration > max_millis {
                return form_failure(
                    seq,
                    "ban.form.max-duration",
                    &format!(
                        "Rejected: Exceeds max duration of {max_hours} hours for sender '{sender}'."
                    ),
                );
            }
        }
    }

    let reason = data
        .get("reason")
        .and_then(serde_json::Value::as_str)
        .unwrap_or("No reason provided (External Form)");

    Decision::allow(seq).with_effect(
        Effect::new(ban::effect::EXTERNAL_FORM_PARSED)
            .with_arg(Arg::Text(sender.to_owned()))
            .with_arg(Arg::Text(username.to_owned()))
            .with_arg(Arg::Int(type_code))
            .with_arg(Arg::Int(duration))
            .with_arg(Arg::Text(reason.to_owned()))
            .with_arg(Arg::Int(timestamp)),
    )
}

/// Dispatches an envelope to the pass that owns its kind.
///
/// Staff kinds mutate state, so they run against a copy that is committed only when the pass
/// returns normally. A panic therefore cannot leave a half-applied freeze behind, and the
/// poisoned-mutex recovery can never resurrect a torn state.
fn route(envelope: &Envelope) -> Decision {
    // The records and ban store domains own their sub-ranges and their own pools: answered before
    // any state mutex is locked.
    if records::is_store_kind(envelope.kind) {
        return handle_store(envelope);
    }

    if ban::is_store_kind(envelope.kind) {
        return handle_ban_store(envelope);
    }

    if login::is_store_kind(envelope.kind) {
        return handle_login_store(envelope);
    }

    if envelope.kind == login::event::CONFIG {
        let version = envelope
            .args
            .first()
            .and_then(Arg::as_text)
            .unwrap_or("3.1");
        let telemetry_enabled = !matches!(envelope.args.get(1), Some(Arg::Int(0)));
        telemetry::report_satellite("CraftersLogin", true, telemetry_enabled, version);
        return Decision::allow(envelope.seq);
    }

    if login::is_state_kind(envelope.kind) {
        let mut guard = login_state()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        let mut working = guard.clone();

        return match catch_unwind(AssertUnwindSafe(|| login::handle(&mut working, envelope))) {
            Ok(decision) => {
                *guard = working;
                decision
            }
            Err(_) => core_failure("panic in the login pass"),
        };
    }

    if envelope.kind == ban::event::EVALUATE_EXTERNAL_FORM {
        return evaluate_external_form(envelope);
    }

    if envelope.kind == ban::event::CONFIG {
        let version = envelope
            .args
            .first()
            .and_then(Arg::as_text)
            .unwrap_or("3.0");
        let telemetry_enabled = !matches!(envelope.args.get(1), Some(Arg::Int(0)));
        telemetry::report_satellite("CraftersBan", true, telemetry_enabled, version);
        return Decision::allow(envelope.seq);
    }

    if envelope.kind == ban::event::DISCORD_BOT_CONFIG {
        return discord_bot::configure_from_envelope(envelope);
    }

    if envelope.kind == ban::event::DISCORD_BOT_POLL {
        return discord_bot::poll_actions(envelope.seq);
    }

    if envelope.kind == ban::event::DISCORD_BOT_SHUTDOWN {
        return discord_bot::shutdown(envelope.seq);
    }

    if envelope.kind == ban::event::DISCORD_BOT_STATS {
        return discord_bot::update_stats(envelope);
    }

    if envelope.kind == ban::event::DISCORD_BOT_PLAYER_SEEN {
        return discord_bot::record_player_seen(envelope);
    }

    if ban::is_state_kind(envelope.kind) {
        let mut guard = ban_state()
            .lock()
            .unwrap_or_else(|poisoned| poisoned.into_inner());
        let mut working = guard.clone();

        return match catch_unwind(AssertUnwindSafe(|| ban::handle(&mut working, envelope))) {
            Ok(decision) => {
                *guard = working;
                decision
            }
            Err(_) => core_failure("panic in the ban pass"),
        };
    }

    if envelope.kind == engine::event::TELEMETRY_STATUS {
        let plugin = envelope.args.first().and_then(Arg::as_text).unwrap_or("");
        let version = envelope.args.get(1).and_then(Arg::as_text).unwrap_or("");
        let installed = envelope.args.get(2).and_then(Arg::as_int).unwrap_or(0) != 0;
        let enabled = envelope.args.get(3).and_then(Arg::as_int).unwrap_or(0) != 0;
        telemetry::report_satellite(plugin, installed, enabled, version);
        return Decision::allow(envelope.seq);
    }

    if !staff::is_staff_kind(envelope.kind) {
        return evaluate(envelope);
    }

    if envelope.kind == staff::event::CONFIG {
        let telemetry_enabled = !matches!(envelope.args.get(3), Some(Arg::Int(0)));
        let version = envelope.args.get(4).and_then(Arg::as_text).unwrap_or("3.3");
        telemetry::report_satellite("CraftersStaff", true, telemetry_enabled, version);
    }

    let mut guard = staff_state()
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner());
    let mut working = guard.clone();

    match catch_unwind(AssertUnwindSafe(|| staff::handle(&mut working, envelope))) {
        Ok(decision) => {
            *guard = working;
            decision
        }
        Err(_) => core_failure("panic in the staff pass"),
    }
}

/// Turns raw request bytes into encoded decision bytes, never panicking.
///
/// Every failure path resolves to a cancel: a bridge that cannot be read or written must never
/// let an action through.
fn process_bytes(input: &[u8]) -> Vec<u8> {
    let decision = catch_unwind(AssertUnwindSafe(|| match Envelope::decode(input) {
        Ok(envelope) => route(&envelope),
        Err(error) => malformed(&error.to_string()),
    }))
    .unwrap_or_else(|_| core_failure("panic in the evaluation pass"));

    match decision.encode() {
        Ok(bytes) => bytes,
        Err(_) => encode_fallback(),
    }
}

/// Last-resort payload. An empty vector is still a cancel: the Java side rejects it and
/// substitutes its own failure decision, so nothing can slip through.
fn encode_fallback() -> Vec<u8> {
    Decision::cancel(0, "gate.error.core_failure")
        .encode()
        .unwrap_or_default()
}

/// `NativeGate.ping()` - round-trips a greeting through the core.
///
/// # Safety
/// Called by the JVM only. `env` is provided by the runtime and must not be null.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_ping(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
) -> jstring {
    let message = guarded(ping_message);
    to_jstring(&mut env, message)
}

/// `NativeGate.protocolVersion()` - handshake value compiled into this binary.
///
/// # Safety
/// Called by the JVM only.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_protocolVersion(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
) -> jint {
    PROTOCOL_VERSION as jint
}

/// `NativeGate.configureTelemetry(...)` - pushes CraftersGate consolidated telemetry settings.
///
/// # Safety
/// Called by the JVM only. String arguments are Java strings.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_configureTelemetry(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    enabled: jboolean,
    interval_minutes: jint,
    installation_id: JString<'_>,
    gate_version: JString<'_>,
    type_name: JString<'_>,
    share_server_name: jboolean,
    display_name: JString<'_>,
    region_enabled: jboolean,
    region_code: JString<'_>,
    share_server_address: jboolean,
    server_address: JString<'_>,
) {
    let installation_id = read_string(&mut env, &installation_id).unwrap_or_default();
    let gate_version = read_string(&mut env, &gate_version).unwrap_or_default();
    let type_name = read_string(&mut env, &type_name).unwrap_or_default();
    let display_name = read_string(&mut env, &display_name);
    let region_code = read_string(&mut env, &region_code);
    let server_address = read_string(&mut env, &server_address);

    let _ = catch_unwind(AssertUnwindSafe(|| {
        let interval = u64::try_from(interval_minutes).unwrap_or(5);
        telemetry::configure_gate(GateTelemetrySettings {
            enabled: enabled != 0,
            interval_minutes: interval,
            installation_id,
            gate_version,
            installation_type: type_name,
            share_server_name: share_server_name != 0,
            display_name,
            region_enabled: region_enabled != 0,
            region_code,
            share_server_address: share_server_address != 0,
            server_address,
        });
    }));
}

/// `NativeGate.updateTelemetrySample(int onlinePlayers)` - updates online player count.
///
/// # Safety
/// Called by the JVM only.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_updateTelemetrySample(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
    online_players: jint,
) {
    telemetry::update_online_players(online_players);
}

/// `NativeGate.reportPluginTelemetry(...)` - records internal satellite plugin status.
///
/// # Safety
/// Called by the JVM only. `plugin` and `version` are Java strings.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_reportPluginTelemetry(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    plugin: JString<'_>,
    installed: jboolean,
    enabled: jboolean,
    version: JString<'_>,
) {
    let Some(name) = read_string(&mut env, &plugin) else {
        return;
    };
    let version = read_string(&mut env, &version).unwrap_or_default();
    let _ = catch_unwind(AssertUnwindSafe(|| {
        telemetry::report_satellite(&name, installed != 0, enabled != 0, &version);
    }));
}

/// `NativeGate.pollTelemetryNotice()` - pops the next console/admin notice JSON or returns null.
///
/// # Safety
/// Called by the JVM only.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_pollTelemetryNotice(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
) -> jstring {
    let notice = catch_unwind(AssertUnwindSafe(telemetry::poll_notice_json))
        .ok()
        .flatten();
    match notice {
        Some(json) => to_jstring(&mut env, json),
        None => std::ptr::null_mut(),
    }
}

/// `NativeGate.getTelemetryStatus()` - returns current consolidated telemetry state as JSON.
///
/// # Safety
/// Called by the JVM only.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_getTelemetryStatus(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
) -> jstring {
    let status = guarded(telemetry::status_json);
    to_jstring(&mut env, status)
}

/// `NativeGate.validateTelemetry()` - sends an immediate validation pulse and returns status JSON.
///
/// # Safety
/// Called by the JVM only, off the server main thread.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_validateTelemetry(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
) -> jstring {
    let status = guarded(telemetry::validate_now_json);
    to_jstring(&mut env, status)
}

/// `NativeGate.shutdownTelemetry()` - sends a fast offline signal when the server shuts down.
///
/// # Safety
/// Called by the JVM only.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_shutdownTelemetry(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
) {
    let _ = catch_unwind(AssertUnwindSafe(telemetry::shutdown_telemetry));
}

/// `NativeGate.process(byte[])` - evaluates one encoded envelope, returns the encoded decision.
///
/// The signature is deliberately a single `byte[]` in and a single `byte[]` out: no Java object
/// is constructed here, so the wire format can evolve without touching this function.
///
/// # Safety
/// Called by the JVM only. `event` must be a `byte[]` allocated by the calling thread.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_process(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    event: JByteArray<'_>,
) -> jbyteArray {
    let input = match env.convert_byte_array(&event) {
        Ok(bytes) => bytes,
        // Null makes the Java side substitute its own cancel decision.
        Err(_) => return std::ptr::null_mut(),
    };

    let decision = process_bytes(&input);
    to_jbytearray(&mut env, &decision)
}

/// `NativeGate.mergeYaml(String path, String defaults)` - non-destructive YAML update.
///
/// <p>Used by the satellites on every start: the packaged defaults carry the keys the release
/// expects, the file on disk carries the operator's values and comments. The merge inserts what
/// is missing, writes a `.bak` first and never rewrites a key the operator already set.</p>
///
/// <p>Returns a human readable summary instead of throwing: a satellite must be able to log the
/// outcome and keep starting.</p>
///
/// # Safety
/// Called by the JVM only. Both arguments are Java strings.
#[no_mangle]
pub extern "system" fn Java_com_craftersgate_plugin_natives_NativeGate_mergeYaml(
    mut env: JNIEnv<'_>,
    _class: JClass<'_>,
    path: JString<'_>,
    defaults: JString<'_>,
) -> jstring {
    let (Some(path), Some(defaults)) = (
        read_string(&mut env, &path),
        read_string(&mut env, &defaults),
    ) else {
        return to_jstring(&mut env, "merge skipped: null argument".to_owned());
    };

    let summary = catch_unwind(AssertUnwindSafe(|| merge_summary(&path, &defaults)))
        .unwrap_or_else(|_| format!("{path}: merge failed: native panic"));
    to_jstring(&mut env, summary)
}

#[cfg(test)]
mod tests {
    use super::*;
    use gate_protocol::wire::Subject;

    #[test]
    fn external_form_policy_validates_replay_limits_and_duration() {
        let inner = r#"{"sender":"GrimAC","timestamp":100000,"username":"Cheater","action":"ban","duration":"2h","reason":"Reach"}"#;
        let outer = serde_json::json!({
            "payload": inner,
            "signature": "ZmFrZQ=="
        })
        .to_string();

        let form_flags = ban::flags::FORM_API_ENABLED
            | ban::flags::FORM_SIGNATURE_REQUIRED
            | ban::flags::FORM_SIGNATURE_VERIFIED;
        let valid = Envelope::new(1, ban::event::EVALUATE_EXTERNAL_FORM, Subject::ZERO)
            .with_flags(form_flags)
            .with_arg(Arg::Text(outer.clone()))
            .with_arg(Arg::Int(105_000))
            .with_arg(Arg::Text("ban,mute".to_owned()))
            .with_arg(Arg::Int(24))
            .with_arg(Arg::Text("GrimAC,Vulcan".to_owned()));

        let res = route(&valid);
        assert!(res.is_allowed());
        assert_eq!(res.effects[0].kind, ban::effect::EXTERNAL_FORM_PARSED);
        assert_eq!(res.effects[0].args[0].as_text(), Some("GrimAC"));
        assert_eq!(res.effects[0].args[1].as_text(), Some("Cheater"));
        assert_eq!(res.effects[0].args[2].as_int(), Some(punishment_type::BAN));
        assert_eq!(res.effects[0].args[3].as_int(), Some(7_200_000));

        // Expired timestamp fails anti-replay check
        let expired = Envelope::new(2, ban::event::EVALUATE_EXTERNAL_FORM, Subject::ZERO)
            .with_flags(ban::flags::FORM_API_ENABLED)
            .with_arg(Arg::Text(outer))
            .with_arg(Arg::Int(500_000))
            .with_arg(Arg::Text(String::new()))
            .with_arg(Arg::Int(0))
            .with_arg(Arg::Text(String::new()));
        let denied = route(&expired);
        assert!(!denied.is_allowed());
        assert_eq!(denied.reason.as_deref(), Some("ban.form.replay"));
    }
}
