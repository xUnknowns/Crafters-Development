# WebSocket protocol — CraftersSentinel Desktop ⇄ CraftersLogin plugin

Specification of the WebSocket channel used by the desktop app. All messages are JSON text
(UTF-8), with a `type` field in `snake_case` that identifies the message.

## 1. Connection and authentication

- **URL:** `ws://<host>:<port>` (or `wss://…` if the profile uses TLS).
- The token is sent in two ways so the plugin can validate it wherever it prefers:
  1. In the HTTP handshake headers:
     ```
     Authorization: Bearer <token>
     X-CraftersLogin-Token: <token>
     ```
  2. In the first frame after connecting:
     ```json
     { "type": "auth", "token": "<token>", "client": "crafterslogin-desktop", "version": "1.0.0" }
     ```
- Required plugin response:
  - Success: `{ "type": "auth_result", "ok": true }`
  - Invalid token: `{ "type": "auth_result", "ok": false, "message": "Invalid token" }`
- If the plugin responds `ok: false`, the app shows the error and does **not** retry.
- If the socket closes or the connection fails, the app retries with exponential backoff
  (1 s, 2 s, 4 s, 8 s, 16 s, 30 s max).

## 2. Plugin → app messages

### `snapshot` (or `players_sync`)

Full list of connected players. Recommended to send it right after
`auth_result: ok` and whenever the plugin wants to resync.

```json
{
  "type": "snapshot",
  "server": "Paper 1.21.4",
  "players": [
    {
      "username": "SkyForge",
      "uuid": "c1f4a0b2-5d3e-4f8a-9b71-2a6c8e0d4f15",
      "is_premium": true,
      "is_bedrock": false,
      "is_authenticated": false,
      "first_played_ms": 1764000000000,
      "total_playtime_sec": 11520,
      "session_start_ms": 1766700000000,
      "ip_address": "91.64.180.22",
      "country_code": "DE",
      "alt_accounts": []
    }
  ]
}
```

`type: "players_sync"` with the same `players` field is equivalent to `snapshot`.

### `player_join`

A player joined the server. The `player` object includes **all** fields.

```json
{ "type": "player_join", "player": { "username": "LunaMine", "uuid": "…", "…": "…" } }
```

### `player_quit`

A player left. `username` is optional.

```json
{ "type": "player_quit", "uuid": "b3a1d9f6-2e47-4c8b-a951-6f0d8c2e7b34", "username": "LunaMine" }
```

### `player_auth_update`

The authentication state changed (successful login, `/register`, idle kick, etc.).

```json
{ "type": "player_auth_update", "uuid": "c1f4a0b2-5d3e-4f8a-9b71-2a6c8e0d4f15", "is_authenticated": true }
```

### `error` / `pong`

- `{ "type": "error", "message": "Action not allowed" }` — logged; the session continues
  (typical use: rejection of an `admin_action`).
- `{ "type": "pong", "ts": 1766700012345 }` — response to `ping`; the app ignores it.

## 3. App → plugin messages

### `admin_action`

```json
{
  "type": "admin_action",
  "action": "forcelogin",
  "target_uuid": "c1f4a0b2-5d3e-4f8a-9b71-2a6c8e0d4f15",
  "request_id": "req-1766700012345-7",
  "sent_at_ms": 1766700012345
}
```

| `action` | Expected meaning in the plugin |
| --- | --- |
| `forcelogin` | Marks the player as authenticated without asking for `/login`. |
| `kick` | Kicks the player (`player.kick(...)`). |
| `unregister` | Deletes their registration/password so they must use `/register` again ("Reset password" button). |
| `ban_ip` | Kicks and blocks the target player's IP. |

After applying the action, the plugin must emit the matching event
(`player_quit`, `player_auth_update` or a `snapshot`) so the UI reflects the result.

### `ping`

```json
{ "type": "ping", "ts": 1766700012345 }
```

### `auth`

Described in section 1.

## 4. `PlayerData` model

| Field | Type | Notes |
| --- | --- | --- |
| `username` | string | Required. |
| `uuid` | string | Required; it is the UI key. |
| `is_premium` | bool | Verified Mojang account. |
| `is_bedrock` | bool | Bedrock player via Geyser/Floodgate. |
| `is_authenticated` | bool | Already passed `/login` in CraftersLogin. |
| `first_played_ms` | u64 | Epoch ms of the first connection. |
| `total_playtime_sec` | u64 | Accumulated time before the current session. |
| `session_start_ms` | u64 | Epoch ms when the current session started (live counter). |
| `ip_address` | string | Player's real IP. |
| `country_code` | string \| null | ISO-3166 alpha-2 (`"ES"`). |
| `alt_accounts` | string[] | Account names linked to the same IP. |

Numeric and text fields tolerate omissions (`null`/missing → `false`, `0`, `""` or `[]`),
but **empty `uuid` or `username` cause the entry to be dropped**.

## 5. Minimal Java example (Spigot/Paper)

```java
// When opening the WebSocket (after validating the header or the "auth" message):
void sendSnapshot(Session session) {
    String players = onlinePlayers.stream()
        .map(p -> """
            {"username":"%s","uuid":"%s","is_premium":%b,"is_bedrock":%b,
             "is_authenticated":%b,"first_played_ms":%d,"total_playtime_sec":%d,
             "session_start_ms":%d,"ip_address":"%s","country_code":%s,"alt_accounts":%s}"""
            .formatted(p.getName(), p.getUniqueId(), p.isPremium(), p.isBedrock(),
                       p.isAuthenticated(), p.getFirstPlayed(), p.getTotalPlaytime(),
                       p.getSessionStart(), p.getIp(), quote(p.getCountry()), p.getAltsJson()))
        .collect(Collectors.joining(","));
    session.send("{\"type\":\"snapshot\",\"players\":[" + players + "]}");
}

// When receiving a message:
// switch (msg.type) {
//   case "admin_action" -> applyAction(msg.action, msg.target_uuid);
//   case "ping" -> send("{\"type\":\"pong\",\"ts\":" + msg.ts + "}");
// }
```

The WebSocket connection is registered in `onEnable` and closed in `onDisable`; it is best
to send a `snapshot` immediately after every `auth_result: ok`.
