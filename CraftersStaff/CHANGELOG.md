# CraftersStaff Changelog

## [3.6] - 2026-12-24

### Compatibility & CraftersGate Alignment Patch
- Standardized the official support baseline on **Paper / Purpur 1.16+** backends, **Velocity 3.1+**, **BungeeCord 1.16+**, and **Waterfall 1.16–1.20** on Java 17+, removing official support for Spigot-only, CraftBukkit-only, and pre-1.16 environments.
- Added startup backend platform validation (`BackendPlatform`) to stop cleanly with clear console diagnostics on Spigot, CraftBukkit, or Minecraft versions below 1.16.
- Enforced strict **CraftersGate** availability and wire-protocol version verification (`GateVersions.PROTOCOL_VERSION`) across backend (`StaffGate`) and proxy bootstraps (`CraftersStaffBungee`, `CraftersStaffVelocity`), requiring `CraftersGate` in both `bungee.yml` and `velocity-plugin.json`.
- Removed active legacy `"BungeeCord"` Forward channel routing (`LegacyMessenger`), Spigot action-bar fallbacks, NMS packet/head reflection, and legacy `ChatColor` dependencies in favor of Paper 1.16+ and Adventure/Gate-validated pipelines.
- Fixed standalone vs. proxy mode detection so standalone backend servers no longer attempt proxy plugin messaging or emit carrier warnings.
- Added payload size-ceiling checks across CraftersGate envelopes and proxy-backend frames.
