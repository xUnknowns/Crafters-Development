# English Frontend Changes

The CraftersLogin frontend user interface is now written in English.

Translated areas include the dashboard, users list, player details, statistics, settings, mobile navigation, splash screen, biometric lock, offline network banner, database migration flow, database deletion confirmation flow, authentication/offline session messages, synchronization alerts, local storage warnings, exit confirmation, and manifest description.

Error and confirmation messages now use English copy such as:

- "There is no connection. The app will continue using saved data."
- "Synchronization could not be completed. Local data was not deleted."
- "Players, servers, and avatars saved on this device will be deleted. This action does not delete server data."
- "This action cannot be undone."
- "Verification failed. Try again."
- "You need an internet connection to close the player session on the server."
- "Do not close the app during migration. Only one database can be active at a time."
- "Exit CraftersLogin?"

The application logic, routes, data fields, offline storage, synchronization behavior, and authentication flow were not changed by this translation pass. Route paths such as `/usuarios`, `/usuarios/:id`, and `/ajustes` remain unchanged for compatibility.

Validation completed successfully:

- `npm run lint`
- `npm run build`

The build still reports the existing non-blocking warning about the main JavaScript chunk being larger than 500 kB.

## Direct access after splash

The main application no longer waits for authentication after the splash screen. The protected-route wrapper and automatic login redirect were removed from the main route tree, so the dashboard, users, statistics, player details, and settings open directly after startup. The login, registration, password-recovery, and reset-password pages remain available as explicit routes, but they are no longer required to enter the main menu. The biometric gate was also removed from the startup wrapper so it cannot interrupt the transition from the splash screen to the menu.

## Black-screen startup fix

The app now mounts React immediately instead of waiting for native preference hydration. Preference synchronization is optional and runs in the background. An `AppErrorBoundary` was added so an unexpected render error displays a visible recovery screen with a `Reload app` action instead of leaving the WebView blank. The main menu was verified in the browser after the splash, with the Dashboard, KPI cards, charts, and bottom navigation visible.

## Android WebView render fix

A compatibility fallback for `ResizeObserver` was added before React mounts. This protects the chart components on Android WebViews where `ResizeObserver` may be unavailable. The error boundary now displays the actual exception message and expandable technical details instead of only a generic message. The latest browser verification shows the Dashboard and bottom navigation after the splash, and Capacitor successfully adds and syncs the Android platform with the three native plugins.
