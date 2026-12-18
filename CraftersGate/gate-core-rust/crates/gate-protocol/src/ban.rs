//! CraftersBan domain: pure policy, lockdown/mutechat/shadowban state, and wire shapes.
//!
//! Range `0x0200..0x021F` is evaluated in memory against [`BanState`].
//! Range `0x0220..0x023F` is routed to `gate-store` for SQL persistence.

use std::collections::{HashMap, HashSet};
use std::net::Ipv4Addr;

use crate::wire::{Arg, Decision, Effect, Envelope, Subject};

/// Pre-resolved permissions and form checks packed into [`Envelope::flags`], starting at bit 16.
pub mod flags {
    pub const BYPASS_PROTECT: u32 = 1 << 16;
    pub const BYPASS_LIST_PROTECT: u32 = 1 << 17;
    pub const TARGET_PROTECTED: u32 = 1 << 18;
    pub const TARGET_LIST_PROTECTED: u32 = 1 << 19;
    pub const LOCKDOWN_BYPASS: u32 = 1 << 20;
    pub const MUTECHAT_BYPASS: u32 = 1 << 21;
    pub const SHADOWBAN_IMMUNE: u32 = 1 << 22;
    pub const FORM_API_ENABLED: u32 = 1 << 23;
    pub const FORM_SIGNATURE_REQUIRED: u32 = 1 << 24;
    pub const FORM_SIGNATURE_VERIFIED: u32 = 1 << 25;
}

/// Validation kinds used by [`event::VALIDATE_INPUT`].
pub mod validation_kind {
    pub const UUID: i64 = 1;
    pub const IP: i64 = 2;
    pub const USERNAME: i64 = 3;
    pub const DURATION: i64 = 4;
}

/// Punishment types mirrored from `GateWire.BanPunishmentType`.
pub mod punishment_type {
    pub const BAN: i64 = 1;
    pub const MUTE: i64 = 2;
    pub const WARN: i64 = 3;
    pub const KICK: i64 = 4;
    pub const IP_BAN: i64 = 5;
    pub const IP_MUTE: i64 = 6;

    pub fn as_str(code: i64) -> Option<&'static str> {
        match code {
            BAN => Some("BAN"),
            MUTE => Some("MUTE"),
            WARN => Some("WARN"),
            KICK => Some("KICK"),
            IP_BAN => Some("IP_BAN"),
            IP_MUTE => Some("IP_MUTE"),
            _ => None,
        }
    }

    pub fn from_str(name: &str) -> i64 {
        match name.to_ascii_uppercase().as_str() {
            "BAN" => BAN,
            "MUTE" => MUTE,
            "WARN" => WARN,
            "KICK" => KICK,
            "IP_BAN" => IP_BAN,
            "IP_MUTE" => IP_MUTE,
            _ => 0,
        }
    }
}

/// Domains carried by [`effect::STATE`].
pub mod domain {
    pub const LOCKDOWN_GLOBAL: i64 = 1;
    pub const LOCKDOWN_SERVER: i64 = 2;
    pub const MUTECHAT: i64 = 3;
    pub const SHADOWBAN: i64 = 4;
}

/// Event kinds owned by CraftersBan.
pub mod event {
    // In-memory (0x0200..0x021F)
    pub const CHECK_LOGIN: u16 = 0x0200;
    pub const CHECK_CHAT: u16 = 0x0201;
    pub const SET_LOCKDOWN: u16 = 0x0202;
    pub const SET_MUTECHAT: u16 = 0x0203;
    pub const SET_SHADOWBAN: u16 = 0x0204;
    pub const PARSE_DURATION: u16 = 0x0205;
    pub const PUNISH_PREFLIGHT: u16 = 0x0206;
    pub const VALIDATE_INPUT: u16 = 0x0207;
    pub const FORMAT_DURATION: u16 = 0x0208;
    pub const RESOLVE_TRACK: u16 = 0x0209;
    pub const EVALUATE_EXTERNAL_FORM: u16 = 0x020a;
    pub const CONFIG: u16 = 0x020b;
    pub const DISCORD_BOT_CONFIG: u16 = 0x020c;
    pub const DISCORD_BOT_POLL: u16 = 0x020d;
    pub const DISCORD_BOT_SHUTDOWN: u16 = 0x020e;
    pub const DISCORD_BOT_STATS: u16 = 0x020f;
    pub const DISCORD_BOT_PLAYER_SEEN: u16 = 0x0210;

    // Database-backed (0x0220..0x023F)
    pub const PUNISH_APPLY: u16 = 0x0220;
    pub const PUNISH_DEACTIVATE: u16 = 0x0221;
    pub const PUNISH_DEACTIVATE_ACTIVE: u16 = 0x0222;
    pub const PUNISH_GET_ACTIVE: u16 = 0x0223;
    pub const PUNISH_GET_BY_ID: u16 = 0x0224;
    pub const PUNISH_HISTORY: u16 = 0x0225;
    pub const PUNISH_ACTIVE_LIST: u16 = 0x0226;
    pub const PUNISH_EXPIRE_SCAN: u16 = 0x0227;
    pub const PUNISH_STATS: u16 = 0x0228;
    pub const PLAYER_IP_UPSERT: u16 = 0x0229;
    pub const PLAYER_GET_DATA: u16 = 0x022a;
    pub const PLAYER_ALTS: u16 = 0x022b;
    pub const DB_RESET: u16 = 0x022c;
    pub const STORE_CONFIG: u16 = 0x022d;
    pub const PUNISH_RECENT_HISTORY: u16 = 0x022e;
    pub const PUNISH_BY_STAFF: u16 = 0x022f;
    pub const PUNISH_DEACTIVATE_BY_STAFF: u16 = 0x0230;
    pub const PUNISH_MOST_RECENT_WARN: u16 = 0x0231;
    pub const PLAYER_KNOWN_IPS: u16 = 0x0232;
    pub const PUNISH_COUNTS: u16 = 0x0233;
    pub const PUNISH_NEXT_TYPE_ID: u16 = 0x0234;
    pub const PUNISH_DELETE_HISTORY: u16 = 0x0235;
}

/// Effect kinds emitted by CraftersBan.
pub mod effect {
    pub const NOTICE: u16 = 0x0200;
    pub const STATE: u16 = 0x0201;
    pub const BROADCAST: u16 = 0x0202;
    pub const DURATION_PARSED: u16 = 0x0203;
    pub const PUNISHMENT_RECORD: u16 = 0x0204;
    pub const BAN_PAGE: u16 = 0x0205;
    pub const BAN_STATS: u16 = 0x0206;
    pub const PLAYER_DATA: u16 = 0x0207;
    pub const ACK: u16 = 0x0208;
    pub const FAILURE: u16 = 0x0209;
    pub const BAN_COUNT: u16 = 0x020a;
    pub const TRACK_RESOLVED: u16 = 0x020b;
    pub const EXTERNAL_FORM_PARSED: u16 = 0x020c;
    pub const DISCORD_ACTION: u16 = 0x020d;
}

pub fn is_state_kind(kind: u16) -> bool {
    (0x0200..=0x021f).contains(&kind)
}

pub fn is_store_kind(kind: u16) -> bool {
    (0x0220..=0x023f).contains(&kind)
}

const ACTIVE_CACHE_TTL_MS: i64 = 300_000;
const KNOWN_IPS_CACHE_TTL_MS: i64 = 600_000;
const MAX_ACTIVE_CACHE_ENTRIES: usize = 10_000;
const MAX_KNOWN_IPS_ENTRIES: usize = 5_000;

/// Wire snapshot of one row from `craftersban_punishments`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct PunishmentSnapshot {
    pub id: i64,
    pub type_id: i64,
    pub type_code: i64,
    pub uuid: String,
    pub name: String,
    pub ip: String,
    pub reason: String,
    pub staff_uuid: String,
    pub staff_name: String,
    pub server: String,
    pub duration: i64,
    pub start_time: i64,
    pub end_time: i64,
    pub active: i64,
    pub silent: i64,
    pub removed_by: String,
    pub removed_at: i64,
}

impl PunishmentSnapshot {
    pub fn to_effect(&self) -> Effect {
        Effect::new(effect::PUNISHMENT_RECORD)
            .with_arg(Arg::Int(self.id))
            .with_arg(Arg::Int(self.type_id))
            .with_arg(Arg::Int(self.type_code))
            .with_arg(Arg::Text(self.uuid.clone()))
            .with_arg(Arg::Text(self.name.clone()))
            .with_arg(Arg::Text(self.ip.clone()))
            .with_arg(Arg::Text(self.reason.clone()))
            .with_arg(Arg::Text(self.staff_uuid.clone()))
            .with_arg(Arg::Text(self.staff_name.clone()))
            .with_arg(Arg::Text(self.server.clone()))
            .with_arg(Arg::Int(self.duration))
            .with_arg(Arg::Int(self.start_time))
            .with_arg(Arg::Int(self.end_time))
            .with_arg(Arg::Int(self.active))
            .with_arg(Arg::Int(self.silent))
            .with_arg(Arg::Text(self.removed_by.clone()))
            .with_arg(Arg::Int(self.removed_at))
    }

    pub fn from_effect(effect_val: &Effect) -> Option<Self> {
        if effect_val.kind != effect::PUNISHMENT_RECORD || effect_val.args.len() < 17 {
            return None;
        }
        let args = &effect_val.args;
        Some(Self {
            id: arg_int(args, 0),
            type_id: arg_int(args, 1),
            type_code: arg_int(args, 2),
            uuid: arg_text(args, 3).to_owned(),
            name: arg_text(args, 4).to_owned(),
            ip: arg_text(args, 5).to_owned(),
            reason: arg_text(args, 6).to_owned(),
            staff_uuid: arg_text(args, 7).to_owned(),
            staff_name: arg_text(args, 8).to_owned(),
            server: arg_text(args, 9).to_owned(),
            duration: arg_int(args, 10),
            start_time: arg_int(args, 11),
            end_time: arg_int(args, 12),
            active: arg_int(args, 13),
            silent: arg_int(args, 14),
            removed_by: arg_text(args, 15).to_owned(),
            removed_at: arg_int(args, 16),
        })
    }

    pub fn is_active_at(&self, now_ms: i64) -> bool {
        self.active != 0 && (self.end_time == -1 || self.end_time > now_ms)
    }
}

#[derive(Clone, Debug)]
struct CachedActiveEntry {
    inserted_at_ms: i64,
    record: Option<PunishmentSnapshot>,
}

#[derive(Clone, Debug)]
struct CachedKnownIpsEntry {
    inserted_at_ms: i64,
    records: Vec<Effect>,
}

/// Bounded in-memory lookup & negative cache replacing `CachedPunishmentRepository`.
#[derive(Clone, Debug, Default)]
pub struct BanQueryCache {
    active_punishments: HashMap<String, CachedActiveEntry>,
    known_ips: HashMap<String, CachedKnownIpsEntry>,
}

impl BanQueryCache {
    pub fn active_key(target: &str, type_code: i64) -> String {
        format!("{target}:{type_code}")
    }

    /// Returns `Some(Some(record))` for positive hit, `Some(None)` for negative hit,
    /// or `None` on cache miss / expiry.
    pub fn get_active(
        &mut self,
        key: &str,
        now_ms: i64,
    ) -> Option<Option<&PunishmentSnapshot>> {
        let expired = {
            let entry = self.active_punishments.get(key)?;
            let ttl_expired = now_ms < entry.inserted_at_ms
                || now_ms.saturating_sub(entry.inserted_at_ms) >= ACTIVE_CACHE_TTL_MS;
            let punishment_expired = matches!(
                entry.record.as_ref(),
                Some(rec) if !rec.is_active_at(now_ms)
            );
            ttl_expired || punishment_expired
        };
        if expired {
            self.active_punishments.remove(key);
            return None;
        }
        self.active_punishments
            .get(key)
            .map(|entry| entry.record.as_ref())
    }

    pub fn put_active(
        &mut self,
        key: String,
        now_ms: i64,
        record: Option<PunishmentSnapshot>,
    ) {
        if self.active_punishments.len() >= MAX_ACTIVE_CACHE_ENTRIES
            && !self.active_punishments.contains_key(&key)
        {
            self.active_punishments.retain(|_, entry| {
                now_ms >= entry.inserted_at_ms
                    && now_ms.saturating_sub(entry.inserted_at_ms) < ACTIVE_CACHE_TTL_MS
            });
            if self.active_punishments.len() >= MAX_ACTIVE_CACHE_ENTRIES {
                self.active_punishments.clear();
            }
        }
        self.active_punishments.insert(
            key,
            CachedActiveEntry {
                inserted_at_ms: now_ms,
                record,
            },
        );
    }

    pub fn get_known_ips(&mut self, uuid: &str, now_ms: i64) -> Option<Vec<Effect>> {
        let expired = {
            let entry = self.known_ips.get(uuid)?;
            now_ms < entry.inserted_at_ms
                || now_ms.saturating_sub(entry.inserted_at_ms) >= KNOWN_IPS_CACHE_TTL_MS
        };
        if expired {
            self.known_ips.remove(uuid);
            return None;
        }
        self.known_ips.get(uuid).map(|entry| entry.records.clone())
    }

    pub fn put_known_ips(&mut self, uuid: String, now_ms: i64, records: Vec<Effect>) {
        if self.known_ips.len() >= MAX_KNOWN_IPS_ENTRIES && !self.known_ips.contains_key(&uuid) {
            self.known_ips.retain(|_, entry| {
                now_ms >= entry.inserted_at_ms
                    && now_ms.saturating_sub(entry.inserted_at_ms) < KNOWN_IPS_CACHE_TTL_MS
            });
            if self.known_ips.len() >= MAX_KNOWN_IPS_ENTRIES {
                self.known_ips.clear();
            }
        }
        self.known_ips.insert(
            uuid,
            CachedKnownIpsEntry {
                inserted_at_ms: now_ms,
                records,
            },
        );
    }

    pub fn invalidate_active_target(&mut self, target: &str, type_code: i64) {
        if !target.is_empty() {
            self.active_punishments
                .remove(&Self::active_key(target, type_code));
        }
    }

    pub fn invalidate_all_active(&mut self) {
        self.active_punishments.clear();
    }

    pub fn invalidate_known_ips(&mut self, uuid: &str) {
        if !uuid.is_empty() {
            self.known_ips.remove(uuid);
        }
    }

    pub fn clear(&mut self) {
        self.active_punishments.clear();
        self.known_ips.clear();
    }
}

/// Authoritative in-memory state for lockdown, mutechat, shadowban, and query caching.
#[derive(Clone, Debug, Default)]
pub struct BanState {
    pub global_lockdown: bool,
    pub locked_servers: HashSet<String>,
    pub lockdown_reasons: HashMap<String, String>,
    pub lockdown_staff: HashMap<String, String>,
    pub chat_muted: bool,
    pub shadow_banned: HashSet<Subject>,
    pub cache: BanQueryCache,
}

pub fn arg_int(args: &[Arg], index: usize) -> i64 {
    args.get(index).and_then(Arg::as_int).unwrap_or(0)
}

pub fn arg_text(args: &[Arg], index: usize) -> &str {
    args.get(index).and_then(Arg::as_text).unwrap_or("")
}

pub fn notice(key: &str, detail: &str) -> Effect {
    Effect::new(effect::NOTICE)
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Text(detail.to_owned()))
}

pub fn state_effect(domain: i64, value: i64, subject: &Subject, detail: &str) -> Effect {
    Effect::new(effect::STATE)
        .with_arg(Arg::Int(domain))
        .with_arg(Arg::Int(value))
        .with_arg(Arg::Text(subject.to_string()))
        .with_arg(Arg::Text(detail.to_owned()))
}

pub fn broadcast(key: &str, a1: &str, a2: &str, a3: &str) -> Effect {
    Effect::new(effect::BROADCAST)
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Text(a1.to_owned()))
        .with_arg(Arg::Text(a2.to_owned()))
        .with_arg(Arg::Text(a3.to_owned()))
}

pub fn ack(key: &str, id: i64, type_id: i64) -> Effect {
    Effect::new(effect::ACK)
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Int(id))
        .with_arg(Arg::Int(type_id))
}

pub fn failure(code: &str, detail: &str) -> Effect {
    Effect::new(effect::FAILURE)
        .with_arg(Arg::Text(code.to_owned()))
        .with_arg(Arg::Text(detail.to_owned()))
}

/// Parses a duration string (`"1d2h"`, `"perm"`, `"permanent"`).
/// Returns `-1` for permanent, `-2` if the string does not represent a duration.
pub fn parse_duration(input: &str) -> i64 {
    let trimmed = input.trim();
    if trimmed.is_empty() {
        return -2;
    }
    if trimmed.eq_ignore_ascii_case("perm") || trimmed.eq_ignore_ascii_case("permanent") {
        return -1;
    }

    let bytes = trimmed.as_bytes();
    let mut i = 0;
    let mut total_ms: i64 = 0;
    let mut found = false;

    while i < bytes.len() {
        if !bytes[i].is_ascii_digit() {
            i += 1;
            continue;
        }
        let start = i;
        while i < bytes.len() && bytes[i].is_ascii_digit() {
            i += 1;
        }
        if i >= bytes.len() {
            break;
        }
        let unit = (bytes[i] as char).to_ascii_lowercase();
        let (mult, consume) = if unit == 'm'
            && i + 1 < bytes.len()
            && (bytes[i + 1] as char).eq_ignore_ascii_case(&'o')
        {
            (30 * 24 * 60 * 60 * 1_000, 2)
        } else {
            let mult: i64 = match unit {
                's' => 1_000,
                'm' => 60 * 1_000,
                'h' => 60 * 60 * 1_000,
                'd' => 24 * 60 * 60 * 1_000,
                'w' => 7 * 24 * 60 * 60 * 1_000,
                'y' => 365 * 24 * 60 * 60 * 1_000,
                _ => {
                    i += 1;
                    continue;
                }
            };
            (mult, 1)
        };
        if let Ok(amount) = trimmed[start..i].parse::<i64>() {
            total_ms = total_ms.saturating_add(amount.saturating_mul(mult));
            found = true;
        }
        i += consume;
    }

    if found {
        total_ms
    } else {
        -2
    }
}

/// Formats milliseconds into human-readable duration (`"Permanent"` for `-1`).
pub fn format_duration(millis: i64) -> String {
    if millis == -1 {
        return "Permanent".to_owned();
    }
    if millis <= 0 {
        return "0s".to_owned();
    }
    let seconds = millis / 1_000;
    let minutes = seconds / 60;
    let hours = minutes / 60;
    let mut days = hours / 24;

    let years = days / 365;
    days %= 365;
    let months = days / 30;
    days %= 30;
    let weeks = days / 7;
    days %= 7;

    let rem_hours = hours % 24;
    let rem_minutes = minutes % 60;
    let rem_seconds = seconds % 60;

    let mut parts = Vec::new();
    if years > 0 {
        parts.push(format!("{years}y"));
    }
    if months > 0 {
        parts.push(format!("{months}mo"));
    }
    if weeks > 0 {
        parts.push(format!("{weeks}w"));
    }
    if days > 0 {
        parts.push(format!("{days}d"));
    }
    if rem_hours > 0 {
        parts.push(format!("{rem_hours}h"));
    }
    if rem_minutes > 0 {
        parts.push(format!("{rem_minutes}m"));
    }
    if rem_seconds > 0 {
        parts.push(format!("{rem_seconds}s"));
    }
    if parts.is_empty() {
        "0s".to_owned()
    } else {
        parts.join(" ")
    }
}

/// Validates a canonical hyphenated UUID (`8-4-4-4-12` hex).
pub fn is_valid_uuid(input: &str) -> bool {
    let bytes = input.as_bytes();
    if bytes.len() != 36 {
        return false;
    }
    for (idx, byte) in bytes.iter().enumerate() {
        if matches!(idx, 8 | 13 | 18 | 23) {
            if *byte != b'-' {
                return false;
            }
        } else if !byte.is_ascii_hexdigit() {
            return false;
        }
    }
    true
}

/// Validates a dotted-quad IPv4 address.
pub fn is_valid_ip(input: &str) -> bool {
    input.parse::<Ipv4Addr>().is_ok()
}

/// Validates a Minecraft username (`1..=16` `[A-Za-z0-9_]`).
pub fn is_valid_username(input: &str) -> bool {
    !input.is_empty()
        && input.len() <= 16
        && input
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'_')
}

/// Validates a punishment duration string (`perm`, `permanent`, or compound duration).
pub fn is_valid_duration(input: &str) -> bool {
    let trimmed = input.trim();
    if trimmed.eq_ignore_ascii_case("perm") || trimmed.eq_ignore_ascii_case("permanent") {
        return true;
    }
    trimmed.len() >= 2 && parse_duration(trimmed) != -2
}

/// Resolved offense tier from a track specification.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct TrackResolution {
    pub level: i64,
    pub type_code: i64,
    pub duration_ms: i64,
    pub permanent: bool,
    pub reason: String,
}

/// Evaluates `TrackManager` escalation rules against line-separated track tiers:
/// `<level>\t<TYPE>\t<durationStr>\t<reason>`.
pub fn resolve_track(past_offenses: i64, spec: &str) -> Option<TrackResolution> {
    let mut tiers: Vec<(i64, i64, i64, bool, String)> = Vec::new();
    let mut max_level: i64 = 0;

    for raw_line in spec.lines() {
        let line = raw_line.trim();
        if line.is_empty() {
            continue;
        }
        let mut parts = line.splitn(4, '\t');
        let Some(level_str) = parts.next() else {
            continue;
        };
        let Ok(level) = level_str.trim().parse::<i64>() else {
            continue;
        };
        if level <= 0 {
            continue;
        }
        let type_raw = parts.next().unwrap_or("WARN").trim();
        let parsed_type = punishment_type::from_str(type_raw);
        let type_code = if parsed_type == 0 {
            punishment_type::WARN
        } else {
            parsed_type
        };
        let dur_raw = parts.next().unwrap_or("0s").trim();
        let parsed_dur = parse_duration(dur_raw);
        let permanent = dur_raw.eq_ignore_ascii_case("perm")
            || dur_raw.eq_ignore_ascii_case("permanent")
            || parsed_dur == -1;
        let duration_ms = if permanent {
            -1
        } else if parsed_dur == -2 {
            0
        } else {
            parsed_dur
        };
        let reason_raw = parts.next().unwrap_or("").trim();
        let reason = if reason_raw.is_empty() {
            "Violated rules".to_owned()
        } else {
            reason_raw.to_owned()
        };

        max_level = max_level.max(level);
        tiers.push((level, type_code, duration_ms, permanent, reason));
    }

    if max_level <= 0 || tiers.is_empty() {
        return None;
    }

    let offense_level = past_offenses.max(0).saturating_add(1).min(max_level);
    let chosen = tiers
        .iter()
        .find(|(lvl, _, _, _, _)| *lvl == offense_level)?;

    Some(TrackResolution {
        level: chosen.0,
        type_code: chosen.1,
        duration_ms: chosen.2,
        permanent: chosen.3,
        reason: chosen.4.clone(),
    })
}

/// Evaluates one in-memory CraftersBan envelope against `state`.
pub fn handle(state: &mut BanState, envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let args = &envelope.args;

    match envelope.kind {
        event::CHECK_LOGIN => {
            if envelope.flags & flags::LOCKDOWN_BYPASS != 0 {
                return Decision::allow(seq);
            }
            let server = arg_text(args, 1);
            if state.global_lockdown {
                let reason = state
                    .lockdown_reasons
                    .get("global")
                    .map(String::as_str)
                    .unwrap_or("");
                return Decision::cancel(seq, "ban.lockdown.global")
                    .with_effect(notice("lockdown.kick-global", reason));
            }
            if !server.is_empty() && state.locked_servers.contains(server) {
                let reason = state
                    .lockdown_reasons
                    .get(server)
                    .map(String::as_str)
                    .unwrap_or("");
                return Decision::cancel(seq, "ban.lockdown.server")
                    .with_effect(notice("lockdown.kick-server", reason));
            }
            Decision::allow(seq)
        }

        event::CHECK_CHAT => {
            if state.chat_muted && (envelope.flags & flags::MUTECHAT_BYPASS == 0) {
                return Decision::cancel(seq, "ban.mutechat.active")
                    .with_effect(notice("mutechat.blocked", ""));
            }
            if state.shadow_banned.contains(&envelope.subject)
                && (envelope.flags & flags::SHADOWBAN_IMMUNE == 0)
            {
                return Decision::cancel(seq, "ban.shadowban.chat");
            }
            Decision::allow(seq)
        }

        event::SET_LOCKDOWN => {
            let global = arg_int(args, 0) != 0;
            let enabled = arg_int(args, 1) != 0;
            let server = arg_text(args, 2);
            let reason = arg_text(args, 3);
            let staff = arg_text(args, 4);

            if global {
                state.global_lockdown = enabled;
                if enabled {
                    state
                        .lockdown_reasons
                        .insert("global".to_owned(), reason.to_owned());
                    state
                        .lockdown_staff
                        .insert("global".to_owned(), staff.to_owned());
                } else {
                    state.lockdown_reasons.remove("global");
                    state.lockdown_staff.remove("global");
                }
                let key = if enabled {
                    "lockdown.global-enabled"
                } else {
                    "lockdown.global-disabled"
                };
                Decision::allow(seq)
                    .with_effect(state_effect(
                        domain::LOCKDOWN_GLOBAL,
                        i64::from(enabled),
                        &Subject::ZERO,
                        reason,
                    ))
                    .with_effect(broadcast(key, staff, "global", reason))
            } else {
                if enabled {
                    state.locked_servers.insert(server.to_owned());
                    state
                        .lockdown_reasons
                        .insert(server.to_owned(), reason.to_owned());
                    state
                        .lockdown_staff
                        .insert(server.to_owned(), staff.to_owned());
                } else {
                    state.locked_servers.remove(server);
                    state.lockdown_reasons.remove(server);
                    state.lockdown_staff.remove(server);
                }
                let key = if enabled {
                    "lockdown.server-enabled"
                } else {
                    "lockdown.server-disabled"
                };
                Decision::allow(seq)
                    .with_effect(state_effect(
                        domain::LOCKDOWN_SERVER,
                        i64::from(enabled),
                        &Subject::ZERO,
                        server,
                    ))
                    .with_effect(broadcast(key, staff, server, reason))
            }
        }

        event::SET_MUTECHAT => {
            let enabled = arg_int(args, 0) != 0;
            let staff = arg_text(args, 1);
            state.chat_muted = enabled;
            let key = if enabled {
                "mutechat.enabled"
            } else {
                "mutechat.disabled"
            };
            Decision::allow(seq)
                .with_effect(state_effect(
                    domain::MUTECHAT,
                    i64::from(enabled),
                    &Subject::ZERO,
                    staff,
                ))
                .with_effect(broadcast(key, staff, "", ""))
        }

        event::SET_SHADOWBAN => {
            let enabled = arg_int(args, 0) != 0;
            let target_name = arg_text(args, 1);
            let staff = arg_text(args, 2);
            if enabled {
                state.shadow_banned.insert(envelope.subject);
            } else {
                state.shadow_banned.remove(&envelope.subject);
            }
            let key = if enabled {
                "shadowban.enabled"
            } else {
                "shadowban.disabled"
            };
            Decision::allow(seq)
                .with_effect(state_effect(
                    domain::SHADOWBAN,
                    i64::from(enabled),
                    &envelope.subject,
                    target_name,
                ))
                .with_effect(notice(key, target_name))
                .with_effect(broadcast("shadowban.staff-notify", staff, target_name, ""))
        }

        event::PARSE_DURATION => {
            let raw = arg_text(args, 0);
            let millis = parse_duration(raw);
            if millis == -2 {
                Decision::deny(seq, "ban.duration.invalid")
            } else {
                let formatted = format_duration(millis);
                Decision::allow(seq).with_effect(
                    Effect::new(effect::DURATION_PARSED)
                        .with_arg(Arg::Int(millis))
                        .with_arg(Arg::Text(formatted)),
                )
            }
        }

        event::PUNISH_PREFLIGHT => {
            if (envelope.flags & flags::TARGET_LIST_PROTECTED != 0)
                && (envelope.flags & flags::BYPASS_LIST_PROTECT == 0)
            {
                return Decision::deny(seq, "ban.protected.list")
                    .with_effect(notice("punish.protected-list", ""));
            }
            if (envelope.flags & flags::TARGET_PROTECTED != 0)
                && (envelope.flags & flags::BYPASS_PROTECT == 0)
            {
                return Decision::deny(seq, "ban.protected.player")
                    .with_effect(notice("punish.protected-player", ""));
            }
            Decision::allow(seq)
        }

        event::VALIDATE_INPUT => {
            let kind = arg_int(args, 0);
            let value = arg_text(args, 1);
            let valid = match kind {
                validation_kind::UUID => is_valid_uuid(value),
                validation_kind::IP => is_valid_ip(value),
                validation_kind::USERNAME => is_valid_username(value),
                validation_kind::DURATION => is_valid_duration(value),
                _ => false,
            };
            if valid {
                Decision::allow(seq).with_effect(ack("ban.valid", kind, 1))
            } else {
                Decision::deny(seq, "ban.validation.invalid")
            }
        }

        event::FORMAT_DURATION => {
            let millis = arg_int(args, 0);
            Decision::allow(seq).with_effect(
                Effect::new(effect::DURATION_PARSED)
                    .with_arg(Arg::Int(millis))
                    .with_arg(Arg::Text(format_duration(millis))),
            )
        }

        event::RESOLVE_TRACK => {
            let past_offenses = arg_int(args, 0);
            let spec = arg_text(args, 1);
            match resolve_track(past_offenses, spec) {
                Some(resolved) => Decision::allow(seq).with_effect(
                    Effect::new(effect::TRACK_RESOLVED)
                        .with_arg(Arg::Int(resolved.level))
                        .with_arg(Arg::Int(resolved.type_code))
                        .with_arg(Arg::Int(resolved.duration_ms))
                        .with_arg(Arg::Int(i64::from(resolved.permanent)))
                        .with_arg(Arg::Text(resolved.reason)),
                ),
                None => Decision::deny(seq, "ban.track.not-found"),
            }
        }

        _ => Decision::allow(seq),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::wire::verdict;

    #[test]
    fn duration_parsing_matches_legacy_rules() {
        assert_eq!(parse_duration("perm"), -1);
        assert_eq!(parse_duration("PERMANENT"), -1);
        assert_eq!(parse_duration("30s"), 30_000);
        assert_eq!(parse_duration("1d12h"), 36 * 3_600_000);
        assert_eq!(parse_duration("griefing"), -2);
        assert_eq!(format_duration(-1), "Permanent");
        assert_eq!(format_duration(36 * 3_600_000), "1d 12h");
    }

    #[test]
    fn lockdown_blocks_login_without_bypass() {
        let mut state = BanState::default();
        let lock = Envelope::new(1, event::SET_LOCKDOWN, Subject::ZERO)
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Text("global".into()))
            .with_arg(Arg::Text("Maintenance".into()))
            .with_arg(Arg::Text("Admin".into()));
        let res = handle(&mut state, &lock);
        assert!(res.is_allowed());
        assert!(state.global_lockdown);

        let login = Envelope::new(2, event::CHECK_LOGIN, Subject::ZERO)
            .with_arg(Arg::Text("127.0.0.1".into()))
            .with_arg(Arg::Text("lobby".into()))
            .with_arg(Arg::Int(1000));
        let denied = handle(&mut state, &login);
        assert_eq!(denied.verdict, verdict::CANCEL);

        let bypass = login.with_flags(flags::LOCKDOWN_BYPASS);
        assert!(handle(&mut state, &bypass).is_allowed());
    }

    #[test]
    fn preflight_enforces_protection_hierarchy() {
        let mut state = BanState::default();
        let req = Envelope::new(1, event::PUNISH_PREFLIGHT, Subject::ZERO)
            .with_flags(flags::TARGET_LIST_PROTECTED | flags::BYPASS_PROTECT);
        let denied = handle(&mut state, &req);
        assert_eq!(denied.verdict, verdict::DENY);
        assert_eq!(denied.reason.as_deref(), Some("ban.protected.list"));

        let allowed = req.with_flags(flags::TARGET_LIST_PROTECTED | flags::BYPASS_LIST_PROTECT);
        assert!(handle(&mut state, &allowed).is_allowed());
    }

    #[test]
    fn ban_query_cache_handles_positive_negative_expiry_and_invalidation() {
        let mut cache = BanQueryCache::default();
        let neg_key = BanQueryCache::active_key("user-1", punishment_type::BAN);
        assert!(cache.get_active(&neg_key, 1_000).is_none());

        cache.put_active(neg_key.clone(), 1_000, None);
        assert_eq!(cache.get_active(&neg_key, 2_000), Some(None));
        // Expires after 5 minutes
        assert!(cache.get_active(&neg_key, 301_000).is_none());

        let pos_key = BanQueryCache::active_key("user-2", punishment_type::MUTE);
        let snap = PunishmentSnapshot {
            id: 42,
            type_id: 7,
            type_code: punishment_type::MUTE,
            uuid: "user-2".to_owned(),
            name: "Player".to_owned(),
            ip: "127.0.0.1".to_owned(),
            reason: "Spam".to_owned(),
            staff_uuid: String::new(),
            staff_name: "Admin".to_owned(),
            server: "lobby".to_owned(),
            duration: 5_000,
            start_time: 1_000,
            end_time: 6_000,
            active: 1,
            silent: 0,
            removed_by: String::new(),
            removed_at: 0,
        };
        let decoded = PunishmentSnapshot::from_effect(&snap.to_effect()).expect("roundtrip");
        assert_eq!(decoded, snap);

        cache.put_active(pos_key.clone(), 1_000, Some(snap));
        assert!(matches!(cache.get_active(&pos_key, 5_000), Some(Some(_))));
        // Punishment expired at end_time = 6_000
        assert!(cache.get_active(&pos_key, 6_000).is_none());

        cache.invalidate_known_ips("user-2");
    }

    #[test]
    fn validation_and_track_scaling_match_legacy_rules() {
        let mut state = BanState::default();

        let good_uuid = Envelope::new(1, event::VALIDATE_INPUT, Subject::ZERO)
            .with_arg(Arg::Int(validation_kind::UUID))
            .with_arg(Arg::Text("11111111-2222-4333-8444-555555555555".into()));
        assert!(handle(&mut state, &good_uuid).is_allowed());

        let bad_ip = Envelope::new(2, event::VALIDATE_INPUT, Subject::ZERO)
            .with_arg(Arg::Int(validation_kind::IP))
            .with_arg(Arg::Text("999.0.0.1".into()));
        assert!(!handle(&mut state, &bad_ip).is_allowed());

        let good_user = Envelope::new(3, event::VALIDATE_INPUT, Subject::ZERO)
            .with_arg(Arg::Int(validation_kind::USERNAME))
            .with_arg(Arg::Text("Player_01".into()));
        assert!(handle(&mut state, &good_user).is_allowed());

        let fmt_res = handle(
            &mut state,
            &Envelope::new(4, event::FORMAT_DURATION, Subject::ZERO).with_arg(Arg::Int(90_000)),
        );
        assert_eq!(fmt_res.effects[0].args[1].as_text(), Some("1m 30s"));

        let spec = "1\tWARN\t0s\tFirst warning\n2\tMUTE\t1h\tSecond offense\n3\tBAN\tperm\tMax tier";
        let tier2 = handle(
            &mut state,
            &Envelope::new(5, event::RESOLVE_TRACK, Subject::ZERO)
                .with_arg(Arg::Int(1))
                .with_arg(Arg::Text(spec.into())),
        );
        assert!(tier2.is_allowed());
        assert_eq!(tier2.effects[0].args[0].as_int(), Some(2));
        assert_eq!(tier2.effects[0].args[1].as_int(), Some(punishment_type::MUTE));
        assert_eq!(tier2.effects[0].args[2].as_int(), Some(3_600_000));
        assert_eq!(tier2.effects[0].args[3].as_int(), Some(0));

        // Excess past offenses clamp to highest tier
        let clamped = handle(
            &mut state,
            &Envelope::new(6, event::RESOLVE_TRACK, Subject::ZERO)
                .with_arg(Arg::Int(99))
                .with_arg(Arg::Text(spec.into())),
        );
        assert_eq!(clamped.effects[0].args[0].as_int(), Some(3));
        assert_eq!(clamped.effects[0].args[1].as_int(), Some(punishment_type::BAN));
        assert_eq!(clamped.effects[0].args[3].as_int(), Some(1));
    }
}
