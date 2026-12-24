# CraftersGate Changelog

## [2.5] - 2026-12-24

### Compatibility, Proxy Auto-Fallback & Platform Hardening
- Updated **CraftersGate** to **v2.5** while maintaining configuration compatibility under major config version **2**.
- Established the official ecosystem runtime target as **Java 17+**, **Paper / Purpur 1.16+** on backend servers, and **Velocity 3.1+**, **BungeeCord 1.16+**, and **Waterfall 1.16–1.20** on proxies.
- Added strict backend platform and Minecraft version validation at startup to detect Paper and Purpur reliably and safely disable the plugin with a clear explanation on Spigot-only, CraftBukkit-only, or pre-1.16 servers.
- Distinguished **Waterfall** from **BungeeCord** automatically during proxy startup and diagnostics.
- Added automatic two-attempt proxy handshake verification on backend servers so standalone servers transition cleanly to standalone operation if no proxy responds within two attempts.
- Enforced explicit payload and frame size limits across proxy-backend channels and native bridge calls so oversized or malformed payloads fail safely.
- Removed legacy Spigot Maven repository references and published platform compatibility documentation.