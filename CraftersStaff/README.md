# CraftersStaff

Full staff moderation suite (Staff Mode, Vanish, Freeze, Staff Chat, Alerts, Reports, Notes, and Audit Logs) powered natively by **CraftersGate 2.1**.

## Compatibility Policy

| Platform | Role | Supported Versions | Notes |
| :--- | :--- | :--- | :--- |
| **Paper** | Backend | **1.16.5 – 1.21+** | Official minimum backend target |
| **Purpur** | Backend | **1.16.5 – 1.21+** | Full Paper-compatible support |
| **Velocity** | Proxy | **3.1.0 – 3.4.x** | Requires CraftersGate on proxy |
| **BungeeCord** | Proxy | **1.16 – 1.21+** | Requires CraftersGate on proxy |
| **Waterfall** | Proxy | **1.16 – 1.20** | Automatically detected and supported |
| **Spigot / CraftBukkit / < 1.16** | Unsupported | **Not Supported** | Disabled safely at startup |

### Requirements
- **Java**: Java 17 or newer.
- **Required Dependency**: **CraftersGate v2.5** (protocol v1) must be installed and enabled on every backend server and proxy running CraftersStaff.
- **Minecraft**: **1.16+** required on all backend servers.

## Installation

### Standalone Mode (Single Backend Server)
1. Install `CraftersGate-v2.5.jar` and `CraftersStaff-v3.9.jar` in `plugins/` on your Paper or Purpur 1.16+ server.
2. Ensure `network.proxy-mode: false` in `config.yml`.
3. Start the server; all vanish, freeze, staff mode, reports, and notes run locally through CraftersGate's native Rust core.

### Proxy Mode (Velocity / BungeeCord / Waterfall + Backends)
1. Install `CraftersGate-v2.5.jar` on your proxy and on every backend Paper/Purpur server.
2. Install `CraftersStaff-v3.9.jar` on your proxy (or both proxy and backends with shared MySQL credentials in `config.yml` and `network.proxy-mode: true`).
3. CraftersStaff validates CraftersGate presence and protocol version on startup before opening proxy synchronization.

## Build Command

```bash
mvn clean package
```
