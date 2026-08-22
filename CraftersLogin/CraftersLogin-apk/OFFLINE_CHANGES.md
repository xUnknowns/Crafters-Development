# CraftersLogin Local Demo Changes

## Local-only implementation

The application is now intentionally self-contained for visual testing. Its runtime does not contact Base44, Visage, OAuth, MCP, external APIs, external databases, or remote authentication services.

The UI is served from the Vite and Capacitor bundle. The project includes local favicon, manifest, placeholder, and generated SVG avatars. Fake players and servers are defined in `src/lib/demoData.js`. The local repository in `src/lib/crafters.js` reads and writes through `src/lib/localStore.js`, which persists data with Capacitor Filesystem on Android and localStorage in a browser.

The Dashboard, Users, Statistics, Settings, and Player Detail screens use local fake data. The `Refresh Demo` button regenerates that data locally. The player-session action updates only the local record. Authentication, OAuth, password recovery, MCP consent, remote database connections, and remote synchronization are disabled in this prototype.

The application opens directly after the splash screen. Local avatars are generated as SVG data URLs, so the UI does not download images. Invalid stored values are normalized to arrays, preventing errors such as `filter is not a function`.

## Runtime cleanup

The Base44 Vite plugin and Base44 SDK dependencies were removed from the project. Vite now uses only the React plugin and a local `@` alias. The unused Base44 configuration and client files were removed or replaced with local-only behavior. The generic image component rejects external sources and falls back to the packaged local avatar.

## Validation

The following checks pass successfully:

```text
npm install --package-lock-only --ignore-scripts --no-audit --no-fund
npm run lint
npm run build
```

The final production bundle scan contains no Visage URL, Base44 API route, analytics endpoint, OAuth consent route, or Base44 authentication call. Browser verification confirms that the Dashboard renders eight fake players, five Premium accounts, four online users, charts, local SVG avatars, and the bottom navigation. Users, Statistics, Settings, Refresh Demo, and Player Detail were also verified.

The Android platform can be added and synchronized with Capacitor using Node.js 22 or newer. A complete Android SDK and JDK are required to run the final Gradle APK build.
