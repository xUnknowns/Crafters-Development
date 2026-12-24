# CraftersBan

Punishment, rollback, history, lockdown, and native Discord moderation suite for backend servers and proxy networks powered by **CraftersGate 2.1**.

## Compatibility Policy

| Platform | Role | Supported Versions | Notes |
| :--- | :--- | :--- | :--- |
| **Paper** | Backend | **1.16.5 – 1.21+** | Official minimum backend target |
| **Purpur** | Backend | **1.16.5 – 1.21+** | Full Paper-compatible support |
| **Velocity** | Proxy | **3.1.0 – 3.4.x** | Proxy sync, network kick/ban & Discord bot |
| **BungeeCord** | Proxy | **1.16 – 1.21+** | Proxy sync, network kick/ban & Discord bot |
| **Waterfall** | Proxy | **1.16 – 1.20** | Automatically detected and supported |
| **Spigot / CraftBukkit / < 1.16** | Unsupported | **Not Supported** | Disabled safely at startup |

### Requirements
- **Java**: Java 17 or newer.
- **Required Dependency**: **CraftersGate v2.1** (protocol v1) must be installed and enabled on every backend server and proxy running CraftersBan.
- **Minecraft**: **1.16+** required on all backend servers.

## Installation

### Standalone Mode (Single Backend Server)
1. Install `CraftersGate-v2.1.jar` and `craftersban-v3.0.jar` in `plugins/` on your Paper or Purpur 1.16+ server.
2. Configure `settings/database.yml` (SQLite is ready out of the box inside CraftersGate's Rust core; MySQL/MariaDB is optional).
3. Restart the server. CraftersBan verifies platform compatibility and the CraftersGate protocol handshake before enabling commands and listeners.

### Proxy Mode (Velocity / BungeeCord / Waterfall + Backends)
1. Install `CraftersGate-v2.1.jar` and `craftersban-v3.0.jar` on your **proxy** AND on each **Paper / Purpur 1.16+ backend**.
2. Use shared MySQL/MariaDB in `settings/database.yml` and `proxy-config.yml`, or keep local SQLite with internal TCP / `craftersban:network` plugin-messaging sync (max 30,000 bytes for plugin messaging, 8 MiB for internal TCP frames).

## Build Command

```bash
mvn clean package
```
