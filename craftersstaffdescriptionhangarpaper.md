![CraftersStaff Banner](https://imgur.com/9jj6Tzq.png)

# CraftersStaff

**Moderation for Paper and its forks, with one source of truth.**

CraftersStaff is the staff-facing half of the Crafters suite. It gives your team a single place to work: staff mode, vanish, freeze, notes, reports and the menus that connect them. The decisions and the stored data live in CraftersGate, the Rust core; CraftersStaff executes them on the server and keeps the experience identical on one server or across a whole network.

It is not a bundle of thirty commands glued together. Every feature answers the same question: how does a moderator finish a case without losing items, evidence or context?

**CraftersGate 1.2 is required.** CraftersStaff disables itself with a clear message if the core is missing.

---

## Why teams keep it installed

- **Staff mode that respects the player.** Inventory, armour and experience are saved to disk on entry and restored on exit. Nothing is duplicated, nothing disappears.
- **One JAR, three entry points.** The same file runs on Paper, on Velocity and on BungeeCord.
- **State that does not drift.** A frozen player, a vanished moderator or an open report is decided once, in the core, not in a per-server cache.
- **Configuration that survives updates.** New options are appended with their comments; anything you already tuned stays as it is.

![Staff mode](https://i.imgur.com/JBqEUVm.png)

## Staff mode

- Creative or spectator on entry, configurable per server, with flight kept in sync with the game mode.
- A dedicated hotbar from `items.yml`: random teleport, freeze, ender chest, vanish, inspector, night vision and a teleport compass. Every stack is tagged, so renaming it does not break it.
- Optional protections while on duty: block breaking, entity damage and chest opening, with a silent chest opening mode.
- Command whitelist, so a moderator cannot accidentally run a gameplay command mid-investigation.
- `enforce-state` re-applies the configured mode, flight and night vision after a respawn or a world change, and survives a protection plugin cancelling the switch.
- Automatic restore on reconnect, so a crash does not leave a snapshot stranded.

**New in 3.0 — `stay-in-creative-on-exit`.** When enabled, a member who turns staff mode off stays in creative instead of returning to the game mode they had before. With it disabled (the default), the real game mode comes back. Useful for teams that keep building right after a session.

## Vanish

- Hidden from the tab list and, optionally, ignored by mobs.
- Visibility is solved with permissions: `craftersstaff.vanish.view` still sees the vanished member, `craftersstaff.vanish.total` hides them from other staff too.
- Configurable invisibility effect, with persistence across staff mode and an optional auto-enable when leaving duty.

## Freeze and FreezerChat

- The frozen player cannot move, break, place or interact.
- Configurable slowness and blindness, an optional freeze timer, and automatic ban on disconnect.
- Staff is alerted when a freeze is applied or released; `craftersstaff.freeze.bypass` exempts trusted players.
- `/freezerchat` opens a private channel between the moderator and the frozen player, so the conversation happens without the whole server following it.

## Notes and reports

![Notes](https://i.imgur.com/dKeAayk.png)

- Notes carry an author, a timestamp and a state (open or completed), with paginated listings and an optional request for another staff member to review them.
- Reports arrive with a category (Hacks, Scammer, Griefing, Insults, Spam, Other) and are worked from a menu that shows reporter, reported player and reason in one place.
- Both are stored by the core: SQLite for a single server, MySQL/MariaDB when several servers share the same table.
- Old `features/reports.yml` and `notes.yml` files are imported automatically and renamed only if the whole import succeeded.

![Reports](https://i.imgur.com/X9Qub9l.png)

## Menus

Five menus, all YAML: staff list, player list, staff detail, reports and notes.

- Page actions sit in a column on the left; close is in the bottom-right corner; the rest is framed in glass.
- Content keeps its 28 slots, so the layout change costs no capacity.
- The player list is read-only on purpose: heads show who is online and carry no actions.
- Each file declares a `layout-version`. When an installed file predates the shipped layout, the plugin writes the new one and keeps yours as `<name>.old.yml` instead of deleting it.

![Player list and staff list](https://i.imgur.com/gL9LMLA.png)
![Staff detail](https://i.imgur.com/5n35YgO.png)

## Tools

Random teleport, ender chest, inspector, `/inspect`, `/invsee` and the staff roster. `inspect` and `invsee` only work when the target is on your server; everything else can cross the network through the proxy.

## Alerts and the network

- TPS below a threshold and mining above a count, with the watched blocks of your choice.
- Discord webhooks with embeds and a template per event: freeze, unfreeze, clearchat, mining, TPS and reports.
- Staff chat that follows the whole network when the plugin runs on the proxy.
- Console can run the text commands too: `/staff log`, `/note info <player>`, `/freeze`, `/unfreeze` and `/clearchat`. Menu commands ask for a player and say so.

## Update notices

- The local version is read from `plugins/CraftersStaff/version.txt`, not from what the JAR claimed when it was built.
- The remote version comes from the Modrinth project, taking the highest published build.
- Operators and holders of `craftersstaff.update.notify` get a chat line plus a clickable download button.
- CraftersGate repeats the notice on the rest of the network and skips the server that found it.
- Offline servers and slow responses only produce a debug line.

---

## Commands

| Command | Aliases | What it does |
|---|---|---|
| `/staff` | `/s`, `/mod` | Toggle staff mode |
| `/staffchat` | `/sc` | Toggle the staff channel |
| `/stafflist` | `/slist` | Staff roster |
| `/vanish` | `/v` | Toggle vanish |
| `/inspect` | — | Inspection panel |
| `/invsee` | — | Player inventory |
| `/freeze` | — | Freeze a player |
| `/unfreeze` | — | Release a player |
| `/freezerchat` | — | Talk to the frozen player |
| `/clearchat` | `/clear`, `/cc` | Clear the public chat |
| `/report` | — | Submit a report |
| `/note` | — | Notes |
| `/craftersstaff` | `/cs` | Reload and administration |

Names and aliases are defined in `commands.yml`. Renaming a command needs a restart.

## Permissions

Declared in `plugin.yml`:

`craftersstaff.use`, `.freeze`, `.vanish`, `.clearchat`, `.inspect`, `.invsee`, `.note`, `.chat`, `.freezerchat`, `.list`, `.report`, `.help` and `.update.notify`.

Fine-grained nodes used by the features: `.freeze.bypass`, `.vanish.view`, `.vanish.total`, `.note.list`, `.note.add`, `.note.admin`, `.report.notify`, `.report.manage`, `.report.admin`, `.players`, `.alerts.view`, `.alerts.bypass`, `.bypass.whitelist`, `.admin.actions` and `.staffpass.log`.

`craftersstaff.report` and `craftersstaff.help` default to everyone; the rest default to operators.

## Files you edit

| File | Purpose |
|---|---|
| `config.yml` | Staff mode, vanish, freeze, database, alerts, webhooks, network |
| `messages.yml` | Every visible line, in MiniMessage, with a single prefix |
| `items.yml` | The on-duty hotbar |
| `commands.yml` | Command names and aliases |
| `menus/*.yml` | The five interfaces |
| `proxy-config.yml` | Proxy mode only: storage and state sync |

## Install

1. Install **CraftersGate 1.2** first.
2. Drop `CraftersStaff-v3.0.jar` in `plugins/` and restart.
3. Choose SQLite or MySQL in `config.yml` (`database` section); the first start creates the tables.
4. Grant the permissions your team needs and adjust `messages.yml` to your community.
5. On a network, run CraftersStaff on the proxy and CraftersGate on the proxy and every backend.

## Requirements

- Java 17
- Paper 1.16.5 – 1.21.x (Purpur and other Paper forks included)
- Spigot and CraftBukkit are not supported: CraftersGate is a hard dependency and it binds to the server's Adventure API
- CraftersGate 1.2
- Optional: PlaceholderAPI (expansion identifier `cstaff`), LuckPerms or Vault

## Support

Documentation, configuration reference and changelogs: **https://craftersdevelopment.pages.dev/**

CraftersStaff and CraftersGate are developed and maintained by **Crafters Development**.

---

## License & Intellectual Property

© 2026 Crafters Development. All rights reserved.

Redistribution, copying, or modification of this software is prohibited without the express permission of Crafters Development. This code is intellectual property protected by Chilean Intellectual Property Law 17.336.

> **Clarification:** The redistribution prohibition applies strictly to publishing the software on external download websites or unauthorized third-party distribution platforms. This restriction **does not** affect the sharing of information, screenshots, or official links on social media and messaging services (such as Discord, WhatsApp, Telegram, Twitter/X, etc.).
