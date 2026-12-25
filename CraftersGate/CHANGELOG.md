# CraftersGate Changelog

## [2.6] - 2026-12-25

### CraftersLogin Native Persistence, Security & Server Identity Core
- Updated **CraftersGate** to **v2.6** while preserving full protocol v1 backward compatibility with **CraftersStaff** and **CraftersBan**.
- Added dedicated native SQLite and MySQL persistence support for **CraftersLogin** (`crafterslogin_accounts`, `crafterslogin_sessions`, `crafterslogin_meta`, and `premium_users`), replacing legacy JVM connection pools and drivers cleanly.
- Added atomic, database-persisted unique **8-character Server Identity** generation for **CraftersSentinel** synchronization across standalone servers and shared proxy databases without storing secrets in YAML files.
- Added native in-memory brute-force attempt tracking, temporary/permanent IP lockouts, and password complexity validation rules inside the Rust core.
- Activated consolidated telemetry heartbeat reporting for **CraftersLogin** alongside **CraftersStaff** and **CraftersBan**.

## [2.5] - 2026-12-24

### Compatibility, Proxy Auto-Fallback & Platform Hardening
- Updated **CraftersGate** to **v2.5** while maintaining configuration compatibility under major config version **2**.
- Established the official ecosystem runtime target as **Java 17+**, **Paper / Purpur 1.16+** on backend servers, and **Velocity 3.1+**, **BungeeCord 1.16+**, and **Waterfall 1.16–1.20** on proxies.
- Added strict backend platform and Minecraft version validation at startup to detect Paper and Purpur reliably and safely disable the plugin with a clear explanation on Spigot-only, CraftBukkit-only, or pre-1.16 servers.
- Distinguished **Waterfall** from **BungeeCord** automatically during proxy startup and diagnostics.
- Added automatic two-attempt proxy handshake verification on backend servers so standalone servers transition cleanly to standalone operation if no proxy responds within two attempts.
- Enforced explicit payload and frame size limits across proxy-backend channels and native bridge calls so oversized or malformed payloads fail safely.
- Removed legacy Spigot Maven repository references and published platform compatibility documentation.