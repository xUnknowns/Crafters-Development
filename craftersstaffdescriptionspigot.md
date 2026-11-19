[CENTER][IMG]https://i.imgur.com/gWjEyC8.png[/IMG][/CENTER]

[SIZE=6][COLOR=#f5b841][B]CraftersStaff[/B][/COLOR][/SIZE]
[SIZE=4][COLOR=#aaaaaa]Moderation for Paper and its forks, with one source of truth.[/COLOR][/SIZE]

CraftersStaff is the staff-facing half of the Crafters suite. It gives your team a single place to work: staff mode, vanish, freeze, notes, reports and the menus that connect them. The decisions and the stored data live in [COLOR=#00bfff][B]CraftersGate[/B][/COLOR], the Rust core; CraftersStaff executes them on the server and keeps the experience identical on one server or across a whole network.

It is not a bundle of thirty commands glued together. Every feature answers the same question: how does a moderator finish a case without losing items, evidence or context?

[COLOR=#ff5555][B]CraftersGate 1.2 is required.[/B][/COLOR] CraftersStaff disables itself with a clear message if the core is missing.

[COLOR=#aaaaaa]Official documentation:[/COLOR] [COLOR=#f5b841][URL]https://craftersdevelopment.pages.dev/[/URL][/COLOR]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Why teams keep it installed[/B][/COLOR][/SIZE]
[LIST]
[*][COLOR=#00bfff][B]Staff mode that respects the player.[/B][/COLOR] Inventory, armour and experience are saved to disk on entry and restored on exit. Nothing is duplicated, nothing disappears.
[*][COLOR=#00bfff][B]One JAR, three entry points.[/B][/COLOR] The same file runs on Paper, on Velocity and on BungeeCord.
[*][COLOR=#00bfff][B]State that does not drift.[/B][/COLOR] A frozen player, a vanished moderator or an open report is decided once, in the core, not in a per-server cache.
[*][COLOR=#00bfff][B]Configuration that survives updates.[/B][/COLOR] New options are appended with their comments; anything you already tuned stays as it is.
[/LIST]

[CENTER][IMG]https://i.imgur.com/JBqEUVm.png[/IMG][/CENTER]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Staff mode[/B][/COLOR][/SIZE]
[LIST]
[*]Creative or spectator on entry, configurable per server, with flight kept in sync with the game mode.
[*]A dedicated hotbar from [ICODE]items.yml[/ICODE]: random teleport, freeze, ender chest, vanish, inspector, night vision and a teleport compass. Every stack is tagged, so renaming it does not break it.
[*]Optional protections while on duty: block breaking, entity damage and chest opening, with a silent chest opening mode.
[*]Command whitelist, so a moderator cannot accidentally run a gameplay command mid-investigation.
[*][ICODE]enforce-state[/ICODE] re-applies the configured mode, flight and night vision after a respawn or a world change, and survives a protection plugin cancelling the switch.
[*]Automatic restore on reconnect, so a crash does not leave a snapshot stranded.
[/LIST]
[COLOR=#55ff55][B]New in 3.0 — [ICODE]stay-in-creative-on-exit[/ICODE].[/B][/COLOR] When enabled, a member who turns staff mode off stays in creative instead of returning to the game mode they had before. With it disabled (the default), the real game mode comes back. Useful for teams that keep building right after a session.

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Vanish[/B][/COLOR][/SIZE]
[LIST]
[*]Hidden from the tab list and, optionally, ignored by mobs.
[*]Visibility is solved with permissions: [ICODE]craftersstaff.vanish.view[/ICODE] still sees the vanished member, [ICODE]craftersstaff.vanish.total[/ICODE] hides them from other staff too.
[*]Configurable invisibility effect, with persistence across staff mode and an optional auto-enable when leaving duty.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Freeze and FreezerChat[/B][/COLOR][/SIZE]
[LIST]
[*]The frozen player cannot move, break, place or interact.
[*]Configurable slowness and blindness, an optional freeze timer, and automatic ban on disconnect.
[*]Staff is alerted when a freeze is applied or released; [ICODE]craftersstaff.freeze.bypass[/ICODE] exempts trusted players.
[*][COLOR=#f5b841]/freezerchat[/COLOR] opens a private channel between the moderator and the frozen player, so the conversation happens without the whole server following it.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Notes and reports[/B][/COLOR][/SIZE]
[CENTER][IMG]https://i.imgur.com/dKeAayk.png[/IMG][/CENTER]
[LIST]
[*]Notes carry an author, a timestamp and a state (open or completed), with paginated listings and an optional request for another staff member to review them.
[*]Reports arrive with a category (Hacks, Scammer, Griefing, Insults, Spam, Other) and are worked from a menu that shows reporter, reported player and reason in one place.
[*]Both are stored by the core: SQLite for a single server, MySQL/MariaDB when several servers share the same table.
[*]Old [ICODE]features/reports.yml[/ICODE] and [ICODE]notes.yml[/ICODE] files are imported automatically and renamed only if the whole import succeeded.
[/LIST]
[CENTER][IMG]https://i.imgur.com/X9Qub9l.png[/IMG][/CENTER]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Menus[/B][/COLOR][/SIZE]
Five menus, all YAML: staff list, player list, staff detail, reports and notes.
[LIST]
[*]Page actions sit in a column on the left; close is in the bottom-right corner; the rest is framed in glass.
[*]Content keeps its 28 slots, so the layout change costs no capacity.
[*]The player list is read-only on purpose: heads show who is online and carry no actions.
[*]Each file declares a [ICODE]layout-version[/ICODE]. When an installed file predates the shipped layout, the plugin writes the new one and keeps yours as [ICODE]&lt;name&gt;.old.yml[/ICODE] instead of deleting it.
[/LIST]
[CENTER][IMG]https://i.imgur.com/gL9LMLA.png[/IMG] [IMG]https://i.imgur.com/lN1sjmo.png[/IMG][/CENTER]
[CENTER][IMG]https://i.imgur.com/5n35YgO.png[/IMG][/CENTER]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Tools[/B][/COLOR][/SIZE]
Random teleport, ender chest, inspector, [COLOR=#f5b841]/inspect[/COLOR], [COLOR=#f5b841]/invsee[/COLOR] and the staff roster. [ICODE]inspect[/ICODE] and [ICODE]invsee[/ICODE] only work when the target is on your server; everything else can cross the network through the proxy.

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Alerts and the network[/B][/COLOR][/SIZE]
[LIST]
[*]TPS below a threshold and mining above a count, with the watched blocks of your choice.
[*]Discord webhooks with embeds and a template per event: freeze, unfreeze, clearchat, mining, TPS and reports.
[*]Staff chat that follows the whole network when the plugin runs on the proxy.
[*]Console can run the text commands too: [ICODE]/staff log[/ICODE], [ICODE]/note info &lt;player&gt;[/ICODE], [ICODE]/freeze[/ICODE], [ICODE]/unfreeze[/ICODE] and [ICODE]/clearchat[/ICODE]. Menu commands ask for a player and say so.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Update notices[/B][/COLOR][/SIZE]
[LIST]
[*]The local version is read from [ICODE]plugins/CraftersStaff/version.txt[/ICODE], not from what the JAR claimed when it was built.
[*]The remote version comes from the Modrinth project, taking the highest published build.
[*]Operators and holders of [ICODE]craftersstaff.update.notify[/ICODE] get a chat line plus a clickable download button.
[*]CraftersGate repeats the notice on the rest of the network and skips the server that found it.
[*]Offline servers and slow responses only produce a debug line.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Commands[/B][/COLOR][/SIZE]
[LIST]
[*][COLOR=#f5b841][B]/staff[/B][/COLOR] (aliases: [ICODE]/s[/ICODE], [ICODE]/mod[/ICODE]) – Toggle staff mode.
[*][COLOR=#f5b841][B]/staffchat[/B][/COLOR] (alias: [ICODE]/sc[/ICODE]) – Toggle the staff channel.
[*][COLOR=#f5b841][B]/stafflist[/B][/COLOR] (alias: [ICODE]/slist[/ICODE]) – Staff roster.
[*][COLOR=#f5b841][B]/vanish[/B][/COLOR] (alias: [ICODE]/v[/ICODE]) – Toggle vanish.
[*][COLOR=#f5b841][B]/inspect[/B][/COLOR] – Inspection panel.
[*][COLOR=#f5b841][B]/invsee[/B][/COLOR] – Player inventory.
[*][COLOR=#f5b841][B]/freeze[/B][/COLOR] – Freeze a player.
[*][COLOR=#f5b841][B]/unfreeze[/B][/COLOR] – Release a player.
[*][COLOR=#f5b841][B]/freezerchat[/B][/COLOR] – Talk to the frozen player.
[*][COLOR=#f5b841][B]/clearchat[/B][/COLOR] (aliases: [ICODE]/clear[/ICODE], [ICODE]/cc[/ICODE]) – Clear the public chat.
[*][COLOR=#f5b841][B]/report[/B][/COLOR] – Submit a report.
[*][COLOR=#f5b841][B]/note[/B][/COLOR] – Notes.
[*][COLOR=#f5b841][B]/craftersstaff[/B][/COLOR] (alias: [ICODE]/cs[/ICODE]) – Reload and administration.
[/LIST]
[COLOR=#aaaaaa]Names and aliases are defined in [ICODE]commands.yml[/ICODE]. Renaming a command needs a restart.[/COLOR]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Permissions[/B][/COLOR][/SIZE]
Declared in [ICODE]plugin.yml[/ICODE]:
[LIST]
[*][ICODE]craftersstaff.use[/ICODE] – toggle staff mode.
[*][ICODE]craftersstaff.freeze[/ICODE] – freeze and unfreeze.
[*][ICODE]craftersstaff.vanish[/ICODE] – toggle vanish.
[*][ICODE]craftersstaff.chat[/ICODE] – staff channel.
[*][ICODE]craftersstaff.list[/ICODE] – staff roster.
[*][ICODE]craftersstaff.inspect[/ICODE] / [ICODE].invsee[/ICODE] – inspection.
[*][ICODE]craftersstaff.note[/ICODE] – notes.
[*][ICODE]craftersstaff.freezerchat[/ICODE] – the private freeze channel.
[*][ICODE]craftersstaff.clearchat[/ICODE] – clear the public chat.
[*][ICODE]craftersstaff.report[/ICODE] – submit reports (default: everyone).
[*][ICODE]craftersstaff.help[/ICODE] – help (default: everyone).
[*][ICODE]craftersstaff.update.notify[/ICODE] – receive update notices.
[/LIST]
Fine-grained nodes used by the features:
[ICODE].freeze.bypass[/ICODE], [ICODE].vanish.view[/ICODE], [ICODE].vanish.total[/ICODE], [ICODE].note.list[/ICODE], [ICODE].note.add[/ICODE], [ICODE].note.admin[/ICODE], [ICODE].report.notify[/ICODE], [ICODE].report.manage[/ICODE], [ICODE].report.admin[/ICODE], [ICODE].players[/ICODE], [ICODE].alerts.view[/ICODE], [ICODE].alerts.bypass[/ICODE], [ICODE].bypass.whitelist[/ICODE], [ICODE].admin.actions[/ICODE], [ICODE].staffpass.log[/ICODE].
[COLOR=#aaaaaa]All of them live under the [ICODE]craftersstaff.[/ICODE] prefix. Everything except report and help defaults to operators.[/COLOR]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Files you edit[/B][/COLOR][/SIZE]
[LIST]
[*][COLOR=#00bfff][B]config.yml[/B][/COLOR] – staff mode, vanish, freeze, database, alerts, webhooks, network.
[*][COLOR=#00bfff][B]messages.yml[/B][/COLOR] – every visible line, in MiniMessage, with a single prefix.
[*][COLOR=#00bfff][B]items.yml[/B][/COLOR] – the on-duty hotbar.
[*][COLOR=#00bfff][B]commands.yml[/B][/COLOR] – command names and aliases.
[*][COLOR=#00bfff][B]menus/*.yml[/B][/COLOR] – the five interfaces.
[*][COLOR=#00bfff][B]proxy-config.yml[/B][/COLOR] – proxy mode only: storage and state sync.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Install[/B][/COLOR][/SIZE]
[LIST=1]
[*]Install [COLOR=#00bfff][B]CraftersGate 1.2[/B][/COLOR] first.
[*]Drop [ICODE]CraftersStaff-v3.0.jar[/ICODE] in [ICODE]plugins/[/ICODE] and restart.
[*]Choose SQLite or MySQL in [ICODE]config.yml[/ICODE] ([ICODE]database[/ICODE] section); the first start creates the tables.
[*]Grant the permissions your team needs and adjust [ICODE]messages.yml[/ICODE] to your community.
[*]On a network, run CraftersStaff on the proxy and CraftersGate on the proxy and every backend.
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Requirements[/B][/COLOR][/SIZE]
[LIST]
[*]Java 17
[*]Paper 1.16.5 – 1.21.x (Purpur and other Paper forks included)
[*]Spigot and CraftBukkit are not supported: CraftersGate is a hard dependency and it binds to the server's Adventure API
[*]CraftersGate 1.2
[*]Optional: PlaceholderAPI (expansion identifier [ICODE]cstaff[/ICODE]), LuckPerms or Vault
[/LIST]

[SIZE=5][COLOR=#f5b841][B]━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━[/B]
[B]Support[/B][/COLOR][/SIZE]
Documentation, configuration reference and changelogs: [COLOR=#f5b841][URL]https://craftersdevelopment.pages.dev/[/URL][/COLOR]

CraftersStaff and CraftersGate are developed and maintained by [COLOR=#00bfff][B]Crafters Development[/B][/COLOR].

[SIZE=5][B]License & Intellectual Property[/B][/SIZE]
© 2026 Crafters Development. All rights reserved.
Redistribution, copying, or modification of this software is prohibited without the express permission of Crafters Development. This code is intellectual property protected by Chilean Intellectual Property Law 17.336.
[I][B]Clarification:[/B] The redistribution prohibition applies strictly to publishing the software on external download websites or unauthorized third-party distribution platforms. This restriction [B]DOES NOT[/B] affect the sharing of information, screenshots, or official links on social media and messaging services (such as Discord, WhatsApp, Telegram, Twitter/X, etc.).[/I]
