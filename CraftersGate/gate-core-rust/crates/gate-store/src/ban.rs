//! SQLite/MySQL persistence for CraftersBan.

use sqlx::Row;

use gate_protocol::ban::{
    ack, arg_int, arg_text, effect, event, failure, punishment_type, PunishmentSnapshot,
};
use gate_protocol::wire::{Arg, Decision, Effect, Envelope, Subject};

use crate::{schema, Backend, Store, StoreError};

#[derive(Clone, Debug)]
pub struct PunishmentRow {
    pub id: i64,
    pub type_id: i64,
    pub uuid: String,
    pub name: String,
    pub ip: String,
    pub kind: String,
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

impl PunishmentRow {
    fn from_row(row: &sqlx::any::AnyRow) -> Self {
        Self {
            id: row.try_get::<i64, _>("id").unwrap_or(0),
            type_id: row.try_get::<i64, _>("type_id").unwrap_or(0),
            uuid: row.try_get::<Option<String>, _>("uuid").ok().flatten().unwrap_or_default(),
            name: row.try_get::<Option<String>, _>("name").ok().flatten().unwrap_or_default(),
            ip: row.try_get::<Option<String>, _>("ip").ok().flatten().unwrap_or_default(),
            kind: row.try_get::<String, _>("type").unwrap_or_default(),
            reason: row.try_get::<Option<String>, _>("reason").ok().flatten().unwrap_or_default(),
            staff_uuid: row.try_get::<Option<String>, _>("staff_uuid").ok().flatten().unwrap_or_default(),
            staff_name: row.try_get::<Option<String>, _>("staff_name").ok().flatten().unwrap_or_default(),
            server: row.try_get::<Option<String>, _>("server").ok().flatten().unwrap_or_default(),
            duration: row.try_get::<i64, _>("duration").unwrap_or(0),
            start_time: row.try_get::<i64, _>("start_time").unwrap_or(0),
            end_time: row.try_get::<i64, _>("end_time").unwrap_or(0),
            active: row
                .try_get::<i64, _>("active")
                .or_else(|_| row.try_get::<bool, _>("active").map(i64::from))
                .unwrap_or(0),
            silent: row
                .try_get::<i64, _>("silent")
                .or_else(|_| row.try_get::<bool, _>("silent").map(i64::from))
                .unwrap_or(0),
            removed_by: row.try_get::<Option<String>, _>("removed_by").ok().flatten().unwrap_or_default(),
            removed_at: row.try_get::<Option<i64>, _>("removed_at").ok().flatten().unwrap_or(0),
        }
    }

    fn to_effect(&self) -> Effect {
        PunishmentSnapshot {
            id: self.id,
            type_id: self.type_id,
            type_code: punishment_type::from_str(&self.kind),
            uuid: self.uuid.clone(),
            name: self.name.clone(),
            ip: self.ip.clone(),
            reason: self.reason.clone(),
            staff_uuid: self.staff_uuid.clone(),
            staff_name: self.staff_name.clone(),
            server: self.server.clone(),
            duration: self.duration,
            start_time: self.start_time,
            end_time: self.end_time,
            active: self.active,
            silent: self.silent,
            removed_by: self.removed_by.clone(),
            removed_at: self.removed_at,
        }
        .to_effect()
    }
}

fn paged_records_decision(
    seq: u64,
    page: i64,
    page_size: i64,
    total_res: Result<i64, sqlx::Error>,
    rows_res: Result<Vec<sqlx::any::AnyRow>, sqlx::Error>,
) -> Decision {
    match (total_res, rows_res) {
        (Ok(total), Ok(rows)) => {
            let total_pages = ((total + page_size - 1) / page_size).max(1);
            let mut decision = Decision::allow(seq)
                .with_effect(page_effect(page, total_pages, total, page_size));
            for row in rows {
                decision = decision.with_effect(PunishmentRow::from_row(&row).to_effect());
            }
            decision
        }
        (Err(e), _) | (_, Err(e)) => failed(seq, StoreError::Database(e)),
    }
}

fn resolve_actor_uuid(envelope: &Envelope, fallback_arg_index: usize) -> String {
    if envelope.subject == Subject::ZERO {
        arg_text(&envelope.args, fallback_arg_index).to_owned()
    } else {
        envelope.subject.to_string()
    }
}

fn page_effect(page: i64, total_pages: i64, total_items: i64, page_size: i64) -> Effect {
    Effect::new(effect::BAN_PAGE)
        .with_arg(Arg::Int(page))
        .with_arg(Arg::Int(total_pages))
        .with_arg(Arg::Int(total_items))
        .with_arg(Arg::Int(page_size))
}

fn player_data_effect(uuid: &str, name: &str, ip: &str, last_seen: i64) -> Effect {
    Effect::new(effect::PLAYER_DATA)
        .with_arg(Arg::Text(uuid.to_owned()))
        .with_arg(Arg::Text(name.to_owned()))
        .with_arg(Arg::Text(ip.to_owned()))
        .with_arg(Arg::Int(last_seen))
}

fn failed(seq: u64, error: StoreError) -> Decision {
    Decision::deny(seq, error.code()).with_effect(failure(error.code(), &error.to_string()))
}

fn ban_counter_key(kind: &str, permanent: bool) -> &'static str {
    match kind {
        "BAN" => {
            if permanent {
                "cb_ban_perm"
            } else {
                "cb_ban_temp"
            }
        }
        "IP_BAN" => {
            if permanent {
                "cb_ip_ban_perm"
            } else {
                "cb_ip_ban_temp"
            }
        }
        "MUTE" => {
            if permanent {
                "cb_mute_perm"
            } else {
                "cb_mute_temp"
            }
        }
        "IP_MUTE" => {
            if permanent {
                "cb_ip_mute_perm"
            } else {
                "cb_ip_mute_temp"
            }
        }
        "WARN" => "cb_warn",
        "KICK" => "cb_kick",
        _ => "cb_other",
    }
}

fn revoke_counter_key(kind: &str) -> &'static str {
    match kind {
        "BAN" | "IP_BAN" => "cb_unban",
        "MUTE" | "IP_MUTE" => "cb_unmute",
        "WARN" => "cb_unwarn",
        _ => "cb_unban",
    }
}

async fn max_existing_type_id(
    store: &Store,
    kind: &str,
    permanent: bool,
) -> Result<i64, StoreError> {
    let uses_duration_split = matches!(kind, "BAN" | "IP_BAN" | "MUTE" | "IP_MUTE");
    let sql = if !uses_duration_split {
        "SELECT COALESCE(MAX(type_id), 0) FROM craftersban_punishments WHERE type = ?"
    } else if permanent {
        "SELECT COALESCE(MAX(type_id), 0) FROM craftersban_punishments WHERE type = ? AND duration = -1"
    } else {
        "SELECT COALESCE(MAX(type_id), 0) FROM craftersban_punishments WHERE type = ? AND duration != -1"
    };
    let current_max: i64 = sqlx::query_scalar(sql)
        .bind(kind)
        .fetch_one(store.pool())
        .await?;
    Ok(current_max)
}

async fn ensure_counter_seeded(store: &Store, key: &str, initial: i64) -> Result<(), StoreError> {
    let sql = match store.backend() {
        Backend::MySql => "INSERT IGNORE INTO gate_counters (name, value) VALUES (?, ?)",
        Backend::Sqlite => "INSERT OR IGNORE INTO gate_counters (name, value) VALUES (?, ?)",
    };
    sqlx::query(sql)
        .bind(key)
        .bind(initial)
        .execute(store.pool())
        .await?;
    Ok(())
}

async fn increment_counter(store: &Store, key: &str) -> Result<i64, StoreError> {
    sqlx::query("UPDATE gate_counters SET value = value + 1 WHERE name = ?")
        .bind(key)
        .execute(store.pool())
        .await?;
    let val: i64 = sqlx::query_scalar("SELECT value FROM gate_counters WHERE name = ?")
        .bind(key)
        .fetch_one(store.pool())
        .await?;
    Ok(val)
}

async fn allocate_type_id(
    store: &Store,
    kind: &str,
    permanent: bool,
) -> Result<i64, StoreError> {
    let key = ban_counter_key(kind, permanent);
    let max_existing = max_existing_type_id(store, kind, permanent).await?;
    ensure_counter_seeded(store, key, max_existing).await?;
    let allocated = increment_counter(store, key).await?;
    Ok(allocated.max(max_existing + 1))
}

async fn allocate_revoke_id(store: &Store, kind: &str) -> Result<i64, StoreError> {
    let key = revoke_counter_key(kind);
    ensure_counter_seeded(store, key, 0).await?;
    increment_counter(store, key).await
}

async fn next_type_id(store: &Store, kind: &str, permanent: bool) -> Result<i64, StoreError> {
    let key = ban_counter_key(kind, permanent);
    let max_existing = max_existing_type_id(store, kind, permanent).await?;
    let counter_val: Option<i64> =
        sqlx::query_scalar("SELECT value FROM gate_counters WHERE name = ?")
            .bind(key)
            .fetch_optional(store.pool())
            .await?;
    Ok(counter_val.unwrap_or(0).max(max_existing) + 1)
}

async fn scalar_count(store: &Store, sql: &str) -> Result<i64, StoreError> {
    let count: i64 = sqlx::query_scalar(sql).fetch_one(store.pool()).await?;
    Ok(count)
}

/// Evaluates one CraftersBan database envelope.
pub async fn handle(store: &Store, envelope: &Envelope) -> Decision {
    let seq = envelope.seq;
    let args = &envelope.args;

    match envelope.kind {
        event::PUNISH_APPLY => {
            let type_code = arg_int(args, 0);
            let Some(kind_str) = punishment_type::as_str(type_code) else {
                return Decision::deny(seq, "ban.invalid-type")
                    .with_effect(failure("ban.invalid-type", "unknown punishment type"));
            };
            let target_uuid = if envelope.subject == Subject::ZERO {
                String::new()
            } else {
                envelope.subject.to_string()
            };
            let target_name = arg_text(args, 1);
            let ip = arg_text(args, 2);
            let reason = arg_text(args, 3);
            let staff_uuid = arg_text(args, 4);
            let staff_name = arg_text(args, 5);
            let server = arg_text(args, 6);
            let duration = arg_int(args, 7);
            let now = arg_int(args, 8);
            let silent = i64::from(arg_int(args, 9) != 0);

            let permanent = duration == -1;
            let end_time = if permanent { -1 } else { now.saturating_add(duration) };
            let active = i64::from(type_code != punishment_type::KICK);

            let type_id = match allocate_type_id(store, kind_str, permanent).await {
                Ok(id) => id,
                Err(e) => return failed(seq, e),
            };

            let res = sqlx::query(
                "INSERT INTO craftersban_punishments \
                 (type_id, uuid, name, ip, type, reason, staff_uuid, staff_name, server, duration, start_time, end_time, active, silent) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            )
            .bind(type_id)
            .bind(if target_uuid.is_empty() { None::<&str> } else { Some(target_uuid.as_str()) })
            .bind(target_name)
            .bind(if ip.is_empty() { None::<&str> } else { Some(ip) })
            .bind(kind_str)
            .bind(reason)
            .bind(if staff_uuid.is_empty() { None::<&str> } else { Some(staff_uuid) })
            .bind(staff_name)
            .bind(server)
            .bind(duration)
            .bind(now)
            .bind(end_time)
            .bind(active)
            .bind(silent)
            .execute(store.pool())
            .await;

            match res {
                Ok(done) => {
                    let mut id = done.last_insert_id().unwrap_or(0);
                    if id <= 0 {
                        id = scalar_count(
                            store,
                            "SELECT COALESCE(MAX(id), 0) FROM craftersban_punishments",
                        )
                        .await
                        .unwrap_or(0);
                    }
                    let row = PunishmentRow {
                        id,
                        type_id,
                        uuid: target_uuid,
                        name: target_name.to_owned(),
                        ip: ip.to_owned(),
                        kind: kind_str.to_owned(),
                        reason: reason.to_owned(),
                        staff_uuid: staff_uuid.to_owned(),
                        staff_name: staff_name.to_owned(),
                        server: server.to_owned(),
                        duration,
                        start_time: now,
                        end_time,
                        active,
                        silent,
                        removed_by: String::new(),
                        removed_at: 0,
                    };
                    Decision::allow(seq)
                        .with_effect(row.to_effect())
                        .with_effect(ack("ban.applied", id, type_id))
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_DEACTIVATE => {
            let id = arg_int(args, 0);
            let removed_by = arg_text(args, 1);
            let now = arg_int(args, 3);
            let existing_kind: Option<String> = sqlx::query_scalar(
                "SELECT type FROM craftersban_punishments WHERE id = ? AND active = 1",
            )
            .bind(id)
            .fetch_optional(store.pool())
            .await
            .ok()
            .flatten();

            match sqlx::query(
                "UPDATE craftersban_punishments SET active = 0, removed_by = ?, removed_at = ? WHERE id = ?",
            )
            .bind(if removed_by.is_empty() { None::<&str> } else { Some(removed_by) })
            .bind(now)
            .bind(id)
            .execute(store.pool())
            .await
            {
                Ok(done) => {
                    let rev_id = if done.rows_affected() > 0 {
                        if let Some(kind_str) = existing_kind.as_deref() {
                            allocate_revoke_id(store, kind_str).await.unwrap_or(0)
                        } else {
                            0
                        }
                    } else {
                        0
                    };
                    Decision::allow(seq).with_effect(ack("ban.deactivated", id, rev_id))
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_DEACTIVATE_ACTIVE => {
            let type_code = arg_int(args, 0);
            let Some(kind_str) = punishment_type::as_str(type_code) else {
                return Decision::deny(seq, "ban.invalid-type");
            };
            let ip = arg_text(args, 1);
            let removed_by = arg_text(args, 2);
            let now = arg_int(args, 4);
            let uuid_str = envelope.subject.to_string();

            let res = if !ip.is_empty() && matches!(type_code, punishment_type::IP_BAN | punishment_type::IP_MUTE) {
                sqlx::query(
                    "UPDATE craftersban_punishments SET active = 0, removed_by = ?, removed_at = ? \
                     WHERE ip = ? AND type = ? AND active = 1",
                )
                .bind(if removed_by.is_empty() { None::<&str> } else { Some(removed_by) })
                .bind(now)
                .bind(ip)
                .bind(kind_str)
                .execute(store.pool())
                .await
            } else {
                sqlx::query(
                    "UPDATE craftersban_punishments SET active = 0, removed_by = ?, removed_at = ? \
                     WHERE uuid = ? AND type = ? AND active = 1",
                )
                .bind(if removed_by.is_empty() { None::<&str> } else { Some(removed_by) })
                .bind(now)
                .bind(&uuid_str)
                .bind(kind_str)
                .execute(store.pool())
                .await
            };

            match res {
                Ok(done) => {
                    let rev_id = if done.rows_affected() > 0 {
                        allocate_revoke_id(store, kind_str).await.unwrap_or(0)
                    } else {
                        0
                    };
                    Decision::allow(seq).with_effect(ack(
                        "ban.deactivated-active",
                        done.rows_affected() as i64,
                        rev_id,
                    ))
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_GET_ACTIVE => {
            let type_code = arg_int(args, 0);
            let Some(kind_str) = punishment_type::as_str(type_code) else {
                return Decision::deny(seq, "ban.invalid-type");
            };
            let ip = arg_text(args, 1);
            let now = arg_int(args, 2);

            let row_res = if !ip.is_empty() && matches!(type_code, punishment_type::IP_BAN | punishment_type::IP_MUTE) {
                sqlx::query(
                    "SELECT * FROM craftersban_punishments \
                     WHERE ip = ? AND type = ? AND active = 1 AND (end_time = -1 OR end_time > ?) \
                     ORDER BY id DESC LIMIT 1",
                )
                .bind(ip)
                .bind(kind_str)
                .bind(now)
                .fetch_optional(store.pool())
                .await
            } else {
                sqlx::query(
                    "SELECT * FROM craftersban_punishments \
                     WHERE uuid = ? AND type = ? AND active = 1 AND (end_time = -1 OR end_time > ?) \
                     ORDER BY id DESC LIMIT 1",
                )
                .bind(envelope.subject.to_string())
                .bind(kind_str)
                .bind(now)
                .fetch_optional(store.pool())
                .await
            };

            match row_res {
                Ok(Some(row)) => {
                    Decision::allow(seq).with_effect(PunishmentRow::from_row(&row).to_effect())
                }
                Ok(None) => Decision::allow(seq),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_GET_BY_ID => {
            let id = arg_int(args, 0);
            match sqlx::query("SELECT * FROM craftersban_punishments WHERE id = ? LIMIT 1")
                .bind(id)
                .fetch_optional(store.pool())
                .await
            {
                Ok(Some(row)) => {
                    Decision::allow(seq).with_effect(PunishmentRow::from_row(&row).to_effect())
                }
                Ok(None) => Decision::allow(seq),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_HISTORY => {
            let type_filter = arg_int(args, 0);
            let page = arg_int(args, 1).max(0);
            let page_size = arg_int(args, 2).clamp(1, 500);
            let offset = page * page_size;
            let uuid_str = envelope.subject.to_string();

            let (total_res, rows_res) = if let Some(kind_str) = punishment_type::as_str(type_filter) {
                let total: Result<i64, _> = sqlx::query_scalar(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = ?",
                )
                .bind(&uuid_str)
                .bind(kind_str)
                .fetch_one(store.pool())
                .await;
                let rows = sqlx::query(
                    "SELECT * FROM craftersban_punishments WHERE uuid = ? AND type = ? \
                     ORDER BY id DESC LIMIT ? OFFSET ?",
                )
                .bind(&uuid_str)
                .bind(kind_str)
                .bind(page_size)
                .bind(offset)
                .fetch_all(store.pool())
                .await;
                (total, rows)
            } else {
                let total: Result<i64, _> = sqlx::query_scalar(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ?",
                )
                .bind(&uuid_str)
                .fetch_one(store.pool())
                .await;
                let rows = sqlx::query(
                    "SELECT * FROM craftersban_punishments WHERE uuid = ? \
                     ORDER BY id DESC LIMIT ? OFFSET ?",
                )
                .bind(&uuid_str)
                .bind(page_size)
                .bind(offset)
                .fetch_all(store.pool())
                .await;
                (total, rows)
            };

            paged_records_decision(seq, page, page_size, total_res, rows_res)
        }

        event::PUNISH_ACTIVE_LIST => {
            let type_code = arg_int(args, 0);
            let Some(kind_str) = punishment_type::as_str(type_code) else {
                return Decision::deny(seq, "ban.invalid-type");
            };
            let page = arg_int(args, 1).max(0);
            let page_size = arg_int(args, 2).clamp(1, 50);
            let now = arg_int(args, 3);
            let offset = page * page_size;

            let total_res: Result<i64, _> = sqlx::query_scalar(
                "SELECT COUNT(*) FROM craftersban_punishments \
                 WHERE type = ? AND active = 1 AND (end_time = -1 OR end_time > ?)",
            )
            .bind(kind_str)
            .bind(now)
            .fetch_one(store.pool())
            .await;

            let rows_res = sqlx::query(
                "SELECT * FROM craftersban_punishments \
                 WHERE type = ? AND active = 1 AND (end_time = -1 OR end_time > ?) \
                 ORDER BY id DESC LIMIT ? OFFSET ?",
            )
            .bind(kind_str)
            .bind(now)
            .bind(page_size)
            .bind(offset)
            .fetch_all(store.pool())
            .await;

            paged_records_decision(seq, page, page_size, total_res, rows_res)
        }

        event::PUNISH_EXPIRE_SCAN => {
            let now = arg_int(args, 0);
            match sqlx::query(
                "UPDATE craftersban_punishments SET active = 0 \
                 WHERE active = 1 AND end_time != -1 AND end_time <= ?",
            )
            .bind(now)
            .execute(store.pool())
            .await
            {
                Ok(done) => Decision::allow(seq).with_effect(ack(
                    "ban.expired-scan",
                    done.rows_affected() as i64,
                    0,
                )),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_STATS => {
            let target_uuid = arg_text(args, 0);
            let total = match scalar_count(store, "SELECT COUNT(*) FROM craftersban_punishments").await {
                Ok(v) => v,
                Err(e) => return failed(seq, e),
            };
            let perm_bans = match scalar_count(
                store,
                "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'BAN' AND duration = -1",
            )
            .await
            {
                Ok(v) => v,
                Err(e) => return failed(seq, e),
            };
            let temp_bans = match scalar_count(
                store,
                "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'BAN' AND duration != -1",
            )
            .await
            {
                Ok(v) => v,
                Err(e) => return failed(seq, e),
            };
            let ip_bans = match scalar_count(
                store,
                "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'IP_BAN'",
            )
            .await
            {
                Ok(v) => v,
                Err(e) => return failed(seq, e),
            };

            let (p_total, p_perm, p_temp, p_ip, p_warns, p_mutes, p_kicks) = if target_uuid.is_empty() {
                (0, 0, 0, 0, 0, 0, 0)
            } else {
                let p_total = sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ?",
                )
                .bind(target_uuid)
                .fetch_one(store.pool())
                .await
                .unwrap_or(0);
                let p_perm = sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = 'BAN' AND duration = -1",
                )
                .bind(target_uuid)
                .fetch_one(store.pool())
                .await
                .unwrap_or(0);
                let p_temp = sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = 'BAN' AND duration != -1",
                )
                .bind(target_uuid)
                .fetch_one(store.pool())
                .await
                .unwrap_or(0);
                let p_ip = sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = 'IP_BAN'",
                )
                .bind(target_uuid)
                .fetch_one(store.pool())
                .await
                .unwrap_or(0);
                let p_warns = sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = 'WARN'",
                )
                .bind(target_uuid)
                .fetch_one(store.pool())
                .await
                .unwrap_or(0);
                let p_mutes = sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = 'MUTE'",
                )
                .bind(target_uuid)
                .fetch_one(store.pool())
                .await
                .unwrap_or(0);
                let p_kicks = sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = 'KICK'",
                )
                .bind(target_uuid)
                .fetch_one(store.pool())
                .await
                .unwrap_or(0);
                (p_total, p_perm, p_temp, p_ip, p_warns, p_mutes, p_kicks)
            };

            let active_bans = scalar_count(
                store,
                "SELECT COUNT(*) FROM craftersban_punishments WHERE (type = 'BAN' OR type = 'IP_BAN') AND active = 1",
            )
            .await
            .unwrap_or(0);
            let total_mutes = scalar_count(
                store,
                "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'MUTE' OR type = 'IP_MUTE'",
            )
            .await
            .unwrap_or(0);
            let total_warns = scalar_count(
                store,
                "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'WARN'",
            )
            .await
            .unwrap_or(0);
            let total_kicks = scalar_count(
                store,
                "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'KICK'",
            )
            .await
            .unwrap_or(0);
            let total_unbans = scalar_count(
                store,
                "SELECT COALESCE(MAX(value), 0) FROM gate_counters WHERE name = 'cb_unban'",
            )
            .await
            .unwrap_or(0);

            Decision::allow(seq).with_effect(
                Effect::new(effect::BAN_STATS)
                    .with_arg(Arg::Int(total))
                    .with_arg(Arg::Int(perm_bans))
                    .with_arg(Arg::Int(temp_bans))
                    .with_arg(Arg::Int(ip_bans))
                    .with_arg(Arg::Int(p_total))
                    .with_arg(Arg::Int(p_perm))
                    .with_arg(Arg::Int(p_temp))
                    .with_arg(Arg::Int(p_ip))
                    .with_arg(Arg::Int(p_warns))
                    .with_arg(Arg::Int(p_mutes))
                    .with_arg(Arg::Int(p_kicks))
                    .with_arg(Arg::Int(active_bans))
                    .with_arg(Arg::Int(total_mutes))
                    .with_arg(Arg::Int(total_warns))
                    .with_arg(Arg::Int(total_kicks))
                    .with_arg(Arg::Int(total_unbans)),
            )
        }

        event::PLAYER_IP_UPSERT => {
            let name = arg_text(args, 0);
            let ip = arg_text(args, 1);
            let now = arg_int(args, 2);
            let uuid = envelope.subject.to_string();

            match sqlx::query(schema::player_ip_upsert(store.backend()))
                .bind(&uuid)
                .bind(name)
                .bind(ip)
                .bind(now)
                .execute(store.pool())
                .await
            {
                Ok(_) => Decision::allow(seq),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PLAYER_GET_DATA => {
            let name = arg_text(args, 0);
            let row_res = if envelope.subject != Subject::ZERO {
                sqlx::query(
                    "SELECT uuid, name, ip, last_seen FROM craftersban_player_ips \
                     WHERE uuid = ? ORDER BY last_seen DESC LIMIT 1",
                )
                .bind(envelope.subject.to_string())
                .fetch_optional(store.pool())
                .await
            } else {
                sqlx::query(
                    "SELECT uuid, name, ip, last_seen FROM craftersban_player_ips \
                     WHERE LOWER(name) = LOWER(?) ORDER BY last_seen DESC LIMIT 1",
                )
                .bind(name)
                .fetch_optional(store.pool())
                .await
            };

            match row_res {
                Ok(Some(row)) => {
                    let uuid: String = row.try_get("uuid").unwrap_or_default();
                    let name: String = row.try_get("name").unwrap_or_default();
                    let ip: String = row.try_get("ip").unwrap_or_default();
                    let last_seen: i64 = row.try_get("last_seen").unwrap_or(0);
                    Decision::allow(seq).with_effect(player_data_effect(&uuid, &name, &ip, last_seen))
                }
                Ok(None) => {
                    let pun_res = if envelope.subject != Subject::ZERO {
                        sqlx::query(
                            "SELECT uuid, name, ip, start_time FROM craftersban_punishments \
                             WHERE uuid = ? ORDER BY id DESC LIMIT 1",
                        )
                        .bind(envelope.subject.to_string())
                        .fetch_optional(store.pool())
                        .await
                    } else {
                        sqlx::query(
                            "SELECT uuid, name, ip, start_time FROM craftersban_punishments \
                             WHERE LOWER(name) = LOWER(?) ORDER BY id DESC LIMIT 1",
                        )
                        .bind(name)
                        .fetch_optional(store.pool())
                        .await
                    };
                    match pun_res {
                        Ok(Some(row)) => {
                            let uuid: String = row.try_get("uuid").unwrap_or_default();
                            let name: String = row.try_get("name").unwrap_or_default();
                            let ip: String = row.try_get("ip").unwrap_or_default();
                            let seen: i64 = row.try_get("start_time").unwrap_or(0);
                            Decision::allow(seq)
                                .with_effect(player_data_effect(&uuid, &name, &ip, seen))
                        }
                        Ok(None) => Decision::allow(seq),
                        Err(e) => failed(seq, StoreError::Database(e)),
                    }
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PLAYER_ALTS => {
            let ip = arg_text(args, 0);
            let rows_res = if !ip.is_empty() {
                sqlx::query(
                    "SELECT uuid, name, ip, MAX(last_seen) AS last_seen \
                     FROM craftersban_player_ips WHERE ip = ? GROUP BY uuid, name, ip \
                     ORDER BY last_seen DESC",
                )
                .bind(ip)
                .fetch_all(store.pool())
                .await
            } else {
                sqlx::query(
                    "SELECT DISTINCT p2.uuid, p2.name, p2.ip, p2.last_seen \
                     FROM craftersban_player_ips p1 \
                     JOIN craftersban_player_ips p2 ON p1.ip = p2.ip \
                     WHERE p1.uuid = ? ORDER BY p2.last_seen DESC",
                )
                .bind(envelope.subject.to_string())
                .fetch_all(store.pool())
                .await
            };

            match rows_res {
                Ok(rows) => {
                    let mut decision = Decision::allow(seq);
                    for row in rows {
                        let uuid: String = row.try_get("uuid").unwrap_or_default();
                        let name: String = row.try_get("name").unwrap_or_default();
                        let row_ip: String = row.try_get("ip").unwrap_or_default();
                        let last_seen: i64 = row.try_get("last_seen").unwrap_or(0);
                        decision = decision.with_effect(player_data_effect(&uuid, &name, &row_ip, last_seen));
                    }
                    decision
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::DB_RESET => {
            if let Err(e) = sqlx::query("DELETE FROM craftersban_punishments")
                .execute(store.pool())
                .await
            {
                return failed(seq, StoreError::Database(e));
            }
            if let Err(e) = sqlx::query("DELETE FROM craftersban_player_ips")
                .execute(store.pool())
                .await
            {
                return failed(seq, StoreError::Database(e));
            }
            Decision::allow(seq).with_effect(ack("ban.db-reset", 0, 0))
        }

        event::PUNISH_RECENT_HISTORY => {
            let page = arg_int(args, 0).max(0);
            let page_size = arg_int(args, 1).clamp(1, 50);
            let offset = page * page_size;

            let total_res = scalar_count(store, "SELECT COUNT(*) FROM craftersban_punishments").await;
            let rows_res = sqlx::query(
                "SELECT * FROM craftersban_punishments ORDER BY id DESC LIMIT ? OFFSET ?",
            )
            .bind(page_size)
            .bind(offset)
            .fetch_all(store.pool())
            .await;

            match (total_res, rows_res) {
                (Ok(total), Ok(rows)) => {
                    paged_records_decision(seq, page, page_size, Ok(total), Ok(rows))
                }
                (Err(e), _) => failed(seq, e),
                (_, Err(e)) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_BY_STAFF => {
            let limit = arg_int(args, 0).clamp(1, 1000);
            let since_ms = arg_int(args, 1);
            let staff_uuid = resolve_actor_uuid(envelope, 2);

            let rows_res = if since_ms > 0 {
                sqlx::query(
                    "SELECT * FROM craftersban_punishments \
                     WHERE staff_uuid = ? AND start_time >= ? ORDER BY id DESC LIMIT ?",
                )
                .bind(&staff_uuid)
                .bind(since_ms)
                .bind(limit)
                .fetch_all(store.pool())
                .await
            } else {
                sqlx::query(
                    "SELECT * FROM craftersban_punishments \
                     WHERE staff_uuid = ? ORDER BY id DESC LIMIT ?",
                )
                .bind(&staff_uuid)
                .bind(limit)
                .fetch_all(store.pool())
                .await
            };

            match rows_res {
                Ok(rows) => {
                    let mut decision = Decision::allow(seq);
                    for row in rows {
                        decision = decision.with_effect(PunishmentRow::from_row(&row).to_effect());
                    }
                    decision
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_DEACTIVATE_BY_STAFF => {
            let since_ms = arg_int(args, 0).max(0);
            let removed_by = arg_text(args, 1);
            let now = arg_int(args, 3);
            let staff_uuid = resolve_actor_uuid(envelope, 4);

            let rows_res = sqlx::query(
                "SELECT * FROM craftersban_punishments \
                 WHERE staff_uuid = ? AND active = 1 AND start_time >= ? ORDER BY id DESC",
            )
            .bind(&staff_uuid)
            .bind(since_ms)
            .fetch_all(store.pool())
            .await;

            let rows = match rows_res {
                Ok(r) => r,
                Err(e) => return failed(seq, StoreError::Database(e)),
            };

            let update_res = sqlx::query(
                "UPDATE craftersban_punishments SET active = 0, removed_by = ?, removed_at = ? \
                 WHERE staff_uuid = ? AND active = 1 AND start_time >= ?",
            )
            .bind(if removed_by.is_empty() { None::<&str> } else { Some(removed_by) })
            .bind(now)
            .bind(&staff_uuid)
            .bind(since_ms)
            .execute(store.pool())
            .await;

            match update_res {
                Ok(done) => {
                    let mut decision = Decision::allow(seq);
                    for row in rows {
                        let mut snap = PunishmentRow::from_row(&row);
                        snap.active = 0;
                        snap.removed_by = removed_by.to_owned();
                        snap.removed_at = now;
                        decision = decision.with_effect(snap.to_effect());
                    }
                    decision.with_effect(ack("ban.rollback", done.rows_affected() as i64, 0))
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_MOST_RECENT_WARN => {
            let now = arg_int(args, 0);
            let uuid_str = envelope.subject.to_string();
            match sqlx::query(
                "SELECT * FROM craftersban_punishments \
                 WHERE uuid = ? AND type = 'WARN' AND active = 1 AND (end_time = -1 OR end_time > ?) \
                 ORDER BY id DESC LIMIT 1",
            )
            .bind(uuid_str)
            .bind(now)
            .fetch_optional(store.pool())
            .await
            {
                Ok(Some(row)) => Decision::allow(seq).with_effect(PunishmentRow::from_row(&row).to_effect()),
                Ok(None) => Decision::allow(seq),
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PLAYER_KNOWN_IPS => {
            let uuid_str = envelope.subject.to_string();
            match sqlx::query(
                "SELECT uuid, name, ip, last_seen FROM craftersban_player_ips \
                 WHERE uuid = ? ORDER BY last_seen DESC",
            )
            .bind(uuid_str)
            .fetch_all(store.pool())
            .await
            {
                Ok(rows) => {
                    let mut decision = Decision::allow(seq);
                    for row in rows {
                        let uuid: String = row.try_get("uuid").unwrap_or_default();
                        let name: String = row.try_get("name").unwrap_or_default();
                        let ip: String = row.try_get("ip").unwrap_or_default();
                        let last_seen: i64 = row.try_get("last_seen").unwrap_or(0);
                        decision = decision.with_effect(player_data_effect(&uuid, &name, &ip, last_seen));
                    }
                    decision
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        event::PUNISH_COUNTS => {
            let type_code = arg_int(args, 0);
            let now = arg_int(args, 1);
            let kind_opt = punishment_type::as_str(type_code);
            let has_subject = envelope.subject != Subject::ZERO;
            let uuid_str = envelope.subject.to_string();

            let active_of_type = if let Some(kind_str) = kind_opt {
                match sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments \
                     WHERE type = ? AND active = 1 AND (end_time = -1 OR end_time > ?)",
                )
                .bind(kind_str)
                .bind(now)
                .fetch_one(store.pool())
                .await
                {
                    Ok(v) => v,
                    Err(e) => return failed(seq, StoreError::Database(e)),
                }
            } else {
                0
            };

            let player_history_total = if has_subject {
                match sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ?",
                )
                .bind(&uuid_str)
                .fetch_one(store.pool())
                .await
                {
                    Ok(v) => v,
                    Err(e) => return failed(seq, StoreError::Database(e)),
                }
            } else {
                0
            };

            let player_of_type_total = if let (true, Some(kind_str)) = (has_subject, kind_opt) {
                match sqlx::query_scalar::<_, i64>(
                    "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = ?",
                )
                .bind(&uuid_str)
                .bind(kind_str)
                .fetch_one(store.pool())
                .await
                {
                    Ok(v) => v,
                    Err(e) => return failed(seq, StoreError::Database(e)),
                }
            } else {
                0
            };

            Decision::allow(seq).with_effect(
                Effect::new(effect::BAN_COUNT)
                    .with_arg(Arg::Int(active_of_type))
                    .with_arg(Arg::Int(player_history_total))
                    .with_arg(Arg::Int(player_of_type_total)),
            )
        }

        event::PUNISH_NEXT_TYPE_ID => {
            let type_code = arg_int(args, 0);
            let Some(kind_str) = punishment_type::as_str(type_code) else {
                return Decision::deny(seq, "ban.invalid-type");
            };
            let permanent = arg_int(args, 1) != 0;
            match next_type_id(store, kind_str, permanent).await {
                Ok(next) => {
                    Decision::allow(seq).with_effect(ack("ban.next-type-id", next, type_code))
                }
                Err(e) => failed(seq, e),
            }
        }

        event::PUNISH_DELETE_HISTORY => {
            let mode = arg_int(args, 0);
            let target_id = arg_int(args, 1);
            let res = match mode {
                0 => {
                    sqlx::query("DELETE FROM craftersban_punishments")
                        .execute(store.pool())
                        .await
                }
                1 => {
                    if target_id <= 0 {
                        return Decision::allow(seq).with_effect(ack("ban.history-deleted", 0, 0));
                    }
                    sqlx::query("DELETE FROM craftersban_punishments WHERE id = ?")
                        .bind(target_id)
                        .execute(store.pool())
                        .await
                }
                2 => {
                    if envelope.subject == Subject::ZERO {
                        return Decision::allow(seq).with_effect(ack("ban.history-deleted", 0, 0));
                    }
                    sqlx::query("DELETE FROM craftersban_punishments WHERE uuid = ?")
                        .bind(envelope.subject.to_string())
                        .execute(store.pool())
                        .await
                }
                _ => return Decision::deny(seq, "ban.invalid-delete-mode"),
            };

            match res {
                Ok(done) => {
                    let affected = done.rows_affected() as i64;
                    Decision::allow(seq).with_effect(ack(
                        "ban.history-deleted",
                        affected,
                        target_id,
                    ))
                }
                Err(e) => failed(seq, StoreError::Database(e)),
            }
        }

        _ => Decision::allow(seq),
    }
}

/// Fetches recent known player names (with UUID) from CraftersBan storage for autocomplete caching.
pub async fn recent_known_players(store: &Store, limit: i64) -> Vec<(String, String)> {
    let cap = limit.max(1);
    let mut seen: std::collections::HashSet<String> = std::collections::HashSet::new();
    let mut out = Vec::new();

    if let Ok(rows) = sqlx::query(
        "SELECT uuid, name FROM craftersban_player_ips \
         WHERE name IS NOT NULL AND name != '' ORDER BY last_seen DESC LIMIT ?",
    )
    .bind(cap)
    .fetch_all(store.pool())
    .await
    {
        for row in rows {
            let uuid: String = row.try_get("uuid").unwrap_or_default();
            let name: String = row.try_get("name").unwrap_or_default();
            let key = name.to_lowercase();
            if !name.is_empty() && seen.insert(key) {
                out.push((uuid, name));
            }
        }
    }

    if let Ok(rows) = sqlx::query(
        "SELECT uuid, name FROM craftersban_punishments \
         WHERE name IS NOT NULL AND name != '' ORDER BY id DESC LIMIT ?",
    )
    .bind(cap)
    .fetch_all(store.pool())
    .await
    {
        for row in rows {
            let uuid: String = row.try_get("uuid").unwrap_or_default();
            let name: String = row.try_get("name").unwrap_or_default();
            let key = name.to_lowercase();
            if !name.is_empty() && seen.insert(key) {
                out.push((uuid, name));
            }
        }
    }

    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn apply_query_and_stats_roundtrip() {
        let (store, path) = super::super::reports::test_store("ban-roundtrip").await;

        let subject = Subject::from_bytes([1u8; 16]);
        let apply = Envelope::new(1, event::PUNISH_APPLY, subject)
            .with_arg(Arg::Int(punishment_type::BAN))
            .with_arg(Arg::Text("Griefer".into()))
            .with_arg(Arg::Text("10.0.0.5".into()))
            .with_arg(Arg::Text("Griefing".into()))
            .with_arg(Arg::Text("".into()))
            .with_arg(Arg::Text("Admin".into()))
            .with_arg(Arg::Text("survival".into()))
            .with_arg(Arg::Int(-1))
            .with_arg(Arg::Int(1_000))
            .with_arg(Arg::Int(0));

        let res = handle(&store, &apply).await;
        assert!(res.is_allowed());
        assert_eq!(res.effects.len(), 2);
        assert_eq!(res.effects[0].kind, effect::PUNISHMENT_RECORD);
        assert_eq!(res.effects[0].args[1].as_int(), Some(1)); // type_id #1

        let active = Envelope::new(2, event::PUNISH_GET_ACTIVE, subject)
            .with_arg(Arg::Int(punishment_type::BAN))
            .with_arg(Arg::Text("".into()))
            .with_arg(Arg::Int(2_000));
        let found = handle(&store, &active).await;
        assert_eq!(found.effects.len(), 1);
        assert_eq!(found.effects[0].args[4].as_text(), Some("Griefer"));

        let stats = handle(
            &store,
            &Envelope::new(3, event::PUNISH_STATS, Subject::ZERO)
                .with_arg(Arg::Text(subject.to_string())),
        )
        .await;
        assert_eq!(stats.effects[0].args[0].as_int(), Some(1)); // total
        assert_eq!(stats.effects[0].args[1].as_int(), Some(1)); // perm_bans

        let staff_uuid = Subject::from_bytes([2u8; 16]);
        let temp_ban = Envelope::new(4, event::PUNISH_APPLY, subject)
            .with_arg(Arg::Int(punishment_type::WARN))
            .with_arg(Arg::Text("Griefer".into()))
            .with_arg(Arg::Text("10.0.0.5".into()))
            .with_arg(Arg::Text("Warning".into()))
            .with_arg(Arg::Text(staff_uuid.to_string()))
            .with_arg(Arg::Text("Mod".into()))
            .with_arg(Arg::Text("survival".into()))
            .with_arg(Arg::Int(60_000))
            .with_arg(Arg::Int(2_500))
            .with_arg(Arg::Int(0));
        assert!(handle(&store, &temp_ban).await.is_allowed());

        let warn_res = handle(
            &store,
            &Envelope::new(5, event::PUNISH_MOST_RECENT_WARN, subject).with_arg(Arg::Int(3_000)),
        )
        .await;
        assert_eq!(warn_res.effects.len(), 1);
        assert_eq!(warn_res.effects[0].args[6].as_text(), Some("Warning"));

        let counts = handle(
            &store,
            &Envelope::new(6, event::PUNISH_COUNTS, subject)
                .with_arg(Arg::Int(punishment_type::BAN))
                .with_arg(Arg::Int(3_000)),
        )
        .await;
        assert_eq!(counts.effects[0].kind, effect::BAN_COUNT);
        assert_eq!(counts.effects[0].args[0].as_int(), Some(1)); // active BANs
        assert_eq!(counts.effects[0].args[1].as_int(), Some(2)); // player history total
        assert_eq!(counts.effects[0].args[2].as_int(), Some(1)); // player BAN total

        let upsert = Envelope::new(7, event::PLAYER_IP_UPSERT, subject)
            .with_arg(Arg::Text("Griefer".into()))
            .with_arg(Arg::Text("10.0.0.5".into()))
            .with_arg(Arg::Int(4_000));
        assert!(handle(&store, &upsert).await.is_allowed());

        let ips = handle(&store, &Envelope::new(8, event::PLAYER_KNOWN_IPS, subject)).await;
        assert_eq!(ips.effects.len(), 1);
        assert_eq!(ips.effects[0].args[2].as_text(), Some("10.0.0.5"));

        let recent = handle(
            &store,
            &Envelope::new(9, event::PUNISH_RECENT_HISTORY, Subject::ZERO)
                .with_arg(Arg::Int(0))
                .with_arg(Arg::Int(10)),
        )
        .await;
        assert_eq!(recent.effects[0].kind, effect::BAN_PAGE);
        assert_eq!(recent.effects.len(), 3); // 1 page + 2 records

        let rollback = handle(
            &store,
            &Envelope::new(10, event::PUNISH_DEACTIVATE_BY_STAFF, staff_uuid)
                .with_arg(Arg::Int(2_000))
                .with_arg(Arg::Text(staff_uuid.to_string()))
                .with_arg(Arg::Text("Mod".into()))
                .with_arg(Arg::Int(5_000)),
        )
        .await;
        assert!(rollback.is_allowed());
        assert_eq!(rollback.effects.last().and_then(|e| e.args[1].as_int()), Some(1));

        let next_id = handle(
            &store,
            &Envelope::new(11, event::PUNISH_NEXT_TYPE_ID, Subject::ZERO)
                .with_arg(Arg::Int(punishment_type::BAN))
                .with_arg(Arg::Int(1)),
        )
        .await;
        assert_eq!(next_id.effects[0].args[1].as_int(), Some(2));

        let hist_after_revoke = handle(
            &store,
            &Envelope::new(12, event::PUNISH_HISTORY, subject)
                .with_arg(Arg::Int(0))
                .with_arg(Arg::Int(0))
                .with_arg(Arg::Int(10)),
        )
        .await;
        assert_eq!(hist_after_revoke.effects.len(), 3); // revoked entries remain in history

        let del_one = handle(
            &store,
            &Envelope::new(13, event::PUNISH_DELETE_HISTORY, Subject::ZERO)
                .with_arg(Arg::Int(1))
                .with_arg(Arg::Int(1)),
        )
        .await;
        assert_eq!(del_one.effects[0].args[1].as_int(), Some(1));

        let del_all = handle(
            &store,
            &Envelope::new(14, event::PUNISH_DELETE_HISTORY, Subject::ZERO)
                .with_arg(Arg::Int(0))
                .with_arg(Arg::Int(0)),
        )
        .await;
        assert_eq!(del_all.effects[0].args[1].as_int(), Some(1));

        store.close().await;
        let _ = std::fs::remove_dir_all(path);
    }
}
