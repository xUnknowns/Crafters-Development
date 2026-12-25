# CraftersLogin Changelog

## [3.1] - 2026-12-25 — Rust Core Recoding & CraftersSentinel Bridge

### Native CraftersGate Core Migration
- Rebuilt **CraftersLogin** to **v3.1** on top of **CraftersGate v2.6** (`protocol v1`), delegating all database persistence (`SQLite` & `MySQL/MariaDB`) for accounts, sessions, server metadata, and proxy premium state directly to the native Rust core.
- Removed bundled JVM database drivers (`H2`, `HikariCP`), reducing plugin size and eliminating Java SQL pool contention and lock errors.
- Moved IP brute-force lockout state and password complexity validation into the native Rust core with deterministic fail-closed validation.
- Integrated non-destructive YAML configuration merging on startup for `config.yml`, `messages.yml`, and `sentinel.yml` so server owners never lose comments or custom values.
- Activated consolidated anonymous telemetry heartbeat reporting through **CraftersGate**.

### CraftersSentinel Real-Time Bridge
- Added a unique permanent **8-character Server Identity** generated automatically on first boot and persisted exclusively inside the database (never stored in `.yml` files).
- Added `/serverid` (and `/cl serverid`) restricted by `crafterslogin.admin.serverid` (default OP) with one-click clipboard copy support for in-game administrators.
- Added dedicated configuration file `sentinel.yml` (disabled by default until a valid secret token is provided) with live reload support via `/cl reload` that cleanly rotates tokens and drops previous remote sessions.
- Implemented native Java 17 WebSocket synchronization (`player_join`, `player_auth_update`, `player_quit`, and `sync_response`) with keep-alive heartbeats and exponential backoff reconnection without blocking the server main thread.
- Added strict remote command execution supporting only `forcelogin` and `unregister` dispatched safely on the server main thread with structured `command_result` acknowledgements.

### Official Platform & Proxy Support
- Standardized official runtime compatibility to **Java 17+**, **Paper / Purpur 1.16+**, **Velocity 3.1+**, **BungeeCord 1.16+**, and **Waterfall 1.16–1.20**, refusing startup safely on unsupported pre-1.16 or Spigot/CraftBukkit-only servers.
- Unified Velocity and BungeeCord/Waterfall proxy bootstraps behind CraftersGate native storage and added automatic standalone fallback when no proxy responds during startup.
