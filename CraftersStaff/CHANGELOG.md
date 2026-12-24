# CraftersStaff Changelog

## [3.9] - 2026-12-24

### Compatibility, Proxy Auto-Fallback & CraftersGate Alignment
- Updated **CraftersStaff** to **v3.9** (aligned with **CraftersGate v2.5** and configuration major version **3**).
- Standardized the official support baseline on **Paper / Purpur 1.16+** backends, **Velocity 3.1+**, **BungeeCord 1.16+**, and **Waterfall 1.16–1.20** on Java 17+, removing official support for Spigot-only, CraftBukkit-only, and pre-1.16 environments.
- Added startup backend platform validation to disable cleanly with clear console diagnostics on Spigot, CraftBukkit, or Minecraft versions below 1.16.
- Enforced strict **CraftersGate** availability and wire-protocol verification across backend and proxy bootstraps, requiring CraftersGate on Velocity, BungeeCord, and Waterfall.
- Fixed standalone vs. proxy detection on Paper 1.20+ servers and added an automatic two-attempt proxy handshake fallback so standalone backends stop waiting on a proxy and switch cleanly to standalone mode.
- Removed active legacy BungeeCord Forward channel routing, Spigot action-bar and durability fallbacks, NMS packet/head reflection, and deprecated color-code stripping in favor of Paper 1.16+, Adventure, and CraftersGate-validated pipelines.
- Added payload size-ceiling checks across CraftersGate envelopes and proxy-backend frames.
- Fixed hex color and MiniMessage rendering across staff hotbar items, menus, chat messages, and action bars so custom RGB colors display properly instead of literal hex codes.
- Improved `/staff` entry and exit handling to verify the player's current game mode first, avoiding redundant mode switches for players already in Creative while preserving inventory, experience, flight state, and prior game mode according to configuration.
