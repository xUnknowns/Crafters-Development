import { motion } from "framer-motion";
import { ChevronRight } from "lucide-react";
import type { PlayerData } from "../types/player";
import { hapticTap } from "../services/haptics";
import AccountBadge from "./AccountBadge";
import PlayerAvatar from "./PlayerAvatar";

export default function PlayerCard({
  player,
  onSelect,
}: {
  player: PlayerData;
  onSelect: (player: PlayerData) => void;
}) {
  return (
    <motion.li
      layout
      initial={{ opacity: 0, y: 10 }}
      animate={{ opacity: 1, y: 0 }}
      exit={{ opacity: 0, scale: 0.96 }}
      transition={{ duration: 0.22, ease: [0.22, 1, 0.36, 1] }}
    >
      <motion.button
        type="button"
        whileTap={{ scale: 0.98 }}
        onClick={() => {
          hapticTap();
          onSelect(player);
        }}
        aria-label={`Open inspector for ${player.username}, ${
          player.authenticated ? "authenticated" : "pending authentication"
        }`}
        className="flex w-full items-center gap-3.5 rounded-2xl border border-border/70 bg-surface/85 p-3 pr-3.5 text-left transition-colors hover:border-border"
      >
        <span className="relative shrink-0">
          <span className="block h-[52px] w-[52px] overflow-hidden rounded-2xl bg-surface-2 ring-1 ring-border/80">
            <PlayerAvatar player={player} className="h-full w-full" />
          </span>
          <span
            aria-hidden="true"
            className={`absolute -bottom-0.5 -right-0.5 flex h-4 w-4 items-center justify-center rounded-full border-2 border-surface ${
              player.authenticated ? "bg-success/25" : "bg-warning/25"
            }`}
          >
            <span
              className={`h-2 w-2 rounded-full ${
                player.authenticated ? "bg-success animate-led-pulse" : "bg-warning animate-led-pulse-slow"
              }`}
            />
          </span>
        </span>

        <span className="min-w-0 flex-1">
          <span className="block truncate font-display text-[15px] font-semibold leading-tight text-foreground">
            {player.username}
          </span>
          <span className="mt-1.5 flex flex-wrap items-center gap-1.5">
            <AccountBadge accountType={player.accountType} size="sm" />
            <span
              className={`inline-flex items-center gap-1 text-[11px] font-medium ${
                player.authenticated ? "text-success" : "text-warning"
              }`}
            >
              {player.authenticated ? "Authenticated" : "Pending"}
            </span>
          </span>
        </span>

        <ChevronRight className="h-4 w-4 shrink-0 text-muted-foreground/70" aria-hidden="true" />
      </motion.button>
    </motion.li>
  );
}
