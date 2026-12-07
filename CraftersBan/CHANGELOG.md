# CraftersBan Changelog

## [3.0] - 2026-12-07 — RECODING

### Native Rust Architecture & CraftersGate 2.1 Integration
- **Full Rust Core Migration**: Rebuilt CraftersBan around a thin Java bridge powered by **CraftersGate 2.1**, moving database operations, negative caching, validation, and moderation logic into the native Rust core.
- **Isolated Storage & Built-In Caching**: Replaced external Java connection pools, database drivers, local caches, and Redis clients with an isolated SQLite and MySQL/MariaDB pool plus automatic in-memory caching.
- **Unified Rule & Form Evaluation**: Handled duration parsing, time formatting, input validation, track scaling, lockdown restrictions, shadow bans, and external form security checks natively across backends and proxies.
- **Atomic Staff Rollbacks**: Upgraded staff rollback operations to revert all sanctions issued by a moderator within a single atomic transaction.
- **Consolidated Telemetry Heartbeats**: Connected Spigot, Paper, BungeeCord, and Velocity installations to CraftersGate telemetry with startup registration, periodic 5-minute health pulses, and clean shutdown reporting.

### Command Permissions & Access Control
- **Complete Permission Enforcement**: Added explicit permission nodes across all 30 plugin commands so every moderation, lookup, utility, and administration action requires authorization.
- **Root Admin Command Protection**: Blocked unauthorized players from running main administrative commands or viewing help and usage details without permission, returning clear formatted error messages instead.
- **Granular Moderation Bypasses**: Added dedicated permissions for inspecting other players' sanction histories and bypassing global chat locks.

### Configuration Overhaul & Console Experience
- **Restructured Configuration Suite**: Completely rewrote and reorganized all configuration files—including main settings, database options, feature modules, punishment tracks, Discord webhooks, GUI log menus, language messages, and proxy templates—with clear documentation and UTF-8 support.
- **Redesigned Startup Banner & English Logs**: Introduced a clean, structured startup console banner displaying version, environment, database type, CraftersGate status, PlaceholderAPI integration, and boot time, and standardized all console logs and warnings to English.

### Color Engine, Placeholders & Stability Fixes
- **Universal Color & UTF-8 Support**: Upgraded text formatting across chat, menus, and kick screens to cleanly support MiniMessage tags, multiple hex color syntaxes, BungeeCord hex sequences, gradients, and case-insensitive legacy color codes without corrupting Unicode symbols.
- **Command & Menu Fixes**: Improved previous-UUID lookups, aligned global chat mute bypass behavior, fixed missing permission denial and success messages, and polished sanction log menu placeholders.
- **Java 17 & Multi-Platform Alignment**: Standardized Paper/Spigot, BungeeCord, and Velocity descriptors to v3.0 on Java 17 and synced proxy configuration and bridge handling with CraftersGate 2.1.
