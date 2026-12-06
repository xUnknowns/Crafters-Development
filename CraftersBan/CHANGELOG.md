# CraftersBan Changelog

## [3.0] - 2026-12-06 — RECODING

### Added
- **Rust Native Core Migration (via CraftersGate)**: Migrated `CraftersBan` persistence, negative caching, state rules, validation, track scaling and external form evaluation into `CraftersGate`'s Rust workspace (`gate-protocol::ban`, `gate-store::ban`, `gate-native`).
- **Thin Java Bridge (~10% Communication Layer)**: Added shared `BanEnvelopes` (`craftersban-core`), `BanGate`, `RustPunishmentRepository`, `RustLockdownManager` (`craftersban-spigot`), and `ProxyRustBridge` (`craftersban-proxy`) communicating strictly over `byte[]` envelopes.
- **Dedicated SQL Pool & Consolidated Telemetry**: Configured an independent Rust `ban_store_slot()` pool (`BanEvent.STORE_CONFIG`) supporting SQLite and MySQL/MariaDB without colliding with `CraftersStaff`, and registered `CraftersBan` with `CraftersGate` consolidated telemetry (`BanEvent.CONFIG`).

### Fixed
- **Java 17 & Proxy Metadata Sync**: Upgraded `CraftersBan` to `3.0` on Java 17 aligned with `gate-api`, set `depend: [CraftersGate]` across Bukkit, BungeeCord (`bungee.yml`), and Velocity (`velocity-plugin.json`), and synced proxy descriptor versions (`3.0`).
- **Pre-Resolved Security Hierarchy**: Standardized protection-list/permission bypasses (`PUNISH_PREFLIGHT`) and external form verification flags (`BanFlags.FORM_*`) cleanly before Rust evaluation.

### Improvements
- **Zero Java JDBC / Cache / Redis Bloat**: Removed `SqlPunishmentRepository`, `CachedPunishmentRepository`, `ProxyDatabaseManager`, `RedisManager`, `HikariCP`, `H2`, `MySQL Connector/J`, `Caffeine` and `Jedis` from `CraftersBan` modules; Rust now handles both SQL and bounded in-memory negative caching (`5 min` active TTL, `10 min` known-IP TTL).
- **Atomic Staff Rollbacks**: Upgraded `RollbackCommand` to execute `rollbackByStaff` (`PUNISH_DEACTIVATE_BY_STAFF`) in a single atomic Rust SQL transaction instead of sequential N+1 revocations.
- **Unified Rule & Form Evaluation**: Delegated `DurationParser`, `TimeFormatter`, `ValidationUtils`, `TrackManager`, `ShadowBanManager`, `LockdownManager` (`canLogin` / `canChat`) and `ExternalFormParser` policy rules (anti-replay `<= 60s`, sanction whitelist, max duration caps) to Rust.

### Security
- **Fail-Closed Gate Bridge**: Binary `GateDecision` decoding fails closed on malformed/unconnected bridge calls, and both Bukkit/Proxy bootstraps require `CraftersGate` at startup so no split-brain state can occur.
