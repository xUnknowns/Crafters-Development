import { Fragment, useEffect, useRef, useState } from "react";
import { AnimatePresence, motion, useDragControls } from "framer-motion";
import {
  Check,
  ChevronLeft,
  Clock,
  Copy,
  Eye,
  EyeOff,
  Fingerprint,
  KeyRound,
  LogIn,
  Network,
  UserX,
  type LucideIcon,
} from "lucide-react";
import type { ModerationAction, PlayerData } from "../types/player";
import { useNow } from "../hooks/useNow";
import { formatDate, formatPlaytime, formatSessionClock, maskIp } from "../lib/format";
import { copyText } from "../services/clipboard";
import { hapticSuccess, hapticTap } from "../services/haptics";
import AccountBadge from "./AccountBadge";
import ConfirmDialog from "./ConfirmDialog";
import { InfoCard, InfoRow } from "./InfoCard";
import PlayerAvatar from "./PlayerAvatar";
import SkinViewer3D from "./SkinViewer3D";

interface PlayerDetailModalProps {
  player: PlayerData;
  onClose: () => void;
  onCommand: (action: ModerationAction, player: PlayerData) => void;
  onNotify: (message: string) => void;
}

interface ModerationEntry {
  action: ModerationAction;
  label: string;
  tone: "primary" | "neutral" | "danger";
  icon: LucideIcon;
}

const MODERATION_ACTIONS: ModerationEntry[] = [
  { action: "force_login", label: "Force Login", tone: "primary", icon: LogIn },
  { action: "reset_password", label: "Reset Password", tone: "neutral", icon: KeyRound },
  { action: "kick", label: "Kick Player", tone: "danger", icon: UserX },
];

const ACTION_CLASSES: Record<ModerationEntry["tone"], string> = {
  primary: "bg-primary text-primary-foreground hover:brightness-105",
  neutral: "border border-border bg-surface-2 text-foreground",
  danger: "border border-danger/30 bg-danger/10 text-danger",
};

function describeAction(action: ModerationAction, player: PlayerData): string {
  switch (action) {
    case "force_login":
      return `Skip the login prompt and authenticate ${player.username} right now. Only use this once you have verified who is behind the account.`;
    case "reset_password":
      return `Clear the CraftersLogin password for ${player.username}. They will be asked to set a new one the next time they join.`;
    case "kick":
      return `Disconnect ${player.username} from the server immediately. They can reconnect whenever they want.`;
  }
}

export default function PlayerDetailModal({
  player,
  onClose,
  onCommand,
  onNotify,
}: PlayerDetailModalProps) {
  const dragControls = useDragControls();
  const now = useNow(1000);
  const [pendingAction, setPendingAction] = useState<ModerationEntry | null>(null);
  const [ipVisible, setIpVisible] = useState(false);
  const [copied, setCopied] = useState(false);
  const copyTimer = useRef<number | null>(null);

  useEffect(
    () => () => {
      if (copyTimer.current) window.clearTimeout(copyTimer.current);
    },
    []
  );

  useEffect(() => {
    const handleKey = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      if (pendingAction) setPendingAction(null);
      else onClose();
    };
    window.addEventListener("keydown", handleKey);
    return () => window.removeEventListener("keydown", handleKey);
  }, [onClose, pendingAction]);

  const handleCopyUuid = async () => {
    const ok = await copyText(player.uuid);
    if (!ok) {
      onNotify("Could not copy the UUID on this device.");
      return;
    }
    hapticSuccess();
    setCopied(true);
    if (copyTimer.current) window.clearTimeout(copyTimer.current);
    copyTimer.current = window.setTimeout(() => setCopied(false), 1800);
  };

  const confirmPending = () => {
    if (!pendingAction) return;
    onCommand(pendingAction.action, player);
    setPendingAction(null);
  };

  const sessionMs = Math.max(0, now - player.sessionStartedAt);

  return (
    <>
      <div className="fixed inset-0 z-40 flex items-end justify-center">
        <motion.button
          type="button"
          aria-label="Close player inspector"
          onClick={onClose}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.2 }}
          className="absolute inset-0 bg-background/80 backdrop-blur-sm"
        />

        <motion.section
          role="dialog"
          aria-modal="true"
          aria-labelledby="player-inspector-title"
          initial={{ y: "100%" }}
          animate={{ y: 0 }}
          exit={{ y: "100%" }}
          transition={{ type: "spring", damping: 34, stiffness: 340 }}
          drag="y"
          dragListener={false}
          dragControls={dragControls}
          dragConstraints={{ top: 0, bottom: 0 }}
          dragElastic={{ top: 0, bottom: 0.45 }}
          onDragEnd={(_event, info) => {
            if (info.offset.y > 130 || info.velocity.y > 650) onClose();
          }}
          className="relative flex h-[93dvh] w-full max-w-[480px] flex-col overflow-hidden rounded-t-[30px] border-t border-border bg-surface shadow-2xl"
        >
          <div
            onPointerDown={(event) => dragControls.start(event)}
            className="flex shrink-0 cursor-grab touch-none justify-center pb-1 pt-2.5"
          >
            <span className="h-1.5 w-10 rounded-full bg-border" aria-hidden="true" />
          </div>

          <div className="flex shrink-0 items-center justify-between gap-3 px-5 pb-3">
            <button
              type="button"
              onClick={onClose}
              aria-label="Back to live players"
              className="flex h-10 w-10 items-center justify-center rounded-2xl border border-border/70 bg-surface-2 text-foreground transition active:scale-95"
            >
              <ChevronLeft className="h-5 w-5" aria-hidden="true" />
            </button>
            <h2 id="player-inspector-title" className="font-display text-base font-semibold text-foreground">
              Player Inspector
            </h2>
            <span className="h-10 w-10" aria-hidden="true" />
          </div>

          <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-5 pb-6">
            <div className="flex items-center gap-4">
              <span className="block h-16 w-16 shrink-0 overflow-hidden rounded-2xl bg-surface-2 ring-1 ring-border">
                <PlayerAvatar player={player} className="h-full w-full" />
              </span>
              <div className="min-w-0 flex-1">
                <h3 className="truncate font-display text-xl font-semibold leading-tight text-foreground">
                  {player.username}
                </h3>
                <div className="mt-2 flex flex-wrap items-center gap-2">
                  <AccountBadge accountType={player.accountType} />
                  <span
                    className={`inline-flex items-center gap-1.5 text-xs font-medium ${
                      player.authenticated ? "text-success" : "text-warning"
                    }`}
                  >
                    <span
                      aria-hidden="true"
                      className={`h-1.5 w-1.5 rounded-full ${
                        player.authenticated ? "bg-success" : "bg-warning"
                      } animate-led-pulse-slow`}
                    />
                    {player.authenticated ? "Authenticated" : "Pending"}
                  </span>
                </div>
              </div>
            </div>

            <SkinViewer3D player={player} onNotify={onNotify} />

            <div className="mt-4 space-y-3">
              <InfoCard title="Account Identity" icon={Fingerprint}>
                <InfoRow label="Username" value={player.username} />
                <InfoRow label="UUID">
                  <span className="flex items-center justify-end gap-2">
                    <span className="text-right font-mono text-[12px] leading-snug text-foreground">
                      {player.uuid.split("-").map((group, index) => (
                        <Fragment key={`${group}-${index}`}>
                          {index > 0 && "-"}
                          <wbr />
                          {group}
                        </Fragment>
                      ))}
                    </span>
                    <button
                      type="button"
                      onClick={() => void handleCopyUuid()}
                      aria-label={copied ? "UUID copied" : "Copy UUID"}
                      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl border border-border/70 bg-surface-2 text-muted-foreground transition hover:text-foreground active:scale-95"
                    >
                      {copied ? (
                        <Check className="h-4 w-4 text-success" aria-hidden="true" />
                      ) : (
                        <Copy className="h-4 w-4" aria-hidden="true" />
                      )}
                    </button>
                  </span>
                </InfoRow>
                <InfoRow label="Account Type">
                  <AccountBadge accountType={player.accountType} size="sm" />
                </InfoRow>
              </InfoCard>

              <InfoCard title="Playtime & Activity" icon={Clock}>
                <InfoRow label="First Joined" value={formatDate(player.firstPlayedMs)} />
                <InfoRow label="Total Playtime" value={formatPlaytime(player.playtimeMs)} />
                <InfoRow label="Current Session">
                  <span className="font-mono tabular-nums text-foreground">
                    {formatSessionClock(sessionMs)}
                  </span>
                </InfoRow>
              </InfoCard>

              <InfoCard title="Security & Network" icon={Network}>
                <InfoRow label="Auth Status">
                  <span className={player.authenticated ? "text-success" : "text-warning"}>
                    {player.authenticated ? "Authenticated" : "Waiting for Login"}
                  </span>
                </InfoRow>
                <InfoRow label="IP Address">
                  {player.ip ? (
                    <span className="flex items-center justify-end gap-2">
                      <span className="font-mono text-[12px] tabular-nums text-foreground">
                        {ipVisible ? player.ip : maskIp(player.ip)}
                      </span>
                      <button
                        type="button"
                        onClick={() => {
                          setIpVisible((value) => !value);
                          hapticTap();
                        }}
                        aria-label={ipVisible ? "Hide IP address" : "Reveal IP address"}
                        aria-pressed={ipVisible}
                        className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl border border-border/70 bg-surface-2 text-muted-foreground transition hover:text-foreground active:scale-95"
                      >
                        {ipVisible ? (
                          <EyeOff className="h-4 w-4" aria-hidden="true" />
                        ) : (
                          <Eye className="h-4 w-4" aria-hidden="true" />
                        )}
                      </button>
                    </span>
                  ) : (
                    <span className="font-normal text-muted-foreground">Not reported</span>
                  )}
                </InfoRow>
                <InfoRow label="Linked Accounts">
                  {player.alts.length > 0 ? (
                    <span className="flex flex-wrap justify-end gap-1.5">
                      {player.alts.map((alt) => (
                        <span
                          key={alt}
                          className="rounded-full border border-border/70 bg-surface-2 px-2.5 py-1 text-[11px] font-medium text-foreground/90"
                        >
                          {alt}
                        </span>
                      ))}
                    </span>
                  ) : (
                    <span className="font-normal text-muted-foreground">None detected</span>
                  )}
                </InfoRow>
              </InfoCard>
            </div>

            <div className="mt-5">
              <h3 className="px-1 text-[11px] font-semibold uppercase tracking-[0.16em] text-muted-foreground">
                Quick Moderation Actions
              </h3>
              <div className="mt-2.5 space-y-2.5">
                {MODERATION_ACTIONS.map((entry) => {
                  const Icon = entry.icon;
                  return (
                    <motion.button
                      key={entry.action}
                      type="button"
                      whileTap={{ scale: 0.98 }}
                      onClick={() => {
                        hapticTap();
                        setPendingAction(entry);
                      }}
                      className={`flex h-12 w-full items-center justify-center gap-2 rounded-2xl text-sm font-semibold transition ${ACTION_CLASSES[entry.tone]}`}
                    >
                      <Icon className="h-[18px] w-[18px]" aria-hidden="true" />
                      {entry.label}
                    </motion.button>
                  );
                })}
              </div>
            </div>

            <div className="h-4" />
            <div className="pb-safe" />
          </div>
        </motion.section>
      </div>

      <AnimatePresence>
        {pendingAction && (
          <ConfirmDialog
            key={pendingAction.action}
            title={`${pendingAction.label}?`}
            description={describeAction(pendingAction.action, player)}
            confirmLabel={pendingAction.label}
            tone={pendingAction.tone === "danger" ? "danger" : "primary"}
            icon={pendingAction.icon}
            onCancel={() => setPendingAction(null)}
            onConfirm={confirmPending}
          />
        )}
      </AnimatePresence>
    </>
  );
}
