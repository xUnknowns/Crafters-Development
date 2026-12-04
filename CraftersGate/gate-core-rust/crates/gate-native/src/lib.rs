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

mod telemetry;

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Mutex, OnceLock};

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jboolean, jbyteArray, jint, jstring};
use jni::JNIEnv;

use gate_protocol::ban::{self, BanState};
use gate_protocol::records;
use gate_protocol::staff::{self, StaffState};
use gate_protocol::wire::{Arg, Decision, Envelope};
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

/// Runtime and pool of the records domain.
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

    let is_ban_store = ban::is_store_kind(envelope.kind);
    match catch_unwind(AssertUnwindSafe(|| {
        handle.block_on(async {
            if is_ban_store {
                gate_store::ban::handle(&store, envelope).await
            } else {
                gate_store::handle(&store, envelope).await
            }
        })
    })) {
        Ok(decision) => decision,
        Err(_) => core_failure("panic in the records pass"),
    }
}

/// Dispatches an envelope to the pass that owns its kind.
///
/// Staff kinds mutate state, so they run against a copy that is committed only when the pass
/// returns normally. A panic therefore cannot leave a half-applied freeze behind, and the
/// poisoned-mutex recovery can never resurrect a torn state.
fn route(envelope: &Envelope) -> Decision {
    // The records and ban store domains own their sub-ranges and their own pool: answered before
    // any state mutex is locked.
    if records::is_store_kind(envelope.kind) {
        return handle_store(envelope);
    }

    if ban::is_store_kind(envelope.kind) {
        return handle_store(envelope);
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
