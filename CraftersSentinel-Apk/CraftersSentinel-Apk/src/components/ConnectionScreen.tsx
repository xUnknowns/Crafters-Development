import { useState, type FormEvent } from "react";
import { motion, type Transition } from "framer-motion";
import {
  AlertTriangle,
  ChevronRight,
  Eye,
  EyeOff,
  Plug,
  ShieldCheck,
  Trash2,
} from "lucide-react";
import type { ServerProfile } from "../types/player";
import { DEMO_SERVER_ID, isDemoServerId } from "../services/demoRelay";
import { formatLastConnected } from "../lib/format";
import { hapticTap } from "../services/haptics";

interface ConnectionScreenProps {
  profiles: ServerProfile[];
  ready: boolean;
  error: string | null;
  initialServerId?: string;
  initialToken?: string;
  onConnect: (input: { serverId: string; token: string }) => void;
  onConnectSaved: (profile: ServerProfile) => void;
  onRemoveProfile: (serverId: string) => void;
}

const SCREEN_TRANSITION: Transition = { duration: 0.28, ease: [0.22, 1, 0.36, 1] };
const INPUT_CLASSES =
  "h-12 w-full rounded-2xl border border-border bg-surface-2/70 px-4 text-[15px] text-foreground placeholder:text-muted-foreground/55 outline-none transition focus:border-primary/60 focus:bg-surface-2 focus:ring-2 focus:ring-primary/20";

export default function ConnectionScreen({
  profiles,
  ready,
  error,
  initialServerId = "",
  initialToken = "",
  onConnect,
  onConnectSaved,
  onRemoveProfile,
}: ConnectionScreenProps) {
  const [serverId, setServerId] = useState(initialServerId);
  const [token, setToken] = useState(initialToken);
  const [showToken, setShowToken] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const trimmedId = serverId.trim();
    const trimmedToken = token.trim();

    if (!trimmedId) {
      setFormError("Enter the Server ID from your CraftersLogin config.");
      return;
    }
    if (!trimmedToken && !isDemoServerId(trimmedId)) {
      setFormError("Enter the Secret Token shared with the relay worker.");
      return;
    }

    setFormError(null);
    hapticTap();
    onConnect({ serverId: trimmedId, token: trimmedToken });
  };

  const alertMessage = formError ?? error;

  return (
    <motion.div
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0, y: -12 }}
      transition={SCREEN_TRANSITION}
      className="flex min-h-dvh flex-1 flex-col overflow-y-auto"
    >
      <div className="pt-safe" />
      <div className="flex flex-1 flex-col px-5 pb-8 pt-10">
        <div className="flex flex-col items-center text-center">
          <div className="flex h-16 w-16 items-center justify-center rounded-[22px] border border-primary/30 bg-primary/10 shadow-[0_18px_44px_-18px_hsl(var(--primary)/0.6)]">
            <ShieldCheck className="h-8 w-8 text-primary" strokeWidth={1.8} aria-hidden="true" />
          </div>
          <h1 className="mt-5 font-display text-[26px] font-semibold tracking-tight text-foreground">
            CraftersSentinel
          </h1>
          <p className="mt-2 max-w-[17rem] text-sm leading-relaxed text-muted-foreground">
            Real-time moderation console for your CraftersLogin servers.
          </p>
        </div>

        <form
          onSubmit={handleSubmit}
          noValidate
          className="mt-9 space-y-5 rounded-3xl border border-border/70 bg-surface/70 p-5 backdrop-blur-md"
        >
          <div className="space-y-2">
            <label
              htmlFor="server-id"
              className="block text-[11px] font-semibold uppercase tracking-[0.16em] text-muted-foreground"
            >
              Server ID
            </label>
            <input
              id="server-id"
              name="serverId"
              value={serverId}
              onChange={(event) => {
                setServerId(event.target.value);
                if (formError) setFormError(null);
              }}
              placeholder="survival-smp"
              autoCapitalize="none"
              autoCorrect="off"
              spellCheck={false}
              autoComplete="off"
              className={INPUT_CLASSES}
            />
          </div>

          <div className="space-y-2">
            <label
              htmlFor="secret-token"
              className="block text-[11px] font-semibold uppercase tracking-[0.16em] text-muted-foreground"
            >
              Secret Token
            </label>
            <div className="relative">
              <input
                id="secret-token"
                name="token"
                type={showToken ? "text" : "password"}
                value={token}
                onChange={(event) => {
                  setToken(event.target.value);
                  if (formError) setFormError(null);
                }}
                placeholder="Paste relay token"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                autoComplete="off"
                className={`${INPUT_CLASSES} pr-12`}
              />
              <button
                type="button"
                onClick={() => {
                  setShowToken((value) => !value);
                  hapticTap();
                }}
                aria-label={showToken ? "Hide secret token" : "Show secret token"}
                className="absolute right-1.5 top-1/2 flex h-9 w-9 -translate-y-1/2 items-center justify-center rounded-xl text-muted-foreground transition hover:text-foreground active:scale-95"
              >
                {showToken ? <EyeOff className="h-[18px] w-[18px]" /> : <Eye className="h-[18px] w-[18px]" />}
              </button>
            </div>
          </div>

          {alertMessage && (
            <div
              role="alert"
              className="flex items-start gap-2.5 rounded-2xl border border-danger/30 bg-danger/10 px-3.5 py-3 text-sm text-danger"
            >
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <p className="leading-snug">{alertMessage}</p>
            </div>
          )}

          <button
            type="submit"
            className="flex h-12 w-full items-center justify-center gap-2 rounded-2xl bg-primary text-[15px] font-semibold text-primary-foreground transition hover:brightness-105 active:scale-[0.985]"
          >
            <Plug className="h-4 w-4" aria-hidden="true" />
            Connect to Server
          </button>
        </form>

        <button
          type="button"
          onClick={() => {
            hapticTap();
            onConnect({ serverId: DEMO_SERVER_ID, token: "" });
          }}
          className="mt-3 w-full rounded-2xl py-2.5 text-sm font-medium text-muted-foreground transition hover:text-foreground active:scale-[0.99]"
        >
          Explore with the demo server
        </button>

        <section className="mt-8" aria-labelledby="saved-servers-heading">
          <div className="flex items-center justify-between px-1">
            <h2
              id="saved-servers-heading"
              className="text-[11px] font-semibold uppercase tracking-[0.16em] text-muted-foreground"
            >
              Saved servers
            </h2>
            {profiles.length > 0 && (
              <span className="rounded-full border border-border/70 bg-surface px-2 py-0.5 text-[11px] font-medium tabular-nums text-muted-foreground">
                {profiles.length}
              </span>
            )}
          </div>

          {ready && profiles.length === 0 ? (
            <div className="mt-3 rounded-2xl border border-dashed border-border/80 px-5 py-7 text-center">
              <p className="text-sm text-muted-foreground">No servers saved yet.</p>
              <p className="mt-1 text-xs leading-relaxed text-muted-foreground/80">
                Connections stay on this device so you can reconnect with one tap.
              </p>
            </div>
          ) : (
            <ul className="mt-3 space-y-2.5">
              {profiles.map((saved) => (
                <li
                  key={saved.serverId}
                  className="flex items-center gap-2 rounded-2xl border border-border/70 bg-surface/80 p-2 pl-4 transition focus-within:border-primary/40"
                >
                  <button
                    type="button"
                    onClick={() => {
                      hapticTap();
                      onConnectSaved(saved);
                    }}
                    className="flex min-w-0 flex-1 items-center gap-3 py-2 text-left active:opacity-80"
                  >
                    <span className="min-w-0 flex-1">
                      <span className="block truncate font-display text-[15px] font-semibold text-foreground">
                        {saved.serverName || saved.serverId}
                      </span>
                      <span className="mt-0.5 block truncate text-xs text-muted-foreground">
                        {saved.serverId}
                        {saved.lastConnectedAt
                          ? ` · ${formatLastConnected(saved.lastConnectedAt)}`
                          : ""}
                      </span>
                    </span>
                    <ChevronRight className="h-4 w-4 shrink-0 text-muted-foreground" aria-hidden="true" />
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      hapticTap();
                      onRemoveProfile(saved.serverId);
                    }}
                    aria-label={`Remove ${saved.serverName || saved.serverId}`}
                    className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-muted-foreground transition hover:bg-surface-2 hover:text-danger active:scale-95"
                  >
                    <Trash2 className="h-[18px] w-[18px]" aria-hidden="true" />
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>

        <p className="mt-auto pt-8 text-center text-[11px] leading-relaxed text-muted-foreground/70">
          CraftersSentinel v1.0.0 · Secure relay over wss
        </p>
      </div>
    </motion.div>
  );
}
