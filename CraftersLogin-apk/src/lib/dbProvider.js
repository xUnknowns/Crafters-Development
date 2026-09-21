/**
 * dbProvider.js
 * Handles read/write operations for the active database (Local, Firebase, or Supabase).
 * The active config is read from localStore on every call so changes take effect immediately.
 */

import { getLocalDatabaseConfigs } from "@/lib/localStore";

// ---------------------------------------------------------------------------
// Helpers
// ---------------------------------------------------------------------------

/** Returns the currently active database config object. */
async function getActiveConfig() {
  const configs = await getLocalDatabaseConfigs();
  if (!Array.isArray(configs)) return { type: "local" };
  return configs.find((c) => c.is_active) || { type: "local" };
}

// ---------------------------------------------------------------------------
// Firebase
// ---------------------------------------------------------------------------

let _firebaseApp = null;
let _firebaseDb = null;

async function getFirebaseDb(config) {
  if (_firebaseDb) return _firebaseDb;

  const { initializeApp, getApps, getApp } = await import("firebase/app");
  const { getFirestore } = await import("firebase/firestore");

  const firebaseConfig = {
    apiKey: config.config?.apiKey,
    projectId: config.config?.projectId,
    appId: config.config?.projectId, // minimal config
  };

  _firebaseApp = getApps().length === 0
    ? initializeApp(firebaseConfig)
    : getApp();

  _firebaseDb = getFirestore(_firebaseApp);
  return _firebaseDb;
}

// ---------------------------------------------------------------------------
// Supabase
// ---------------------------------------------------------------------------

let _supabaseClient = null;

async function getSupabaseClient(config) {
  if (_supabaseClient) return _supabaseClient;

  const { createClient } = await import("@supabase/supabase-js");
  _supabaseClient = createClient(
    config.config?.url,
    config.config?.key
  );
  return _supabaseClient;
}

// ---------------------------------------------------------------------------
// Public API
// ---------------------------------------------------------------------------

/**
 * Save a record to the active database.
 * @param {string} collection  e.g. "players" | "servers"
 * @param {string} id          document / row identifier
 * @param {object} data        payload to store
 */
export async function dbSet(collection, id, data) {
  const config = await getActiveConfig();

  if (config.type === "firebase") {
    const { doc, setDoc } = await import("firebase/firestore");
    const db = await getFirebaseDb(config);
    await setDoc(doc(db, collection, id), data);
    return;
  }

  if (config.type === "supabase") {
    const client = await getSupabaseClient(config);
    const { error } = await client.from(collection).upsert({ id, ...data });
    if (error) throw error;
    return;
  }

  // Default: localStorage (existing localStore handles this)
}

/**
 * Retrieve all records from a collection in the active database.
 * @param {string} collection
 * @returns {Promise<object[]>}
 */
export async function dbGetAll(collection) {
  const config = await getActiveConfig();

  if (config.type === "firebase") {
    const { collection: col, getDocs } = await import("firebase/firestore");
    const db = await getFirebaseDb(config);
    const snap = await getDocs(col(db, collection));
    return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
  }

  if (config.type === "supabase") {
    const client = await getSupabaseClient(config);
    const { data, error } = await client.from(collection).select("*");
    if (error) throw error;
    return data || [];
  }

  // Default: return empty array (local store manages its own reads)
  return [];
}

/**
 * Delete a record from the active database.
 * @param {string} collection
 * @param {string} id
 */
export async function dbDelete(collection, id) {
  const config = await getActiveConfig();

  if (config.type === "firebase") {
    const { doc, deleteDoc } = await import("firebase/firestore");
    const db = await getFirebaseDb(config);
    await deleteDoc(doc(db, collection, id));
    return;
  }

  if (config.type === "supabase") {
    const client = await getSupabaseClient(config);
    const { error } = await client.from(collection).delete().eq("id", id);
    if (error) throw error;
    return;
  }
}

/**
 * Migrate all data from localStorage to the active external database.
 * Called internally by MigrationWizard after configuration is saved.
 * @param {object[]} players
 * @param {object[]} servers
 */
export async function migrateToActiveDb(players = [], servers = []) {
  for (const player of players) {
    await dbSet("players", player.uuid || player.id, player);
  }
  for (const server of servers) {
    await dbSet("servers", server.id, server);
  }
}
