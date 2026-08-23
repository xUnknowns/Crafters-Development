import {
  getLocalServers,
  replaceLocalPlayers,
  replaceLocalServers,
  upsertLocalPlayer,
} from "@/lib/localStore";
import { pref } from "@/lib/preferences";

export const DEFAULT_WORKER_URL = "https://crafterslogin.ripdeath56.workers.dev";
export const DEFAULT_SERVER_ID = "survival-01";

const DEVICE_KEY = "crafterslogin_device_id";
const REQUEST_TIMEOUT_MS = 30_000;
const PAIRING_CODE_PATTERN = /^(?=.{16,48}$)(?=.*[A-Z])(?=.*[a-z])(?=.*[0-9])(?=.*[^A-Za-z0-9])[\x21-\x7E]+$/;
const PAIRING_CODE_MIN_LENGTH = 16;
const PAIRING_CODE_MAX_LENGTH = 48;

const listeners = new Set();
const pendingCommands = new Map();
let pairingWaiter = null;
let socket = null;
let activeConfig = null;
let state = {
  status: "disconnected",
  error: null,
  serverId: DEFAULT_SERVER_ID,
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
  return String(value || DEFAULT_WORKER_URL).trim().replace(/\/+$/, "");
}

function websocketUrl(token = "", code = "") {
  const base = cleanUrl(DEFAULT_WORKER_URL).replace(/^http:/i, "ws:").replace(/^https:/i, "wss:");
  const query = new URLSearchParams({ role: "app", server_id: DEFAULT_SERVER_ID });
  if (token) query.set("token", token);
  if (code) query.set("code", code);
  return `${base}/ws?${query.toString()}`;
}

function ensureDeviceId() {
  const existing = pref.get(DEVICE_KEY, "");
  if (existing) return existing;
  const generated = globalThis.crypto?.randomUUID?.()
    || `device-${Date.now()}-${Math.random().toString(36).slice(2)}`;
  pref.set(DEVICE_KEY, generated);
  return generated;
}

function isValidPairingCode(value) {
  const code = String(value || "");
  return code.length >= PAIRING_CODE_MIN_LENGTH
    && code.length <= PAIRING_CODE_MAX_LENGTH
    && PAIRING_CODE_PATTERN.test(code);
}

function settlePairing(error = null, value = true) {
  const waiter = pairingWaiter;
  pairingWaiter = null;
  if (!waiter) return;
  if (error) waiter.reject(error);
  else waiter.resolve(value);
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
    id: String(server.id || server.server_id || DEFAULT_SERVER_ID),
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
      setState({ status: activeConfig?.token ? "connected" : "pairing", error: null });
      break;
    case "snapshot": {
      if (!activeConfig?.token) break;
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
      if (!activeConfig?.token) break;
      const player = normalizePlayer(message.player || message.data || message);
      if (player) {
        await upsertLocalPlayer({
          ...player,
          is_online: message.type === "player.online" ? true : message.type === "player.offline" ? false : player.is_online,
        });
      }
      break;
    }
    case "server.status":
      if (activeConfig?.token) await mergeServer(message.server || message.data || message);
      break;
    case "pairing.pending":
      setState({ status: "pairing", error: null });
      break;
    case "pairing.rejected": {
      const error = new Error(message.message || "The pairing code was rejected.");
      setState({ status: "error", error: error.message });
      settlePairing(error);
      break;
    }
    case "pairing.accepted":
      if (message.app_token) {
        activeConfig = { ...activeConfig, token: message.app_token, pairingCode: "" };
        setState({ status: "connected", error: null, serverId: DEFAULT_SERVER_ID });
        try {
          socket?.send(JSON.stringify({ type: "snapshot.request", server_id: DEFAULT_SERVER_ID }));
        } catch {
          // The periodic snapshot remains the fallback if the immediate request fails.
        }
        settlePairing(null, true);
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
    case "error": {
      const messageText = message.message || "Worker request failed.";
      setState({ status: activeConfig?.token ? "connected" : "error", error: messageText });
      if (!activeConfig?.token) settlePairing(new Error(messageText));
      break;
    }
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

async function clearCachedLiveData() {
  try {
    await replaceLocalPlayers([], { syncedAt: null });
    await replaceLocalServers([], { syncedAt: null });
  } catch {
    // An unavailable local store must not bypass plugin authentication.
  }
}

export function getWorkerState() {
  return { ...state };
}

export function subscribeWorker(listener) {
  listeners.add(listener);
  listener({ ...state });
  return () => { listeners.delete(listener); };
}

export function getWorkerConfig() {
  return { url: DEFAULT_WORKER_URL, serverId: DEFAULT_SERVER_ID };
}

export function getDeviceId() {
  return ensureDeviceId();
}

export async function pairWithWorker(code) {
  const value = String(code || "").trim();
  if (!isValidPairingCode(value)) {
    throw new Error("Enter a pairing code with uppercase and lowercase letters, a number, and a symbol.");
  }

  await clearCachedLiveData();
  settlePairing(new Error("A previous pairing request was replaced."));
  const deviceId = ensureDeviceId();
  if (socket) {
    try { socket.close(1000, "new pairing requested"); } catch {}
    socket = null;
  }

  activeConfig = { token: "", pairingCode: value, deviceId };
  setState({ status: "connecting", error: null, serverId: DEFAULT_SERVER_ID, lastSnapshotAt: null });

  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => {
      const error = new Error("The pairing request expired before plugin approval.");
      setState({ status: "error", error: error.message });
      settlePairing(error);
      try { socket?.close(1000, "pairing timeout"); } catch {}
    }, 125_000);

    pairingWaiter = {
      resolve: (result) => { clearTimeout(timeout); resolve(result); },
      reject: (error) => { clearTimeout(timeout); reject(error); },
    };

    let current;
    try {
      current = new WebSocket(websocketUrl("", value));
      socket = current;
    } catch (error) {
      settlePairing(error instanceof Error ? error : new Error("Unable to open the Worker connection."));
      return;
    }

    current.onopen = () => {
      try {
        current.send(JSON.stringify({
          type: "pair.request",
          code: value,
          device_id: deviceId,
          app_id: "com.crafterslogin.admin",
          app_name: "CraftersLogin Android",
          server_id: DEFAULT_SERVER_ID,
        }));
      } catch {
        const error = new Error("The pairing request could not be sent to the Worker.");
        setState({ status: "error", error: error.message });
        settlePairing(error);
      }
    };
    current.onmessage = (event) => {
      try {
        void handleMessage(JSON.parse(event.data)).catch((error) => {
          const message = error instanceof Error ? error.message : "The Worker returned invalid data.";
          setState({ status: "error", error: message });
          if (!activeConfig?.token) settlePairing(new Error(message));
        });
      } catch {
        setState({ status: "error", error: "The Worker returned an invalid message." });
        settlePairing(new Error("The Worker returned an invalid message."));
      }
    };
    current.onerror = () => {
      const error = new Error("Unable to connect to the CraftersLogin Worker.");
      setState({ status: "error", error: error.message });
      settlePairing(error);
    };
    current.onclose = () => {
      if (socket !== current) return;
      socket = null;
      const error = new Error("Worker connection closed before plugin approval.");
      settlePairing(error);
      rejectPending(new Error("Worker connection closed."));
      setState({ status: "disconnected", error: state.status === "connected" ? null : error.message });
    };
  });
}

export function disconnectWorker() {
  settlePairing(new Error("Pairing cancelled."));
  if (socket) {
    try { socket.close(1000, "user disconnected"); } catch {}
    socket = null;
  }
  activeConfig = null;
  rejectPending(new Error("Worker connection closed."));
  setState({ status: "disconnected", error: null, serverId: DEFAULT_SERVER_ID });
}

export function isWorkerConnected() {
  return Boolean(activeConfig?.token && socket && socket.readyState === WebSocket.OPEN && state.status === "connected");
}

export function sendForceCloseSession({ uuid, username, ipAddress }) {
  if (!isWorkerConnected()) return Promise.reject(new Error("Authenticate with the plugin before sending commands."));
  const requestId = globalThis.crypto?.randomUUID?.() || `${Date.now()}-${Math.random()}`;
  const payload = { type: "command.force_close_session", request_id: requestId, uuid, username, ip_address: ipAddress };
  socket.send(JSON.stringify(payload));
  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => {
      pendingCommands.delete(requestId);
      reject(new Error("The server did not respond before the command timed out."));
    }, REQUEST_TIMEOUT_MS);
    pendingCommands.set(requestId, { resolve, reject, timeout });
  });
}
