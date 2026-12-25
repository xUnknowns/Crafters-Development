import type { ModerationAction, PlayerData } from "../types/player";
import type { RelayNotice } from "./protocol";

export type ConnectionStatus = "connecting" | "connected" | "reconnecting" | "disconnected";

export interface RemoveTarget {
  uuid: string | null;
  username: string | null;
}

export interface RelayCallbacks {
  onStatus: (status: ConnectionStatus) => void;
  onSnapshot: (players: PlayerData[]) => void;
  onUpsert: (player: PlayerData) => void;
  onRemove: (target: RemoveTarget) => void;
  onNotice: (notice: RelayNotice) => void;
}

export interface RelayConnection {
  connect: () => void;
  close: () => void;
  /** Returns false when the socket is not open, so the caller can surface the failure. */
  sendCommand: (action: ModerationAction, player: Pick<PlayerData, "uuid" | "username">) => boolean;
}
