# CraftersGate Changelog

## [2.1] - 2026-12-07

### CraftersBan Native Compatibility & Punishment Engine
- Introduced full native support in the Rust core for **CraftersBan 3.0** across Paper, Spigot, BungeeCord, and Velocity.
- Added an isolated SQL storage pool dedicated to punishment data supporting SQLite and MySQL/MariaDB, preventing resource contention with staff moderation storage.
- Maintained strictly independent sequential counters per category so permanent bans, temporary bans, IP bans, mutes, warnings, kicks, unbans, unmutes, and unwarns each keep their own dedicated numbering sequence, backed by expanded global statistics counters.
- Implemented bounded in-memory negative caching for active punishments and known player IP addresses to reduce repetitive database lookups under high load.
- Added native input validation, extended duration parsing (supporting seconds, minutes, hours, days, weeks, months, and years), progressive track escalation, and preflight protection checks.
- Implemented native evaluation for external sanction forms with anti-replay timestamps, action whitelists, and maximum duration caps.
- Added atomic staff rollback support alongside native queries for recent sanction history, staff activity logs, active warnings, known IP lookups, and per-type punishment counters.
- Guaranteed reliable unique sanction ID capture on punishment creation, preserved full sanction history records without deletion when punishments are deactivated, and added native history deletion operations supporting full clears, single sanction removal by ID, and per-player history removal.

### Consolidated Telemetry, Permissions, Discord Bot & Ecosystem Sync
- Built an optional, asynchronous native Discord Bot runtime directly inside the core for **CraftersBan**, running off the main server thread with zero server tick impact, live player-count status support, Guild slash command registration, custom role/channel restrictions, ephemeral responses, and bidirectional kick/announcement sync.
- Added real-time player join indexing and live slash-command autocomplete suggestions (prioritizing online players), resilient player resolution across known IPs, punishment history, live session cache, and Mojang profile fallback, plus configurable Discord protection validation and a public `/status` command alongside mandatory role/channel configuration for staff commands.
- Improved native Discord bot startup diagnostics, token normalization, global slash-command fallback when no Guild ID is configured, and live online/error gateway state reporting.
- Connected **CraftersBan** into CraftersGate's consolidated telemetry pipeline across backend servers and proxy networks.
- Added support for reporting CraftersBan installation state, active status, version metadata, periodic health heartbeats, and graceful shutdown signals.
- Enforced permission requirements across every available CraftersGate command on Paper, Spigot, BungeeCord, and Velocity, while granting server operators (OP) automatic access on backend servers without requiring individual permission nodes.
- Synchronized plugin descriptors, API artifacts, multi-platform banners, and native core metadata to **v2.1**.

### Proxy Compatibility & Build Stability
- Fixed proxy database configuration forwarding and removed-sanction metadata propagation for BungeeCord and Velocity networks.
- Resolved native Rust compiler warnings, formatting rules, and import hygiene checks to keep automated multi-platform builds clean.

---

## [1.8] - 2026-12-03

### Added
- **Consolidated Ecosystem Telemetry**: Established CraftersGate as the unified telemetry aggregator across CraftersGate, CraftersStaff, CraftersBan, and CraftersLogin.
- **Persistent Installation Identity**: Automatically generates and preserves an anonymous random installation identifier alongside per-session tracking decoupled from server IPs, domains, or player data.
- **Real-Time Online & Offline Reporting**: Dispatches live online status during heartbeats and validation, plus immediate offline shutdown signals on clean server or proxy stops across Paper, BungeeCord, and Velocity.
- **Optional Region & Server Address Sharing**: Added opt-in region code and public join address reporting, both disabled and private by default.
- **Administrative Telemetry Commands**: Added multi-platform status and validation commands with configurable messages, branded prefixing, and universal hex/legacy color formatting.

### Fixed
- **Java 17 Color Handling**: Fixed telemetry color parsing compatibility for Java 17 multi-platform builds.
- **Clean Console Output**: Removed duplicate plugin prefixes in Paper and BungeeCord telemetry logs.
- **Hex Color Parsing**: Prevented inline configuration comment stripping from breaking quoted hex color codes.
- **Strict Server Validation**: Preserved configured installation types verbatim so the telemetry backend validates entries accurately.

### Improvements
- **English Localization Standardization**: Standardized all default telemetry messages, placeholder labels, and diagnostic hints to clean English.
- **Non-Blocking Retries & Anti-Spam Logging**: Added asynchronous background heartbeats with bounded retries and smart diagnostic log throttling.

### Security
- **Privacy by Default**: Disabled server name, region, and public address sharing out of the box and ensured sensitive tokens or player data are never transmitted or logged.
- **Safe Configuration Updates**: Preserved administrator edits when merging new configuration keys on startup.
