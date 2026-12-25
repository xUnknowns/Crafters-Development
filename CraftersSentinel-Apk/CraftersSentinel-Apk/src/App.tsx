import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { AnimatePresence } from "framer-motion";
import ConnectionScreen from "./components/ConnectionScreen";
import PlayerDetailModal from "./components/PlayerDetailModal";
import PlayerListScreen from "./components/PlayerListScreen";
import Toast, { type ToastMessage } from "./components/Toast";
import { useRelaySession } from "./hooks/useRelaySession";
import { useServerProfiles } from "./hooks/useServerProfiles";
import { hapticSuccess } from "./services/haptics";
import type { RelayNotice } from "./services/protocol";
import type { ModerationAction, PlayerData, ServerProfile } from "./types/player";

const TOAST_DURATION_MS = 3200;

const COMMAND_LABELS: Record<ModerationAction, string> = {
  force_login: "Force Login",
  reset_password: "Reset Password",
  kick: "Kick Player",
};

export default function App() {
  const { profiles, ready, rememberProfile, forgetProfile } = useServerProfiles();
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const [selectedUuid, setSelectedUuid] = useState<string | null>(null);
  const toastTimer = useRef<number | null>(null);

  useEffect(
    () => () => {
      if (toastTimer.current) window.clearTimeout(toastTimer.current);
    },
    []
  );

  const pushToast = useCallback((message: string, tone: ToastMessage["tone"] = "info") => {
    if (toastTimer.current) window.clearTimeout(toastTimer.current);
    setToast({ id: Date.now(), message, tone });
    toastTimer.current = window.setTimeout(() => setToast(null), TOAST_DURATION_MS);
  }, []);

  const handleNotice = useCallback(
    (notice: RelayNotice) => {
      pushToast(notice.message, notice.level);
    },
    [pushToast]
  );

  const { profile, status, error, players, connect, disconnect, sendCommand } = useRelaySession({
    onNotice: handleNotice,
  });

  const playerList = useMemo(() => Object.values(players), [players]);
  const selectedPlayer = selectedUuid ? (players[selectedUuid] ?? null) : null;
  const sessionActive = profile !== null && status !== "disconnected";

  useEffect(() => {
    if (!sessionActive) setSelectedUuid(null);
  }, [sessionActive]);

  const handleConnect = useCallback(
    (input: { serverId: string; token: string }) => {
      const serverId = input.serverId.trim();
      const next: ServerProfile = {
        serverId,
        token: input.token.trim(),
        serverName: serverId,
        lastConnectedAt: Date.now(),
      };
      connect(next);
      void rememberProfile(next);
    },
    [connect, rememberProfile]
  );

  const handleConnectSaved = useCallback(
    (saved: ServerProfile) => {
      const next = { ...saved, lastConnectedAt: Date.now() };
      connect(next);
      void rememberProfile(next);
    },
    [connect, rememberProfile]
  );

  const handleDisconnect = useCallback(() => {
    setSelectedUuid(null);
    disconnect();
  }, [disconnect]);

  const handleCommand = useCallback(
    (action: ModerationAction, player: PlayerData) => {
      const sent = sendCommand(action, player);
      if (!sent) {
        pushToast("Not connected to the relay. The action was not sent.", "error");
        return;
      }
      hapticSuccess();
      pushToast(`${COMMAND_LABELS[action]} sent to ${player.username}.`, "success");
    },
    [pushToast, sendCommand]
  );

  return (
    <div className="relative mx-auto flex min-h-dvh w-full max-w-[480px] flex-col overflow-hidden bg-background text-foreground sm:border-x sm:border-border/60">
      <AnimatePresence mode="wait" initial={false}>
        {sessionActive && profile ? (
          <PlayerListScreen
            key="players"
            profile={profile}
            status={status}
            players={playerList}
            onDisconnect={handleDisconnect}
            onSelectPlayer={(player) => setSelectedUuid(player.uuid)}
          />
        ) : (
          <ConnectionScreen
            key="connection"
            profiles={profiles}
            ready={ready}
            error={error}
            initialServerId={profile?.serverId}
            initialToken={profile?.token}
            onConnect={handleConnect}
            onConnectSaved={handleConnectSaved}
            onRemoveProfile={(serverId) => void forgetProfile(serverId)}
          />
        )}
      </AnimatePresence>

      <AnimatePresence>
        {selectedPlayer && (
          <PlayerDetailModal
            key={selectedPlayer.uuid}
            player={selectedPlayer}
            onClose={() => setSelectedUuid(null)}
            onCommand={handleCommand}
            onNotify={(message) => pushToast(message, "info")}
          />
        )}
      </AnimatePresence>

      <AnimatePresence>
        {toast && <Toast key={toast.id} toast={toast} />}
      </AnimatePresence>
    </div>
  );
}
