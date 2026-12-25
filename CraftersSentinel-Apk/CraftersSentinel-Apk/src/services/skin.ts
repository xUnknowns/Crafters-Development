import type { PlayerData } from "../types/player";

export const DEFAULT_SKIN_QUERY = "MHF_Steve";

export function normalizeSkinQuery(query: string): string {
  return query.trim().replace(/-/g, "");
}

export function buildAvatarUrl(query: string, size = 100): string {
  return `https://mc-heads.net/avatar/${encodeURIComponent(normalizeSkinQuery(query))}/${size}`;
}

export function buildSkinUrl(query: string): string {
  return `https://mc-heads.net/skin/${encodeURIComponent(normalizeSkinQuery(query))}`;
}

/**
 * Lookup order for mc-heads. Premium UUIDs are the exact Mojang identity, so
 * they go first. Offline-mode (cracked) UUIDs and Bedrock/Floodgate UUIDs are
 * not in the Mojang database, and mc-heads answers unknown UUIDs with a
 * default head instead of an error, so those accounts are looked up by name.
 */
export function skinLookupQueries(
  player: Pick<PlayerData, "uuid" | "username" | "accountType">
): string[] {
  const ordered =
    player.accountType === "premium"
      ? [player.uuid, player.username]
      : [player.username, player.uuid];

  const queries: string[] = [];
  for (const value of ordered) {
    const normalized = normalizeSkinQuery(value);
    if (normalized && !queries.includes(normalized)) queries.push(normalized);
  }
  queries.push(DEFAULT_SKIN_QUERY);
  return queries;
}
