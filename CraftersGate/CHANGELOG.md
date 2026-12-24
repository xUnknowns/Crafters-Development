# CraftersGate Changelog

## [2.1] - 2026-12-24

### Compatibility & Platform Hardening
- Established the official ecosystem runtime target as **Java 17+**, **Paper / Purpur 1.16+** on backend servers, and **Velocity 3.1+**, **BungeeCord 1.16+**, and **Waterfall 1.16–1.20** on proxies.
- Added strict backend platform and version validation at startup (`BackendPlatform`) to detect Paper and Purpur reliably and safely disable CraftersGate with a clear explanation on Spigot-only, CraftBukkit-only, or pre-1.16 servers before registering bridge services.
- Distinguished Waterfall proxies from BungeeCord during proxy transport identification and startup diagnostics.
- Added explicit size-ceiling checks (`MAX_FRAME` / `MAX_MESSAGE_BYTES`) on incoming bus frames and native `GateTransport` bridge payloads so oversized payloads fail closed with clear diagnostics.
- Removed legacy Spigot Maven repository references and aligned multi-platform documentation (`README.md`).

### Native Core & Satellite Integration
- Full native Rust core integration (`gate-protocol` / `gate-store` / `gate-native` v1) powering isolated persistence, caching, validation, and consolidated ecosystem telemetry for **CraftersStaff** and **CraftersBan**.
