[CENTER][SIZE=6][COLOR=#f5b841][B]CraftersGate[/B][/COLOR][/SIZE]
[SIZE=4][COLOR=#aaaaaa]The core decides. The plugins act.[/COLOR][/SIZE][/CENTER]

CraftersGate is the engine behind the Crafters suite. A [COLOR=#00bfff][B]Rust core[/B][/COLOR] makes every moderation decision and keeps every record; the plugins that sit on top only execute what it returns. One JAR runs that core on Paper, Velocity and BungeeCord, which is what lets a team work the same way on a single server and across an entire network.

It is infrastructure, not a moderation panel. [COLOR=#ff5555][B]CraftersGate has no commands and no permissions of its own, and it creates no configuration files.[/B][/COLOR] You install it because CraftersStaff 3.0 requires it; the features you use belong to the plugin, and the decisions behind them belong to the core.

[COLOR=#aaaaaa]Official documentation:[/COLOR] [COLOR=#f5b841][URL]https://craftersdevelopment.pages.dev/[/URL][/COLOR]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Why a core at all[/B][/COLOR][/SIZE]
A staff plugin normally keeps its state in memory, per server. The moment there are two backends, two caches disagree: one server thinks a player is frozen, the other does not; a vanished moderator shows up in the tab list on the lobby. Moving the decision into one process removes the disagreement at the source.
[LIST]
[*][COLOR=#00bfff][B]Decisions are made once.[/B][/COLOR] The core owns staff mode, vanish, freeze, notes and reports. Servers ask; they do not decide.
[*][COLOR=#00bfff][B]Record ids cannot collide.[/B][/COLOR] [ICODE]next_numeric[/ICODE] and [ICODE]raise_numeric[/ICODE] run inside the same transaction, so two servers never hand out the same report or note number.
[*][COLOR=#00bfff][B]Failures deny.[/B][/COLOR] A payload that cannot be read is cancelled, never allowed. There is no silent fallback that lets a cheater through.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]How it is built[/B][/COLOR][/SIZE]
[LIST]
[*]Four crates in one workspace: [ICODE]gate-protocol[/ICODE], [ICODE]gate-store[/ICODE], [ICODE]gate-yaml[/ICODE] and [ICODE]gate-native[/ICODE].
[*]A deliberately small JNI surface: only primitives, [ICODE]byte[][/ICODE] and [ICODE]jstring[/ICODE] cross the boundary.
[*]Every export wrapped in [ICODE]catch_unwind[/ICODE]; the release profile uses [ICODE]panic = &quot;unwind&quot;[/ICODE], LTO and strips symbols.
[*]State is handled per domain: CraftersStaff mutates a copy that is only committed if the pass ends cleanly.
[*]Queries are answered before the state mutex is taken, so a read never waits behind a record write.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]The binary contract[/B][/COLOR][/SIZE]
[LIST]
[*][ICODE]GateWire[/ICODE] frames every message as [ICODE]'G' | version | type | body[/ICODE], with hard limits and strict decoding.
[*]The core returns effects; it never performs them. Every mutation happens on the main thread.
[*]Flags are resolved before they reach the plugin: [ICODE]VANISH_VIEW[/ICODE], [ICODE]VANISH_TOTAL[/ICODE], [ICODE]FREEZE_BYPASS[/ICODE], [ICODE]MODE_WHITELIST_BYPASS[/ICODE] and [ICODE]ALERT_BYPASS[/ICODE].
[*][ICODE]GateVersions[/ICODE] compares the protocol during the handshake and refuses to load on a mismatch.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]The API for satellites[/B][/COLOR][/SIZE]
[LIST]
[*][ICODE]CraftersGateApi[/ICODE] and [ICODE]GateTransport[/ICODE] are published on the [ICODE]ServicesManager[/ICODE].
[*][ICODE]GateTransport[/ICODE] only carries [ICODE]byte[][/ICODE], so a satellite compiled against its own copy of the API still talks to the same engine.
[*][ICODE]GateRuntime[/ICODE] is the single door: [ICODE]process[/ICODE] decides, [ICODE]dispatch[/ICODE] decides and applies, [ICODE]exchange[/ICODE] crosses the boundary without ever throwing or returning [ICODE]null[/ICODE].
[*]An empty or malformed envelope is answered with a cancel before it reaches the core.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Effects[/B][/COLOR][/SIZE]
[LIST]
[*][ICODE]GateActuator[/ICODE] registers handlers, dispatches them on the right thread and counts what was applied, skipped and failed.
[*][ICODE]GateMessages[/ICODE] resolves the bundled [ICODE]gate-messages.yml[/ICODE]; the core never owns a visible string.
[*][ICODE]NoticeEffectHandler[/ICODE] is the only effect Gate implements itself. Satellites register their own.
[*]If the actuator is unavailable the decision is still returned: deciding and applying are separate on purpose.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]On a network[/B][/COLOR][/SIZE]
[LIST]
[*]One JAR, three entry points: [ICODE]plugin.yml[/ICODE], [ICODE]bungee.yml[/ICODE] and [ICODE]velocity-plugin.json[/ICODE].
[*][ICODE]ProxyGate[/ICODE] and [ICODE]ProxyTransport[/ICODE] ship with [ICODE]VelocityTransport[/ICODE] and [ICODE]BungeeTransport[/ICODE].
[*]Menus are served from the proxy; a click travels to the backend that currently holds the player.
[*]Mode is detected automatically: next to CraftersStaff it stays in Standalone and never opens the bus.
[*]Bus [ICODE]craftersgate:bus[/ICODE] with [ICODE]EFFECTS[/ICODE], [ICODE]EVENT[/ICODE], [ICODE]MENU_CLICK[/ICODE], [ICODE]MENU_OPEN[/ICODE], [ICODE]HELLO[/ICODE], [ICODE]WHERE_IS[/ICODE] and [ICODE]AT_SERVER[/ICODE].
[*][ICODE]BackendBus[/ICODE] applies effects, [ICODE]BackendObservers[/ICODE] reports mining and TPS back, and [ICODE]StaffCommandBridge[/ICODE] runs CraftersStaff commands as the last hop, with a whitelist and grouped rejections.
[*]Update notices from CraftersStaff are repeated to operators on every backend, skipping the server that found them.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Storage[/B][/COLOR][/SIZE]
[LIST]
[*]One [ICODE]sqlx[/ICODE] pool over MySQL/MariaDB or a local SQLite, whichever the satellite forwards.
[*]SQLite runs with [ICODE]journal_mode = WAL[/ICODE], [ICODE]busy_timeout = 5000[/ICODE] and [ICODE]foreign_keys = ON[/ICODE]; MySQL gets up to ten connections.
[*]Migrations are idempotent and run on every start, including counter seeding.
[*]Stable error codes: [ICODE]records.not-found[/ICODE], [ICODE]records.store-config[/ICODE] and [ICODE]records.store-offline[/ICODE].
[*]With no pool configured the operation is denied with a message. A write is never dropped in silence.
[*]The Tokio runtime is created once and never destroyed.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]The YAML merger[/B][/COLOR][/SIZE]
[LIST]
[*]Adds only the keys that are missing, together with their comment block and their entire subtree.
[*]Never rewrites a file that is already complete, so it also works on read-only mounts.
[*]Writes a [ICODE].bak[/ICODE] backup and swaps atomically through [ICODE].yml.gate-tmp[/ICODE] plus a rename.
[*]Keeps the dominant line ending, and is a fixed point: merging twice adds nothing.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Console[/B][/COLOR][/SIZE]
[LIST]
[*][ICODE]StartupLog[/ICODE] prints a 68-column ASCII frame with aligned labels and a [ICODE]Ready[/ICODE] line carrying the seconds it took.
[*]The same block appears in Bukkit (with colour) and on proxies (without escape codes, because their logger does not interpret them).
[*][ICODE]GateConsole[/ICODE] unifies everything printed after startup: fixed [ICODE][CraftersGate][/ICODE] prefix, [ICODE][!][/ICODE], [ICODE][x][/ICODE] and [ICODE][debug][/ICODE] marks, one sentence per event.
[*]ASCII on purpose: panels that decode the log as latin-1 no longer show broken characters.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Resilience[/B][/COLOR][/SIZE]
[LIST]
[*]Loads in [ICODE]onLoad()[/ICODE], before satellites that declare [ICODE]depend[/ICODE] reach their [ICODE]onEnable[/ICODE].
[*]Extracts the native library to [ICODE]plugins/CraftersGate/natives/&lt;platform&gt;/[/ICODE] and runs an immediate handshake.
[*]Degrades instead of crashing: an unsupported platform, a missing binary or a protocol mismatch leaves Gate offline with an explicit message.
[*]Any doubt about encoding ends in a cancel.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Requirements[/B][/COLOR][/SIZE]
[LIST]
[*]Java 17 or newer
[*]x86_64 architecture
[*]Backends: Paper 1.16.5 – 1.21.x (Purpur and other Paper forks included)
[*]Spigot and CraftBukkit are not supported: the core binds to the server's Adventure API
[*]Proxies: Velocity 3.x or BungeeCord/Waterfall
[*]A satellite such as CraftersStaff 3.0 — on its own, Gate has nothing to show
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Install[/B][/COLOR][/SIZE]
[LIST=1]
[*]Drop [ICODE]CraftersGate-v1.2.jar[/ICODE] in [ICODE]plugins/[/ICODE] on the proxy and on [B]every[/B] backend of the network (a single server in Standalone).
[*]Restart. There is nothing to configure and no file to edit; the bundled messages stay inside the JAR.
[*]Install CraftersStaff next. Gate loads before it and hands over the API at enable time.
[*]If the log never reaches [ICODE]Ready[/ICODE], read the explicit reason: it will say whether the platform is unsupported, the binary is missing or the protocol did not match.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Known limitations[/B][/COLOR][/SIZE]
[LIST]
[*][ICODE]mergeYaml[/ICODE] is only callable from [ICODE]NativeGate[/ICODE]; the public facade in [ICODE]gate-api[/ICODE] is not there yet.
[*]One binary per platform. Running on another requires the pipeline artifact or a rebuild of the core.
[*]The bus does not carry rendered text: messages travel as keys and are resolved inside the satellite.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Support[/B][/COLOR][/SIZE]
Documentation, configuration reference and changelogs: [COLOR=#f5b841][URL]https://craftersdevelopment.pages.dev/[/URL][/COLOR]

CraftersGate and CraftersStaff are developed and maintained by [COLOR=#00bfff][B]Crafters Development[/B][/COLOR].

[SIZE=5][B]License & Intellectual Property[/B][/SIZE]
© 2026 Crafters Development. All rights reserved.
Redistribution, copying, or modification of this software is prohibited without the express permission of Crafters Development. This code is intellectual property protected by Chilean Intellectual Property Law 17.336.
[I][B]Clarification:[/B] The redistribution prohibition applies strictly to publishing the software on external download websites or unauthorized third-party distribution platforms. This restriction [B]DOES NOT[/B] affect the sharing of information, screenshots, or official links on social media and messaging services (such as Discord, WhatsApp, Telegram, Twitter/X, etc.).[/I]
