import {
  getLocalPlayers,
  getLocalServers,
  replaceLocalPlayers,
  replaceLocalServers,
  upsertLocalPlayer,
} from "@/lib/localStore";
import { pref } from "@/lib/preferences";

export const DEFAULT_WORKER_URL = "https://crafterslogin.ripdeath56.workers.dev";
export const DEFAULT_SERVER_ID = "survival-01";

const TOKEN_KEY = "crafterslogin_worker_app_token";
const URL_KEY = "crafterslogin_worker_url";
const SERVER_KEY = "crafterslogin_worker_server_id";
const REQUEST_TIMEOUT_MS = 30_000;

/** @typedef {{url?: string, serverId?: string, token?: string, pairingCode?: string}} WorkerConnectionOptions */
/** @typedef {{clearToken?: boolean}} WorkerDisconnectOptions */

const listeners = new Set();
const pendingCommands = new Map();
let socket = null;
let activeConfig = null;
let state = {
  status: "disconnected",
  error: null,
  serverId: null,
  lastMessageAt: null,
  lastSnapshotAt: null,
};

function notify() {
  for (const listener of listeners) {
    try { listener({ ...state }); } catch { /* UI listeners are isolated. */ }
  }
}

function setState(next) {
  state = { ...state, ...next };
  notify();
}

function cleanUrl(value) {
  const raw = String(value || DEFAULT_WORKER_URL).trim();
  return raw.replace(/\/+$/, "");
}

function websocketUrl(url, serverId, token, code) {
  const base = cleanUrl(url).replace(/^http:/i, "ws:").replace(/^https:/i, "wss:");
  const query = new URLSearchParams({ role: "app", server_id: serverId });
  if (token) query.set("token", token);
  if (code) query.set("code", code);
  return `${base}/ws?${query.toString()}`;
}

function normalizePlayer(value) {
  if (!value || typeof value !== "object") return null;
  const player = value.player && typeof value.player === "object" ? value.player : value;
  const uuid = String(player.uuid || player.id || "").trim();
  const name = String(player.name || player.username || "Unknown player").trim();
  return {
    ...player,
    id: String(player.id || uuid || name),
    name,
    uuid,
    is_premium: Boolean(player.is_premium),
    is_online: Boolean(player.is_online),
    is_authenticated: Boolean(player.is_authenticated),
    ip_address: player.ip_address || player.ip || "",
    ip_history: Array.isArray(player.ip_history) ? player.ip_history : [],
  };
}

function normalizeServer(value) {
  if (!value || typeof value !== "object") return null;
  const server = value.server && typeof value.server === "object" ? value.server : value;
  return {
    ...server,
    id: String(server.id || server.server_id || "default-server"),
    name: server.name || server.id || "Minecraft server",
    status: server.status || "unknown",
    player_count: Number(server.player_count || 0),
    max_players: Number(server.max_players || 0),
    last_seen: server.last_seen || new Date().toISOString(),
  };
}

async function mergeServer(server) {
  const normalized = normalizeServer(server);
  if (!normalized) return;
  const existing = await getLocalServers();
  const index = existing.findIndex((item) => String(item.id) === normalized.id);
  const next = [...existing];
  if (index >= 0) next[index] = { ...next[index], ...normalized };
  else next.push(normalized);
  await replaceLocalServers(next);
}

async function handleMessage(message) {
  const receivedAt = new Date().toISOString();
  setState({ lastMessageAt: receivedAt });

  switch (message?.type) {
    case "connection.ready":
      if (activeConfig?.token) setState({ status: "connected", error: null });
      else setState({ status: "pairing", error: null });
      break;
    case "snapshot": {
      const players = Array.isArray(message.players) ? message.players.map(normalizePlayer).filter(Boolean) : [];
      const servers = Array.isArray(message.servers) ? message.servers.map(normalizeServer).filter(Boolean) : [];
      await replaceLocalPlayers(players, { syncedAt: message.generated_at || receivedAt });
      await replaceLocalServers(servers, { syncedAt: message.generated_at || receivedAt });
      setState({ status: "connected", lastSnapshotAt: message.generated_at || receivedAt, error: null });
      break;
    }
    case "player.updated":
    case "player.online":
    case "player.offline": {
      const player = normalizePlayer(message.player || message.data || message);
      if (player) await upsertLocalPlayer({ ...player, is_online: message.type === "player.online" ? true : message.type === "player.offline" ? false : player.is_online });
      break;
    }
    case "server.status":
      await mergeServer(message.server || message.data || message);
      break;
    case "pairing.pending":
      setState({ status: "pairing", error: null });
      break;
    case "pairing.rejected":
      setState({ status: "error", error: message.message || "The pairing code was rejected." });
      break;
    case "pairing.accepted":
      if (message.app_token) {
        await pref.setAsync(TOKEN_KEY, message.app_token);
        activeConfig = { ...activeConfig, token: message.app_token, pairingCode: null };
        setState({ status: "connected", error: null, serverId: activeConfig.serverId });
      }
      break;
    case "command.accepted":
      setState({ error: null });
      break;
    case "command.result": {
      const requestId = message.request_id;
      const pending = requestId ? pendingCommands.get(requestId) : null;
      if (pending) {
        pendingCommands.delete(requestId);
        clearTimeout(pending.timeout);
        if (message.status === "completed") pending.resolve(message);
        else pending.reject(new Error(message.message || "The server rejected the command."));
      }
      break;
    }
    case "error":
      setState({ status: activeConfig?.token ? "connected" : "pairing", error: message.message || "Worker request failed." });
      break;
    default:
      break;
  }
}

function rejectPending(error) {
  for (const [requestId, pending] of pendingCommands.entries()) {
    clearTimeout(pending.timeout);
    pending.reject(error);
    pendingCommands.delete(requestId);
  }
}

export function getWorkerState() {
  return { ...state };
}

export function subscribeWorker(listener) {
  listeners.add(listener);
  listener({ ...state });
  return () => {
    listeners.delete(listener);
  };
}

export function getWorkerConfig() {
  return {
    url: pref.get(URL_KEY, DEFAULT_WORKER_URL),
    serverId: pref.get(SERVER_KEY, DEFAULT_SERVER_ID),
    token: pref.get(TOKEN_KEY, ""),
  };
}

/** @param {WorkerConnectionOptions} [options] */
export async function connectWorker({ url, serverId, token, pairingCode } = {}) {
  const config = {
    url: cleanUrl(url || pref.get(URL_KEY, DEFAULT_WORKER_URL)),
    serverId: String(serverId || pref.get(SERVER_KEY, DEFAULT_SERVER_ID)).trim(),
    token: token === undefined ? pref.get(TOKEN_KEY, "") : String(token),
    pairingCode: pairingCode ? String(pairingCode).replace(/\D/g, "").slice(0, 6) : "",
  };

  if (!config.serverId) throw new Error("Server ID is required.");
  if (!config.token && !/^\d{6}$/.test(config.pairingCode)) throw new Error("Enter the six-digit pairing code.");

  await pref.setAsync(URL_KEY, config.url);
  await pref.setAsync(SERVER_KEY, config.serverId);
  if (!config.token) await pref.setAsync(TOKEN_KEY, null);

  if (socket) {
    try { socket.close(1000, "reconnecting"); } catch {}
    socket = null;
  }

  activeConfig = config;
  setState({ status: config.token ? "connecting" : "pairing", error: null, serverId: config.serverId });

  return new Promise((resolve, reject) => {
    let settled = false;
    const current = new WebSocket(websocketUrl(config.url, config.serverId, config.token, config.pairingCode));
    socket = current;

    current.onopen = () => {
      if (config.pairingCode && !config.token) {
        current.send(JSON.stringify({ type: "pair.request", code: config.pairingCode, server_id: config.serverId }));
      }
      if (!settled) { settled = true; resolve(true); }
    };
    current.onmessage = (event) => {
      try {
        const message = JSON.parse(event.data);
        void handleMessage(message);
      } catch {
        setState({ error: "The Worker returned an invalid message." });
      }
    };
    current.onerror = () => {
      const error = new Error("Unable to connect to the CraftersLogin Worker.");
      setState({ status: "error", error: error.message });
      if (!settled) { settled = true; reject(error); }
    };
    current.onclose = () => {
      if (socket !== current) return;
      socket = null;
      rejectPending(new Error("Worker connection closed."));
      if (state.status !== "error") setState({ status: "disconnected" });
    };
  });
}

export async function connectSavedWorker() {
  const config = getWorkerConfig();
  if (!config.token) return false;
  try {
    await connectWorker(config);
    return true;
  } catch {
    return false;
  }
}

/** @param {{url?: string, serverId?: string, code: string}} options */
export async function pairWithWorker({ url, serverId, code }) {
  return connectWorker({ url, serverId, pairingCode: code, token: "" });
}

/** @param {WorkerDisconnectOptions} [options] */
export function disconnectWorker({ clearToken = false } = {}) {
  if (socket) {
    try { socket.close(1000, "user disconnected"); } catch {}
    socket = null;
  }
  activeConfig = null;
  if (clearToken) void pref.setAsync(TOKEN_KEY, null);
  rejectPending(new Error("Worker connection closed."));
  setState({ status: "disconnected", error: null, serverId: null });
}

export function isWorkerConnected() {
  return Boolean(socket && socket.readyState === WebSocket.OPEN && state.status === "connected");
}

export function sendForceCloseSession({ uuid, username, ipAddress }) {
  if (!isWorkerConnected()) return Promise.reject(new Error("The Worker is not connected."));
  const requestId = crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random()}`;
  const payload = {
    type: "command.force_close_session",
    request_id: requestId,
    uuid,
    username,
    ip_address: ipAddress,
  };
  socket.send(JSON.stringify(payload));
  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => {
      pendingCommands.delete(requestId);
      reject(new Error("The server did not respond before the command timed out."));
    }, REQUEST_TIMEOUT_MS);
    pendingCommands.set(requestId, { resolve, reject, timeout });
  });
}

export function sendPairRequest(code) {
  if (!socket || socket.readyState !== WebSocket.OPEN) return Promise.reject(new Error("The Worker is not connected for pairing."));
  socket.send(JSON.stringify({ type: "pair.request", code: String(code).replace(/\D/g, "").slice(0, 6), server_id: activeConfig?.serverId }));
  return Promise.resolve(true);
}
