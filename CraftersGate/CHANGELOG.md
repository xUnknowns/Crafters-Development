# CraftersGate Changelog

## [1.8] - 2026-12-03

### Added
- **Consolidated Ecosystem Telemetry (`telemetry_version: 2`)**: `CraftersGate` is now the single plugin responsible for aggregating ecosystem telemetry (`CraftersGate`, `CraftersStaff`, `CraftersBan`, `CraftersLogin`) and dispatching consolidated heartbeats.
- **Persistent Installation Identity (`telemetry.id`)**: Automatically generates and preserves a random UUID v4 in `plugins/CraftersGate/telemetry.id` decoupled from server IPs, domains, hostnames or player data, plus an ephemeral per-boot `session_id` to separate restarts from invalid uptime.
- **Real-Time Online/Offline Reporting**: Sends `server_status: "online"` during heartbeats/validation and dispatches a fast `"offline"` shutdown signal on clean `onDisable` / `onProxyShutdown` across Paper, BungeeCord and Velocity.
- **Optional Region Override & Public Join Address**: Added `telemetry.region` (`enabled`, `code`) and `telemetry.server-address` (`enabled`, `address`), both disabled and empty by default.
- **Administrative Command & Editable Command Messages**: Added `/crafters telemetry status` and `/crafters telemetry validate` (permission `craftersgate.telemetry`) across Paper/Bukkit, BungeeCord and Velocity, with editable `telemetry.messages` in `config.yml`, `[CraftersGate] >> ` prefix and universal color support (`&`, `§`, `&#RRGGBB`, `<#RRGGBB>`, and basic tags).
- **Internal Satellite Status Protocol**: Added `TELEMETRY_STATUS` (`GateWire.EventKind` / `engine::event`) and JNI `reportPluginTelemetry`, `pollTelemetryNotice`, `getTelemetryStatus`, `validateTelemetry` and `shutdownTelemetry`.
- **Complete CraftersBan Native Domain (`gate-protocol::ban`, `gate-store::ban`, `ban_store_slot`)**: Added dedicated SQLite/MySQL persistence pool (`BanEvent.STORE_CONFIG`), bounded negative caching (`BanQueryCache`), input validation (`VALIDATE_INPUT`), duration formatting (`FORMAT_DURATION`), track scaling (`RESOLVE_TRACK`), external form policy (`EVALUATE_EXTERNAL_FORM`), atomic rollback (`PUNISH_DEACTIVATE_BY_STAFF`), recent/staff history (`PUNISH_RECENT_HISTORY`, `PUNISH_BY_STAFF`), active warning/IP/count queries (`PUNISH_MOST_RECENT_WARN`, `PLAYER_KNOWN_IPS`, `PUNISH_COUNTS`, `PUNISH_NEXT_TYPE_ID`), and `CraftersBan` telemetry registration (`BanEvent.CONFIG`).

### Fixed
- **Java 17 Telemetry Colorizer Compilation**: Replaced invalid `Character.toLower(char)` call with `Character.toLowerCase(char)` in `GateTelemetryReporter#isLegacyCode` so `gate-plugin` compiles cleanly in CI.
- **Double Console Prefix**: Removed duplicate `[CraftersGate] [CraftersGate]` log prefix in Paper and BungeeCord telemetry log sinks.
- **Hex Color Comment Stripping**: Fixed `GateTelemetryConfig` comment stripping so `#` inside quoted `&#RRGGBB` / `<#RRGGBB>` strings is preserved cleanly.
- **Unmodified Config Preservation**: Preserved configured `installation_type` values verbatim instead of silently coercing typos to `Standalone`, allowing authoritative Server validation.

### Improvements
- **English Localization Standardization**: Translated all default `telemetry.messages`, placeholder labels (`Not shared`, `Connected`/`Pending`, `Enabled`/`Disabled`, `Accepted`/`Anonymous`), default fallback action hints, sample `display-name` (`MyNetwork`), and test fixtures to English.
- **Non-Blocking Validation & Retries**: Background heartbeat loop uses async Tokio requests with 60s startup delay, bounded 5s/15s retries reusing the same `pulse_id`, and non-blocking sample updates.
- **Anti-Spam Console Reporting**: Categorized diagnostic output (critical rejections vs `debug`-only duplicates/retries) with a 20-minute cooldown per identical error that automatically resets when config changes or `ACCEPTED` is received.
- **Unified Multi-Platform Telemetry Loader**: Consolidated Paper, BungeeCord and Velocity startup/reload handling through `GateTelemetryReporter`.

### Security
- **Privacy by Default**: `share-server-name`, `region` and `server-address` default to `false`; sensitive tokens, secrets, raw payloads and player identities are never transmitted or logged.
- **Non-Destructive Config Updates**: Merged new telemetry keys and command message blocks cleanly via `gate-yaml` without overwriting operator edits.
