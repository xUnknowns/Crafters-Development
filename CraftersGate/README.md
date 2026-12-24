# CraftersGate

Native Rust core, binary wire contract, and cross-platform proxy bus for the Crafters plugin suite (**CraftersStaff**, **CraftersBan**, and future Crafters satellites).

## Compatibility Policy

| Platform | Role | Supported Versions | Notes |
| :--- | :--- | :--- | :--- |
| **Paper** | Backend | **1.16.5 – 1.21+** | Official minimum backend target |
| **Purpur** | Backend | **1.16.5 – 1.21+** | Full Paper-compatible support |
| **Velocity** | Proxy | **3.1.0 – 3.4.x** | Native core host + proxy bus |
| **BungeeCord** | Proxy | **1.16 – 1.21+** | Native core host + proxy bus |
| **Waterfall** | Proxy | **1.16 – 1.20** | Automatically detected and supported |
| **Spigot / CraftBukkit / < 1.16** | Unsupported | **Not Supported** | Disabled safely at startup |

### System Requirements
- **Java**: Java 17 or newer.
- **OS / Architecture**: Windows `x86_64` or Linux `x86_64` (for the bundled native Rust core).
- **Minecraft**: **1.16+** required on all backend servers.

## Installation

### Standalone Mode (Single Backend Server)
1. Stop your Paper or Purpur 1.16+ server.
2. Place `CraftersGate-v2.5.jar` inside `plugins/`.
3. Place your satellite plugins (`CraftersStaff`, `CraftersBan`) inside `plugins/`.
4. Start the server. CraftersGate extracts and loads the native core automatically before satellites initialize (`load: STARTUP`).

### Proxy Network Mode (Velocity / BungeeCord / Waterfall + Backends)
1. Install `CraftersGate-v2.5.jar` in the `plugins/` folder of your **proxy** AND every **backend Paper/Purpur 1.16+ server**.
2. Install `CraftersStaff` / `CraftersBan` as configured for your network layout.
3. Backends communicate with the proxy core over the `craftersgate:bus` messaging channel (protocol v1, `30,000`-byte frame ceiling).

## Build Commands

```bash
# Build native Rust core + Gate API + shaded plugin JAR (with bundled native library)
mvn clean package
```

Rust workspace tests (`gate-core-rust`):

```bash
cd gate-core-rust
cargo fmt --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
```
