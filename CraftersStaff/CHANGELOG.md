# CraftersStaff Changelog

## [3.3] - 2026-12-03

### Added
- **Consolidated Telemetry Bridge (`StaffGate`, `StaffEnvelopes`)**: Integrated `CraftersStaff` with `CraftersGate` v1.8 consolidated telemetry via internal `TELEMETRY_STATUS` and `CONFIG` envelopes on Paper/Bukkit, plus reflection updates on BungeeCord (`CraftersStaffBungee`) and Velocity (`CraftersStaffVelocity`).
- **Lifecycle State Reporting**: Automatically refreshes satellite status every 5 minutes and reports `enabled: false` to `CraftersGate` during clean shutdown (`onDisable` / `onProxyShutdown`).
- **Release Metadata & Wire Tests**: Added release entry `3.3` in `updates.yml` and wire contract coverage (`telemetryStatusKeepsTheWireOrder`, `UpdateCheckerTest`).

### Fixed
- **Note Info Pagination & ClearChat Webhook Localization**: Replaced remaining non-English UI/webhook strings (`[Anterior]` / `[Siguiente]` in `NoteCommand` and `"Chat Limpiado"` / Spanish ClearChat Discord embed copy in `ClearChatCommand`) with English (`[Previous]` / `[Next]`, `"Chat Cleared"`).
- **False Modrinth Update Alerts (`UpdateChecker`)**: Fixed version checks comparing archived `v12.0.0` releases (April 2026) as newer than `3.x` builds. Modrinth releases are now evaluated by `date_published` and active generation so legacy `>= 10.x` tags no longer trigger false update notifications.

### Improvements
- **Zero Direct Telemetry HTTP Requests**: Eliminated redundant outbound telemetry requests from `CraftersStaff` (`config.yml` updated to document that `telemetry.enabled` now controls reporting through `CraftersGate`), preventing duplicate installation, region and uptime counts.
- **Multi-Platform Shutdown Hygiene**: Cancelled scheduled telemetry tasks cleanly on Bukkit, BungeeCord and Velocity teardown.
