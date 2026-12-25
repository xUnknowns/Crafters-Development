import { useEffect, useMemo, useState } from "react";
import type { PlayerData } from "../types/player";
import { buildAvatarUrl, skinLookupQueries } from "../services/skin";

export default function PlayerAvatar({
  player,
  size = 100,
  className = "",
}: {
  player: Pick<PlayerData, "uuid" | "username" | "accountType">;
  size?: number;
  className?: string;
}) {
  const queries = useMemo(
    () => skinLookupQueries(player),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [player.uuid, player.username, player.accountType]
  );
  const [queryIndex, setQueryIndex] = useState(0);

  useEffect(() => {
    setQueryIndex(0);
  }, [queries]);

  const query = queries[Math.min(queryIndex, queries.length - 1)];

  return (
    <img
      src={buildAvatarUrl(query, size)}
      alt=""
      aria-hidden="true"
      draggable={false}
      onError={() =>
        setQueryIndex((current) => Math.min(current + 1, queries.length - 1))
      }
      className={`pixelated select-none bg-surface-2 object-cover ${className}`}
    />
  );
}
