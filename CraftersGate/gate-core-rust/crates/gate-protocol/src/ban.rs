//! CraftersBan domain: pure policy, lockdown/mutechat/shadowban state, and wire shapes.
//!
//! Range `0x0200..0x021F` is evaluated in memory against [`BanState`].
//! Range `0x0220..0x023F` is routed to `gate-store` for SQL persistence.

use std::collections::{HashMap, HashSet};

use crate::wire::{Arg, Decision, Effect, Envelope, Subject};

/// Pre-resolved permissions packed into [`Envelope::flags`], starting at bit 16.
pub mod flags {
    pub const BYPASS_PROTECT: u32 = 1 << 16;
    pub const BYPASS_LIST_PROTECT: u32 = 1 << 17;
    pub const TARGET_PROTECTED: u32 = 1 << 18;
    pub const TARGET_LIST_PROTECTED: u32 = 1 << 19;
    pub const LOCKDOWN_BYPASS: u32 = 1 << 20;
    pub const MUTECHAT_BYPASS: u32 = 1 << 21;
    pub const SHADOWBAN_IMMUNE: u32 = 1 << 22;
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
}

pub fn is_state_kind(kind: u16) -> bool {
    (0x0200..=0x021f).contains(&kind)
}

pub fn is_store_kind(kind: u16) -> bool {
    (0x0220..=0x023f).contains(&kind)
}

/// Authoritative in-memory state for lockdown, mutechat, and shadowban.
#[derive(Clone, Debug, Default)]
pub struct BanState {
    pub global_lockdown: bool,
    pub locked_servers: HashSet<String>,
    pub lockdown_reasons: HashMap<String, String>,
    pub lockdown_staff: HashMap<String, String>,
    pub chat_muted: bool,
    pub shadow_banned: HashSet<Subject>,
}

pub fn arg_int(args: &[Arg], index: usize) -> i64 {
    args.get(index).and_then(Arg::as_long).unwrap_or(0)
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
        .with_arg(Arg::Long(domain))
        .with_arg(Arg::Long(value))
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
        .with_arg(Arg::Long(id))
        .with_arg(Arg::Long(type_id))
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
        let mult: i64 = match unit {
            's' => 1_000,
            'm' => 60 * 1_000,
            'h' => 60 * 60 * 1_000,
            'd' => 24 * 60 * 60 * 1_000,
            'w' => 7 * 24 * 60 * 60 * 1_000,
            'y' => 365 * 24 * 60 * 60 * 1_000,
            _ => continue,
        };
        if let Ok(amount) = trimmed[start..i].parse::<i64>() {
            total_ms = total_ms.saturating_add(amount.saturating_mul(mult));
            found = true;
        }
        i += 1;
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
                        .with_arg(Arg::Long(millis))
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
            .with_arg(Arg::Long(1))
            .with_arg(Arg::Long(1))
            .with_arg(Arg::Text("global".into()))
            .with_arg(Arg::Text("Maintenance".into()))
            .with_arg(Arg::Text("Admin".into()));
        let res = handle(&mut state, &lock);
        assert!(res.is_allowed());
        assert!(state.global_lockdown);

        let login = Envelope::new(2, event::CHECK_LOGIN, Subject::ZERO)
            .with_arg(Arg::Text("127.0.0.1".into()))
            .with_arg(Arg::Text("lobby".into()))
            .with_arg(Arg::Long(1000));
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
}
