//! SQLite/MySQL persistence for CraftersLogin.

use sqlx::Row;
use uuid::Uuid;

use gate_protocol::login::{
    ack, arg_flag, arg_int, arg_text, effect, event, failure, AccountSnapshot, SessionSnapshot,
};
use gate_protocol::wire::{Arg, Decision, Effect, Envelope, Subject};

use crate::{schema, Store, StoreError};

const SERVER_ID_ALPHABET: &[u8] = b"0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
const SERVER_ID_KEY: &str = "server_id";

#[derive(Clone, Debug)]
struct AccountRow {
    id: i64,
    username: String,
    username_lower: String,
    offline_uuid: String,
    mojang_uuid: String,
    password: String,
    premium: bool,
    email: String,
    last_ip: String,
    registration_ip: String,
    auto_login_enabled: bool,
    auto_login_until: i64,
    last_seen: i64,
    registration_date: i64,
    total_logins: i64,
    failed_attempts: i64,
    settings: String,
    totp_secret: String,
    secret_answer: String,
}

impl AccountRow {
    fn from_row(row: &sqlx::any::AnyRow) -> Self {
        let opt_str = |col: &str| {
            row.try_get::<Option<String>, _>(col)
                .ok()
                .flatten()
                .unwrap_or_default()
        };
        let opt_bool = |col: &str| {
            row.try_get::<i64, _>(col)
                .map(|v| v != 0)
                .or_else(|_| row.try_get::<bool, _>(col))
                .unwrap_or(false)
        };
        Self {
            id: row.try_get::<i64, _>("id").unwrap_or(0),
            username: opt_str("username"),
            username_lower: opt_str("username_lower"),
            offline_uuid: opt_str("offline_uuid"),
            mojang_uuid: opt_str("mojang_uuid"),
            password: opt_str("password"),
            premium: opt_bool("premium"),
            email: opt_str("email"),
            last_ip: opt_str("last_ip"),
            registration_ip: opt_str("registration_ip"),
            auto_login_enabled: opt_bool("auto_login_enabled"),
            auto_login_until: row
                .try_get::<Option<i64>, _>("auto_login_until")
                .ok()
                .flatten()
                .unwrap_or(0),
            last_seen: row
                .try_get::<Option<i64>, _>("last_seen")
                .ok()
                .flatten()
                .unwrap_or(0),
            registration_date: row
                .try_get::<Option<i64>, _>("registration_date")
                .ok()
                .flatten()
                .unwrap_or(0),
            total_logins: row
                .try_get::<Option<i64>, _>("total_logins")
                .ok()
                .flatten()
                .unwrap_or(0),
            failed_attempts: row
                .try_get::<Option<i64>, _>("failed_attempts")
                .ok()
                .flatten()
                .unwrap_or(0),
            settings: opt_str("settings"),
            totp_secret: opt_str("totp_secret"),
            secret_answer: opt_str("secret_answer"),
        }
    }

    fn to_effect(&self) -> Effect {
        AccountSnapshot {
            id: self.id,
            username: self.username.clone(),
            username_lower: self.username_lower.clone(),
            offline_uuid: self.offline_uuid.clone(),
            mojang_uuid: self.mojang_uuid.clone(),
            password: self.password.clone(),
            premium: self.premium,
            email: self.email.clone(),
            last_ip: self.last_ip.clone(),
            registration_ip: self.registration_ip.clone(),
            auto_login_enabled: self.auto_login_enabled,
            auto_login_until: self.auto_login_until,
            last_seen: self.last_seen,
            registration_date: self.registration_date,
            total_logins: self.total_logins,
            failed_attempts: self.failed_attempts,
            settings: self.settings.clone(),
            totp_secret: self.totp_secret.clone(),
            secret_answer: self.secret_answer.clone(),
        }
        .to_effect()
    }
}

fn opt_text_arg(args: &[Arg], index: usize) -> Option<&str> {
    let val = arg_text(args, index).trim();
    if val.is_empty() {
        None
    } else {
        Some(val)
    }
}

fn resolve_uuid(envelope: &Envelope, fallback_index: usize) -> String {
    if envelope.subject == Subject::ZERO {
        arg_text(&envelope.args, fallback_index).trim().to_owned()
    } else {
        envelope.subject.to_string()
    }
}

fn failed(seq: u64, error: StoreError) -> Decision {
    Decision::deny(seq, error.code()).with_effect(failure(error.code(), &error.to_string()))
}

fn generate_server_id() -> String {
    let bytes = Uuid::new_v4().into_bytes();
    let mut out = String::with_capacity(8);
    for pair in bytes.chunks_exact(2).take(8) {
        let idx = ((usize::from(pair[0]) << 8) | usize::from(pair[1])) % SERVER_ID_ALPHABET.len();
        out.push(char::from(SERVER_ID_ALPHABET[idx]));
    }
    out
}

/// Ensures optional upgrade columns exist when migrating an older `crafterslogin_accounts` schema.
pub async fn ensure_upgrade_columns(store: &Store) {
    let statements = [
        "ALTER TABLE crafterslogin_accounts ADD COLUMN totp_secret VARCHAR(32)",
        "ALTER TABLE crafterslogin_accounts ADD COLUMN secret_answer VARCHAR(255)",
    ];
    for sql in statements {
        let _ = sqlx::query(sql).execute(store.pool()).await;
    }
}

/// Executes one CraftersLogin database envelope against `store`.
pub async fn handle(store: &Store, envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let args = &envelope.args;

    match envelope.kind {
        event::ACCOUNT_CREATE => {
            let username = arg_text(args, 0).trim();
            if username.is_empty() {
                return Decision::deny(seq, "login.invalid-username")
                    .with_effect(failure("login.invalid-username", "username cannot be empty"));
            }
            let raw_lower = arg_text(args, 1).trim();
            let username_lower = if raw_lower.is_empty() {
                username.to_ascii_lowercase()
            } else {
                raw_lower.to_ascii_lowercase()
            };
            let offline_uuid = {
                let arg_uuid = arg_text(args, 2).trim();
                if arg_uuid.is_empty() {
                    envelope.subject.to_string()
                } else {
                    arg_uuid.to_owned()
                }
            };
            let mojang_uuid = opt_text_arg(args, 3);
            let password = opt_text_arg(args, 4);
            let premium = i64::from(arg_flag(args, 5));
            let email = opt_text_arg(args, 6);
            let last_ip = opt_text_arg(args, 7);
            let registration_ip = opt_text_arg(args, 8);
            let auto_login_enabled = i64::from(arg_flag(args, 9));
            let auto_login_until = arg_int(args, 10);
            let last_seen = arg_int(args, 11);
            let registration_date = arg_int(args, 12);
            let total_logins = arg_int(args, 13);
            let failed_attempts = arg_int(args, 14);
            let settings = opt_text_arg(args, 15);
            let totp_secret = opt_text_arg(args, 16);
            let secret_answer = opt_text_arg(args, 17);

            match sqlx::query(
                "INSERT INTO crafterslogin_accounts \
                 (username, username_lower, offline_uuid, mojang_uuid, password, premium, email, \
                  last_ip, registration_ip, auto_login_enabled, auto_login_until, last_seen, \
                  registration_date, total_logins, failed_attempts, settings, totp_secret, secret_answer) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            )
            .bind(username)
            .bind(&username_lower)
            .bind(&offline_uuid)
            .bind(mojang_uuid)
            .bind(password)
            .bind(premium)
            .bind(email)
            .bind(last_ip)
            .bind(registration_ip)
            .bind(auto_login_enabled)
            .bind(auto_login_until)
            .bind(last_seen)
            .bind(registration_date)
            .bind(total_logins)
            .bind(failed_attempts)
            .bind(settings)
            .bind(totp_secret)
            .bind(secret_answer)
            .execute(store.pool())
            .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(1), &offline_uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_UPDATE => {
            let username = arg_text(args, 0).trim();
            let raw_lower = arg_text(args, 1).trim();
            let username_lower = if raw_lower.is_empty() {
                username.to_ascii_lowercase()
            } else {
                raw_lower.to_ascii_lowercase()
            };
            let offline_uuid = {
                let arg_uuid = arg_text(args, 2).trim();
                if arg_uuid.is_empty() {
                    envelope.subject.to_string()
                } else {
                    arg_uuid.to_owned()
                }
            };
            let mojang_uuid = opt_text_arg(args, 3);
            let password = opt_text_arg(args, 4);
            let premium = i64::from(arg_flag(args, 5));
            let email = opt_text_arg(args, 6);
            let last_ip = opt_text_arg(args, 7);
            let registration_ip = opt_text_arg(args, 8);
            let auto_login_enabled = i64::from(arg_flag(args, 9));
            let auto_login_until = arg_int(args, 10);
            let last_seen = arg_int(args, 11);
            let registration_date = arg_int(args, 12);
            let total_logins = arg_int(args, 13);
            let failed_attempts = arg_int(args, 14);
            let settings = opt_text_arg(args, 15);
            let totp_secret = opt_text_arg(args, 16);
            let secret_answer = opt_text_arg(args, 17);

            match sqlx::query(
                "UPDATE crafterslogin_accounts SET \
                 username = ?, username_lower = ?, mojang_uuid = ?, password = ?, \
                 premium = ?, email = ?, last_ip = ?, registration_ip = ?, \
                 auto_login_enabled = ?, auto_login_until = ?, last_seen = ?, \
                 registration_date = ?, total_logins = ?, failed_attempts = ?, \
                 settings = ?, totp_secret = ?, secret_answer = ? \
                 WHERE offline_uuid = ? OR username_lower = ?",
            )
            .bind(username)
            .bind(&username_lower)
            .bind(mojang_uuid)
            .bind(password)
            .bind(premium)
            .bind(email)
            .bind(last_ip)
            .bind(registration_ip)
            .bind(auto_login_enabled)
            .bind(auto_login_until)
            .bind(last_seen)
            .bind(registration_date)
            .bind(total_logins)
            .bind(failed_attempts)
            .bind(settings)
            .bind(totp_secret)
            .bind(secret_answer)
            .bind(&offline_uuid)
            .bind(&username_lower)
            .execute(store.pool())
            .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), &offline_uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_DELETE => {
            let uuid = resolve_uuid(envelope, 0);
            match sqlx::query(
                "DELETE FROM crafterslogin_accounts WHERE offline_uuid = ? OR mojang_uuid = ?",
            )
            .bind(&uuid)
            .bind(&uuid)
            .execute(store.pool())
            .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), &uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_GET_BY_UUID => {
            let uuid = resolve_uuid(envelope, 0);
            match sqlx::query(
                "SELECT * FROM crafterslogin_accounts WHERE offline_uuid = ? OR mojang_uuid = ? LIMIT 1",
            )
            .bind(&uuid)
            .bind(&uuid)
            .fetch_optional(store.pool())
            .await
            {
                Ok(Some(row)) => Decision::allow(seq).with_effect(AccountRow::from_row(&row).to_effect()),
                Ok(None) => Decision::allow(seq),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_GET_BY_NAME => {
            let lower = arg_text(args, 0).trim().to_ascii_lowercase();
            if lower.is_empty() {
                return Decision::allow(seq);
            }
            match sqlx::query("SELECT * FROM crafterslogin_accounts WHERE username_lower = ? LIMIT 1")
                .bind(&lower)
                .fetch_optional(store.pool())
                .await
            {
                Ok(Some(row)) => Decision::allow(seq).with_effect(AccountRow::from_row(&row).to_effect()),
                Ok(None) => Decision::allow(seq),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_BY_IP => {
            let ip = arg_text(args, 0).trim();
            if ip.is_empty() {
                return Decision::allow(seq);
            }
            match sqlx::query(
                "SELECT * FROM crafterslogin_accounts \
                 WHERE registration_ip = ? OR last_ip = ? ORDER BY last_seen DESC LIMIT 50",
            )
            .bind(ip)
            .bind(ip)
            .fetch_all(store.pool())
            .await
            {
                Ok(rows) => {
                    let mut decision = Decision::allow(seq);
                    for row in rows {
                        decision = decision.with_effect(AccountRow::from_row(&row).to_effect());
                    }
                    decision
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_COUNT_BY_IP => {
            let ip = arg_text(args, 0).trim();
            if ip.is_empty() {
                return Decision::allow(seq).with_effect(ack(0, ""));
            }
            match sqlx::query_scalar::<_, i64>(
                "SELECT COUNT(*) FROM crafterslogin_accounts WHERE registration_ip = ? OR last_ip = ?",
            )
            .bind(ip)
            .bind(ip)
            .fetch_one(store.pool())
            .await
            {
                Ok(count) => Decision::allow(seq).with_effect(ack(count, ip)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_COUNTS => {
            let total = sqlx::query_scalar::<_, i64>("SELECT COUNT(*) FROM crafterslogin_accounts")
                .fetch_one(store.pool())
                .await;
            let premium = sqlx::query_scalar::<_, i64>(
                "SELECT COUNT(*) FROM crafterslogin_accounts WHERE premium = 1",
            )
            .fetch_one(store.pool())
            .await;
            let sessions =
                sqlx::query_scalar::<_, i64>("SELECT COUNT(*) FROM crafterslogin_sessions")
                    .fetch_one(store.pool())
                    .await;

            match (total, premium, sessions) {
                (Ok(t), Ok(p), Ok(s)) => Decision::allow(seq).with_effect(
                    Effect::new(effect::ACCOUNT_COUNTS)
                        .with_arg(Arg::Int(t))
                        .with_arg(Arg::Int(p))
                        .with_arg(Arg::Int(s)),
                ),
                (Err(e), _, _) | (_, Err(e), _) | (_, _, Err(e)) => {
                    failed(seq, StoreError::Database(e))
                }
            }
        }

        event::ACCOUNT_LIST_PAGE => {
            let limit = arg_int(args, 0).clamp(1, 50);
            let offset = arg_int(args, 1).max(0);
            match sqlx::query(
                "SELECT * FROM crafterslogin_accounts ORDER BY last_seen DESC LIMIT ? OFFSET ?",
            )
            .bind(limit)
            .bind(offset)
            .fetch_all(store.pool())
            .await
            {
                Ok(rows) => {
                    let mut decision = Decision::allow(seq);
                    for row in rows {
                        decision = decision.with_effect(AccountRow::from_row(&row).to_effect());
                    }
                    decision
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_INCREMENT_FAILED => {
            let uuid = resolve_uuid(envelope, 0);
            match sqlx::query(
                "UPDATE crafterslogin_accounts SET failed_attempts = failed_attempts + 1 \
                 WHERE offline_uuid = ? OR mojang_uuid = ?",
            )
            .bind(&uuid)
            .bind(&uuid)
            .execute(store.pool())
            .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), &uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_RESET_FAILED => {
            let uuid = resolve_uuid(envelope, 0);
            match sqlx::query(
                "UPDATE crafterslogin_accounts SET failed_attempts = 0 \
                 WHERE offline_uuid = ? OR mojang_uuid = ?",
            )
            .bind(&uuid)
            .bind(&uuid)
            .execute(store.pool())
            .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), &uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_UPDATE_LAST_SEEN => {
            let uuid = resolve_uuid(envelope, 0);
            let ip = arg_text(args, 1).trim();
            let now_ms = arg_int(args, 2);
            match sqlx::query(
                "UPDATE crafterslogin_accounts SET last_seen = ?, last_ip = ? \
                 WHERE offline_uuid = ? OR mojang_uuid = ?",
            )
            .bind(now_ms)
            .bind(ip)
            .bind(&uuid)
            .bind(&uuid)
            .execute(store.pool())
            .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), &uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_INCREMENT_LOGINS => {
            let uuid = resolve_uuid(envelope, 0);
            match sqlx::query(
                "UPDATE crafterslogin_accounts SET total_logins = total_logins + 1 \
                 WHERE offline_uuid = ? OR mojang_uuid = ?",
            )
            .bind(&uuid)
            .bind(&uuid)
            .execute(store.pool())
            .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), &uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::ACCOUNT_PURGE_INACTIVE => {
            let cutoff_ms = arg_int(args, 0);
            match sqlx::query("DELETE FROM crafterslogin_accounts WHERE last_seen < ?")
                .bind(cutoff_ms)
                .execute(store.pool())
                .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), "purged")),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::SESSION_CREATE => {
            let uuid = resolve_uuid(envelope, 0);
            let token = arg_text(args, 1).trim();
            let ip = arg_text(args, 2).trim();
            let created_at = arg_int(args, 3);
            let expires_at = arg_int(args, 4);

            match sqlx::query(schema::login_session_upsert(store.backend()))
                .bind(&uuid)
                .bind(token)
                .bind(ip)
                .bind(created_at)
                .bind(expires_at)
                .execute(store.pool())
                .await
            {
                Ok(_) => Decision::allow(seq).with_effect(ack(1, &uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::SESSION_DELETE => {
            let uuid = resolve_uuid(envelope, 0);
            match sqlx::query("DELETE FROM crafterslogin_sessions WHERE uuid = ?")
                .bind(&uuid)
                .execute(store.pool())
                .await
            {
                Ok(res) => Decision::allow(seq)
                    .with_effect(ack(i64::try_from(res.rows_affected()).unwrap_or(0), &uuid)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::SESSION_GET => {
            let uuid = resolve_uuid(envelope, 0);
            let now_ms = arg_int(args, 1);
            match sqlx::query(
                "SELECT uuid, session_token, ip, created_at, expires_at \
                 FROM crafterslogin_sessions WHERE uuid = ? AND expires_at > ? LIMIT 1",
            )
            .bind(&uuid)
            .bind(now_ms)
            .fetch_optional(store.pool())
            .await
            {
                Ok(Some(row)) => {
                    let snap = SessionSnapshot {
                        uuid: row
                            .try_get::<String, _>("uuid")
                            .unwrap_or_else(|_| uuid.clone()),
                        session_token: row.try_get::<String, _>("session_token").unwrap_or_default(),
                        ip: row.try_get::<String, _>("ip").unwrap_or_default(),
                        created_at: row.try_get::<i64, _>("created_at").unwrap_or(0),
                        expires_at: row.try_get::<i64, _>("expires_at").unwrap_or(0),
                    };
                    Decision::allow(seq).with_effect(snap.to_effect())
                }
                Ok(None) => Decision::allow(seq),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::SERVER_ID_GET_OR_CREATE => {
            let now_ms = arg_int(args, 0);
            match sqlx::query_scalar::<_, String>(
                "SELECT meta_value FROM crafterslogin_meta WHERE meta_key = ?",
            )
            .bind(SERVER_ID_KEY)
            .fetch_optional(store.pool())
            .await
            {
                Ok(Some(existing)) if !existing.trim().is_empty() => {
                    Decision::allow(seq).with_effect(ack(0, existing.trim()))
                }
                Ok(_) => {
                    let candidate = generate_server_id();
                    if let Err(e) = sqlx::query(schema::login_meta_insert_ignore(store.backend()))
                        .bind(SERVER_ID_KEY)
                        .bind(&candidate)
                        .bind(now_ms)
                        .execute(store.pool())
                        .await
                    {
                        return failed(seq, StoreError::Database(e));
                    }
                    match sqlx::query_scalar::<_, String>(
                        "SELECT meta_value FROM crafterslogin_meta WHERE meta_key = ?",
                    )
                    .bind(SERVER_ID_KEY)
                    .fetch_one(store.pool())
                    .await
                    {
                        Ok(resolved) => Decision::allow(seq).with_effect(ack(1, resolved.trim())),
                        Err(e) => failed(seq, StoreError::Database(e)),
                    }
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PREMIUM_SET => {
            let username = arg_text(args, 0).trim().to_ascii_lowercase();
            let mojang_uuid = opt_text_arg(args, 1);
            let enabled = i64::from(arg_flag(args, 2));
            let now_ms = arg_int(args, 3);
            if username.is_empty() {
                return Decision::deny(seq, "login.invalid-username")
                    .with_effect(failure("login.invalid-username", "username cannot be empty"));
            }
            match sqlx::query(schema::login_premium_upsert(store.backend()))
                .bind(&username)
                .bind(mojang_uuid)
                .bind(enabled)
                .bind(now_ms)
                .execute(store.pool())
                .await
            {
                Ok(_) => Decision::allow(seq).with_effect(ack(enabled, &username)),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PREMIUM_GET => {
            let username = arg_text(args, 0).trim().to_ascii_lowercase();
            if username.is_empty() {
                return Decision::allow(seq);
            }
            let row = sqlx::query("SELECT enabled, mojang_uuid FROM premium_users WHERE username = ?")
                .bind(&username)
                .fetch_optional(store.pool())
                .await;
            match row {
                Ok(Some(r)) => {
                    let enabled = r
                        .try_get::<i64, _>("enabled")
                        .map(|v| v != 0)
                        .or_else(|_| r.try_get::<bool, _>("enabled"))
                        .unwrap_or(false);
                    let mojang_uuid = r
                        .try_get::<Option<String>, _>("mojang_uuid")
                        .ok()
                        .flatten()
                        .unwrap_or_default();
                    Decision::allow(seq).with_effect(
                        Effect::new(effect::PREMIUM_INFO)
                            .with_arg(Arg::Int(i64::from(enabled)))
                            .with_arg(Arg::Text(mojang_uuid)),
                    )
                }
                Ok(None) => Decision::allow(seq).with_effect(
                    Effect::new(effect::PREMIUM_INFO)
                        .with_arg(Arg::Int(0))
                        .with_arg(Arg::Text(String::new())),
                ),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        _ => Decision::allow(seq),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sqlite_config;

    #[tokio::test]
    async fn server_id_is_generated_once_and_persists() {
        let dir = std::env::temp_dir().join(format!("gate-login-sid-{}", std::process::id()));
        let store = Store::connect(&sqlite_config(dir.join("login.db")))
            .await
            .expect("connect");
        store.migrate().await.expect("migrate");

        let create_env = Envelope::new(1, event::SERVER_ID_GET_OR_CREATE, Subject::ZERO)
            .with_arg(Arg::Int(1_700_000_000_000));
        let first = handle(&store, &create_env).await;
        assert!(first.is_allowed());
        let first_id = first.effects[0].args[1].as_text().expect("server id").to_owned();
        assert_eq!(first_id.len(), 8);
        assert!(first_id.chars().all(|c| c.is_ascii_uppercase() || c.is_ascii_digit()));

        let second = handle(&store, &create_env).await;
        assert_eq!(second.effects[0].args[1].as_text(), Some(first_id.as_str()));

        store.close().await;
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn accounts_and_sessions_roundtrip() {
        let dir = std::env::temp_dir().join(format!("gate-login-acc-{}", std::process::id()));
        let store = Store::connect(&sqlite_config(dir.join("login.db")))
            .await
            .expect("connect");
        store.migrate().await.expect("migrate");

        let uid = Uuid::new_v4();
        let create_env = Envelope::new(1, event::ACCOUNT_CREATE, Subject::from_bytes(*uid.as_bytes()))
            .with_arg(Arg::Text("Steve".to_owned()))
            .with_arg(Arg::Text("steve".to_owned()))
            .with_arg(Arg::Text(uid.to_string()))
            .with_arg(Arg::Text(String::new()))
            .with_arg(Arg::Text("$2a$10$hash".to_owned()))
            .with_arg(Arg::Int(0))
            .with_arg(Arg::Text("steve@example.com".to_owned()))
            .with_arg(Arg::Text("127.0.0.1".to_owned()))
            .with_arg(Arg::Text("127.0.0.1".to_owned()))
            .with_arg(Arg::Int(0))
            .with_arg(Arg::Int(0))
            .with_arg(Arg::Int(1000))
            .with_arg(Arg::Int(1000))
            .with_arg(Arg::Int(0))
            .with_arg(Arg::Int(0))
            .with_arg(Arg::Text(String::new()))
            .with_arg(Arg::Text(String::new()))
            .with_arg(Arg::Text(String::new()));
        assert!(handle(&store, &create_env).await.is_allowed());

        let get_env = Envelope::new(2, event::ACCOUNT_GET_BY_NAME, Subject::ZERO)
            .with_arg(Arg::Text("STEVE".to_owned()));
        let found = handle(&store, &get_env).await;
        assert_eq!(found.effects.len(), 1);
        assert_eq!(found.effects[0].args[1].as_text(), Some("Steve"));

        let sess_env = Envelope::new(3, event::SESSION_CREATE, Subject::from_bytes(*uid.as_bytes()))
            .with_arg(Arg::Text(uid.to_string()))
            .with_arg(Arg::Text("tok-1".to_owned()))
            .with_arg(Arg::Text("127.0.0.1".to_owned()))
            .with_arg(Arg::Int(1000))
            .with_arg(Arg::Int(5000));
        assert!(handle(&store, &sess_env).await.is_allowed());

        let get_sess = Envelope::new(4, event::SESSION_GET, Subject::from_bytes(*uid.as_bytes()))
            .with_arg(Arg::Text(uid.to_string()))
            .with_arg(Arg::Int(2000));
        assert_eq!(handle(&store, &get_sess).await.effects.len(), 1);

        store.close().await;
        let _ = std::fs::remove_dir_all(&dir);
    }
}
