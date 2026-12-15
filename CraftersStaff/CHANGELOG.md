# CraftersStaff Changelog

## [3.6] - 2026-12-08

### Ecosystem Upgrade & CraftersGate 2.1 Sync
- Updated **CraftersStaff** to **v3.6** across backend servers (Paper/Spigot) and proxy networks (BungeeCord/Waterfall and Velocity).
- Synchronized integration with **CraftersGate 2.1** for consolidated telemetry reporting and native moderation storage.

### Permissions & Operator Access Control
- Enforced mandatory permission checks across all staff and administration commands—including the main management and help command, staff mode, freeze, vanish, inventory inspection, clear chat, staff chat, and staff notes—preventing regular players from running them without authorization.
- Kept player reporting accessible to normal users while strictly guarding report listings and report moderation actions with staff permissions.
- Added full server operator (OP) access across backend commands so operators can execute all staff and administrative commands without needing individual permission nodes.

---

## [3.3] - 2026-12-03

### Added
- **Consolidated Telemetry Bridge**: Integrated CraftersStaff with CraftersGate consolidated telemetry across Paper/Bukkit, BungeeCord, and Velocity.
- **Lifecycle State Reporting**: Automatically refreshes satellite status every 5 minutes and reports clean shutdown state to CraftersGate.

### Fixed
- **Localization Standardization**: Translated remaining non-English pagination labels and ClearChat webhook copy into English.
- **False Update Alerts**: Filtered legacy release tags by publish date and active generation so older versions no longer trigger false update notifications.

### Improvements
- **Centralized Telemetry Reporting**: Removed direct outbound telemetry requests in favor of CraftersGate's consolidated pipeline with clean shutdown task cancellation.
