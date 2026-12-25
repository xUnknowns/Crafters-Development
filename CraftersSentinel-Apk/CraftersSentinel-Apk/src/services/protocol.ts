import type { AccountType, ModerationAction, PlayerData } from "../types/player";

export const RELAY_ENDPOINT = "wss://crafterslogin-relay.ripdeath56.workers.dev/";

export type RelayNoticeLevel = "info" | "success" | "error";

export interface RelayNotice {
  level: RelayNoticeLevel;
  message: string;
}

export type RelayEvent =
  | { kind: "snapshot"; players: PlayerData[] }
  | { kind: "upsert"; player: PlayerData }
  | { kind: "remove"; uuid: string | null; username: string | null }
  | { kind: "notice"; notice: RelayNotice }
  | { kind: "pong" }
  | { kind: "unknown"; raw: unknown };

type Dict = Record<string, unknown>;

const UUID_KEYS = ["uuid", "playerUuid", "player_uuid", "id"];
const USERNAME_KEYS = ["username", "name", "playerName", "player_name", "displayName", "display_name"];
const AUTH_STATUS_KEYS = ["authStatus", "auth_status", "authentication", "auth", "loginStatus", "login_status"];

const SNAPSHOT_TYPES = new Set([
  "init",
  "snapshot",
  "sync",
  "players",
  "player_list",
  "playerlist",
  "list",
  "state",
  "roster",
]);
const UPSERT_TYPES = new Set([
  "player_join",
  "join",
  "player_update",
  "update",
  "player",
  "player_updated",
  "auth_update",
  "authentication",
  "player_authenticated",
]);
const REMOVE_TYPES = new Set([
  "player_leave",
  "leave",
  "quit",
  "player_left",
  "player_quit",
  "remove",
  "player_remove",
]);
const PONG_TYPES = new Set(["pong", "heartbeat", "heartbeat_ack"]);
const ERROR_TYPES = new Set(["error", "auth_error", "unauthorized", "forbidden", "fatal"]);
const NOTICE_TYPES = new Set(["notice", "message", "info", "announcement"]);

function isRecord(value: unknown): value is Dict {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function readString(source: Dict, keys: string[]): string | null {
  for (const key of keys) {
    const value = source[key];
    if (typeof value === "string" && value.trim()) return value.trim();
  }
  return null;
}

function readBoolean(source: Dict, keys: string[]): boolean | null {
  for (const key of keys) {
    const value = source[key];
    if (typeof value === "boolean") return value;
    if (typeof value === "number") return value !== 0;
    if (typeof value === "string") {
      const normalized = value.trim().toLowerCase();
      if (normalized === "true" || normalized === "1" || normalized === "yes") return true;
      if (normalized === "false" || normalized === "0" || normalized === "no") return false;
    }
  }
  return null;
}

function readNumber(source: Dict, keys: string[]): number | null {
  for (const key of keys) {
    const value = source[key];
    if (typeof value === "number" && Number.isFinite(value)) return value;
    if (typeof value === "string" && value.trim()) {
      const parsed = Number(value);
      if (Number.isFinite(parsed)) return parsed;
    }
  }
  return null;
}

function readTimestamp(source: Dict, keys: string[], secondsKeys: string[]): number | null {
  const direct = readNumber(source, keys);
  if (direct !== null) return direct;
  const seconds = readNumber(source, secondsKeys);
  if (seconds !== null) return seconds * 1000;
  const iso = readString(source, keys);
  if (iso) {
    const parsed = Date.parse(iso);
    if (Number.isFinite(parsed)) return parsed;
  }
  return null;
}

function readAlts(source: Dict, keys: string[]): string[] {
  for (const key of keys) {
    const value = source[key];
    if (!Array.isArray(value)) continue;
    return value
      .map((entry) => {
        if (typeof entry === "string") return entry.trim();
        if (isRecord(entry)) return readString(entry, [...USERNAME_KEYS, ...UUID_KEYS]) ?? "";
        return "";
      })
      .filter((entry) => entry.length > 0);
  }
  return [];
}

/** Floodgate (Bedrock) UUIDs always start with 00000000-0000-0000-000... */
export function isFloodgateUuid(uuid: string): boolean {
  return /^00000000-0000-0000-000[0-9a-f]-/i.test(uuid);
}

function resolveAccountType(raw: Dict, uuid: string): AccountType {
  const typeHint = (readString(raw, ["accountType", "account_type", "type", "account"]) ?? "").toLowerCase();
  const premiumFlag = readBoolean(raw, ["premium", "isPremium", "is_premium"]);
  const bedrockFlag = readBoolean(raw, ["bedrock", "isBedrock", "is_bedrock", "floodgate", "isFloodgate", "is_floodgate"]);

  if (bedrockFlag === true || typeHint.includes("bedrock") || isFloodgateUuid(uuid)) return "bedrock";
  if (premiumFlag === true || typeHint.includes("premium")) return "premium";
  return "cracked";
}

function resolveAuthenticated(raw: Dict): boolean {
  const flag = readBoolean(raw, [
    "authenticated",
    "isAuthenticated",
    "is_authenticated",
    "auth",
    "loggedIn",
    "logged_in",
    "verified",
  ]);
  if (flag !== null) return flag;
  const hint = (readString(raw, AUTH_STATUS_KEYS) ?? "").toLowerCase();
  return hint === "authenticated" || hint === "verified" || hint === "logged_in" || hint === "loggedin";
}

export function normalizePlayer(raw: unknown, now: number): PlayerData | null {
  if (!isRecord(raw)) return null;

  const username = readString(raw, USERNAME_KEYS) ?? "";
  const uuid = readString(raw, UUID_KEYS) ?? "";
  if (!username && !uuid) return null;

  const resolvedUuid = uuid || username;
  const resolvedUsername = username || uuid;

  return {
    uuid: resolvedUuid,
    username: resolvedUsername,
    accountType: resolveAccountType(raw, resolvedUuid),
    authenticated: resolveAuthenticated(raw),
    firstPlayedMs: readTimestamp(
      raw,
      ["firstPlayedMs", "first_played_ms", "firstPlayed", "first_played", "firstJoinMs", "first_join_ms", "firstJoin", "first_join", "firstJoinedMs", "first_joined_ms"],
      ["firstPlayedSeconds", "first_played_seconds", "firstJoinSeconds", "first_join_seconds"]
    ),
    playtimeMs: readTimestamp(
      raw,
      ["playtimeMs", "playtime_ms", "totalPlaytimeMs", "total_playtime_ms", "playtime", "totalPlaytime", "total_playtime"],
      ["playtimeSeconds", "playtime_seconds", "playtime_s"]
    ),
    ip: readString(raw, ["ip", "ipAddress", "ip_address", "address", "host"]),
    alts: readAlts(raw, ["alts", "linkedAccounts", "linked_accounts", "accounts"]),
    sessionStartedAt:
      readTimestamp(
        raw,
        ["sessionStartedAt", "session_started_ms", "sessionStartedMs", "session_start_ms", "loginTimeMs", "login_time_ms"],
        ["sessionStartedAtSeconds", "session_started_seconds"]
      ) ?? now,
  };
}

function asPlayerList(value: unknown): unknown[] | null {
  if (Array.isArray(value)) return value;
  if (isRecord(value)) {
    for (const key of ["players", "playerList", "player_list", "roster", "list"]) {
      const nested = value[key];
      if (Array.isArray(nested)) return nested;
    }
  }
  return null;
}

function normalizePlayerList(entries: unknown[], now: number): PlayerData[] {
  return entries
    .map((entry) => normalizePlayer(entry, now))
    .filter((player): player is PlayerData => player !== null);
}

/**
 * Tolerant parser for relay frames. Handles the CraftersLogin relay envelope
 * ({ type, data | payload }) as well as bare player arrays and flat player
 * objects, so both the documented contract and slightly older worker builds work.
 */
export function parseRelayMessage(raw: string, now: number = Date.now()): RelayEvent[] {
  const text = raw.trim();
  if (!text) return [];
  if (text.toLowerCase() === "pong") return [{ kind: "pong" }];

  let parsed: unknown;
  try {
    parsed = JSON.parse(text);
  } catch {
    return [{ kind: "unknown", raw: text }];
  }

  if (Array.isArray(parsed)) {
    return [{ kind: "snapshot", players: normalizePlayerList(parsed, now) }];
  }
  if (!isRecord(parsed)) return [{ kind: "unknown", raw: parsed }];

  const type = String(parsed.type ?? parsed.event ?? parsed.op ?? parsed.action ?? "").toLowerCase();
  const payload = parsed.data ?? parsed.payload ?? parsed.body;
  const source: Dict = isRecord(payload) ? payload : parsed;

  if (ERROR_TYPES.has(type)) {
    const message =
      readString(parsed, ["message", "error", "reason"]) ??
      readString(source, ["message", "error", "reason"]) ??
      "The relay rejected the request.";
    return [{ kind: "notice", notice: { level: "error", message } }];
  }

  if (PONG_TYPES.has(type)) return [{ kind: "pong" }];

  if (SNAPSHOT_TYPES.has(type)) {
    const entries = asPlayerList(payload) ?? asPlayerList(parsed) ?? asPlayerList(source);
    if (entries) return [{ kind: "snapshot", players: normalizePlayerList(entries, now) }];
  }

  if (UPSERT_TYPES.has(type)) {
    const candidate = isRecord(payload) && isRecord(payload.player) ? payload.player : source;
    const player = normalizePlayer(candidate, now);
    return player ? [{ kind: "upsert", player }] : [{ kind: "unknown", raw: parsed }];
  }

  if (REMOVE_TYPES.has(type)) {
    const uuid = readString(source, [...UUID_KEYS, "player"]) ?? (typeof payload === "string" ? payload.trim() : null) ?? readString(parsed, UUID_KEYS);
    const username = readString(source, [...USERNAME_KEYS, "target", "player"]) ?? readString(parsed, USERNAME_KEYS);
    if (uuid || username) return [{ kind: "remove", uuid, username }];
    return [{ kind: "unknown", raw: parsed }];
  }

  // Untyped snapshots: { players: [...] }
  const untypedPlayers = asPlayerList(parsed);
  if (untypedPlayers) return [{ kind: "snapshot", players: normalizePlayerList(untypedPlayers, now) }];

  if (NOTICE_TYPES.has(type)) {
    const message = readString(parsed, ["message", "text"]) ?? readString(source, ["message", "text"]);
    if (message) return [{ kind: "notice", notice: { level: "info", message } }];
  }

  return [{ kind: "unknown", raw: parsed }];
}

export function buildCommandMessage(
  action: ModerationAction,
  player: Pick<PlayerData, "uuid" | "username">
): string {
  return JSON.stringify({
    type: "command",
    command: action,
    uuid: player.uuid,
    username: player.username,
    issuedAt: Date.now(),
  });
}
