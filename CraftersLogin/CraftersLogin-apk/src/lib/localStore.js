import { Capacitor } from "@capacitor/core";
import { Directory, Encoding, Filesystem } from "@capacitor/filesystem";

const STORE_FILE = "crafterslogin-local.json";
const WEB_KEY = "crafterslogin_local_store_v1";
const STORE_VERSION = 1;

const emptyStore = () => ({
  version: STORE_VERSION,
  players: [],
  servers: [],
  databaseConfigs: [],
  lastSyncAt: null,
});

let memoryStore = null;
const isNative = () => Boolean(Capacitor?.isNativePlatform?.());

function normalizeStore(value) {
  const base = emptyStore();
  if (!value || typeof value !== "object") return base;
  return {
    ...base,
    ...value,
    version: STORE_VERSION,
    players: Array.isArray(value.players) ? value.players : [],
    servers: Array.isArray(value.servers) ? value.servers : [],
    databaseConfigs: Array.isArray(value.databaseConfigs) ? value.databaseConfigs : [],
    lastSyncAt: value.lastSyncAt || null,
  };
}

async function readStoreFromDevice() {
  try {
    const result = await Filesystem.readFile({
      path: STORE_FILE,
      directory: Directory.Data,
      encoding: Encoding.UTF8,
    });
    const raw = typeof result.data === "string" ? result.data : "";
    return normalizeStore(raw ? JSON.parse(raw) : null);
  } catch {
    return null;
  }
}

async function writeStoreToDevice(store) {
  await Filesystem.writeFile({
    path: STORE_FILE,
    directory: Directory.Data,
    data: JSON.stringify(store),
    encoding: Encoding.UTF8,
    recursive: true,
  });
}

async function readStoreFromWeb() {
  try {
    const raw = window.localStorage.getItem(WEB_KEY);
    return normalizeStore(raw ? JSON.parse(raw) : null);
  } catch {
    return emptyStore();
  }
}

async function writeStoreToWeb(store) {
  try {
    window.localStorage.setItem(WEB_KEY, JSON.stringify(store));
  } catch {
    // La copia en memoria permite que la UI siga funcionando si el WebView no tiene cuota.
  }
}

export async function getLocalStore({ fresh = false } = {}) {
  if (!fresh && memoryStore) return memoryStore;

  let store = null;
  if (isNative()) store = await readStoreFromDevice();
  if (!store && typeof window !== "undefined") store = await readStoreFromWeb();
  memoryStore = normalizeStore(store);
  return memoryStore;
}

export async function saveLocalStore(nextStore) {
  const store = normalizeStore(nextStore);
  memoryStore = store;
  if (isNative()) {
    try {
      await writeStoreToDevice(store);
      return store;
    } catch {
      // El fallback web evita perder la copia local durante una actualización del plugin.
    }
  }
  if (typeof window !== "undefined") await writeStoreToWeb(store);
  return store;
}

export async function updateLocalStore(updater) {
  const current = await getLocalStore();
  const next = typeof updater === "function" ? await updater(current) : updater;
  return saveLocalStore(next);
}

export async function getLocalPlayers() {
  const store = await getLocalStore();
  return [...store.players];
}

export async function getLocalPlayer(id) {
  const players = await getLocalPlayers();
  return players.find((player) => String(player.id) === String(id)) || null;
}

export async function replaceLocalPlayers(players, { syncedAt = new Date().toISOString() } = {}) {
  return updateLocalStore((store) => ({
    ...store,
    players: Array.isArray(players) ? players : [],
    lastSyncAt: syncedAt,
  }));
}

export async function upsertLocalPlayer(player) {
  if (!player) return getLocalStore();
  return updateLocalStore((store) => {
    const index = store.players.findIndex((item) => String(item.id) === String(player.id));
    const players = [...store.players];
    if (index >= 0) players[index] = { ...players[index], ...player };
    else players.push(player);
    return { ...store, players };
  });
}

export async function getLocalServers() {
  const store = await getLocalStore();
  return [...store.servers];
}

export async function replaceLocalServers(servers, { syncedAt = new Date().toISOString() } = {}) {
  return updateLocalStore((store) => ({
    ...store,
    servers: Array.isArray(servers) ? servers : [],
    lastSyncAt: syncedAt,
  }));
}

export async function getLocalDatabaseConfigs() {
  const store = await getLocalStore();
  return [...store.databaseConfigs];
}

export async function setLocalDatabaseConfigs(databaseConfigs) {
  return updateLocalStore((store) => ({
    ...store,
    databaseConfigs: Array.isArray(databaseConfigs) ? databaseConfigs : [],
  }));
}

export async function getLocalStoreInfo() {
  const store = await getLocalStore();
  return {
    playerCount: store.players.length,
    serverCount: store.servers.length,
    databaseConfigCount: store.databaseConfigs.length,
    lastSyncAt: store.lastSyncAt,
    storage: isNative() ? "device" : "browser",
  };
}

export async function clearLocalStore() {
  memoryStore = emptyStore();
  if (isNative()) {
    try {
      await Filesystem.deleteFile({ path: STORE_FILE, directory: Directory.Data });
    } catch {
      // El archivo puede no existir.
    }
  }
  if (typeof window !== "undefined") {
    try { window.localStorage.removeItem(WEB_KEY); } catch {}
  }
  return memoryStore;
}
