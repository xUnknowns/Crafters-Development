# CraftersSentinel Desktop

Desktop app to manage the Minecraft authentication plugin **CraftersLogin** (Spigot/Paper)
in real time. Built with **Tauri v2** (Rust) and **React + TypeScript + Tailwind CSS**, with
low RAM/CPU usage: WebSockets, backoff reconnection, on-disk texture caching and data
processing all live exclusively in Rust.

## Features

- **Connection** over `ws://`/`wss://` with a token (headers + first `auth` frame), server
  profiles saved to disk and exponential automatic reconnection (1 s → 30 s).
- **Live player list** with instant search (name/UUID) and animated filters:
  All, Premium, Cracked, Unauthenticated.
- **Player inspector**: interactive 3D skin (`skinview3d`) with poses, rotation pause and
  PNG download; identity, UUID with animated copy, first join, total playtime, live session
  counter, authentication status, IP hidden behind an eye button, country and alt accounts.
- **Quick actions** with two-step confirmation: Force login, Reset password (`unregister`),
  Kick (`kick`) and Ban IP (`ban_ip`).
- **Local cache** of heads/skins in the app cache folder (7-day TTL).

## Layout

```
├─ src/                       React frontend (Vite)
│  ├─ App.tsx                 Global state + Tauri event subscription
│  ├─ components/
│  │  ├─ ConnectionScreen.tsx Connection modal/view + saved profiles
│  │  ├─ PlayerList.tsx       Live list, search and filters
│  │  ├─ PlayerCard.tsx       Player card (LED, badges)
│  │  ├─ PlayerInspector.tsx  Detail panel + stats + actions
│  │  ├─ SkinViewer3D.tsx     Interactive 3D viewer (skinview3d)
│  │  ├─ ConfirmActionButton.tsx  Button with visual confirmation
│  │  └─ …
│  ├─ lib/bridge.ts           Typed bridge: Tauri invoke/events (and web demo)
│  ├─ lib/demo.ts             Simulator for the web preview without Tauri
│  ├─ lib/format.ts           Formatting of times, IPs, filters and actions
│  └─ types.ts                Contracts shared with Rust
├─ src-tauri/                 Rust backend
│  ├─ src/main.rs             Binary entry point
│  ├─ src/lib.rs              Tauri builder + command registration
│  ├─ src/models.rs           PlayerData, ServerProfile, ConnectionState, WS messages
│  ├─ src/ws.rs               WebSocket client, auth, backoff, frontend events
│  ├─ src/cache.rs            Download and disk cache of heads/skins
│  ├─ src/profiles.rs         Profile persistence (servers.json, 0600 on Unix)
│  ├─ src/commands.rs         Tauri commands
│  └─ tauri.conf.json         App configuration, CSP and asset protocol
├─ docs/plugin-protocol.md    JSON specification of the WebSocket protocol
└─ scripts/generate-icon.mjs  Generates assets/icon-source.png and public/icon.png
```

## Commands

```bash
pnpm install            # frontend dependencies
pnpm dev                # frontend only at http://localhost:3000 (browser demo mode)
pnpm typecheck          # type checking
pnpm build              # production build of the frontend (dist/)

pnpm tauri dev          # desktop app in development (requires Rust + system deps)
pnpm tauri build        # native installers in src-tauri/target/release/bundle
```

Requirements to build the desktop app: stable Rust ≥ 1.77, Node ≥ 20 and the
[Tauri v2 system dependencies](https://v2.tauri.app/start/prerequisites/) (on
Ubuntu/Debian: `libwebkit2gtk-4.1-dev libappindicator3-dev librsvg2-dev patchelf`).

### Web demo mode

Without the desktop app (for example in the web preview), `src/lib/bridge.ts` detects that
`__TAURI_INTERNALS__` is missing and uses `src/lib/demo.ts`: a simulated server with sample
players, periodic joins/quits and logins so the whole interface can be tested. The desktop
app always uses the real Rust commands and events.

### Icons

```bash
node scripts/generate-icon.mjs        # draws assets/icon-source.png (1024) and public/icon.png
pnpm tauri icon assets/icon-source.png  # regenerates src-tauri/icons (png, ico, icns)
```

## Rust backend: commands and events

| Command | Description |
| --- | --- |
| `connect_server(profile)` | Validates the profile and opens the WebSocket session (with reconnection). |
| `disconnect_server()` | Cancels the session and clears the state. |
| `send_admin_action(action, targetUuid)` | Sends `forcelogin` / `kick` / `unregister` / `ban_ip`. |
| `get_cached_avatar(uuid, username, isPremium, isBedrock)` | Returns cached paths + skin as a data URL. |
| `load_profiles()` / `save_profiles(profiles)` | Reads/writes `servers.json` in the config folder. |
| `get_session()` | Connection state and current players (to reload the window). |

| Event (`listen`) | Payload |
| --- | --- |
| `players-sync` | `PlayerData[]` (full snapshot) |
| `player-join` | `PlayerData` |
| `player-quit` | `{ uuid, username? }` |
| `player-auth-update` | `{ uuid, is_authenticated }` |
| `connection-status` | `ConnectionState` (`disconnected`/`connecting`/`connected`/`reconnecting`/`error`) |

The exact format the Java plugin must emit is documented in
[`docs/plugin-protocol.md`](docs/plugin-protocol.md).

## Security

- Restrictive CSP in `tauri.conf.json`; the asset protocol can only read `$APPCACHE/**`.
- Keys/identifiers coming from the plugin are sanitized before being used as file names
  (the cache cannot escape its folder).
- `servers.json` is written atomically with `0600` permissions on Unix. **Tokens are stored
  in plain text on the user's disk** (like most desktop clients); if you need encryption at
  rest, integrate the operating system keychain.
- The token travels in the handshake headers and in the `auth` frame; use `wss://` if the
  plugin sits behind a TLS-terminating reverse proxy.
