import { useCallback, useEffect, useRef, useState } from "react";
import type { ModerationAction, PlayerData, ServerProfile } from "../types/player";
import type {
  ConnectionStatus,
  RelayCallbacks,
  RelayConnection,
  RemoveTarget,
} from "../services/relay";
import type { RelayNotice } from "../services/protocol";
import { RelayClient } from "../services/websocket";
import { DemoRelay, isDemoServerId } from "../services/demoRelay";

interface UseRelaySessionOptions {
  onNotice: (notice: RelayNotice) => void;
}

function withoutPlayers(players: Record<string, PlayerData>, target: RemoveTarget): Record<string, PlayerData> {
  const needleName = target.username?.toLowerCase() ?? null;
  const remaining: Record<string, PlayerData> = {};
  let changed = false;
  for (const [key, player] of Object.entries(players)) {
    const matchesUuid = target.uuid !== null && player.uuid === target.uuid;
    const matchesName = needleName !== null && player.username.toLowerCase() === needleName;
    if (matchesUuid || matchesName) changed = true;
    else remaining[key] = player;
  }
  return changed ? remaining : players;
}

export function useRelaySession({ onNotice }: UseRelaySessionOptions) {
  const [profile, setProfile] = useState<ServerProfile | null>(null);
  const [status, setStatus] = useState<ConnectionStatus>("disconnected");
  const [error, setError] = useState<string | null>(null);
  const [players, setPlayers] = useState<Record<string, PlayerData>>({});
  const clientRef = useRef<RelayConnection | null>(null);
  const noticeRef = useRef(onNotice);

  useEffect(() => {
    noticeRef.current = onNotice;
  }, [onNotice]);

  useEffect(
    () => () => {
      clientRef.current?.close();
      clientRef.current = null;
    },
    []
  );

  const connect = useCallback((next: ServerProfile) => {
    clientRef.current?.close();
    clientRef.current = null;
    setError(null);
    setPlayers({});
    setStatus("connecting");
    setProfile(next);

    const callbacks: RelayCallbacks = {
      onStatus: (nextStatus) => {
        if (nextStatus === "connected") setError(null);
        setStatus(nextStatus);
      },
      onSnapshot: (roster) => {
        setPlayers((current) => {
          const nextRoster: Record<string, PlayerData> = {};
          for (const player of roster) {
            const existing = current[player.uuid];
            nextRoster[player.uuid] = existing
              ? { ...player, sessionStartedAt: existing.sessionStartedAt }
              : player;
          }
          return nextRoster;
        });
      },
      onUpsert: (player) => {
        setPlayers((current) => {
          const existing = current[player.uuid];
          return {
            ...current,
            [player.uuid]: existing
              ? { ...player, sessionStartedAt: existing.sessionStartedAt }
              : player,
          };
        });
      },
      onRemove: (target) => setPlayers((current) => withoutPlayers(current, target)),
      onNotice: (notice) => {
        if (notice.level === "error") setError(notice.message);
        noticeRef.current(notice);
      },
    };

    const client: RelayConnection = isDemoServerId(next.serverId)
      ? new DemoRelay(callbacks)
      : new RelayClient(next.serverId, next.token, callbacks);
    clientRef.current = client;
    client.connect();
  }, []);

  const disconnect = useCallback(() => {
    const client = clientRef.current;
    clientRef.current = null;
    client?.close();
    setProfile(null);
    setStatus("disconnected");
    setError(null);
    setPlayers({});
  }, []);

  const sendCommand = useCallback(
    (action: ModerationAction, player: Pick<PlayerData, "uuid" | "username">) =>
      clientRef.current?.sendCommand(action, player) ?? false,
    []
  );

  return { profile, status, error, players, connect, disconnect, sendCommand };
}
