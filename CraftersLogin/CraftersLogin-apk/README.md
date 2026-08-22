# CraftersLogin Local Demo

CraftersLogin is currently a self-contained visual prototype for Android and web. It runs with local fake players, servers, statistics, avatars, settings, and simulated actions. It does not require an account, a backend, a plugin, an API key, or an internet connection.

## Prerequisites

Use Node.js 22 or newer. The project uses Vite, React, Capacitor, and local device storage. Install the project dependencies with `npm install`.

## Run the local frontend

Start the local development server with:

```bash
npm run dev
```

The frontend opens with the Dashboard after a short splash screen. The main navigation includes Home, Users, Statistics, and Settings.

## Local demo behavior

The application loads eight fake players and three fake servers from `src/lib/demoData.js`. Player records contain names, UUIDs, Premium status, online status, login method, IP data, timestamps, and local avatar colors. Avatars are generated as SVG data URLs inside the application and never downloaded from a remote image service.

The data repository in `src/lib/crafters.js` reads and writes only through `src/lib/localStore.js`. On Android, the store is persisted in the application data directory using Capacitor Filesystem. In a browser, it uses localStorage as a development fallback. If the local store is empty or invalid, the repository restores the fake demo dataset. Invalid payloads are normalized to arrays so a malformed value cannot trigger `.filter is not a function`.

Authentication, OAuth, MCP consent, password recovery, server synchronization, external database configuration, and remote session actions are disabled in this prototype. The application opens directly after the splash screen. The `Refresh Demo` button regenerates local fake data; it does not contact a server. The player session action changes only the local demo record.

## Validation

Run the following commands from the project root:

```bash
npm run lint
npm run build
```

The production bundle is configured with relative asset paths so it can run inside a Capacitor WebView. The Vite configuration contains only the React plugin and a local `@` alias; it does not use a backend proxy, analytics injector, or external application plugin.

## Build the Android project

The repository includes the Capacitor workflow used by the project:

```bash
npm run build
npx cap add android
npx cap sync android
cd android
./gradlew assembleDebug --no-daemon
```

The Android SDK and a complete JDK must be installed on the machine that runs the Gradle command. The generated `android` directory is normally created during the build workflow and is not required for frontend development.

## Reconnecting the real plugin later

When the real plugin is ready, replace the local repository layer in `src/lib/crafters.js` with the agreed plugin contract. Keep the fake repository as a demo adapter so the visual prototype remains usable without a network. The current UI contract is documented in `PLUGIN_FRONT_CONTRACT.md`.
