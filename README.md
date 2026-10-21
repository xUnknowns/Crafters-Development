<div align="center">

![Crafters Development Banner](craftersbanner_1.png)

# Crafters Development

### One team. One ecosystem. Zero unnecessary paywalls.

[![Discord](https://img.shields.io/badge/Discord-Join%20Us-5865F2?style=flat&logo=discord&logoColor=white)](https://discord.gg/5srYxV4Z4t)

[![Website](https://img.shields.io/badge/Website-craftersdevelopment.pages.dev-2ea44f?style=flat)](https://craftersdevelopment.pages.dev)

[![Java](https://img.shields.io/badge/Java-17%2B-orange?style=flat&logo=openjdk&logoColor=white)](#compatibility-matrix)

[![Minecraft](https://img.shields.io/badge/Minecraft-1.13--1.21.x-brightgreen?style=flat)](#compatibility-matrix)

[![Cost](https://img.shields.io/badge/Cost-Free%20to%20Use-success?style=flat)](#license--copyright)

[![Status](https://img.shields.io/badge/Status-Actively%20Maintained-blue?style=flat)](#our-commitment)

**Professional, production-grade Minecraft server infrastructure** staff management, punishment systems, authentication, and (soon) anticheat built by **xUnknowns** for servers that demand reliability without paywalls.

[Explore the Plugins](#our-plugin-suite) · [Join Our Discord](https://discord.gg/5srYxV4Z4t) · [Support Development](https://www.paypal.com/donate/?hosted_button_id=LWM2RD6DEJZHL)

</div>

---

## 📋 Table of Contents

- **[About Us](#about-us)

- **[Ecosystem at a Glance](#ecosystem-at-a-glance)

- **[Our Plugin Suite](#our-plugin-suite)

- **[🛡️ CraftersStaff](#craftersstaff)

- **[⚖️ CraftersBan](#craftersban)

- **[🔐 CraftersLogin](#crafterslogin)

- **[🔍 CraftersAnticheat](#craftersanticheat-coming-soon)

- **[Why Crafters Development](#why-crafters-development)

- **[Core Values](#core-values)

- **[Technology & Architecture](#technology--architecture)

- **[Compatibility Matrix](#compatibility-matrix)

- **[Our Commitment](#our-commitment)

- **[About the Developer](#about-the-developer)

- **[Trusted By](#trusted-by)

- **[Community & Support](#community--support)

- **[License & Copyright](#license--copyright)

---

## About Us

> "We believe that staff management, player punishments, authentication, and anticheat are fundamental requirements for any serious server not luxury add-ons. Every plugin we ship is free to download and free to use, with no artificial feature walls."

**Crafters Development** is an independent plugin studio founded and led by **xUnknowns**, dedicated to building professional-grade infrastructure for Minecraft server administration. We craft powerful, reliable tools that empower server owners and staff teams to manage their communities with efficiency, security, and style.

Our philosophy rests on three core principles:

- **🔒 **Security First** every line of code is written with server safety in mind

- **⚡ **Performance Driven** zero lag tolerance, optimized for high-player environments

- **🎯 **User Experience** intuitive interfaces that just work

Each plugin in the ecosystem works independently or as part of a larger network. Whether you're running a small survival server or a large multi-server Velocity/BungeeCord network, our plugins adapt to your infrastructure through YAML configuration never code changes.

- **✅ Free to download on SpigotMC, Modrinth, and Bukkit/CurseForge

- **✅ Full compatibility with Spigot, Paper, Purpur, and forks

- **✅ Network support via Velocity, BungeeCord, and Waterfall

- **✅ MySQL or embedded H2/SQLite database your choice

- **✅ Non-destructive config merging updates never wipe your settings

- **✅ Actively maintained with regular updates and Discord support

---

## Ecosystem at a Glance

| 4 | $0 | 100% | ∞ |
| --- | --- | --- | --- |
| Core Plugins | Cost to Use | Admin Control | Servers Supported |
| CraftersStaff, CraftersBan, and CraftersLogin are live and actively updated. CraftersAnticheat is currently in development. All plugins support Minecraft **1.13 → 1.21.x**, with no license limits, activation keys, or server-slot restrictions. |  |  |  |

---

## Our Plugin Suite

Four focused plugins designed to cover every critical operational area of a Minecraft server from moderation workflows to account security. Each works standalone or together as a unified ecosystem.

| Plugin | Status | Purpose | Key Stack |
| --- | --- | --- | --- |
| [🛡️ CraftersStaff](#craftersstaff) | 🟢 Live · v2.6 | Staff management & moderation | Paper/Spigot, Velocity, BungeeCord, MySQL/SQLite |
| [⚖️ CraftersBan](#craftersban) | 🟢 Live | Bans, mutes, warns & history | Spigot 1.13+, MySQL/H2, Discord Webhooks |
| [🔐 CraftersLogin](#crafterslogin) | 🟢 Live · v3.0 | Player authentication | Paper/Spigot, Redis, ProtocolLib |
| [🔍 CraftersAnticheat](#craftersanticheat-coming-soon) | 🟡 In Development | Lightweight cheat detection | TBA |

---

## CraftersStaff

**🛡️ Staff Management & Moderation Suite** `v2.6 "Core Rewrite" Update`

The all-in-one moderation suite for Paper, Spigot, BungeeCord, and Velocity networks. CraftersStaff unifies your entire moderation workflow into a single, cohesive system from the moment a staff member toggles into work mode to the moment they file a player note.

`Paper` `Purpur` `Spigot` `BungeeCord` `Velocity` `Waterfall` `MySQL / SQLite` `PlaceholderAPI` `1.16 – 1.21.1`

> 🚀 **v2.6** rewrote every internal system from the ground up for performance, security, and modern server environments. If migrating from an earlier release, review the Placeholder Migration Guide on the [wiki](https://craftersdevelopment.pages.dev/wiki-craftersstaff.html) before restarting your server.

### Key Features

- **Staff Mode** dedicated moderation mode with full inventory save/restore, flight toggle, and automatic vanish. State persists across restarts and reconnects.

- **Vanish System** complete invisibility, including full TabList removal, for truly silent investigations.

- **Freeze & FreezerChat** immobilize a suspicious player and open a private staff-to-player channel to coordinate screen-shares.

- **Notes & Case Management** attach timestamped, status-tracked notes (`PENDING → IN_PROGRESS → COMPLETED`) to a player's record, with staff case-handoff requests.

- **Reports Manager** players submit reports via command; staff claim, inspect, teleport, and resolve them through a dedicated GUI.

- **TPS & Mining Alerts** real-time TPS monitoring and X-ray/suspicious-mining detection with smart anti-spam.

- **Discord Webhooks** rich embed notifications for new reports and low-TPS alerts.

- **Developer API** a stable, documented Java API with custom cancellable events.

- **Hybrid Color Engine** full MiniMessage, hex color, and legacy `&` code support out of the box.

### Compatibility

| Platform | Versions |
| --- | --- |
| Paper / Spigot | 1.19 – 1.21.x |
| Velocity | 3.1.0 – 3.4.x |
| Waterfall | 1.19 – 1.20.x |
| Java | 17+ |
| Database | SQLite (default, zero setup) or MySQL |

### Installation

**Single Server (Spigot/Paper)**

1. Download `CraftersStaff.jar` from Modrinth or SpigotMC and drop it into `plugins/`.

1. Start the server once to generate `plugins/CraftersStaff/` with default configs.

1. No external database needed it runs on embedded SQLite by default.

1. Assign permissions to your staff ranks and you're ready to go.

**Network (Velocity/BungeeCord)**

1. Install `CraftersStaff.jar` on **every** backend Spigot/Paper server.

1. Point every backend's `config.yml` to the same **MySQL** database.

1. Set `network.velocity-mode: true` (or `network.bungee-mode: true`).

1. Optionally install on the proxy too, to enable network-wide Staff Chat.

1. Restart the network.

### Commands

| Command | Alias | Description |
| --- | --- | --- |
| `/staff` | `/mod`, `/sm` | Toggles moderation mode; saves/restores full player state |
| `/vanish` | `/v` | Hides or reveals the player, including from the tablist |
| `/freeze <player>` | `/ss` | Immobilizes a player and opens FreezerChat |
| `/report <player> <category> <reason>` |  | Player command to submit a report |
| `/reports` |  | Opens the Reports Manager GUI |
| `/note <player> add <content>` | `/nota` | Adds a case note to a player |
| `/staffchat <message>` | `/sc` | Sends a message to the cross-server staff channel |
| `/invsee <player>` |  | Opens a player's inventory for inspection |
| `/craftersstaff reload` | `/cs reload` | Reloads all YAML files live |

### Permissions

| Permission | Grants |
| --- | --- |
| `craftersstaff.admin` | Full access, including reload and all features |
| `craftersstaff.staff` | Use `/staff` and receive general alerts |
| `craftersstaff.vanish` / `.vanish.see` | Use `/vanish` / see other vanished staff |
| `craftersstaff.freeze` | Freeze and unfreeze players |
| `craftersstaff.reports.view` | Open the Reports GUI, receive alerts |
| `craftersstaff.notes.edit` / `.note.admin` | Manage notes / override any staff member's notes |
| `craftersstaff.chat` | Read/write in Staff Chat |
| `craftersstaff.invsee` | Use `/invsee` |

### Configuration Highlights

```yaml

# config.yml    core blocks

database:

   type: SQLITE    # SQLITE | MYSQL



network:

   bungee-mode: false

   velocity-mode: false

   sync-staffchat: true



features:

   freeze:

      enabled: true

      repetitive-alerts:

         enabled: true

         interval: 10

         max-count: 0

   alerts:

      tps:

         enabled: true

         threshold: 15.0

      mining:

         enabled: true

         watched-blocks: [DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE, ANCIENT_DEBRIS]

         threshold: 10

   discord-webhook:

      enabled: false

      url: ""
```

### GUI Preview

<p align="center"> <img src="https://craftersdevelopment.pages.dev/Img/StaffMode.png" alt="Staff Mode Menu" width="30%" /> <img src="https://craftersdevelopment.pages.dev/Img/Reports_Menu.png" alt="Reports Manager GUI" width="30%" /> <img src="https://craftersdevelopment.pages.dev/Img/Notes_Menu.png" alt="Notes History GUI" width="30%" /> </p>

### Developer API

A documented API and four cancellable events (`StaffModeChangeEvent`, `StaffVanishEvent`, `PlayerFreezeEvent`, `PlayerUnfreezeEvent`) let other plugins hook into the moderation lifecycle:

```java

import com.craftersstaff.api.CraftersStaffAPI;



boolean inStaffMode = CraftersStaffAPI.isStaffMode(player.getUniqueId());

boolean vanished      = CraftersStaffAPI.isVanished(player.getUniqueId());

boolean frozen         = CraftersStaffAPI.isFrozen(player.getUniqueId());
```

📖 [Full Wiki](https://craftersdevelopment.pages.dev/wiki-craftersstaff.html) · [Modrinth](https://modrinth.com/plugin/craftersstaff) · [SpigotMC](https://www.spigotmc.org/resources/craftersstaff-8-5-9.132281/) · [Bukkit](https://dev.bukkit.org/projects/craftersstaff)

---

## CraftersBan

**⚖️ Punishment & Moderation Enforcement**

A complete, production-ready punishment management system for servers that enforce consistent moderation standards. CraftersBan handles every type of sanction your team needs from temporary mutes to permanent IP bans with a unified command interface, full history tracking, and Discord webhook integration.

`Spigot 1.13+` `Paper` `Purpur` `BungeeCord` `Waterfall` `Velocity` `MySQL / H2` `Discord Webhooks`

### Key Features

- **Full Punishment Suite** ban, tempban, mute, tempmute, warn, kick, IP ban, and IP mute, all with unified syntax and time-format shorthand (`10s`, `5m`, `2h`, `7d`, `2w`, `1mo`, `perm`).

- **Silent Mode** the `-s` flag executes any punishment without a public broadcast.

- **Full History** paginated, per-player punishment history for full accountability.

- **Alt Detection** look up accounts sharing an IP to catch ban evasion.

- **GeoIP Lookup** display country-level geolocation for any player or IP.

- **Lockdown Mode** restrict server access instantly during incidents.

- **Discord Webhooks** real-time punishment alerts to your staff channel.

- **Punishment Templates** pre-defined reasons and durations for common offenses.

- **Network Sync** a shared MySQL database keeps punishments consistent network-wide.

### Compatibility

| Platform | Versions |
| --- | --- |
| Paper / Spigot / Purpur | 1.13 – 1.21.5+ |
| BungeeCord / Waterfall | Latest |
| Velocity | 3.4.0+ |
| Java | 11+ |
| Database | H2 (local) or MySQL (network sync) |

### Installation

1. Download `CraftersBan.jar` from an official source.

1. Place it in the `plugins/` folder of your proxy or backend server(s).

1. Restart to generate `config.yml`, `messages.yml`, and `punishments.yml`.

1. For a network, configure **MySQL** on every server so punishments stay in sync; for a single server, the default **H2** database needs no setup.

### Commands

| Command | Permission | Description |
| --- | --- | --- |
| `/ban <player> [time] [reason]` | `craftersban.ban` | Permanently or temporarily bans a player |
| `/ipban <ip/player> [time] [reason]` | `craftersban.ipban` | Bans by IP to block alt accounts |
| `/mute <player> [time] [reason]` | `craftersban.mute` | Mutes a player in chat |
| `/warn` · `/tempwarn` | `craftersban.warn` | Issues a permanent or expiring warning |
| `/kick <player> [reason]` | `craftersban.kick` | Removes a player from the server |
| `/history <player>` | `craftersban.history.others` | Full paginated punishment history |
| `/checkban` · `/checkmute` · `/checkwarn` | varies | Checks current punishment status |
| `/alts <player/ip>` | `craftersban.alts` | Looks up alt accounts by IP history |
| `/geoip <player/ip>` | `craftersban.geoip` | IP geolocation lookup |
| `/banlist` · `/mutelist` · `/warnlist` | varies | Paginated lists of active punishments |
| `/lockdown <on/off>` | `craftersban.lockdown` | Server-wide lockdown toggle |
| `/punish <player>` | `craftersban.punish` | Interactive punishment GUI |
| `/shadowban <player>` | `craftersban.admin` | Silently bans without notifying the player |
| `/rollback <player>` | `craftersban.admin` | Reverts all active punishments at once |

### Permissions

| Permission | Grants |
| --- | --- |
| `craftersban.ban` / `.ipban` | Issue bans / IP bans |
| `craftersban.mute` / `.ipmute` | Issue mutes / IP mutes |
| `craftersban.warn` / `.kick` | Issue warnings / kicks |
| `craftersban.unban` / `.unmute` / `.unwarn` | Lift active punishments |
| `craftersban.history.others` / `.alts` / `.geoip` | Investigation tools |
| `craftersban.lockdown` | Toggle server lockdown |
| `craftersban.notify` | Receive staff punishment notifications |
| `craftersban.admin` | Full access, including shadowban, rollback, mutechat, and reload |

### Configuration Highlights

```yaml

# config.yml*

storage:

   type: "mysql"    # Recommended for proxy networks*



punishments:

   broadcast: true

   require-reason: true

   silent-prefix: "-s"

   ip-punishments-enabled: true



appeals:

   enabled: true

   url: "https://discord.gg/5srYxV4Z4t"
```

```yaml

# punishments.yml    predefined templates

templates:

   cheating:

      duration: "30d"

      message: "Unfair Advantage / Cheating"

   spam:

      duration: "2h"

      message: "Chat Spam or Flood"
```

### Developer API

```java

RegisteredServiceProvider<CraftersBanAPI> provider =

      Bukkit.getServicesManager().getRegistration(CraftersBanAPI.class);



CraftersBanAPI api = provider.getProvider();

api.isActivePunishment(playerUUID, PunishmentType.BAN)

     .thenAccept(isBanned -> { */* ... */* });
```

Listen for `PlayerPunishEvent` to react whenever staff issue a sanction.

📖 [Full Wiki](https://craftersdevelopment.pages.dev/wiki-craftersban.html) · [Modrinth](https://modrinth.com/plugin/craftersban) · [SpigotMC](https://www.spigotmc.org/resources/craftersban.133875/)

---

## CraftersLogin

**🔐 Player Authentication** `v3.0 "The nLogin Killer"`

A high-performance, autonomous authentication plugin for premium, offline, and hybrid Minecraft networks. CraftersLogin protects player accounts, prevents identity spoofing, and enforces configurable security policies zero friction for players, maximum security for admins.

`Paper/Spigot 1.13 – 1.20.x` `BCrypt` `Redis Sessions` `Sign GUI Login` `2FA (TOTP)` `HIBP Integration` `Bedrock Support`

### Key Features

- **🛡️ **BCrypt Hashing** (cost 12) plaintext passwords are never stored or transmitted.

- **🚀 **Redis Sessions** shared session state across proxy servers; no re-login when switching sub-servers.

- **🕵️ **Auto Proxy Detection** detects BungeeCord/Velocity automatically, zero config needed.

- **⛏️ **Bedrock Support** silent GeyserMC detection; Bedrock players skip the login screen entirely.

- **📱 **Sign GUI Login** a native sign-editor login screen (via ProtocolLib) that defeats chat-logger hacked clients.

- **🔑 **Google 2FA** optional TOTP two-factor authentication for staff accounts.

- **🔒 **Have I Been Pwned Integration** blocks passwords found in known data breaches, checked via secure k-Anonymity (only a 5-character hash prefix ever leaves the server).

- **📧 **Email Password Recovery** self-hosted SMTP, one-time recovery codes.

- **🚫 **Brute-Force Protection** staff warning at 3 fails, temporary IP-ban at 5, optional permanent ban at 10.

### Requirements

| Requirement | Details |
| --- | --- |
| Server | Paper or Spigot 1.13 – 1.20.x |
| Java | 17+ (21 recommended) |
| Required for Sign mode | ProtocolLib |
| Optional | CraftersFastAuth (premium auto-login), PlaceholderAPI, CraftersStaff, Redis |

### Installation

1. Download `CraftersLogin-3.0.jar` from an official source and place it in `plugins/`.

1. Restart all configuration files generate automatically.

1. Configure database, security, and features in `plugins/CraftersLogin/config.yml`.

1. Run `/cl reload` after any change no restart required.

### Authentication Modes

| Mode | How It Works | Best For |
| --- | --- | --- |
| `CHAT` | Player types `/login <password>` in chat | Any server simplest, universally compatible |
| `SIGN` | A native Minecraft sign editor opens for password entry never placed in the world, restored instantly | Servers concerned about chat-logging hacked clients (requires ProtocolLib) |

### Player Commands

| Command | Alias | Description |
| --- | --- | --- |
| `/register <pass> <confirm>` | `/reg` | Creates a new account |
| `/login <pass>` | `/l` | Authenticates with your password |
| `/changepassword <old> <new> <confirm>` | `/cp` | Changes your password |
| `/premium` |  | Links your account to Mojang for auto-login (requires CraftersFastAuth) |
| `/recovery set <email>` / `request` / `confirm` |  | Email-based password recovery flow |
| `/2fa start` / `confirm` / `verify` |  | Google Authenticator 2FA setup and verification |

### Admin Commands `/crafterslogin` (`/cl`)

| Subcommand | Description |
| --- | --- |
| `/cl reload` | Reloads config and messages live |
| `/cl info <player>` | Full account details: IP, dates, 2FA, premium status |
| `/cl forcelogin` / `forcelogout` | Force a player's authentication state |
| `/cl changepass <player> <pass>` | Admin password reset |
| `/cl dupeip <player>` | Lists accounts sharing an IP |
| `/cl purge <days>` | Deletes accounts inactive beyond the given days |
| `/cl import <authme\|nlogin>` | Imports accounts from AuthMe or nLogin |
| `/cl migratedb <target>` | Migrates the database backend (e.g. H2 → MySQL) |

### Permissions

| Permission | Default | Description |
| --- | --- | --- |
| `crafterslogin.admin` | OP | All admin subcommands |
| `crafterslogin.bypass` | false | Skips authentication entirely use with extreme caution |
| `crafterslogin.bypass.ip-limit` | OP | Bypasses the anti-alt max-accounts-per-IP limit |
| `crafterslogin.2fa` | OP | Access to the `/2fa` setup flow |
| `crafterslogin.staff.security` | OP | Subjects the player to enhanced IP-change checks |

### Configuration Highlights

```yaml

database:

   type: "H2"    # H2 | SQLITE | MYSQL | MARIADB*



authentication:

   type: "CHAT"    # CHAT | SIGN*



security:

   anti-alts:

      enabled: true

      max-accounts-per-ip: 3

   password-complexity:

      enabled: true

      min-length: 8

      require-number: true

   hibp:

      enabled: true

   brute-force:

      enabled: true

      minutes-ban-after-5-fails: 5

      perm-ban-after-10-fails: true



network-sessions:

   enabled: true

   storage: "MEMORY"    # MEMORY | REDIS*

   fallback-timeout-minutes: 60
```

### ⚡ CraftersFastAuth (Companion Plugin)

Premium (Mojang) auto-login requires the free companion plugin **CraftersFastAuth**, which intercepts the login handshake at the protocol level via ProtocolLib, verifies the session with Mojang, and marks the player authenticated before they ever see a login screen. Cracked players are completely unaffected.

[Download CraftersFastAuth v1.0](https://craftersdevelopment.pages.dev/Complements/CraftersFastAuth-1.0.jar)

### Developer API

```java

CraftersLoginAPI api = CraftersLogin.getAPI();

boolean registered      = api.isRegistered(player.getUniqueId());

boolean authenticated = api.isAuthenticated(player.getUniqueId());
```

📖 [Full Wiki](https://craftersdevelopment.pages.dev/wiki-crafterslogin.html) · [Modrinth](https://modrinth.com/project/1ttKrKwS) · [SpigotMC](https://www.spigotmc.org/resources/crafterslogin.134395/)

---

## CraftersAnticheat (Coming Soon)

**🔍 Lightweight Cheat Detection** `In Development`

The upcoming anticheat component of the ecosystem, designed from the ground up to minimize false positives while keeping server overhead low two goals rarely achieved together in existing solutions.

- **Lightweight detection architecture with minimal TPS impact

- **Native CraftersStaff integration alerts route directly into the staff-mode UI

- **Configurable sensitivity per check type

- **Violation logging with Discord webhook support

- **Built to scale from small survival servers to large PvP networks

[Follow development updates on Discord →](https://discord.gg/5srYxV4Z4t)

---

## Why Crafters Development

Most Minecraft plugin marketplaces charge for features that should be standard permission-locked commands, premium-only database backends, or "pro" tiers that unlock basic functionality. We ship everything: every command, every configuration option, every storage backend, and every API endpoint is available in the base download.

| Feature | Crafters Development | Typical Paid Plugin |
| --- | --- | --- |
| Free to download | ✅ Always | ❌ Often paid |
| MySQL storage | ✅ Free | ❌ Premium only |
| Network support | ✅ Free | ❌ Premium only |
| API access | ✅ Free | ❌ Sometimes gated |
| Safe config updates | ✅ Always | ❌ Often breaks |
| Server count limit | ✅ Unlimited | ❌ Licensed per server |
| The only thing we ask in return is that you consider [supporting development](https://www.paypal.com/donate/?hosted_button_id=LWM2RD6DEJZHL) if our work saves you time or money never a requirement, always appreciated. |  |  |

---

## Core Values

These six principles guide every decision we make, from API design to plugin naming conventions.

1. Free by Default** essential server tools should never require a purchase to unlock. No split editions, no premium upgrades, no feature gating.

1. Lean Architecture** fewer dependencies mean fewer failure points. Soft dependencies stay optional; your server boots and runs regardless.

1. Production-Grade Quality** consistent commands, granular permissions, actionable error messages, and predictable YAML structure.

1. Admin-First Control** every behavior is configurable. You define the rules; the plugin enforces them.

1. Long-Term Maintainability** our non-destructive config-merge system adds new keys automatically while preserving every value you've customized.

1. Community-Driven** bug reports, feature requests, and translation contributions from real server admins directly shape our roadmap.

---

## Technology & Architecture

### Modern Architecture

- **Async Operations** non-blocking database queries and network calls

- **Modular Design** enable only the features you need

- **Event-Driven** efficient handling of server events, with cancellable custom events on every plugin

- **Memory Optimized** minimal garbage-collection impact

### Network Ready

Built from the ground up for proxy networks:

- **Cross-server communication via plugin messaging channels

- **Centralized configuration and data storage

- **Consistent player experience across every sub-server

### Customization

- **Complete message localization (`messages.yml`, fully MiniMessage/hex/legacy-color capable)

- **Permission-based feature access

- **Per-server configuration for network deployments

- **GUI customization with configurable items, slots, and titles

---

## Compatibility Matrix

|  | CraftersStaff | CraftersBan | CraftersLogin |
| --- | --- | --- | --- |
| Paper / Spigot | 1.19 – 1.21.x | 1.13 – 1.21.5+ | 1.13 – 1.20.x |
| Purpur | ✅ | ✅ |  |
| Velocity | 3.1.0 – 3.4.x | 3.4.0+ | ✅ (session sync) |
| BungeeCord / Waterfall | ✅ | ✅ | ✅ |
| Database | SQLite / MySQL | H2 / MySQL | H2 / SQLite / MySQL / MariaDB |
| Java | 17+ | 11+ | 17+ (21 recommended) |
| All plugins install on as many servers as you need no license limits or activation keys. |  |  |  |

---

## Our Commitment

**Production Quality** every release undergoes real-world server validation, performance benchmarking under load, security vulnerability assessment, and backward-compatibility verification.

**Continuous Improvement** we ship regular updates for new Minecraft versions, community-driven feature additions, and bug fixes with rapid response times, backed by documentation that stays current.

**Community Focus** built by server owners, for server owners, with an active Discord community, a feedback-driven roadmap, and direct communication with the development team.

---

## About the Developer

**xUnknowns** Lead Developer & Founder

With years of experience in Minecraft server administration and Java development, xUnknowns founded Crafters Development to solve real problems faced by server owners every day. Every feature across the suite exists because it was needed, tested, and refined in actual production environments.

---

## Trusted By

Crafters Development plugins run in production on:

- **Small community servers

- **Large networks with thousands of daily players

- **Mini-game networks

- **RPG and survival servers

- **Proxy-based, multi-server ecosystems

---

## Community & Support

| Resource | Link |
| --- | --- |
| 🌐 Website | [craftersdevelopment.pages.dev](https://craftersdevelopment.pages.dev) |
| 💬 Discord | [Join our server](https://discord.gg/5srYxV4Z4t) |
| ❤️ Support Development | [Donate via PayPal](https://www.paypal.com/donate/?hosted_button_id=LWM2RD6DEJZHL) |
| 📖 CraftersStaff Wiki | [Documentation](https://craftersdevelopment.pages.dev/wiki-craftersstaff.html) |
| 📖 CraftersBan Wiki | [Documentation](https://craftersdevelopment.pages.dev/wiki-craftersban.html) |
| 📖 CraftersLogin Wiki | [Documentation](https://craftersdevelopment.pages.dev/wiki-crafterslogin.html) |
| 📄 Terms of Service | [View](https://craftersdevelopment.pages.dev/terms.html) |
| 🔒 Privacy Policy | [View](https://craftersdevelopment.pages.dev/privacy.html) |
| **Getting Help** |  |

- **Check the configuration references above and on each plugin's wiki page

- **Review your server console/logs for error messages

- **Confirm you're running a matching plugin version for your server software

- **Verify database connectivity, especially for MySQL setups

---

## License & Copyright

**Copyright 2026 Crafters Development (Crafters Corporation / xUnknowns)**

Crafters Development plugins are distributed under the **Apache License, Version 2.0**. A copy of the license is provided in the `LICENSE` file in the repository and applies to the covered project code and files.

You may use, reproduce, modify, and redistribute the covered software, in source or compiled form, provided that you comply with the Apache License 2.0. When redistributing the software or derivative works, you must include a copy of the license, retain applicable copyright, patent, trademark, and attribution notices, and mark modified files appropriately. If a `NOTICE` file is provided, its applicable notices must also be preserved as required by the license.

### Terms of Use

- **✅ Install and run the plugins on your own servers

- **✅ Use, modify, and redistribute the covered code under the conditions of Apache License 2.0

- **✅ Share official download links, screenshots, and descriptions

- **✅ Publish modified versions or derivative works, provided you comply with Apache License 2.0

- **❌ Remove required copyright, license, patent, or attribution notices

- **❌ Imply that Crafters Development endorses your derivative work without permission

### Third-Party Libraries

Crafters Development plugins may include or use the following third-party open-source components. Their own license terms continue to apply:

| Library | License |
| --- | --- |
| H2 Database Engine | MPL 2.0 / EPL 1.0 |
| HikariCP | Apache License 2.0 |
| MySQL Connector/J | GPL 2.0 with FOSS Exception |
| ProtocolLib, PlaceholderAPI, Adventure/MiniMessage, Redis client | Third-party open-source projects — consult each project's license |

### Disclaimer

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE, AND NONINFRINGEMENT. See the Apache License 2.0 for the complete warranty disclaimer and limitation of liability.

---

<p align="center">

<img src="https://craftersdevelopment.pages.dev/Crafterslogo_1.png" alt="Crafters Development" width="80" />


<strong>Crafted with precision. Built for performance. Designed for you.</strong>


<sub>Crafters Development Professional, free Minecraft server infrastructure, by xUnknowns</sub>



<a href="https://craftersdevelopment.pages.dev">Website</a> ·

<a href="https://discord.gg/5srYxV4Z4t">Discord</a> ·

<a href="https://www.paypal.com/donate/?hosted_button_id=LWM2RD6DEJZHL">Support Us</a>

</p>