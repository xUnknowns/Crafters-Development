CraftersGate
The core decides. The plugins act.

CraftersGate is the engine behind the Crafters suite. A Rust core makes every
moderation decision and keeps every record; the plugins that sit on top only execute
what it returns. One JAR runs that core on Paper, Velocity and BungeeCord, which is
what lets a team work the same way on a single server and across an entire network.

It is infrastructure, not a moderation panel. CraftersGate has no commands and no
permissions of its own, and it creates no configuration files. You install it
because CraftersStaff 3.0 requires it; the features you use belong to the plugin, and
the decisions behind them belong to the core.

Official documentation: https://craftersdevelopment.pages.dev/

────────────────────────────────────────

WHY A CORE AT ALL

A staff plugin normally keeps its state in memory, per server. The moment there are two
backends, two caches disagree: one server thinks a player is frozen, the other does
not; a vanished moderator shows up in the tab list on the lobby. Moving the decision
into one process removes the disagreement at the source.

- Decisions are made once. The core owns staff mode, vanish, freeze, notes and reports.
  Servers ask; they do not decide.
- Record ids cannot collide. next_numeric and raise_numeric run inside the same
  transaction, so two servers never hand out the same report or note number.
- Failures deny. A payload that cannot be read is cancelled, never allowed. There is no
  silent fallback that lets a cheater through.

────────────────────────────────────────

HOW IT IS BUILT

- Four crates in one workspace: gate-protocol, gate-store, gate-yaml and gate-native.
- A deliberately small JNI surface: only primitives, byte[] and jstring cross the
  boundary.
- Every export wrapped in catch_unwind; the release profile uses panic = "unwind", LTO
  and strips symbols.
- State is handled per domain: CraftersStaff mutates a copy that is only committed if
  the pass ends cleanly.
- Queries are answered before the state mutex is taken, so a read never waits behind a
  record write.

────────────────────────────────────────

THE BINARY CONTRACT

- GateWire frames every message as 'G' | version | type | body, with hard limits and
  strict decoding.
- The core returns effects; it never performs them. Every mutation happens on the main
  thread.
- Flags are resolved before they reach the plugin: VANISH_VIEW, VANISH_TOTAL,
  FREEZE_BYPASS, MODE_WHITELIST_BYPASS and ALERT_BYPASS.
- GateVersions compares the protocol during the handshake and refuses to load on a
  mismatch.

────────────────────────────────────────

THE API FOR SATELLITES

- CraftersGateApi and GateTransport are published on the ServicesManager.
- GateTransport only carries byte[], so a satellite compiled against its own copy of the
  API still talks to the same engine.
- GateRuntime is the single door: process decides, dispatch decides and applies,
  exchange crosses the boundary without ever throwing or returning null.
- An empty or malformed envelope is answered with a cancel before it reaches the core.

────────────────────────────────────────

EFFECTS

- GateActuator registers handlers, dispatches them on the right thread and counts what
  was applied, skipped and failed.
- GateMessages resolves the bundled gate-messages.yml; the core never owns a visible
  string.
- NoticeEffectHandler is the only effect Gate implements itself. Satellites register
  their own.
- If the actuator is unavailable the decision is still returned: deciding and applying
  are separate on purpose.

────────────────────────────────────────

ON A NETWORK

- One JAR, three entry points: plugin.yml, bungee.yml and velocity-plugin.json.
- ProxyGate and ProxyTransport ship with VelocityTransport and BungeeTransport.
- Menus are served from the proxy; a click travels to the backend that currently holds
  the player.
- Mode is detected automatically: next to CraftersStaff it stays in Standalone and never
  opens the bus.
- Bus craftersgate:bus with EFFECTS, EVENT, MENU_CLICK, MENU_OPEN, HELLO, WHERE_IS and
  AT_SERVER.
- BackendBus applies effects, BackendObservers reports mining and TPS back, and
  StaffCommandBridge runs CraftersStaff commands as the last hop, with a whitelist and
  grouped rejections.
- Update notices from CraftersStaff are repeated to operators on every backend, skipping
  the server that found them.

────────────────────────────────────────

STORAGE

- One sqlx pool over MySQL/MariaDB or a local SQLite, whichever the satellite forwards.
- SQLite runs with journal_mode = WAL, busy_timeout = 5000 and foreign_keys = ON; MySQL
  gets up to ten connections.
- Migrations are idempotent and run on every start, including counter seeding.
- Stable error codes: records.not-found, records.store-config and records.store-offline.
- With no pool configured the operation is denied with a message. A write is never
  dropped in silence.
- The Tokio runtime is created once and never destroyed.

────────────────────────────────────────

THE YAML MERGER

- Adds only the keys that are missing, together with their comment block and their
  entire subtree.
- Never rewrites a file that is already complete, so it also works on read-only mounts.
- Writes a .bak backup and swaps atomically through .yml.gate-tmp plus a rename.
- Keeps the dominant line ending, and is a fixed point: merging twice adds nothing.

────────────────────────────────────────

CONSOLE

- StartupLog prints a 68-column ASCII frame with aligned labels and a Ready line
  carrying the seconds it took.
- The same block appears in Bukkit (with colour) and on proxies (without escape codes,
  because their logger does not interpret them).
- GateConsole unifies everything printed after startup: fixed [CraftersGate] prefix,
  [!], [x] and [debug] marks, one sentence per event.
- ASCII on purpose: panels that decode the log as latin-1 no longer show broken
  characters.

────────────────────────────────────────

RESILIENCE

- Loads in onLoad(), before satellites that declare depend reach their onEnable.
- Extracts the native library to plugins/CraftersGate/natives/<platform>/ and runs an
  immediate handshake.
- Degrades instead of crashing: an unsupported platform, a missing binary or a protocol
  mismatch leaves Gate offline with an explicit message.
- Any doubt about encoding ends in a cancel.

────────────────────────────────────────

REQUIREMENTS

- Java 17 or newer
- x86_64 architecture
- Backends: Paper 1.16.5 - 1.21.x (Purpur and other Paper forks included)
- Spigot and CraftBukkit are not supported: the core binds to the server's Adventure API
- Proxies: Velocity 3.x or BungeeCord/Waterfall
- A satellite such as CraftersStaff 3.0: on its own, Gate has nothing to show

────────────────────────────────────────

INSTALL

1. Drop CraftersGate-v1.2.jar in plugins/ on the proxy and on every backend of the
   network (a single server in Standalone).
2. Restart. There is nothing to configure and no file to edit; the bundled messages stay
   inside the JAR.
3. Install CraftersStaff next. Gate loads before it and hands over the API at enable
   time.
4. If the log never reaches Ready, read the explicit reason: it will say whether the
   platform is unsupported, the binary is missing or the protocol did not match.

────────────────────────────────────────

KNOWN LIMITATIONS

- mergeYaml is only callable from NativeGate; the public facade in gate-api is not there
  yet.
- One binary per platform. Running on another requires the pipeline artifact or a
  rebuild of the core.
- The bus does not carry rendered text: messages travel as keys and are resolved inside
  the satellite.

────────────────────────────────────────

SUPPORT

Documentation, configuration reference and changelogs:
https://craftersdevelopment.pages.dev/

CraftersGate and CraftersStaff are developed and maintained by Crafters Development.

────────────────────────────────────────

LICENSE & INTELLECTUAL PROPERTY

© 2026 Crafters Development. All rights reserved.

Redistribution, copying, or modification of this software is prohibited without the
express permission of Crafters Development. This code is intellectual property
protected by Chilean Intellectual Property Law 17.336.

Clarification: The redistribution prohibition applies strictly to publishing the
software on external download websites or unauthorized third-party distribution
platforms. This restriction does not affect the sharing of information, screenshots,
or official links on social media and messaging services (such as Discord, WhatsApp,
Telegram, Twitter/X, etc.).
