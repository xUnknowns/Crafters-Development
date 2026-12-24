# CraftersBan Changelog

## [3.0] - 2026-12-24 — RECODING & Compatibility Patch

### Official Compatibility & Platform Baseline
- Established official support for **Paper / Purpur 1.16.5 – 1.21+**, **Velocity 3.1.0 – 3.4.x**, **BungeeCord 1.16 – 1.21+**, and **Waterfall 1.16 – 1.20** on **Java 17+**.
- Removed official support for Spigot-only servers, CraftBukkit-only environments, and Minecraft versions older than 1.16, adding startup platform validation (`BackendPlatform`) that logs the detected environment and safely disables the plugin on unsupported servers.
- Added compatibility fallbacks for **Paper / Purpur 1.16.5 – 1.19.2** (version metadata, plain-text chat extraction, and hex-capable component parsing when MiniMessage is unavailable).

### CraftersGate Integration, Protocol Validation & Fail-Safe Hardening
- Built CraftersBan on **CraftersGate 2.1** (wire protocol v1), delegating persistence, negative caching, duration parsing, track scaling, lockdown restrictions, external form verification, consolidated telemetry, and the optional native Discord bot runtime to the Rust core.
- Enforced strict startup **CraftersGate** wire-protocol handshakes across backend and proxy bootstraps (`BanGate`, `ProxyRustBridge`), rejecting missing cores, unloaded binaries, and protocol mismatches safely with clear diagnostics.
- Added explicit payload size-limit checks (`30,000` bytes for plugin messaging, `8 MiB` for internal TCP frames, `64 KiB` for CraftersGate envelopes) and strict malformed-JSON validation (`NetworkCodec`), ensuring failed punishments never leak sensitive IP data or corrupt proxy caches.
- Distinguished **Waterfall** proxies cleanly from **BungeeCord** in proxy startup logs and updated muted/chat-filter listeners to send parsed Adventure components.

### Moderation, History & Discord Bot
- Maintained independent sequential counters per sanction/revocation category, dual local and proxy-wide announcements, customizable duration unit labels, configurable OP/Console/Discord protection bypass rules, `/history` with full sanction ID context (preserving revoked records across unbans/unmutes), and `/clearhistory` (`all`, `id`, `player`).
- Built-in optional asynchronous Discord bot integration with `%online%` / server placeholders, public `/status` lookup, mandatory role/channel enforcement on staff Discord commands, live player autocomplete, and bidirectional server/proxy kick synchronization.
