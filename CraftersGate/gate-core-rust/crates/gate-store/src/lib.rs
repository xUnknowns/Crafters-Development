//! Persistence for the Crafters satellites, owned by the core.
//!
//! <p>`sqlx` opens one pool over either MySQL/MariaDB or a local SQLite file, chosen from the
//! credentials the satellite forwards from `config.yml`. Nothing above this crate knows which
//! engine answered: reports, notes and the persisted staff state are rows and effects.</p>
//!
//! <p>Two decisions are worth keeping in mind while reading the rest:</p>
//!
//! * The pool is built once per server and lives as long as the core. `handle` is `async`; the
//!   JNI boundary blocks on it from a Bukkit worker thread, never from the tick thread.
//! * Identifiers are assigned inside a transaction that bumps a counter row first, so two servers
//!   sharing one database can never hand out the same `numeric_id`.

pub mod ban;
pub mod config;
pub mod events;
pub mod login;
pub mod notes;
pub mod reports;
pub mod rows;
pub mod schema;
pub mod staff;

use std::time::Duration;

use sqlx::any::{install_default_drivers, AnyConnectOptions, AnyPoolOptions};
use sqlx::AnyPool;

pub use config::{sqlite_config, Backend, StoreConfig};
pub use events::handle;

/// One page of a menu or of the chat history.
///
/// <p>`page` is zero-based and already clamped, `total_pages` is never zero: an empty listing is
/// still page 1/1, which is what the menu title prints.</p>
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Page<T> {
    pub items: Vec<T>,
    pub page: i64,
    pub total_pages: i64,
    pub total_items: i64,
    pub page_size: i64,
}

/// Everything that can stop a database operation.
#[derive(Debug, thiserror::Error)]
pub enum StoreError {
    /// The pool could not open or a statement failed.
    #[error("database: {0}")]
    Database(#[from] sqlx::Error),
    /// The satellite sent something unusable.
    #[error("configuration: {0}")]
    Config(String),
    /// The data folder could not be created.
    #[error("filesystem: {0}")]
    Io(#[from] std::io::Error),
    /// The row is gone; the caller turns this into `records.not-found`.
    #[error("record not found")]
    NotFound,
}

impl StoreError {
    /// Stable code the satellite maps to a `messages.yml` entry.
    pub fn code(&self) -> &'static str {
        match self {
            Self::NotFound => "records.not-found",
            Self::Config(_) => "records.store-config",
            Self::Io(_) | Self::Database(_) => "records.store-offline",
        }
    }
}

/// One connection pool plus the engine behind it.
///
/// <p>Cheap to clone: every clone shares the same pool, which is what lets the JNI layer release
/// its slot lock before it blocks on a query.</p>
#[derive(Clone)]
pub struct Store {
    pool: AnyPool,
    backend: Backend,
}

impl Store {
    /// Opens the pool described by `config`.
    pub async fn connect(config: &StoreConfig) -> Result<Self, StoreError> {
        install_drivers();
        let url = database_url(config)?;
        let options: AnyConnectOptions = url
            .parse()
            .map_err(|error: sqlx::Error| StoreError::Database(error))?;
        let connections = match config.backend {
            // SQLite writers serialize on the file lock; one connection is faster than a queue of
            // contenders and removes `database is locked` from the support tickets.
            Backend::Sqlite => 1,
            Backend::MySql => 10,
        };
        let pool = AnyPoolOptions::new()
            .max_connections(connections)
            .acquire_timeout(Duration::from_secs(10))
            .idle_timeout(Duration::from_secs(600))
            .connect_with(options)
            .await?;
        let store = Self {
            pool,
            backend: config.backend,
        };
        if config.backend == Backend::Sqlite {
            store.tune_sqlite().await?;
        }
        Ok(store)
    }

    /// Applies the two pragmas a server actually needs. They cannot travel in the URL, so they are
    /// issued once per pool instead of being silently lost.
    async fn tune_sqlite(&self) -> Result<(), StoreError> {
        sqlx::query("PRAGMA journal_mode = WAL").execute(&self.pool).await?;
        sqlx::query("PRAGMA busy_timeout = 5000").execute(&self.pool).await?;
        sqlx::query("PRAGMA foreign_keys = ON").execute(&self.pool).await?;
        Ok(())
    }

    pub fn backend(&self) -> Backend {
        self.backend
    }

    pub fn pool(&self) -> &AnyPool {
        &self.pool
    }

    /// Creates the tables and seeds the counters. Safe to run on every boot.
    pub async fn migrate(&self) -> Result<(), StoreError> {
        for statement in schema::statements(self.backend) {
            sqlx::query(statement).execute(&self.pool).await?;
        }
        sqlx::query(schema::counter_seed(self.backend))
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    /// Bumps `name` and returns the new value. The `UPDATE` takes the row lock, which is what
    /// keeps two servers from sharing an identifier.
    pub(crate) async fn next_numeric(&self, name: &str) -> Result<i64, StoreError> {
        let mut transaction = self.pool.begin().await?;
        sqlx::query("UPDATE gate_counters SET value = value + 1 WHERE name = ?")
            .bind(name)
            .execute(&mut *transaction)
            .await?;
        let value: i64 = sqlx::query_scalar("SELECT value FROM gate_counters WHERE name = ?")
            .bind(name)
            .fetch_one(&mut *transaction)
            .await?;
        transaction.commit().await?;
        Ok(value)
    }

    /// Picks `value` when the counter is behind it, so a hand-edited database or an imported row
    /// with a higher id never produces a duplicate later.
    pub(crate) async fn raise_numeric(&self, name: &str, value: i64) -> Result<(), StoreError> {
        sqlx::query("UPDATE gate_counters SET value = ? WHERE name = ? AND value < ?")
            .bind(value)
            .bind(name)
            .bind(value)
            .execute(&self.pool)
            .await?;
        Ok(())
    }

    /// Round trip used by the startup handshake.
    pub async fn health(&self) -> Result<(), StoreError> {
        let _: i64 = sqlx::query_scalar("SELECT 1").fetch_one(&self.pool).await?;
        Ok(())
    }

    /// Closes the pool. Called when the plugin disables.
    pub async fn close(&self) {
        self.pool.close().await;
    }
}

fn install_drivers() {
    use std::sync::Once;
    static ONCE: Once = Once::new();
    ONCE.call_once(install_default_drivers);
}

/// Builds the URL `sqlx` parses. `Any` has no `From<MySqlConnectOptions>`, so the description the
/// satellite already produced is the one that travels.
fn database_url(config: &StoreConfig) -> Result<String, StoreError> {
    match config.backend {
        Backend::MySql => {
            let user = encode_component(&config.user);
            let password = encode_component(&config.password);
            let credentials = if password.is_empty() {
                user
            } else {
                format!("{user}:{password}")
            };
            let scheme = if config.use_ssl { "required" } else { "disabled" };
            Ok(format!(
                "mysql://{credentials}@{}:{}/{}?ssl-mode={scheme}",
                config.host, config.port, config.database
            ))
        }
        Backend::Sqlite => {
            if let Some(parent) = config.sqlite_path.parent() {
                if !parent.as_os_str().is_empty() {
                    std::fs::create_dir_all(parent)?;
                }
            }
            let path = config.sqlite_path.to_string_lossy().replace('\\', "/");
            if path.trim().is_empty() {
                return Err(StoreError::Config("sqlite path is empty".to_owned()));
            }
            Ok(format!("sqlite:{path}?mode=rwc"))
        }
    }
}

/// Percent-encodes the characters that would break the URL, leaving everything else readable.
fn encode_component(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    for byte in value.bytes() {
        match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'.' | b'_' | b'~' => {
                out.push(char::from(byte));
            }
            other => out.push_str(&format!("%{other:02X}")),
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn a_migrated_sqlite_store_reports_healthy() {
        let directory = std::env::temp_dir().join(format!("gate-store-health-{}", std::process::id()));
        let config = sqlite_config(directory.join("health.db"));
        let store = Store::connect(&config).await.expect("connect");
        store.migrate().await.expect("migrate");
        store.health().await.expect("health");
        assert_eq!(Backend::Sqlite, store.backend());
        store.close().await;
        let _ = std::fs::remove_dir_all(&directory);
    }

    #[tokio::test]
    async fn migrating_twice_is_not_an_error() {
        let directory = std::env::temp_dir().join(format!("gate-store-twice-{}", std::process::id()));
        let config = sqlite_config(directory.join("twice.db"));
        let store = Store::connect(&config).await.expect("connect");
        store.migrate().await.expect("first");
        store.migrate().await.expect("second");
        assert_eq!(0, store.count_reports().await.expect("count"));
        assert_eq!(0, store.count_notes().await.expect("count"));
        store.close().await;
        let _ = std::fs::remove_dir_all(&directory);
    }

    #[tokio::test]
    async fn counters_are_monotonic_and_namespaced() {
        let directory = std::env::temp_dir().join(format!("gate-store-seq-{}", std::process::id()));
        let config = sqlite_config(directory.join("seq.db"));
        let store = Store::connect(&config).await.expect("connect");
        store.migrate().await.expect("migrate");

        assert_eq!(1, store.next_numeric("reports").await.expect("first"));
        assert_eq!(2, store.next_numeric("reports").await.expect("second"));
        assert_eq!(1, store.next_numeric("notes").await.expect("notes start at one"));

        store.raise_numeric("reports", 40).await.expect("raise");
        assert_eq!(41, store.next_numeric("reports").await.expect("after raise"));
        store.raise_numeric("reports", 5).await.expect("never lowers");
        assert_eq!(42, store.next_numeric("reports").await.expect("still ahead"));

        store.close().await;
        let _ = std::fs::remove_dir_all(&directory);
    }

    #[tokio::test]
    async fn an_unreachable_mysql_server_fails_instead_of_hanging() {
        let config = StoreConfig {
            backend: Backend::MySql,
            host: "127.0.0.1".to_owned(),
            port: 1,
            database: "none".to_owned(),
            user: "root".to_owned(),
            password: String::new(),
            use_ssl: false,
            sqlite_path: Default::default(),
        };
        assert!(Store::connect(&config).await.is_err());
    }
}
