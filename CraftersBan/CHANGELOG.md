# CraftersBan Changelog

## [3.0] - 2026-12-07 — RECODING

### Native Rust Architecture & CraftersGate 2.1 Integration
- **Full Rust Core Migration**: Rebuilt CraftersBan around a thin translation layer powered by **CraftersGate 2.1**, moving database operations, negative caching, validation, and moderation logic into the native Rust core.
- **Isolated Storage & Independent Per-Type IDs**: Replaced external Java connection pools, drivers, caches, and Redis clients with an isolated SQLite and MySQL/MariaDB engine and dedicated atomic counters so permanent bans, temporary bans, IP bans, mutes, warnings, kicks, unbans, unmutes, and unwarns each generate their own sequential ID instead of exposing global database totals.
- **Unified Rule & Form Evaluation**: Handled duration parsing, input validation, track scaling, lockdown restrictions, shadow bans, and external form security checks natively across backends and proxies.
- **Atomic Staff Rollbacks**: Upgraded staff rollback operations to revert all sanctions issued by a moderator within a single atomic transaction.
- **Consolidated Telemetry Heartbeats**: Connected Spigot, Paper, BungeeCord, and Velocity installations to CraftersGate telemetry with startup registration, periodic 5-minute health pulses, and clean shutdown reporting.

### Dual Announcements, Native Discord Bot & Moderation Workflow
- **Built-In Native Discord Bot Integration (Optional, Self-Hosted)**: Added a customizable Discord bot configuration across backend and proxy deployments powered asynchronously inside CraftersGate 2.1 with zero tick impact and zero external hosting costs.
  - Supports custom Bot Token, Guild ID, and live bot presence with `%online%` and server statistic placeholders.
  - Supports customizable slash command names, descriptions, and embeds (`status`, `history`, `checkban`, `alts`, `ban`, `unban`) with ephemeral privacy controls.
  - Added a public player lookup command (`/status`) accessible in any channel without requiring roles by default (with optional channel restriction) to check active bans and total sanction summaries, while enforcing mandatory role and channel configuration on all staff Discord commands (`history`, `checkban`, `alts`, `ban`, `unban`).
  - Added live Discord slash-command player name autocomplete updated automatically whenever players join on backend servers or BungeeCord/Velocity proxies, and upgraded player lookup across session IP records, punishment history, live cache, and Mojang fallback so first-time or proxy players resolve reliably.
  - Supports bidirectional sync so bans and unbans issued from Discord immediately disconnect online players and broadcast across the server or proxy network.
  - Added a staged Discord bot startup check sequence in console (verifying enabled status, validating the configured bot token, launching the bot, and confirming online connection with clear gateway/authentication error reporting, while skipping startup immediately when disabled or unconfigured).
  - Enabled Discord bot connection and online status even without a fixed server ID (falling back to global slash commands when no server ID is set) and stripped accidental token prefixes safely.
- **Configurable Console, OP, Chat & Discord Protection Rules**: Added granular toggles controlling whether protected players, server operators (OP), or protected-permission holders can be sanctioned from in-game chat or Discord, including options to restrict protection bypasses strictly to the server console, disable automatic OP bypasses in-game, and allow optional Discord Admin or Role ID bypasses.
- **Local & Network-Wide Sanction Broadcasts**: Split public announcements into a local server broadcast (displaying the punished player, reason, and permanent or timed duration) and a separate proxy-wide network announcement that also identifies the originating server.
- **Default Reason & Quick-Reason Suggestions**: Added a configurable default reason when none is provided and added optional quick-reason auto-completion on punishment commands while keeping custom reasons flexible.
- **Translatable Duration Units & Extended Caps**: Added full unit customization for years, months, weeks, days, hours, minutes, seconds, permanent, and expired labels so formatted durations in logs and messages can be freely localized, and extended the default temporary duration ceiling up to 10 years.

### Command Permissions & Access Control
- **Complete Permission Enforcement**: Added explicit permissions across all 30 plugin commands so every moderation, lookup, utility, and administration action requires authorization.
- **Operator Full Access**: Granted server operators (OP) automatic access to all commands without requiring individual permission nodes, while blocking unauthorized players from running administrative commands or viewing restricted help and usage menus.
- **Granular Moderation Bypasses**: Added dedicated permissions for viewing other players' sanction histories, bypassing global chat locks, and exceeding maximum temporary duration caps.

### Configuration Overhaul, Placeholders & Stability Fixes
- **Restructured Configuration Suite & Non-Destructive Upgrades**: Completely rewrote and reorganized all configuration settings—including general behavior, database options, modules, punishment rules, Discord webhooks, GUI log menus, language messages, and proxy templates—with UTF-8 support, and introduced comment-preserving configuration merging so new options are appended safely without overwriting user edits, custom formatting, or comments.
- **Direct Modrinth Version Update Notifications**: Upgraded update alerts to notify console, server operators (OP), and holders of the dedicated update notification permission with configurable messages and the complete direct link to the exact release page on Modrinth.
- **Fully Localizable Discord Embeds**: Made all Discord bot embed titles, `/status` summaries, history entries, footers, and error messages customizable.
- **Redesigned Startup Banner & English Logs**: Introduced a clean, structured startup console banner displaying version, environment, database type, CraftersGate status, PlaceholderAPI integration, and boot time, and standardized console output to English.
- **Placeholder & ID Accuracy Fixes**: Fixed global server ban total placeholders so they work both globally and alongside players, fixed sanction log GUI permanent vs. temporary ban counts, and fixed Discord webhook and interactive log IDs to always show category-specific IDs.
- **Persistent Sanction History, Detailed Context & `/clearhistory`**:
  - Every executed punishment now reliably records its unique sanction ID alongside its category counter so history lookups always display complete context (sanction ID, category ID, status such as active, revoked, expired, or inactive, reason, duration, staff member, server, date/time, and revocation timestamp).
  - Unbans and unmutes strictly preserve original sanction records in the database as revoked entries instead of deleting them, and fixed history pagination so the most recent sanctions always appear on page 1 both in-game and in Discord.
  - Added the `/clearhistory` administration command with subcommands to clear all punishment history (`all`), delete a single sanction record by its ID (`id <sanction_id>`), or clear a specific player's history (`player <player>`), restricted to authorized staff and server operators (OP).
- **Universal Color & UTF-8 Support**: Upgraded text formatting across chat, menus, and kick screens to support MiniMessage, multiple hex syntaxes, BungeeCord hex codes, gradients, and case-insensitive legacy codes cleanly.
- **Java 17 & Multi-Platform Compatibility (1.16.5+)**: Standardized backend and proxy builds to Java 17 on **Paper/Purpur 1.16.5 – 1.21+**, **Velocity 3.1 – 3.4**, **BungeeCord 1.16 – 1.21+**, and **Waterfall 1.16 – 1.20**, adding automatic text-serializer and version-lookup fallbacks so servers on **1.16.5 – 1.19.2** run smoothly without newer Paper runtime dependencies.
