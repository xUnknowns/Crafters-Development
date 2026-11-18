//! Where the database lives and how it is reached.
//!
//! <p>The values come from `config.yml` through [`crate::records::event::STORE_CONFIG`]: the
//! satellite already owns the YAML parser, so the core receives the six credentials, the switch
//! and the absolute path of the SQLite file instead of parsing the configuration a second time.
//! Nothing in `config.yml` changes for this.</p>

use std::path::PathBuf;

use gate_protocol::records::{arg_flag, arg_int, arg_text};
use gate_protocol::wire::Arg;

use crate::StoreError;

/// Engine behind the pool. The codes travel on the wire and are mirrored by the satellite.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Backend {
    MySql,
    Sqlite,
}

impl Backend {
    pub fn code(self) -> i64 {
        match self {
            Self::MySql => 1,
            Self::Sqlite => 2,
        }
    }

    pub fn from_code(code: i64) -> Option<Self> {
        match code {
            1 => Some(Self::MySql),
            2 => Some(Self::Sqlite),
            _ => None,
        }
    }

    pub fn label(self) -> &'static str {
        match self {
            Self::MySql => "mysql",
            Self::Sqlite => "sqlite",
        }
    }
}

/// Everything needed to open the pool, already resolved by the satellite.
#[derive(Clone, PartialEq, Eq)]
pub struct StoreConfig {
    pub backend: Backend,
    pub host: String,
    pub port: u16,
    pub database: String,
    pub user: String,
    pub password: String,
    pub use_ssl: bool,
    /// Absolute path of `plugins/CraftersStaff/database.db`.
    pub sqlite_path: PathBuf,
}

impl std::fmt::Debug for StoreConfig {
    /// Never prints the password: configuration dumps end up in bug reports.
    fn fmt(&self, formatter: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        formatter
            .debug_struct("StoreConfig")
            .field("backend", &self.backend)
            .field("host", &self.host)
            .field("port", &self.port)
            .field("database", &self.database)
            .field("user", &self.user)
            .field("password", &"<redacted>")
            .field("use_ssl", &self.use_ssl)
            .field("sqlite_path", &self.sqlite_path)
            .finish()
    }
}

impl StoreConfig {
    /// Reads the `STORE_CONFIG` payload.
    ///
    /// <p>Layout: `Int(backend), Text(host), Int(port), Text(database), Text(user),`
    /// `Text(password), Int(useSsl), Text(sqlitePath)`.</p>
    pub fn from_args(args: &[Arg]) -> Result<Self, StoreError> {
        let backend = Backend::from_code(arg_int(args, 0))
            .ok_or_else(|| StoreError::Config("unknown database backend".to_owned()))?;
        let host = arg_text(args, 1).trim().to_owned();
        let port = arg_int(args, 2);
        let database = arg_text(args, 3).trim().to_owned();
        let user = arg_text(args, 4).to_owned();
        let password = arg_text(args, 5).to_owned();
        let use_ssl = arg_flag(args, 6);
        let raw_path = arg_text(args, 7).trim();

        if backend == Backend::MySql {
            if host.is_empty() {
                return Err(StoreError::Config("mysql host is empty".to_owned()));
            }
            if database.is_empty() {
                return Err(StoreError::Config("mysql database is empty".to_owned()));
            }
            if !(1..=65535).contains(&port) {
                return Err(StoreError::Config(format!("mysql port {port} is out of range")));
            }
        } else if raw_path.is_empty() {
            return Err(StoreError::Config("sqlite path is empty".to_owned()));
        }

        Ok(Self {
            backend,
            host,
            port: u16::try_from(port).unwrap_or(3306),
            database,
            user,
            password,
            use_ssl,
            sqlite_path: PathBuf::from(raw_path),
        })
    }

    /// The file the pool opens for SQLite. Kept separate so tests can use a temporary file.
    pub fn sqlite_file(&self) -> PathBuf {
        self.sqlite_path.clone()
    }

    /// Connection description for the log line. Never contains the password.
    pub fn describe(&self) -> String {
        match self.backend {
            Backend::MySql => format!(
                "mysql://{}@{}:{}/{} (ssl={})",
                self.user, self.host, self.port, self.database, self.use_ssl
            ),
            Backend::Sqlite => format!("sqlite:{}", self.sqlite_path.display()),
        }
    }
}

/// Convenience for the unit tests and for the default SQLite layout.
pub fn sqlite_config(path: impl Into<PathBuf>) -> StoreConfig {
    StoreConfig {
        backend: Backend::Sqlite,
        host: String::new(),
        port: 0,
        database: String::new(),
        user: String::new(),
        password: String::new(),
        use_ssl: false,
        sqlite_path: path.into(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_mysql_payload_needs_a_host_and_a_database() {
        let args = vec![
            Arg::Int(1),
            Arg::Text(String::new()),
            Arg::Int(3306),
            Arg::Text("craftersstaff".to_owned()),
            Arg::Text("root".to_owned()),
            Arg::Text("secret".to_owned()),
            Arg::Int(0),
            Arg::Text(String::new()),
        ];
        assert!(matches!(StoreConfig::from_args(&args), Err(StoreError::Config(_))));
    }

    #[test]
    fn a_sqlite_payload_needs_a_path() {
        let args = vec![
            Arg::Int(2),
            Arg::Text(String::new()),
            Arg::Int(0),
            Arg::Text(String::new()),
            Arg::Text(String::new()),
            Arg::Text(String::new()),
            Arg::Int(0),
            Arg::Text(String::new()),
        ];
        assert!(matches!(StoreConfig::from_args(&args), Err(StoreError::Config(_))));
    }

    #[test]
    fn a_full_sqlite_payload_round_trips() {
        let args = vec![
            Arg::Int(2),
            Arg::Text(String::new()),
            Arg::Int(0),
            Arg::Text(String::new()),
            Arg::Text(String::new()),
            Arg::Text(String::new()),
            Arg::Int(0),
            Arg::Text("C:/server/plugins/CraftersStaff/database.db".to_owned()),
        ];
        let config = StoreConfig::from_args(&args).expect("config");
        assert_eq!(Backend::Sqlite, config.backend);
        assert_eq!(
            PathBuf::from("C:/server/plugins/CraftersStaff/database.db"),
            config.sqlite_file()
        );
        assert!(config.describe().starts_with("sqlite:"));
    }

    #[test]
    fn the_password_never_reaches_a_debug_dump() {
        let config = StoreConfig {
            backend: Backend::MySql,
            host: "db".to_owned(),
            port: 3306,
            database: "staff".to_owned(),
            user: "root".to_owned(),
            password: "hunter2".to_owned(),
            use_ssl: false,
            sqlite_path: PathBuf::new(),
        };
        let dump = format!("{config:?}");
        assert!(!dump.contains("hunter2"), "{dump}");
        assert!(dump.contains("<redacted>"), "{dump}");
    }

    #[test]
    fn an_unknown_backend_is_a_configuration_error() {
        let args = vec![Arg::Int(9)];
        assert!(StoreConfig::from_args(&args).is_err());
        assert_eq!(None, Backend::from_code(9));
        assert_eq!(Some(Backend::Sqlite), Backend::from_code(2));
    }
}
