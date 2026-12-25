import { useMemo, useState } from "react";
import { AnimatePresence, motion, type Transition } from "framer-motion";
import { LogOut, Search, SearchX, ShieldCheck, Users, X } from "lucide-react";
import type { PlayerData, PlayerFilter, ServerProfile } from "../types/player";
import type { ConnectionStatus } from "../services/relay";
import { hapticTap } from "../services/haptics";
import PlayerCard from "./PlayerCard";
import StatusPill from "./StatusPill";

interface PlayerListScreenProps {
  profile: ServerProfile;
  status: ConnectionStatus;
  players: PlayerData[];
  onDisconnect: () => void;
  onSelectPlayer: (player: PlayerData) => void;
}

const SCREEN_TRANSITION: Transition = { duration: 0.28, ease: [0.22, 1, 0.36, 1] };

const FILTERS: { id: PlayerFilter; label: string }[] = [
  { id: "all", label: "All" },
  { id: "premium", label: "Premium" },
  { id: "cracked", label: "Cracked" },
  { id: "unauthenticated", label: "Unauthenticated" },
];

function matchesFilter(player: PlayerData, filter: PlayerFilter): boolean {
  switch (filter) {
    case "all":
      return true;
    case "premium":
      return player.accountType === "premium";
    case "cracked":
      return player.accountType !== "premium";
    case "unauthenticated":
      return !player.authenticated;
  }
}

export default function PlayerListScreen({
  profile,
  status,
  players,
  onDisconnect,
  onSelectPlayer,
}: PlayerListScreenProps) {
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState<PlayerFilter>("all");

  const counts = useMemo(() => {
    const result: Record<PlayerFilter, number> = {
      all: players.length,
      premium: 0,
      cracked: 0,
      unauthenticated: 0,
    };
    for (const player of players) {
      if (player.accountType === "premium") result.premium += 1;
      else result.cracked += 1;
      if (!player.authenticated) result.unauthenticated += 1;
    }
    return result;
  }, [players]);

  const visiblePlayers = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return players
      .filter((player) => {
        if (!matchesFilter(player, filter)) return false;
        if (!needle) return true;
        return (
          player.username.toLowerCase().includes(needle) ||
          player.uuid.toLowerCase().includes(needle) ||
          player.uuid.replace(/-/g, "").toLowerCase().includes(needle)
        );
      })
      .sort((a, b) => {
        if (a.authenticated !== b.authenticated) return a.authenticated ? 1 : -1;
        return a.username.localeCompare(b.username, undefined, { sensitivity: "base" });
      });
  }, [filter, players, query]);

  const hasActiveControls = query.trim().length > 0 || filter !== "all";
  const serverLabel = profile.serverName || profile.serverId;

  return (
    <motion.div
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0, y: -12 }}
      transition={SCREEN_TRANSITION}
      className="flex min-h-dvh flex-1 flex-col"
    >
      <header className="glass sticky top-0 z-20 border-b border-border/60">
        <div className="pt-safe" />
        <div className="space-y-3.5 px-5 pb-4 pt-3">
          <div className="flex items-center justify-between gap-3">
            <div className="flex min-w-0 items-center gap-3">
              <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl border border-primary/25 bg-primary/10">
                <ShieldCheck className="h-5 w-5 text-primary" strokeWidth={1.9} aria-hidden="true" />
              </span>
              <div className="min-w-0">
                <p className="text-[11px] font-semibold uppercase tracking-[0.16em] text-muted-foreground">
                  Live Players
                </p>
                <h1 className="truncate font-display text-lg font-semibold leading-tight text-foreground">
                  {serverLabel}
                </h1>
              </div>
            </div>
            <button
              type="button"
              onClick={() => {
                hapticTap();
                onDisconnect();
              }}
              aria-label="Disconnect from server"
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl border border-border/70 bg-surface text-muted-foreground transition hover:text-foreground active:scale-95"
            >
              <LogOut className="h-[18px] w-[18px]" aria-hidden="true" />
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <StatusPill status={status} />
            <span className="inline-flex items-center gap-1.5 rounded-full border border-border/70 bg-surface/80 px-3 py-1 text-xs text-muted-foreground">
              <Users className="h-3.5 w-3.5" aria-hidden="true" />
              <span className="font-semibold tabular-nums text-foreground">{players.length}</span>
              {players.length === 1 ? "player online" : "players online"}
            </span>
          </div>

          <div className="relative">
            <label htmlFor="player-search" className="sr-only">
              Search players by name or UUID
            </label>
            <Search
              className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground"
              aria-hidden="true"
            />
            <input
              id="player-search"
              type="search"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              placeholder="Search name or UUID"
              autoComplete="off"
              autoCapitalize="none"
              spellCheck={false}
              className="h-11 w-full rounded-2xl border border-border/70 bg-surface-2/70 pl-10 pr-11 text-sm text-foreground placeholder:text-muted-foreground/55 outline-none transition focus:border-primary/60 focus:ring-2 focus:ring-primary/20"
            />
            {query && (
              <button
                type="button"
                onClick={() => setQuery("")}
                aria-label="Clear search"
                className="absolute right-1.5 top-1/2 flex h-8 w-8 -translate-y-1/2 items-center justify-center rounded-xl text-muted-foreground transition hover:text-foreground active:scale-95"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            )}
          </div>

          <div
            role="group"
            aria-label="Filter players"
            className="no-scrollbar -mx-5 flex gap-2 overflow-x-auto px-5"
          >
            {FILTERS.map((entry) => {
              const selected = filter === entry.id;
              return (
                <button
                  key={entry.id}
                  type="button"
                  aria-pressed={selected}
                  onClick={() => {
                    setFilter(entry.id);
                    hapticTap();
                  }}
                  className={`inline-flex h-9 shrink-0 items-center gap-1.5 rounded-full border px-3.5 text-[13px] font-medium transition active:scale-95 ${
                    selected
                      ? "border-primary bg-primary text-primary-foreground"
                      : "border-border/70 bg-surface/80 text-muted-foreground hover:text-foreground"
                  }`}
                >
                  {entry.label}
                  <span
                    className={`tabular-nums ${
                      selected ? "text-primary-foreground/70" : "text-muted-foreground/70"
                    }`}
                  >
                    {counts[entry.id]}
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      </header>

      <div className="flex-1 overflow-y-auto px-5 pt-4">
        {visiblePlayers.length > 0 ? (
          <ul className="space-y-2.5">
            <AnimatePresence initial={false}>
              {visiblePlayers.map((player) => (
                <PlayerCard key={player.uuid} player={player} onSelect={onSelectPlayer} />
              ))}
            </AnimatePresence>
          </ul>
        ) : hasActiveControls && players.length > 0 ? (
          <div className="mt-10 rounded-3xl border border-dashed border-border/80 px-6 py-10 text-center">
            <SearchX className="mx-auto h-6 w-6 text-muted-foreground/70" aria-hidden="true" />
            <h2 className="mt-3 font-display text-base font-semibold text-foreground">
              No matching players
            </h2>
            <p className="mt-1.5 text-sm leading-relaxed text-muted-foreground">
              Try a different name, UUID, or filter.
            </p>
            <button
              type="button"
              onClick={() => {
                setQuery("");
                setFilter("all");
              }}
              className="mt-4 inline-flex h-9 items-center justify-center rounded-full border border-border bg-surface-2 px-4 text-sm font-medium text-foreground transition active:scale-95"
            >
              Clear filters
            </button>
          </div>
        ) : (
          <div className="mt-10 rounded-3xl border border-dashed border-border/80 px-6 py-10 text-center">
            <Users className="mx-auto h-6 w-6 text-muted-foreground/70" aria-hidden="true" />
            <h2 className="mt-3 font-display text-base font-semibold text-foreground">
              {status === "connecting" || status === "reconnecting"
                ? "Waiting for the relay"
                : "No players online"}
            </h2>
            <p className="mt-1.5 text-sm leading-relaxed text-muted-foreground">
              {status === "connecting" || status === "reconnecting"
                ? `Syncing the player list from ${serverLabel}.`
                : `Players appear here the moment they join ${serverLabel}.`}
            </p>
          </div>
        )}
        <div className="h-8" />
        <div className="pb-safe" />
      </div>
    </motion.div>
  );
}
