//! Idempotent schema, one statement list per engine.
//!
//! <p>MySQL and SQLite share almost everything this domain needs, with two exceptions that are
//! written twice on purpose: the auto-increment spelling and `CREATE INDEX IF NOT EXISTS`, which
//! MySQL does not have. Everything else is `CREATE TABLE IF NOT EXISTS`, so the migration runs on
//! every boot and costs one round trip per table.</p>
//!
//! <p>The four legacy tables of the previous HikariCP manager keep their exact shape
//! (`staff_logs`, `staff_notes`, `staff_data`, `stafflog_tokens`): an existing server upgrades in
//! place and keeps its history.</p>

use crate::config::Backend;

const SQLITE: &[&str] = &[
    "CREATE TABLE IF NOT EXISTS gate_counters (name TEXT NOT NULL PRIMARY KEY, value INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS reports (\
        id TEXT NOT NULL PRIMARY KEY,\
        numeric_id INTEGER NOT NULL,\
        reporter TEXT NOT NULL,\
        reported TEXT NOT NULL,\
        category TEXT NOT NULL,\
        explanation TEXT NOT NULL,\
        created_at INTEGER NOT NULL,\
        status INTEGER NOT NULL,\
        staff TEXT NOT NULL DEFAULT 'None')",
    "CREATE INDEX IF NOT EXISTS idx_reports_created ON reports (created_at)",
    "CREATE INDEX IF NOT EXISTS idx_reports_status ON reports (status)",
    "CREATE INDEX IF NOT EXISTS idx_reports_reported ON reports (reported)",
    "CREATE TABLE IF NOT EXISTS notes (\
        id TEXT NOT NULL PRIMARY KEY,\
        numeric_id INTEGER NOT NULL,\
        target TEXT NOT NULL,\
        staff TEXT NOT NULL,\
        content TEXT NOT NULL,\
        created_at INTEGER NOT NULL,\
        status INTEGER NOT NULL,\
        completed_at INTEGER NOT NULL DEFAULT 0)",
    "CREATE INDEX IF NOT EXISTS idx_notes_created ON notes (created_at)",
    "CREATE INDEX IF NOT EXISTS idx_notes_status ON notes (status)",
    "CREATE INDEX IF NOT EXISTS idx_notes_target ON notes (target)",
    "CREATE TABLE IF NOT EXISTS staff_logs (\
        id INTEGER PRIMARY KEY AUTOINCREMENT,\
        player_uuid TEXT NOT NULL,\
        player_name TEXT NOT NULL,\
        action TEXT NOT NULL,\
        details TEXT,\
        timestamp INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS idx_staff_logs_timestamp ON staff_logs (timestamp)",
    "CREATE TABLE IF NOT EXISTS staff_notes (\
        id INTEGER PRIMARY KEY AUTOINCREMENT,\
        staff_uuid TEXT NOT NULL,\
        target_uuid TEXT NOT NULL,\
        note TEXT NOT NULL,\
        timestamp INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS staff_data (\
        uuid TEXT NOT NULL PRIMARY KEY,\
        staff_mode INTEGER NOT NULL DEFAULT 0,\
        vanish_mode INTEGER NOT NULL DEFAULT 0,\
        freeze_mode INTEGER NOT NULL DEFAULT 0,\
        server_name TEXT NOT NULL DEFAULT '')",
    "CREATE TABLE IF NOT EXISTS stafflog_tokens (\
        id INTEGER PRIMARY KEY AUTOINCREMENT,\
        player_uuid TEXT NOT NULL,\
        player_name TEXT NOT NULL,\
        token TEXT NOT NULL UNIQUE,\
        server_type TEXT NOT NULL,\
        created_at INTEGER NOT NULL,\
        expires_at INTEGER NOT NULL)",
    "CREATE TABLE IF NOT EXISTS craftersban_punishments (\
        id INTEGER PRIMARY KEY AUTOINCREMENT,\
        type_id INTEGER NOT NULL DEFAULT 0,\
        uuid TEXT,\
        name TEXT,\
        ip TEXT,\
        type TEXT NOT NULL,\
        reason TEXT,\
        staff_uuid TEXT,\
        staff_name TEXT,\
        server TEXT,\
        duration INTEGER NOT NULL,\
        start_time INTEGER NOT NULL,\
        end_time INTEGER NOT NULL,\
        active INTEGER NOT NULL DEFAULT 1,\
        silent INTEGER NOT NULL DEFAULT 0,\
        removed_by TEXT,\
        removed_at INTEGER)",
    "CREATE INDEX IF NOT EXISTS idx_cb_punishments_uuid ON craftersban_punishments (uuid, type, active)",
    "CREATE INDEX IF NOT EXISTS idx_cb_punishments_ip ON craftersban_punishments (ip, type, active)",
    "CREATE TABLE IF NOT EXISTS craftersban_player_ips (\
        uuid TEXT NOT NULL,\
        name TEXT NOT NULL,\
        ip TEXT NOT NULL,\
        last_seen INTEGER NOT NULL,\
        PRIMARY KEY (uuid, ip))",
    "CREATE TABLE IF NOT EXISTS crafterslogin_accounts (\
        id INTEGER PRIMARY KEY AUTOINCREMENT,\
        username TEXT NOT NULL,\
        username_lower TEXT NOT NULL UNIQUE,\
        offline_uuid TEXT NOT NULL UNIQUE,\
        mojang_uuid TEXT,\
        password TEXT,\
        premium INTEGER NOT NULL DEFAULT 0,\
        email TEXT,\
        last_ip TEXT,\
        registration_ip TEXT,\
        auto_login_enabled INTEGER NOT NULL DEFAULT 0,\
        auto_login_until INTEGER NOT NULL DEFAULT 0,\
        last_seen INTEGER NOT NULL DEFAULT 0,\
        registration_date INTEGER NOT NULL DEFAULT 0,\
        total_logins INTEGER NOT NULL DEFAULT 0,\
        failed_attempts INTEGER NOT NULL DEFAULT 0,\
        settings TEXT,\
        totp_secret TEXT,\
        secret_answer TEXT)",
    "CREATE INDEX IF NOT EXISTS idx_cl_accounts_username ON crafterslogin_accounts (username_lower)",
    "CREATE INDEX IF NOT EXISTS idx_cl_accounts_ip ON crafterslogin_accounts (last_ip, registration_ip)",
    "CREATE TABLE IF NOT EXISTS crafterslogin_sessions (\
        uuid TEXT NOT NULL PRIMARY KEY,\
        session_token TEXT NOT NULL,\
        ip TEXT NOT NULL,\
        created_at INTEGER NOT NULL,\
        expires_at INTEGER NOT NULL)",
    "CREATE INDEX IF NOT EXISTS idx_cl_sessions_expires ON crafterslogin_sessions (expires_at)",
    "CREATE TABLE IF NOT EXISTS crafterslogin_meta (\
        meta_key TEXT NOT NULL PRIMARY KEY,\
        meta_value TEXT NOT NULL,\
        created_at INTEGER NOT NULL DEFAULT 0)",
    "CREATE TABLE IF NOT EXISTS premium_users (\
        username TEXT NOT NULL PRIMARY KEY,\
        mojang_uuid TEXT,\
        enabled INTEGER NOT NULL DEFAULT 0,\
        updated_at INTEGER NOT NULL DEFAULT 0)",
    "CREATE INDEX IF NOT EXISTS idx_cl_premium_enabled ON premium_users (enabled)",
];

const MYSQL: &[&str] = &[
    "CREATE TABLE IF NOT EXISTS gate_counters (name VARCHAR(32) NOT NULL PRIMARY KEY, value BIGINT NOT NULL)",
    "CREATE TABLE IF NOT EXISTS reports (\
        id VARCHAR(36) NOT NULL PRIMARY KEY,\
        numeric_id BIGINT NOT NULL,\
        reporter VARCHAR(64) NOT NULL,\
        reported VARCHAR(64) NOT NULL,\
        category VARCHAR(64) NOT NULL,\
        explanation TEXT NOT NULL,\
        created_at BIGINT NOT NULL,\
        status INT NOT NULL,\
        staff VARCHAR(64) NOT NULL DEFAULT 'None',\
        KEY idx_reports_created (created_at),\
        KEY idx_reports_status (status),\
        KEY idx_reports_reported (reported)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS notes (\
        id VARCHAR(36) NOT NULL PRIMARY KEY,\
        numeric_id BIGINT NOT NULL,\
        target VARCHAR(64) NOT NULL,\
        staff VARCHAR(64) NOT NULL,\
        content TEXT NOT NULL,\
        created_at BIGINT NOT NULL,\
        status INT NOT NULL,\
        completed_at BIGINT NOT NULL DEFAULT 0,\
        KEY idx_notes_created (created_at),\
        KEY idx_notes_status (status),\
        KEY idx_notes_target (target)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS staff_logs (\
        id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,\
        player_uuid VARCHAR(36) NOT NULL,\
        player_name VARCHAR(32) NOT NULL,\
        action VARCHAR(64) NOT NULL,\
        details TEXT,\
        timestamp BIGINT NOT NULL,\
        KEY idx_staff_logs_timestamp (timestamp)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS staff_notes (\
        id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,\
        staff_uuid VARCHAR(36) NOT NULL,\
        target_uuid VARCHAR(36) NOT NULL,\
        note TEXT NOT NULL,\
        timestamp BIGINT NOT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS staff_data (\
        uuid VARCHAR(36) NOT NULL PRIMARY KEY,\
        staff_mode BOOLEAN NOT NULL DEFAULT 0,\
        vanish_mode BOOLEAN NOT NULL DEFAULT 0,\
        freeze_mode BOOLEAN NOT NULL DEFAULT 0,\
        server_name VARCHAR(64) NOT NULL DEFAULT '') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS stafflog_tokens (\
        id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,\
        player_uuid VARCHAR(36) NOT NULL,\
        player_name VARCHAR(32) NOT NULL,\
        token VARCHAR(64) NOT NULL UNIQUE,\
        server_type VARCHAR(20) NOT NULL,\
        created_at BIGINT NOT NULL,\
        expires_at BIGINT NOT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS craftersban_punishments (\
        id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,\
        type_id INT NOT NULL DEFAULT 0,\
        uuid VARCHAR(36),\
        name VARCHAR(16),\
        ip VARCHAR(45),\
        type VARCHAR(16) NOT NULL,\
        reason TEXT,\
        staff_uuid VARCHAR(36),\
        staff_name VARCHAR(16),\
        server VARCHAR(32),\
        duration BIGINT NOT NULL,\
        start_time BIGINT NOT NULL,\
        end_time BIGINT NOT NULL,\
        active BOOLEAN NOT NULL DEFAULT 1,\
        silent BOOLEAN NOT NULL DEFAULT 0,\
        removed_by VARCHAR(36),\
        removed_at BIGINT,\
        KEY idx_cb_punishments_uuid (uuid, type, active),\
        KEY idx_cb_punishments_ip (ip, type, active)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS craftersban_player_ips (\
        uuid VARCHAR(36) NOT NULL,\
        name VARCHAR(16) NOT NULL,\
        ip VARCHAR(45) NOT NULL,\
        last_seen BIGINT NOT NULL,\
        PRIMARY KEY (uuid, ip)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS crafterslogin_accounts (\
        id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,\
        username VARCHAR(16) NOT NULL,\
        username_lower VARCHAR(16) NOT NULL UNIQUE,\
        offline_uuid VARCHAR(36) NOT NULL UNIQUE,\
        mojang_uuid VARCHAR(36),\
        password VARCHAR(255),\
        premium BOOLEAN NOT NULL DEFAULT 0,\
        email VARCHAR(255),\
        last_ip VARCHAR(45),\
        registration_ip VARCHAR(45),\
        auto_login_enabled BOOLEAN NOT NULL DEFAULT 0,\
        auto_login_until BIGINT NOT NULL DEFAULT 0,\
        last_seen BIGINT NOT NULL DEFAULT 0,\
        registration_date BIGINT NOT NULL DEFAULT 0,\
        total_logins INT NOT NULL DEFAULT 0,\
        failed_attempts INT NOT NULL DEFAULT 0,\
        settings TEXT,\
        totp_secret VARCHAR(32),\
        secret_answer VARCHAR(255),\
        KEY idx_cl_accounts_username (username_lower),\
        KEY idx_cl_accounts_ip (last_ip, registration_ip)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS crafterslogin_sessions (\
        uuid VARCHAR(36) NOT NULL PRIMARY KEY,\
        session_token VARCHAR(64) NOT NULL,\
        ip VARCHAR(45) NOT NULL,\
        created_at BIGINT NOT NULL,\
        expires_at BIGINT NOT NULL,\
        KEY idx_cl_sessions_expires (expires_at)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS crafterslogin_meta (\
        meta_key VARCHAR(64) NOT NULL PRIMARY KEY,\
        meta_value VARCHAR(255) NOT NULL,\
        created_at BIGINT NOT NULL DEFAULT 0) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
    "CREATE TABLE IF NOT EXISTS premium_users (\
        username VARCHAR(32) NOT NULL PRIMARY KEY,\
        mojang_uuid VARCHAR(36),\
        enabled BOOLEAN NOT NULL DEFAULT 0,\
        updated_at BIGINT NOT NULL DEFAULT 0,\
        KEY idx_cl_premium_enabled (enabled)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4",
];

/// Statements that create every table this domain touches.
pub fn statements(backend: Backend) -> &'static [&'static str] {
    match backend {
        Backend::MySql => MYSQL,
        Backend::Sqlite => SQLITE,
    }
}

/// Seeds the two counters so a later `UPDATE ... value = value + 1` always finds its row.
pub fn counter_seed(backend: Backend) -> &'static str {
    match backend {
        Backend::MySql => {
            "INSERT IGNORE INTO gate_counters (name, value) VALUES ('reports', 0), ('notes', 0)"
        }
        Backend::Sqlite => {
            "INSERT OR IGNORE INTO gate_counters (name, value) VALUES ('reports', 0), ('notes', 0)"
        }
    }
}

/// Portable upsert for `staff_data`. The two engines spell `ON CONFLICT` differently, and this is
/// the only statement where the difference is not cosmetic.
pub fn staff_data_upsert(backend: Backend) -> &'static str {
    match backend {
        Backend::MySql => {
            "INSERT INTO staff_data (uuid, staff_mode, vanish_mode, freeze_mode, server_name) \
             VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE \
             staff_mode = VALUES(staff_mode), vanish_mode = VALUES(vanish_mode), \
             freeze_mode = VALUES(freeze_mode), server_name = VALUES(server_name)"
        }
        Backend::Sqlite => {
            "INSERT INTO staff_data (uuid, staff_mode, vanish_mode, freeze_mode, server_name) \
             VALUES (?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET \
             staff_mode = excluded.staff_mode, vanish_mode = excluded.vanish_mode, \
             freeze_mode = excluded.freeze_mode, server_name = excluded.server_name"
        }
    }
}

/// Portable upsert for `craftersban_player_ips`.
pub fn player_ip_upsert(backend: Backend) -> &'static str {
    match backend {
        Backend::MySql => {
            "INSERT INTO craftersban_player_ips (uuid, name, ip, last_seen) \
             VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE \
             name = VALUES(name), last_seen = VALUES(last_seen)"
        }
        Backend::Sqlite => {
            "INSERT INTO craftersban_player_ips (uuid, name, ip, last_seen) \
             VALUES (?, ?, ?, ?) ON CONFLICT(uuid, ip) DO UPDATE SET \
             name = excluded.name, last_seen = excluded.last_seen"
        }
    }
}

/// Portable upsert for `crafterslogin_sessions`.
pub fn login_session_upsert(backend: Backend) -> &'static str {
    match backend {
        Backend::MySql => {
            "INSERT INTO crafterslogin_sessions (uuid, session_token, ip, created_at, expires_at) \
             VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE \
             session_token = VALUES(session_token), ip = VALUES(ip), \
             created_at = VALUES(created_at), expires_at = VALUES(expires_at)"
        }
        Backend::Sqlite => {
            "INSERT INTO crafterslogin_sessions (uuid, session_token, ip, created_at, expires_at) \
             VALUES (?, ?, ?, ?, ?) ON CONFLICT(uuid) DO UPDATE SET \
             session_token = excluded.session_token, ip = excluded.ip, \
             created_at = excluded.created_at, expires_at = excluded.expires_at"
        }
    }
}

/// Idempotent insert for `crafterslogin_meta`.
pub fn login_meta_insert_ignore(backend: Backend) -> &'static str {
    match backend {
        Backend::MySql => {
            "INSERT IGNORE INTO crafterslogin_meta (meta_key, meta_value, created_at) VALUES (?, ?, ?)"
        }
        Backend::Sqlite => {
            "INSERT OR IGNORE INTO crafterslogin_meta (meta_key, meta_value, created_at) VALUES (?, ?, ?)"
        }
    }
}

/// Portable upsert for `premium_users`.
pub fn login_premium_upsert(backend: Backend) -> &'static str {
    match backend {
        Backend::MySql => {
            "INSERT INTO premium_users (username, mojang_uuid, enabled, updated_at) \
             VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE \
             mojang_uuid = VALUES(mojang_uuid), enabled = VALUES(enabled), updated_at = VALUES(updated_at)"
        }
        Backend::Sqlite => {
            "INSERT INTO premium_users (username, mojang_uuid, enabled, updated_at) \
             VALUES (?, ?, ?, ?) ON CONFLICT(username) DO UPDATE SET \
             mojang_uuid = excluded.mojang_uuid, enabled = excluded.enabled, updated_at = excluded.updated_at"
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn both_engines_create_the_same_tables() {
        for backend in [Backend::MySql, Backend::Sqlite] {
            let joined = statements(backend).join("\n");
            for table in [
                "gate_counters",
                "reports",
                "notes",
                "staff_logs",
                "staff_notes",
                "staff_data",
                "stafflog_tokens",
            ] {
                assert!(joined.contains(table), "{} misses {table}", backend.label());
            }
        }
    }

    #[test]
    fn every_statement_is_idempotent() {
        for backend in [Backend::MySql, Backend::Sqlite] {
            for statement in statements(backend) {
                let upper = statement.to_uppercase();
                assert!(
                    upper.contains("IF NOT EXISTS"),
                    "{} is not idempotent: {statement}",
                    backend.label()
                );
            }
        }
    }

    #[test]
    fn mysql_never_uses_sqlite_only_syntax() {
        let joined = statements(Backend::MySql).join("\n");
        assert!(!joined.contains("AUTOINCREMENT"), "{joined}");
        assert!(!joined.contains("CREATE INDEX IF NOT EXISTS"), "{joined}");
    }

    #[test]
    fn the_legacy_columns_survive_the_rewrite() {
        let joined = statements(Backend::Sqlite).join("\n");
        for column in [
            "player_uuid",
            "player_name",
            "action",
            "details",
            "timestamp",
            "staff_uuid",
            "target_uuid",
            "server_name",
            "expires_at",
        ] {
            assert!(joined.contains(column), "missing legacy column {column}");
        }
    }

    #[test]
    fn the_upsert_matches_the_engine_dialect() {
        assert!(staff_data_upsert(Backend::MySql).contains("ON DUPLICATE KEY UPDATE"));
        assert!(staff_data_upsert(Backend::Sqlite).contains("ON CONFLICT(uuid) DO UPDATE"));
        assert!(counter_seed(Backend::MySql).starts_with("INSERT IGNORE"));
        assert!(counter_seed(Backend::Sqlite).starts_with("INSERT OR IGNORE"));
    }
}
