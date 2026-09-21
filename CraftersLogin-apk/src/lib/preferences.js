import { Capacitor } from "@capacitor/core";
import { Preferences } from "@capacitor/preferences";

// Mantiene una copia síncrona para que el tema y los gates puedan decidir
// su estado durante el primer render, y la replica en almacenamiento nativo.
const isBrowser = typeof window !== "undefined";
const isNative = () => Boolean(Capacitor?.isNativePlatform?.());

function writeWeb(key, value) {
  if (!isBrowser) return;
  try {
    if (value == null) window.localStorage.removeItem(key);
    else window.localStorage.setItem(key, String(value));
  } catch {
    // El almacenamiento web puede estar deshabilitado; la app sigue funcionando.
  }
}

function readWeb(key, fallback = null) {
  if (!isBrowser) return fallback;
  try {
    const value = window.localStorage.getItem(key);
    return value == null ? fallback : value;
  } catch {
    return fallback;
  }
}

export async function hydratePreferences() {
  if (!isNative()) return;
  try {
    const { keys } = await Preferences.keys();
    await Promise.all(keys.map(async (key) => {
      const { value } = await Preferences.get({ key });
      if (value == null) writeWeb(key, null);
      else writeWeb(key, value);
    }));
  } catch {
    // La copia web existente es un fallback válido.
  }
}

export const pref = {
  get(key, fallback = null) {
    return readWeb(key, fallback);
  },

  set(key, value) {
    writeWeb(key, value);
    if (!isNative()) return;
    const operation = value == null
      ? Preferences.remove({ key })
      : Preferences.set({ key, value: String(value) });
    operation.catch(() => {});
  },

  async setAsync(key, value) {
    writeWeb(key, value);
    if (!isNative()) return;
    if (value == null) await Preferences.remove({ key });
    else await Preferences.set({ key, value: String(value) });
  },

  getJSON(key, fallback = null) {
    const value = this.get(key);
    if (value == null) return fallback;
    try {
      return JSON.parse(value);
    } catch {
      return fallback;
    }
  },

  setJSON(key, value) {
    this.set(key, value == null ? null : JSON.stringify(value));
  },
};
