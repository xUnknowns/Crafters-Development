# CraftersBan Changelog

## [3.4] - 2026-12-24 — Ecosystem Compatibility & Proxy Auto-Fallback

### Official Compatibility, Version Alignment & Standalone Auto-Fallback
- Updated **CraftersBan** to **v3.4** (aligned with **CraftersGate v2.5** and configuration major version **3** across all configuration files).
- Fixed false-positive proxy detection on standalone Paper 1.20+ servers and added an automatic two-attempt proxy connection fallback so backends switch cleanly to standalone mode after two failed attempts instead of retrying indefinitely.
- Established official support for **Paper / Purpur 1.16.5 – 1.21+**, **Velocity 3.1.0 – 3.4.x**, **BungeeCord 1.16 – 1.21+**, and **Waterfall 1.16 – 1.20** on **Java 17+**, removing official support for Spigot-only, CraftBukkit-only, and pre-1.16 servers with clear startup diagnostics.
- Added compatibility fallbacks for **Paper / Purpur 1.16.5 – 1.19.2** (plugin metadata lookup, plain-text chat extraction, and hex-capable component parsing when MiniMessage is absent).

### CraftersGate Handshake, Payload Validation & Fail-Safe Hardening
- Enforced strict startup **CraftersGate** wire-protocol handshakes across backend and proxy bootstraps, rejecting missing cores, unloaded binaries, and protocol mismatches safely with clear logs.
- Added explicit payload size-limit checks and strict malformed-JSON validation before dispatching or forwarding sync frames, ensuring failed communications cancel safely without mutating caches or leaking private IP addresses in logs.
- Distinguished **Waterfall** proxies from **BungeeCord** in proxy startup logs and updated muted and chat-filter listeners to send parsed formatted components.