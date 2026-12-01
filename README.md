![Crafters Development Banner](https://craftersdevelopment.pages.dev/craftersbanner_1.png)

# Crafters Development

**Minecraft server infrastructure for moderation, punishment management and authentication.**

[![Discord](https://img.shields.io/badge/Discord-Join%20the%20community-5865F2?style=flat&logo=discord&logoColor=white)](https://discord.gg/5srYxV4Z4t)
[![Website](https://img.shields.io/badge/Website-craftersdevelopment.pages.dev-2ea44f?style=flat)](https://craftersdevelopment.pages.dev)
[![GitHub](https://img.shields.io/badge/Repository-GitHub-181717?style=flat&logo=github&logoColor=white)](https://github.com/xUnknowns/crafters-development-compilations)
[![Java](https://img.shields.io/badge/Java-17%2B-orange?style=flat&logo=openjdk&logoColor=white)](#compatibility)

Crafters Development creates focused tools for Minecraft server owners and staff teams. The ecosystem is designed for standalone servers and proxy networks using Paper, Spigot, Velocity or BungeeCord-compatible infrastructure.

> **Important:** Repository visibility or forking on GitHub does not grant permission to execute, compile, deploy, copy, modify, distribute or create derivative works from the software. See the [license](#license).

## Contents

- [Ecosystem](#ecosystem)

- [Plugins](#plugins)
  - [CraftersStaff](#craftersstaff)
  - [CraftersBan](#craftersban)
  - [CraftersLogin](#crafterslogin)
  - [CraftersAnticheat](#craftersanticheat)

- [Compatibility](#compatibility)

- [Installation and downloads](#installation-and-downloads)

- [Support](#support)

- [Privacy and data responsibility](#privacy-and-data-responsibility)

- [License](#license)

## Ecosystem

| Project | Status | Purpose |
| --- | --- | --- |
| [CraftersStaff](#craftersstaff) | Live | Staff mode, moderation tools, reports and notes |
| [CraftersBan](#craftersban) | Live | Bans, mutes, warnings, history and enforcement |
| [CraftersLogin](#crafterslogin) | Live | Authentication, account security and sessions |
| [CraftersAnticheat](#craftersanticheat) | In development | Lightweight cheat detection and staff alerts |

Each project can be deployed independently. Optional integrations allow the plugins to work together as a broader server-management ecosystem.

## Plugins

### CraftersStaff

CraftersStaff provides moderation and staff-management tools for Paper-based servers and proxy networks.

**Highlights**

- Staff mode with inventory and state restoration.

- Vanish, freeze and private staff communication.

- Player reports, case notes and moderation workflows.

- TPS and suspicious-mining alerts.

- Discord webhook notifications.

- MiniMessage, hex-color and legacy color support.

- Java API with cancellable moderation events.

- SQLite for standalone deployments and MySQL for network deployments.

**Documentation and downloads**

[Wiki](https://craftersdevelopment.pages.dev/wiki-craftersstaff.html) · [Modrinth](https://modrinth.com/plugin/craftersstaff) · [SpigotMC](https://www.spigotmc.org/resources/craftersstaff-8-5-9.132281/) · [Bukkit](https://dev.bukkit.org/projects/craftersstaff)

### CraftersBan

CraftersBan provides a structured punishment system for communities that need consistent enforcement and searchable history.

**Highlights**

- Permanent and temporary bans, IP bans, mutes, warnings and kicks.

- Silent punishments and configurable reason templates.

- Paginated punishment history and player investigations.

- Alt-account and IP-based lookups.

- Lockdown mode for incident response.

- Optional GeoIP and Discord webhook integrations.

- H2 for local deployments and MySQL for network synchronization.

- Developer API and punishment events.

**Documentation and downloads**

[Wiki](https://craftersdevelopment.pages.dev/wiki-craftersban.html) · [Modrinth](https://modrinth.com/plugin/craftersban) · [SpigotMC](https://www.spigotmc.org/resources/craftersban.133875/)

### CraftersLogin

CraftersLogin is an authentication plugin for premium, offline-mode and hybrid Minecraft networks.

**Highlights**

- `CHAT` and `SIGN` authentication modes.

- Automatic detection of standalone, BungeeCord, Waterfall and Velocity environments.

- GeyserMC/Bedrock detection without a hard Floodgate dependency.

- BCrypt password hashing and configurable password rules.

- Optional Have I Been Pwned checks using k-Anonymity.

- Brute-force protection, CAPTCHA and anti-alt controls.

- Redis or memory-backed cross-server sessions.

- Staff security challenges and optional TOTP 2FA.

- SMTP password recovery and database migration from AuthMe or nLogin.

- PlaceholderAPI and CraftersStaff integrations.

**Documentation and downloads**

[Wiki](https://craftersdevelopment.pages.dev/wiki-crafterslogin.html) · [Modrinth](https://modrinth.com/project/1ttKrKwS) · [SpigotMC](https://www.spigotmc.org/resources/crafterslogin.134395/)

### CraftersAnticheat

CraftersAnticheat is currently in development. Planned areas include lightweight detection, configurable checks, violation logging and CraftersStaff integration.

Follow development updates in the [official Discord community](https://discord.gg/5srYxV4Z4t).

## Compatibility

| Component | CraftersStaff | CraftersBan | CraftersLogin |
| --- | --- | --- | --- |
| Paper / Spigot | 1.19–1.21.x | 1.13–1.21.x | 1.13–1.21.x |
| Purpur | Supported where compatible | Supported where compatible | Not guaranteed |
| Velocity | 3.1–3.4.x | 3.4+ | Supported for session sync |
| BungeeCord / Waterfall | Supported | Supported | Supported |
| Java | 17+ | 11+ | 17+; Java 21 recommended |
| Storage | SQLite / MySQL | H2 / MySQL | H2 / SQLite / MySQL / MariaDB |

Compatibility depends on the exact server version, proxy configuration, dependencies and enabled features. Review the relevant wiki before production deployment.

## Installation and downloads

1. Download the desired plugin only from an official project page or an official Crafters Development channel.

1. Review the plugin's compatibility requirements and dependency list.

1. Back up the server and database before installation or upgrade.

1. Place the authorized plugin file in the server's `plugins/` directory.

1. Start the server once to generate configuration files.

1. Configure storage, permissions, integrations and network settings.

1. Test the installation in a staging environment before enabling it on a production network.

Crafters Development does not authorize mirrors, repackaged JARs, leaked builds or downloads from unofficial platforms. A file obtained from a third party may be modified, outdated or malicious.

## Support

| Resource | Link |
| --- | --- |
| Website | [craftersdevelopment.pages.dev](https://craftersdevelopment.pages.dev) |
| GitHub repository | [xUnknowns/crafters-development-compilations](https://github.com/xUnknowns/crafters-development-compilations) |
| Discord | [Join the community](https://discord.gg/5srYxV4Z4t) |
| CraftersStaff wiki | [Open documentation](https://craftersdevelopment.pages.dev/wiki-craftersstaff.html) |
| CraftersBan wiki | [Open documentation](https://craftersdevelopment.pages.dev/wiki-craftersban.html) |
| CraftersLogin wiki | [Open documentation](https://craftersdevelopment.pages.dev/wiki-crafterslogin.html) |
| Terms of Service | [Read the Terms](https://craftersdevelopment.pages.dev/terms.html) |
| Privacy Policy | [Read the Policy](https://craftersdevelopment.pages.dev/privacy.html) |
| Support development | [PayPal](https://www.paypal.com/donate/?hosted_button_id=LWM2RD6DEJZHL) |

When requesting support, include the plugin version, server software and version, Java version, relevant logs and a minimal reproduction. Never publish passwords, tokens, private keys, database credentials or personal player data.

## Privacy and data responsibility

Plugin data is normally stored in the database or files configured by the server operator. Depending on the product and configuration, this may include UUIDs, usernames, IP addresses, authentication records, session data, punishment history, staff actions and timestamps.

The server operator is responsible for:

- Informing players about data collection and processing.

- Protecting database credentials and backups.

- Defining retention and deletion procedures.

- Configuring optional webhooks, SMTP, GeoIP, Mojang or other external integrations.

- Responding to player access, correction or deletion requests where applicable.

See the complete [Privacy Policy](https://craftersdevelopment.pages.dev/privacy.html) for the website, repository, community channels and plugin-side data responsibilities.

## License

Copyright © 2026 **Crafters Developments**. All rights reserved.

> **All Rights Reserved.** No part of this software may be used, reproduced, copied, modified, adapted, translated, compiled, distributed, transmitted, displayed, published, or broadcast without the prior written permission of Crafters Developments.Viewing or forking this repository on GitHub is permitted solely in accordance with [GitHub's Terms of Service](https://docs.github.com/en/site-policy/github-terms/github-terms-of-service) and does not grant any license or right to execute, compile, deploy, or create derivative works from this software.This software is protected by copyright and other applicable intellectual property laws. Unauthorized use, redistribution, or creation of derivative works is strictly prohibited.Crafters Developments reserves all rights not expressly granted herein.

The authoritative license text is available in [`LICENSE.txt`](LICENSE.txt) and on the [official license page](https://craftersdevelopment.pages.dev/license.html).

### Unauthorized use

Unauthorized execution, compilation, deployment, copying, modification, distribution, publication, rebranding, sale, mirroring or creation of derivative works may lead to takedown requests, removal from hosting or distribution platforms, loss of support and community access, and any other remedies available under applicable law.

Third-party libraries, services, trademarks, fonts and media may have separate owners and license terms. This license does not grant rights to third-party materials.

---

<p align="center">
<img src="https://craftersdevelopment.pages.dev/Crafterslogo_1.png" alt="Crafters Development" width="72" />
</p> <p align="center"><strong>Built for reliable Minecraft server operations.</strong></p>