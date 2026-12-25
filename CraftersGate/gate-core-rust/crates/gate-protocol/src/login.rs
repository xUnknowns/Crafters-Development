//! CraftersLogin domain: authentication policy, brute-force IP guards, and wire shapes.
//!
//! Range `0x0300..=0x031F` is evaluated in memory against [`LoginState`].
//! Range `0x0320..=0x033F` is routed to `gate-store` for SQL persistence.

use std::collections::HashMap;

use crate::wire::{Arg, Decision, Effect, Envelope};

const MAX_BRUTEFORCE_ENTRIES: usize = 10_000;

/// Event kinds owned by CraftersLogin.
pub mod event {
    // In-memory state & pure policy (0x0300..=0x031F)
    pub const CONFIG: u16 = 0x0300;
    pub const BRUTEFORCE_CHECK: u16 = 0x0301;
    pub const BRUTEFORCE_FAIL: u16 = 0x0302;
    pub const BRUTEFORCE_SUCCESS: u16 = 0x0303;
    pub const PASSWORD_VALIDATE: u16 = 0x0304;
    pub const SET_AUTH_ENFORCED: u16 = 0x0305;
    pub const SET_AUTH_STATE: u16 = 0x0306;
    pub const QUERY_AUTH_STATE: u16 = 0x0307;
    pub const AUTH_PLAYER_QUIT: u16 = 0x0308;

    // Database-backed operations (0x0320..=0x033F)
    pub const STORE_CONFIG: u16 = 0x0320;
    pub const ACCOUNT_CREATE: u16 = 0x0321;
    pub const ACCOUNT_UPDATE: u16 = 0x0322;
    pub const ACCOUNT_DELETE: u16 = 0x0323;
    pub const ACCOUNT_GET_BY_UUID: u16 = 0x0324;
    pub const ACCOUNT_GET_BY_NAME: u16 = 0x0325;
    pub const ACCOUNT_BY_IP: u16 = 0x0326;
    pub const ACCOUNT_COUNT_BY_IP: u16 = 0x0327;
    pub const ACCOUNT_COUNTS: u16 = 0x0328;
    pub const ACCOUNT_LIST_PAGE: u16 = 0x0329;
    pub const ACCOUNT_INCREMENT_FAILED: u16 = 0x032a;
    pub const ACCOUNT_RESET_FAILED: u16 = 0x032b;
    pub const ACCOUNT_UPDATE_LAST_SEEN: u16 = 0x032c;
    pub const ACCOUNT_INCREMENT_LOGINS: u16 = 0x032d;
    pub const ACCOUNT_PURGE_INACTIVE: u16 = 0x032e;
    pub const SESSION_CREATE: u16 = 0x032f;
    pub const SESSION_DELETE: u16 = 0x0330;
    pub const SESSION_GET: u16 = 0x0331;
    pub const SERVER_ID_GET_OR_CREATE: u16 = 0x0332;
    pub const PREMIUM_SET: u16 = 0x0333;
    pub const PREMIUM_GET: u16 = 0x0334;
}

/// Effect kinds emitted by CraftersLogin.
pub mod effect {
    pub const NOTICE: u16 = 0x0300;
    pub const FAILURE: u16 = 0x0301;
    pub const ACK: u16 = 0x0302;
    pub const ACCOUNT_RECORD: u16 = 0x0303;
    pub const SESSION_RECORD: u16 = 0x0304;
    pub const ACCOUNT_COUNTS: u16 = 0x0305;
    pub const BRUTEFORCE_STATUS: u16 = 0x0306;
    pub const PREMIUM_INFO: u16 = 0x0307;
    pub const AUTH_STATE: u16 = 0x0308;
}

pub fn is_state_kind(kind: u16) -> bool {
    (0x0301..=0x031f).contains(&kind)
}

pub fn is_store_kind(kind: u16) -> bool {
    (0x0320..=0x033f).contains(&kind)
}

pub fn arg_text(args: &[Arg], index: usize) -> &str {
    args.get(index).and_then(Arg::as_text).unwrap_or("")
}

pub fn arg_int(args: &[Arg], index: usize) -> i64 {
    args.get(index).and_then(Arg::as_int).unwrap_or(0)
}

pub fn arg_flag(args: &[Arg], index: usize) -> bool {
    arg_int(args, index) != 0
}

pub fn notice(key: &str, detail: &str) -> Effect {
    Effect::new(effect::NOTICE)
        .with_arg(Arg::Text(key.to_owned()))
        .with_arg(Arg::Text(detail.to_owned()))
}

pub fn failure(code: &str, detail: &str) -> Effect {
    Effect::new(effect::FAILURE)
        .with_arg(Arg::Text(code.to_owned()))
        .with_arg(Arg::Text(detail.to_owned()))
}

pub fn ack(value: i64, detail: &str) -> Effect {
    Effect::new(effect::ACK)
        .with_arg(Arg::Int(value))
        .with_arg(Arg::Text(detail.to_owned()))
}

/// Wire snapshot of one row from `crafterslogin_accounts`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct AccountSnapshot {
    pub id: i64,
    pub username: String,
    pub username_lower: String,
    pub offline_uuid: String,
    pub mojang_uuid: String,
    pub password: String,
    pub premium: bool,
    pub email: String,
    pub last_ip: String,
    pub registration_ip: String,
    pub auto_login_enabled: bool,
    pub auto_login_until: i64,
    pub last_seen: i64,
    pub registration_date: i64,
    pub total_logins: i64,
    pub failed_attempts: i64,
    pub settings: String,
    pub totp_secret: String,
    pub secret_answer: String,
}

impl AccountSnapshot {
    pub fn to_effect(&self) -> Effect {
        Effect::new(effect::ACCOUNT_RECORD)
            .with_arg(Arg::Int(self.id))
            .with_arg(Arg::Text(self.username.clone()))
            .with_arg(Arg::Text(self.username_lower.clone()))
            .with_arg(Arg::Text(self.offline_uuid.clone()))
            .with_arg(Arg::Text(self.mojang_uuid.clone()))
            .with_arg(Arg::Text(self.password.clone()))
            .with_arg(Arg::Int(i64::from(self.premium)))
            .with_arg(Arg::Text(self.email.clone()))
            .with_arg(Arg::Text(self.last_ip.clone()))
            .with_arg(Arg::Text(self.registration_ip.clone()))
            .with_arg(Arg::Int(i64::from(self.auto_login_enabled)))
            .with_arg(Arg::Int(self.auto_login_until))
            .with_arg(Arg::Int(self.last_seen))
            .with_arg(Arg::Int(self.registration_date))
            .with_arg(Arg::Int(self.total_logins))
            .with_arg(Arg::Int(self.failed_attempts))
            .with_arg(Arg::Text(self.settings.clone()))
            .with_arg(Arg::Text(self.totp_secret.clone()))
            .with_arg(Arg::Text(self.secret_answer.clone()))
    }
}

/// Wire snapshot of one row from `crafterslogin_sessions`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct SessionSnapshot {
    pub uuid: String,
    pub session_token: String,
    pub ip: String,
    pub created_at: i64,
    pub expires_at: i64,
}

impl SessionSnapshot {
    pub fn to_effect(&self) -> Effect {
        Effect::new(effect::SESSION_RECORD)
            .with_arg(Arg::Text(self.uuid.clone()))
            .with_arg(Arg::Text(self.session_token.clone()))
            .with_arg(Arg::Text(self.ip.clone()))
            .with_arg(Arg::Int(self.created_at))
            .with_arg(Arg::Int(self.expires_at))
    }
}

/// Mutable in-memory brute-force and network session lock state owned by CraftersGate for CraftersLogin.
#[derive(Clone, Default)]
pub struct LoginState {
    pub failed_attempts: HashMap<String, i64>,
    pub banned_ips: HashMap<String, i64>,
    pub auth_enforced: bool,
    pub allowed_commands_csv: String,
    pub session_authenticated: HashMap<String, bool>,
}

impl LoginState {
    fn auth_effect(&self, authenticated: bool) -> Effect {
        Effect::new(effect::AUTH_STATE)
            .with_arg(Arg::Int(i64::from(authenticated)))
            .with_arg(Arg::Int(i64::from(self.auth_enforced)))
            .with_arg(Arg::Text(self.allowed_commands_csv.clone()))
    }
    fn status_effect(blocked: bool, remaining_minutes: i64, permanent: bool, attempts: i64) -> Effect {
        Effect::new(effect::BRUTEFORCE_STATUS)
            .with_arg(Arg::Int(i64::from(blocked)))
            .with_arg(Arg::Int(remaining_minutes))
            .with_arg(Arg::Int(i64::from(permanent)))
            .with_arg(Arg::Int(attempts))
    }

    pub fn check_ip(&mut self, ip: &str, now_ms: i64) -> Effect {
        let attempts = self.failed_attempts.get(ip).copied().unwrap_or(0);
        if let Some(&expire) = self.banned_ips.get(ip) {
            if expire == i64::MAX {
                return Self::status_effect(true, -1, true, attempts);
            }
            if now_ms > expire {
                self.banned_ips.remove(ip);
                self.failed_attempts.remove(ip);
                return Self::status_effect(false, 0, false, 0);
            }
            let remaining_ms = expire.saturating_sub(now_ms);
            let remaining_mins = (remaining_ms / 60_000) + 1;
            return Self::status_effect(true, remaining_mins, false, attempts);
        }
        Self::status_effect(false, 0, false, attempts)
    }

    pub fn record_failure(
        &mut self,
        ip: &str,
        now_ms: i64,
        max_before_warn: i64,
        temp_ban_mins: i64,
        perm_ban_after_10: bool,
    ) -> (Effect, Option<&'static str>) {
        if self.failed_attempts.len() >= MAX_BRUTEFORCE_ENTRIES && !self.failed_attempts.contains_key(ip) {
            self.failed_attempts.clear();
        }
        if self.banned_ips.len() >= MAX_BRUTEFORCE_ENTRIES && !self.banned_ips.contains_key(ip) {
            self.banned_ips.retain(|_, exp| *exp == i64::MAX || *exp > now_ms);
        }

        let attempts = self.failed_attempts.get(ip).copied().unwrap_or(0).saturating_add(1);
        self.failed_attempts.insert(ip.to_owned(), attempts);

        if attempts >= 10 && perm_ban_after_10 {
            self.banned_ips.insert(ip.to_owned(), i64::MAX);
            return (
                Self::status_effect(true, -1, true, attempts),
                Some("bruteforce.perm-ban"),
            );
        }
        if attempts >= 5 {
            let safe_mins = temp_ban_mins.max(1);
            let expire = now_ms.saturating_add(safe_mins.saturating_mul(60_000));
            self.banned_ips.insert(ip.to_owned(), expire);
            return (
                Self::status_effect(true, safe_mins, false, attempts),
                Some("bruteforce.temp-ban"),
            );
        }
        if attempts >= max_before_warn.max(1) {
            return (
                Self::status_effect(false, 0, false, attempts),
                Some("bruteforce.warning"),
            );
        }
        (Self::status_effect(false, 0, false, attempts), None)
    }

    pub fn record_success(&mut self, ip: &str) {
        self.failed_attempts.remove(ip);
        self.banned_ips.remove(ip);
    }
}

/// Evaluates one in-memory CraftersLogin envelope.
pub fn handle(state: &mut LoginState, envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    match envelope.kind {
        event::BRUTEFORCE_CHECK => {
            let ip = arg_text(&envelope.args, 0).trim();
            let now_ms = arg_int(&envelope.args, 1);
            if ip.is_empty() {
                return Decision::allow(seq)
                    .with_effect(LoginState::status_effect(false, 0, false, 0));
            }
            let status = state.check_ip(ip, now_ms);
            Decision::allow(seq).with_effect(status)
        }
        event::BRUTEFORCE_FAIL => {
            let ip = arg_text(&envelope.args, 0).trim();
            let now_ms = arg_int(&envelope.args, 1);
            let max_before_warn = arg_int(&envelope.args, 2);
            let temp_ban_mins = arg_int(&envelope.args, 3);
            let perm_ban_after_10 = arg_flag(&envelope.args, 4);
            if ip.is_empty() {
                return Decision::allow(seq)
                    .with_effect(LoginState::status_effect(false, 0, false, 0));
            }
            let (status, event_notice) =
                state.record_failure(ip, now_ms, max_before_warn, temp_ban_mins, perm_ban_after_10);
            let mut decision = Decision::allow(seq).with_effect(status);
            if let Some(key) = event_notice {
                decision = decision.with_effect(notice(key, ip));
            }
            decision
        }
        event::BRUTEFORCE_SUCCESS => {
            let ip = arg_text(&envelope.args, 0).trim();
            if !ip.is_empty() {
                state.record_success(ip);
            }
            Decision::allow(seq)
        }
        event::PASSWORD_VALIDATE => {
            let username = arg_text(&envelope.args, 0);
            let password = arg_text(&envelope.args, 1);
            let enabled = arg_flag(&envelope.args, 2);
            if !enabled {
                return Decision::allow(seq);
            }
            let min_len = usize::try_from(arg_int(&envelope.args, 3).max(1)).unwrap_or(8);
            let require_num = arg_flag(&envelope.args, 4);
            let require_special = arg_flag(&envelope.args, 5);
            let prevent_username = arg_flag(&envelope.args, 6);

            if password.chars().count() < min_len {
                return Decision::deny(seq, "security.password-too-short");
            }
            if require_num && !password.chars().any(|c| c.is_ascii_digit()) {
                return Decision::deny(seq, "security.password-needs-number");
            }
            if require_special && !password.chars().any(|c| !c.is_ascii_alphanumeric()) {
                return Decision::deny(seq, "security.password-needs-special");
            }
            if prevent_username && !username.is_empty() && password.eq_ignore_ascii_case(username) {
                return Decision::deny(seq, "security.password-matches-username");
            }
            Decision::allow(seq)
        }
        event::SET_AUTH_ENFORCED => {
            state.auth_enforced = arg_flag(&envelope.args, 0);
            let csv = arg_text(&envelope.args, 1).trim();
            if !csv.is_empty() {
                state.allowed_commands_csv = csv.to_owned();
            }
            Decision::allow(seq).with_effect(state.auth_effect(true))
        }
        event::SET_AUTH_STATE => {
            let uuid = envelope.subject.to_string();
            let authenticated = arg_flag(&envelope.args, 0);
            if state.session_authenticated.len() >= MAX_BRUTEFORCE_ENTRIES
                && !state.session_authenticated.contains_key(&uuid)
            {
                state.session_authenticated.clear();
            }
            state.session_authenticated.insert(uuid, authenticated);
            Decision::allow(seq).with_effect(state.auth_effect(authenticated))
        }
        event::QUERY_AUTH_STATE => {
            let uuid = envelope.subject.to_string();
            let authenticated = match state.session_authenticated.get(&uuid) {
                Some(&val) => val,
                None => !state.auth_enforced,
            };
            Decision::allow(seq).with_effect(state.auth_effect(authenticated))
        }
        event::AUTH_PLAYER_QUIT => {
            let uuid = envelope.subject.to_string();
            state.session_authenticated.remove(&uuid);
            Decision::allow(seq)
        }
        _ => Decision::allow(seq),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::wire::Subject;

    #[test]
    fn password_validation_enforces_rules() {
        let too_short = Envelope::new(1, event::PASSWORD_VALIDATE, Subject::ZERO)
            .with_arg(Arg::Text("Notch".to_owned()))
            .with_arg(Arg::Text("abc1!".to_owned()))
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Int(8))
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Int(1));
        let mut state = LoginState::default();
        assert_eq!(
            handle(&mut state, &too_short).reason.as_deref(),
            Some("security.password-too-short")
        );

        let valid = Envelope::new(2, event::PASSWORD_VALIDATE, Subject::ZERO)
            .with_arg(Arg::Text("Notch".to_owned()))
            .with_arg(Arg::Text("StrongPass1!".to_owned()))
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Int(8))
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Int(1))
            .with_arg(Arg::Int(1));
        assert!(handle(&mut state, &valid).is_allowed());
    }

    #[test]
    fn bruteforce_escalates_and_expires() {
        let mut state = LoginState::default();
        for i in 1..=5 {
            let env = Envelope::new(i, event::BRUTEFORCE_FAIL, Subject::ZERO)
                .with_arg(Arg::Text("192.0.2.10".to_owned()))
                .with_arg(Arg::Int(100_000))
                .with_arg(Arg::Int(3))
                .with_arg(Arg::Int(5))
                .with_arg(Arg::Int(1));
            let dec = handle(&mut state, &env);
            if i == 5 {
                assert_eq!(dec.effects[0].args[0].as_int(), Some(1));
                assert_eq!(dec.effects[0].args[1].as_int(), Some(5));
            }
        }
        let expired = Envelope::new(6, event::BRUTEFORCE_CHECK, Subject::ZERO)
            .with_arg(Arg::Text("192.0.2.10".to_owned()))
            .with_arg(Arg::Int(500_000));
        let dec = handle(&mut state, &expired);
        assert_eq!(dec.effects[0].args[0].as_int(), Some(0));
    }
}
