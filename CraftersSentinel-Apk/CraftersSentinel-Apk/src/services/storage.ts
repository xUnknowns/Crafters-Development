import { Preferences } from "@capacitor/preferences";
import type { ServerProfile } from "../types/player";

const PROFILES_KEY = "crafters-sentinel.profiles";
const MAX_PROFILES = 12;

function sanitizeProfiles(value: unknown): ServerProfile[] {
  if (!Array.isArray(value)) return [];
  const profiles: ServerProfile[] = [];
  for (const entry of value) {
    if (typeof entry !== "object" || entry === null) continue;
    const record = entry as Record<string, unknown>;
    const serverId = typeof record.serverId === "string" ? record.serverId.trim() : "";
    if (!serverId) continue;
    profiles.push({
      serverId,
      token: typeof record.token === "string" ? record.token : "",
      serverName:
        typeof record.serverName === "string" && record.serverName.trim()
          ? record.serverName.trim()
          : serverId,
      lastConnectedAt: typeof record.lastConnectedAt === "number" ? record.lastConnectedAt : null,
    });
  }
  return profiles.slice(0, MAX_PROFILES);
}

async function readRaw(): Promise<string | null> {
  try {
    const { value } = await Preferences.get({ key: PROFILES_KEY });
    if (value !== null) return value;
  } catch {
    // Preferences unavailable: fall back to localStorage.
  }
  try {
    return window.localStorage.getItem(PROFILES_KEY);
  } catch {
    return null;
  }
}

async function writeRaw(value: string): Promise<void> {
  try {
    await Preferences.set({ key: PROFILES_KEY, value });
    return;
  } catch {
    // Preferences unavailable: fall back to localStorage.
  }
  try {
    window.localStorage.setItem(PROFILES_KEY, value);
  } catch {
    // Storage fully unavailable: the profile list only lives for this session.
  }
}

export async function loadProfiles(): Promise<ServerProfile[]> {
  const raw = await readRaw();
  if (!raw) return [];
  try {
    return sanitizeProfiles(JSON.parse(raw));
  } catch {
    return [];
  }
}

export async function saveProfile(profile: ServerProfile): Promise<ServerProfile[]> {
  const current = await loadProfiles();
  const needle = profile.serverId.toLowerCase();
  const next = [profile, ...current.filter((entry) => entry.serverId.toLowerCase() !== needle)].slice(
    0,
    MAX_PROFILES
  );
  await writeRaw(JSON.stringify(next));
  return next;
}

export async function deleteProfile(serverId: string): Promise<ServerProfile[]> {
  const current = await loadProfiles();
  const needle = serverId.toLowerCase();
  const next = current.filter((entry) => entry.serverId.toLowerCase() !== needle);
  await writeRaw(JSON.stringify(next));
  return next;
}
