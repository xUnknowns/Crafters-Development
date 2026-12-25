# CraftersSentinel

Android moderation console for **CraftersLogin** (Spigot/Paper) servers. It connects to the
Cloudflare Worker relay over WebSocket and lets staff watch connected players live, inspect them
and run moderation commands from a phone.

- **App ID:** `com.craftersdevelopment.sentinel`
- **Stack:** Capacitor 7 + React 18 + TypeScript + Vite + Tailwind CSS + framer-motion + skinview3d
- **UI language:** English, mobile-first dark theme

## Scripts

```bash
npm install            # install dependencies
npm run dev            # Vite dev server on http://localhost:5173
npm run build          # tsc && vite build  -> dist/
npx cap sync android   # copy dist/ + plugins into android/
npm run apk:debug      # cd android && ./gradlew assembleDebug -> app-debug.apk
```

The debug APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.
Building locally needs JDK 21 and the Android SDK (compileSdk 35); the GitHub Actions workflow at
`.github/workflows/build-apk.yml` installs both for you.

## Project layout

```
src/
  App.tsx                       screen orchestration, toasts, session state
  components/
    ConnectionScreen.tsx        server ID / token form + saved servers
    PlayerListScreen.tsx        live header, search, filter chips, empty states
    PlayerCard.tsx              avatar + LED status + account badge
    PlayerDetailModal.tsx       bottom-sheet inspector + moderation actions
    SkinViewer3D.tsx            touch 3D skin viewer (skinview3d) + save skin
    ConfirmDialog.tsx           confirmation for moderation commands
    AccountBadge.tsx            Premium / Cracked / Bedrock badge
    PlayerAvatar.tsx            mc-heads avatar with lookup fallback
    StatusPill.tsx / Toast.tsx / InfoCard.tsx
  hooks/
    useRelaySession.ts          relay lifecycle -> players map + status
    useServerProfiles.ts        saved profiles state
    useNow.ts                   ticking clock for the session timer
  services/
    websocket.ts                RelayClient: wss, ping, backoff, lifecycle
    protocol.ts                 frame parsing, PlayerData normalisation, commands
    relay.ts                    connection interfaces
    demoRelay.ts                offline demo relay (server ID "demo")
    storage.ts                  @capacitor/preferences profile storage
    haptics.ts / clipboard.ts / skin.ts
  lib/format.ts                 date, playtime, session clock, IP masking
resources/                      icon.svg + icon-foreground.svg (icon sources)
android/                        generated Capacitor Android project
```

## Relay connection

`RelayClient` connects to:

```
wss://crafterslogin-relay.ripdeath56.workers.dev/?serverId={serverId}&token={token}&role=admin
```

- Sends `{"type":"ping"}` every 25 s to keep the session alive.
- Reconnects automatically with exponential backoff (1 s → 30 s, plus jitter).
- Suspends cleanly when the app goes to background or the network drops, and reconnects when it
  returns (Capacitor `appStateChange` + browser `visibilitychange`/`online`).
- Close codes `4001/4003/4401/4403` are treated as authentication failures (no retry, error shown).
- If the WebSocket handshake keeps failing (e.g. wrong token, browser reports 1006), the app warns
  once that the relay could not be reached and keeps retrying in the background.

### Message protocol

The worker contract (`PLUGIN_FRONT_CONTRACT.md` / `commands.md`) was not available while building
this client, so `src/services/protocol.ts` parses frames tolerantly:

- Snapshots: `init`, `snapshot`, `sync`, `players`, `player_list`, `list`, `state`, `roster`
  (payload may be an array, `data.players`, `players`, or a bare array frame).
- Join / update / auth changes: `player_join`, `join`, `player_update`, `update`, `player`,
  `auth_update`, `player_authenticated`.
- Leaves: `player_leave`, `leave`, `quit`, `player_left`, `player_quit`, `remove`.
- `pong` (JSON or plain text), `error` / `auth_error` / `unauthorized` → error toast.
- Player fields accept snake_case and camelCase aliases, e.g. `username|name|player_name`,
  `uuid|playerUuid`, `accountType|type` or `premium`/`bedrock`/`floodgate` booleans,
  `authenticated|loggedIn|authStatus`, `first_played_ms`, `playtime_ms`/`playtime_seconds`,
  `ip|address`, `alts|linked_accounts`. Floodgate UUIDs (`00000000-0000-0000-000…`) are treated as
  Bedrock accounts.

Outgoing moderation commands use one shape, built in `buildCommandMessage`:

```json
{ "type": "command", "command": "force_login | reset_password | kick", "uuid": "…", "username": "…", "issuedAt": 0 }
```

If the relay contract differs, adjust `buildCommandMessage` and the type sets in `protocol.ts` —
nothing else in the UI needs to change.

### Demo mode

Enter server ID `demo` (or tap **Explore with the demo server**) to use the bundled offline
`DemoRelay`. It simulates joins, leaves, authentication changes and command results so the whole
interface can be explored without credentials. Any other server ID uses the real relay.

## Data on device

Server profiles (`serverId`, `token`, `serverName`, `lastConnectedAt`) are stored with
`@capacitor/preferences` (localStorage fallback on web). The current session, player list and
current-session timers live only in memory and reset when you disconnect.

## Android notes

- `android/` is a regular Capacitor project; `npx cap sync android` after every `npm run build`.
- Launcher icons and splash screens were generated from `resources/icon.svg` and
  `resources/icon-foreground.svg`; adaptive icon background is `#070A0F`.
- **Save skin** opens the Android share sheet with the PNG (Filesystem cache + Share); in a browser
  it downloads `${username}-skin.png`.
- Debug builds are unsigned by default. Configure a release signing config before distributing a
  release APK.
