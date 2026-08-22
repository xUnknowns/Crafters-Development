import {
  getLocalPlayer,
  getLocalPlayers,
  getLocalServers,
  replaceLocalPlayers,
  replaceLocalServers,
  upsertLocalPlayer,
} from "@/lib/localStore";
import { cloneDemoPlayers, cloneDemoServers } from "@/lib/demoData";
import { isWorkerConnected, sendForceCloseSession } from "@/lib/workerService";

const DEMO_SYNC_DELAY = 280;

function asArray(value) {
  if (Array.isArray(value)) return value;
  if (Array.isArray(value?.items)) return value.items;
  if (Array.isArray(value?.data)) return value.data;
  if (Array.isArray(value?.players)) return value.players;
  if (Array.isArray(value?.servers)) return value.servers;
  return [];
}

function waitForDemoResponse() {
  return new Promise((resolve) => setTimeout(resolve, DEMO_SYNC_DELAY));
}

function normalizeUuid(uuid) {
  return String(uuid || "").trim();
}

export function avatarRemoteUrl(uuid, size = 64) {
  const value = normalizeUuid(uuid);
  return value ? `https://crafatar.com/avatars/${encodeURIComponent(value)}?size=${size}&overlay` : "";
}

export function avatarUrl(uuid) {
  return avatarRemoteUrl(uuid, 64);
}

export function headSkinUrl(uuid) {
  const value = normalizeUuid(uuid);
  return value ? `https://crafatar.com/avatars/${encodeURIComponent(value)}?size=128&overlay` : "";
}

export function fullBody3dUrl(uuid) {
  const value = normalizeUuid(uuid);
  return value ? `https://crafatar.com/renders/body/${encodeURIComponent(value)}?size=256&overlay` : "";
}

export function timeAgo(dateStr) {
  if (!dateStr) return "Never";
  const d = new Date(dateStr);
  if (Number.isNaN(d.getTime())) return "Never";
  const diff = Math.max(0, Date.now() - d.getTime());
  const mins = Math.floor(diff / 60000);
  if (mins < 1) return "Just now";
  if (mins < 60) return `${mins} min ago`;
  const hours = Math.floor(mins / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  return `${days}d ago`;
}

export function buildConnectionFlow(value) {
  const players = asArray(value);
  const now = new Date();
  const buckets = Array.from({ length: 24 }, (_, i) => {
    const time = new Date(now.getTime() - (23 - i) * 3600 * 1000);
    return { hora: `${time.getHours().toString().padStart(2, "0")}h`, conexiones: 0 };
  });

  for (const player of players) {
    if (!player?.last_seen) continue;
    const seenAt = new Date(player.last_seen);
    const diffHours = Math.floor((now.getTime() - seenAt.getTime()) / 3600000);
    if (diffHours >= 0 && diffHours < 24) buckets[23 - diffHours].conexiones += 1;
  }
  return buckets;
}

async function ensureDemoPlayers() {
  const stored = asArray(await getLocalPlayers());
  if (stored.length > 0) return stored;
  const demo = cloneDemoPlayers();
  await replaceLocalPlayers(demo, { syncedAt: new Date().toISOString() });
  return demo;
}

async function ensureDemoServers() {
  const stored = asArray(await getLocalServers());
  if (stored.length > 0) return stored;
  const demo = cloneDemoServers();
  await replaceLocalServers(demo, { syncedAt: new Date().toISOString() });
  return demo;
}

async function getRenderablePlayers() {
  if (isWorkerConnected()) return asArray(await getLocalPlayers());
  return ensureDemoPlayers();
}

async function getRenderableServers() {
  if (isWorkerConnected()) return asArray(await getLocalServers());
  return ensureDemoServers();
}

export async function syncPlayers() {
  if (isWorkerConnected()) return getRenderablePlayers();
  await waitForDemoResponse();
  const demo = cloneDemoPlayers();
  await replaceLocalPlayers(demo, { syncedAt: new Date().toISOString() });
  return demo;
}

/** @param {{onUpdate?: (players: any[]) => void}} [options] */
export async function loadPlayers({ onUpdate } = {}) {
  const players = await getRenderablePlayers();
  onUpdate?.(players);
  return players;
}

/**
 * @param {string|number} id
 * @param {{onUpdate?: (player: any|null) => void}} [options]
 */
export async function loadPlayer(id, { onUpdate } = {}) {
  const players = await getRenderablePlayers();
  const localPlayer = players.find((player) => String(player.id) === String(id)) || await getLocalPlayer(id);
  if (localPlayer) onUpdate?.(localPlayer);
  return localPlayer || null;
}

export async function closeSession(id) {
  const players = await getRenderablePlayers();
  const player = players.find((item) => String(item.id) === String(id));
  if (!player) return null;

  if (isWorkerConnected()) {
    await sendForceCloseSession({
      uuid: player.uuid,
      username: player.name,
      ipAddress: player.ip_address,
    });
    const updated = {
      ...player,
      is_online: false,
      is_authenticated: false,
      last_seen: new Date().toISOString(),
    };
    await upsertLocalPlayer(updated);
    return updated;
  }

  const updated = { ...player, is_online: false, is_authenticated: false, last_seen: new Date().toISOString() };
  await upsertLocalPlayer(updated);
  return updated;
}

// Backward-compatible name for any existing screen or integration.
export const closeDemoSession = closeSession;

export async function syncServers() {
  if (isWorkerConnected()) return getRenderableServers();
  await waitForDemoResponse();
  const demo = cloneDemoServers();
  await replaceLocalServers(demo, { syncedAt: new Date().toISOString() });
  return demo;
}

/** @param {{onUpdate?: (servers: any[]) => void}} [options] */
export async function loadServers({ onUpdate } = {}) {
  const servers = await getRenderableServers();
  onUpdate?.(servers);
  return servers;
}

export async function refreshDemoData() {
  const [players, servers] = await Promise.all([syncPlayers(), syncServers()]);
  return { players, servers };
}
