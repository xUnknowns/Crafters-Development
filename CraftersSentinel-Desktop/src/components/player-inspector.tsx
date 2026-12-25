import { type ReactNode, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import {
  AlertCircle,
  Box,
  Check,
  CheckCircle2,
  Clock,
  Copy,
  Eye,
  EyeOff,
  Globe,
  KeyRound,
  RotateCcw,
  ShieldBan,
  ShieldCheck,
  UserRound,
  Users,
  UsersRound,
  UserX,
  Zap,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import type { AdminAction, AvatarAssets, PlayerData, ToastTone } from '@/types'
import { cn } from '@/lib/cn'
import {
  formatClock,
  formatCountry,
  formatFirstPlayed,
  formatPlaytime,
  maskIp,
  sessionSeconds,
} from '@/lib/format'
import { AccountBadge } from './account-badge'
import { Avatar } from './avatar'
import { ConfirmActionButton } from './confirm-action-button'
import { SkinViewer3D } from './skin-viewer-3d'
import { StatusLed } from './status-led'

type Notify = (toast: { title: string; description?: string; tone?: ToastTone }) => void

type PlayerInspectorProps = {
  player: PlayerData | null
  avatar: AvatarAssets
  now: number
  onAdminAction: (action: AdminAction, player: PlayerData) => Promise<void>
  onNotify: Notify
}

export function PlayerInspector({ player, avatar, now, onAdminAction, onNotify }: PlayerInspectorProps) {
  return (
    <section aria-label="Player details" className="relative min-h-0 flex-1 overflow-y-auto">
      <AnimatePresence mode="wait" initial={false}>
        {player ? (
          <motion.div
            key={player.uuid}
            initial={{ opacity: 0, y: 14 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -8 }}
            transition={{ type: 'spring', stiffness: 360, damping: 34 }}
            className="mx-auto w-full max-w-5xl space-y-4 p-4 md:p-6"
          >
            <InspectorContent
              player={player}
              avatar={avatar}
              now={now}
              onAdminAction={onAdminAction}
              onNotify={onNotify}
            />
          </motion.div>
        ) : (
          <motion.div
            key="empty"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.15 }}
            className="flex h-full items-center justify-center"
          >
            <div className="flex flex-col items-center gap-3 px-8 py-12 text-center">
              <span className="flex size-14 items-center justify-center rounded-3xl border border-border bg-surface-strong/60 text-muted">
                <UsersRound className="size-6" aria-hidden />
              </span>
              <div>
                <p className="text-base font-medium">No player selected</p>
                <p className="mx-auto mt-1 max-w-xs text-sm leading-relaxed text-muted text-pretty">
                  Pick a player from the list to see their 3D skin, playtime and moderation
                  actions.
                </p>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </section>
  )
}

type InspectorContentProps = {
  player: PlayerData
  avatar: AvatarAssets
  now: number
  onAdminAction: (action: AdminAction, player: PlayerData) => Promise<void>
  onNotify: Notify
}

function InspectorContent({ player, avatar, now, onAdminAction, onNotify }: InspectorContentProps) {
  const [revealed, setRevealed] = useState(false)
  const authenticated = player.is_authenticated
  const session = sessionSeconds(player, now)
  const accountType = player.is_bedrock
    ? 'Bedrock (Geyser / Floodgate)'
    : player.is_premium
      ? 'Premium (Mojang)'
      : 'Cracked (offline)'

  return (
    <>
      <header className="flex items-start gap-4">
        <span className="relative shrink-0">
          <Avatar
            src={avatar.headSrc}
            name={player.username}
            className="size-14 rounded-2xl text-base sm:size-16 sm:rounded-3xl"
          />
          <span className="absolute -right-1 -bottom-1 flex size-5 items-center justify-center rounded-full bg-background ring-2 ring-background">
            <StatusLed active={authenticated} className="size-2.5" />
          </span>
        </span>

        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1.5">
            <h2 className="truncate text-2xl font-semibold tracking-tight sm:text-3xl">
              {player.username}
            </h2>
            <AccountBadge player={player} />
            <span
              className={cn(
                'inline-flex items-center gap-1.5 rounded-full border px-2 py-0.5 text-[11px] leading-none font-medium',
                authenticated
                  ? 'border-primary/25 bg-primary/10 text-primary'
                  : 'border-warning/25 bg-warning/10 text-warning',
              )}
            >
              {authenticated ? (
                <CheckCircle2 className="size-3" aria-hidden />
              ) : (
                <AlertCircle className="size-3" aria-hidden />
              )}
              {authenticated ? 'Authenticated' : 'Login pending'}
            </span>
          </div>

          <p className="mt-2 flex items-center gap-1.5 text-xs text-muted">
            <Clock className="size-3.5 shrink-0" aria-hidden />
            In session
            <span className="font-mono text-[13px] font-medium text-foreground/90 tabular-nums">
              {formatClock(session)}
            </span>
          </p>
        </div>
      </header>

      <div className="grid gap-4 xl:grid-cols-[minmax(0,300px)_minmax(0,1fr)]">
        <div className="overflow-hidden rounded-3xl border border-border bg-surface/60 backdrop-blur-md">
          <div className="flex items-center justify-between px-4 pt-4">
            <h3 className="flex items-center gap-2 text-[11px] font-semibold tracking-[0.14em] text-muted uppercase">
              <Box className="size-3.5" aria-hidden />
              Skin 3D
            </h3>
            <span className="text-[11px] text-muted">Drag to rotate</span>
          </div>
          <SkinViewer3D
            skinSrc={avatar.skinSrc}
            username={player.username}
            className="h-[260px] w-full sm:h-[300px] xl:h-[360px] [@media(max-height:700px)]:h-[240px]"
          />
        </div>

        <div className="space-y-4">
          <InfoCard icon={UserRound} title="Identity">
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Name" value={player.username} />
              <Field label="Account type" value={accountType} />
            </div>
            <div className="mt-3">
              <p className="text-[11px] tracking-wider text-muted uppercase">UUID</p>
              <div className="mt-1 flex items-center gap-1.5">
                <span className="truncate font-mono text-[13px] select-text">{player.uuid}</span>
                <CopyButton value={player.uuid} label="UUID" onNotify={onNotify} />
              </div>
            </div>
          </InfoCard>

          <InfoCard icon={Clock} title="Playtime">
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="First join" value={formatFirstPlayed(player.first_played_ms)} />
              <Field label="Total playtime" value={formatPlaytime(player.total_playtime_sec)} />
            </div>
            <div className="mt-3 flex items-center justify-between gap-3 rounded-2xl border border-border bg-background/50 px-3.5 py-3">
              <div>
                <p className="text-[11px] tracking-wider text-muted uppercase">Current session</p>
                <p className="mt-1 font-mono text-2xl leading-none font-semibold text-primary tabular-nums">
                  {formatClock(session)}
                </p>
              </div>
              <span className="inline-flex shrink-0 items-center gap-1.5 rounded-full border border-primary/25 bg-primary/10 px-2.5 py-1 text-[11px] font-medium text-primary">
                <StatusLed active className="size-2" />
                Live
              </span>
            </div>
          </InfoCard>

          <InfoCard icon={ShieldCheck} title="Security & network">
            <div
              className={cn(
                'flex items-start gap-2.5 rounded-2xl border px-3 py-2.5',
                authenticated
                  ? 'border-primary/20 bg-primary/5'
                  : 'border-warning/25 bg-warning/5',
              )}
            >
              {authenticated ? (
                <CheckCircle2 className="mt-0.5 size-4 shrink-0 text-primary" aria-hidden />
              ) : (
                <AlertCircle className="mt-0.5 size-4 shrink-0 text-warning" aria-hidden />
              )}
              <div className="min-w-0">
                <p
                  className={cn(
                    'text-[13px] font-medium',
                    authenticated ? 'text-primary' : 'text-warning',
                  )}
                >
                  {authenticated ? 'Authenticated in CraftersLogin' : 'Pending authentication'}
                </p>
                <p className="mt-0.5 text-xs leading-relaxed text-muted">
                  {authenticated
                    ? 'The session was already verified with /login.'
                    : 'They must use /login or /register in game to continue.'}
                </p>
              </div>
            </div>

            <div className="mt-3 grid gap-3 sm:grid-cols-2">
              <div className="min-w-0">
                <p className="text-[11px] tracking-wider text-muted uppercase">IP address</p>
                <div className="mt-1 flex items-center gap-1">
                  <span className="truncate font-mono text-[13px] tabular-nums">
                    {revealed ? player.ip_address || '—' : maskIp(player.ip_address)}
                  </span>
                  <button
                    type="button"
                    onClick={() => setRevealed(value => !value)}
                    aria-label={revealed ? 'Hide IP address' : 'Show IP address'}
                    aria-pressed={revealed}
                    className="flex size-7 shrink-0 items-center justify-center rounded-lg text-muted transition-colors hover:bg-white/5 hover:text-foreground"
                  >
                    {revealed ? (
                      <EyeOff className="size-3.5" aria-hidden />
                    ) : (
                      <Eye className="size-3.5" aria-hidden />
                    )}
                  </button>
                </div>
              </div>

              <div className="min-w-0">
                <p className="text-[11px] tracking-wider text-muted uppercase">Country</p>
                <p className="mt-1 flex items-center gap-1.5 text-sm">
                  <Globe className="size-3.5 shrink-0 text-muted" aria-hidden />
                  <span className="truncate">
                    {player.country_code
                      ? `${formatCountry(player.country_code)} · ${player.country_code.toUpperCase()}`
                      : 'Unknown'}
                  </span>
                </p>
              </div>
            </div>

            <div className="mt-3.5 border-t border-border pt-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-[11px] tracking-wider text-muted uppercase">
                  Alt accounts
                </p>
                {player.ip_address ? (
                  <ConfirmActionButton
                    size="sm"
                    tone="danger"
                    icon={ShieldBan}
                    label="Ban IP"
                    confirmLabel="Ban IP?"
                    hint="Kicks the player and blocks their IP in the plugin."
                    onConfirm={() => onAdminAction('ban_ip', player)}
                  />
                ) : null}
              </div>

              {player.alt_accounts.length > 0 ? (
                <ul className="mt-2 flex flex-wrap gap-1.5">
                  {player.alt_accounts.map(alt => (
                    <li
                      key={alt}
                      className="inline-flex items-center gap-1.5 rounded-full border border-border bg-surface-strong/70 px-2.5 py-1 text-xs"
                    >
                      <Users className="size-3 text-muted" aria-hidden />
                      {alt}
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="mt-1.5 text-xs text-muted">
                  No alt accounts detected on this IP.
                </p>
              )}
            </div>
          </InfoCard>
        </div>
      </div>

      <div className="flex flex-wrap items-center gap-2 rounded-3xl border border-border bg-surface/60 p-3 backdrop-blur-md">
        <p className="mr-1 hidden items-center gap-2 px-1 text-[11px] font-semibold tracking-[0.14em] text-muted uppercase sm:inline-flex">
          <Zap className="size-3.5 text-primary" aria-hidden />
          Quick actions
        </p>
        <div className="flex flex-1 flex-wrap items-center gap-2">
          <ConfirmActionButton
            tone="primary"
            icon={KeyRound}
            label="Force login"
            confirmLabel="Force login?"
            hint="Marks the player as authenticated without asking for /login."
            onConfirm={() => onAdminAction('forcelogin', player)}
          />
          <ConfirmActionButton
            tone="neutral"
            icon={RotateCcw}
            label="Reset password"
            confirmLabel="Reset password?"
            hint="Clears their registration so they must use /register again."
            onConfirm={() => onAdminAction('unregister', player)}
          />
          <ConfirmActionButton
            tone="danger"
            icon={UserX}
            label="Kick from server"
            confirmLabel="Kick player?"
            hint="Disconnects the player from the server."
            onConfirm={() => onAdminAction('kick', player)}
          />
        </div>
      </div>
    </>
  )
}

function InfoCard({
  icon: Icon,
  title,
  children,
}: {
  icon: LucideIcon
  title: string
  children: ReactNode
}) {
  return (
    <section className="rounded-3xl border border-border bg-surface/60 p-4 backdrop-blur-md">
      <header className="mb-3 flex items-center gap-2">
        <span className="flex size-7 items-center justify-center rounded-xl bg-primary/10 text-primary">
          <Icon className="size-3.5" aria-hidden />
        </span>
        <h3 className="text-[11px] font-semibold tracking-[0.14em] text-muted uppercase">
          {title}
        </h3>
      </header>
      {children}
    </section>
  )
}

function Field({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-0">
      <p className="text-[11px] tracking-wider text-muted uppercase">{label}</p>
      <p className="mt-1 text-sm font-medium break-words">{value}</p>
    </div>
  )
}

function CopyButton({ value, label, onNotify }: { value: string; label: string; onNotify: Notify }) {
  const [copied, setCopied] = useState(false)

  async function handleCopy() {
    try {
      await navigator.clipboard.writeText(value)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1600)
      onNotify({ title: `${label} copied`, description: value, tone: 'success' })
    } catch {
      onNotify({
        title: 'Could not copy',
        description: 'Check your system clipboard permissions.',
        tone: 'error',
      })
    }
  }

  return (
    <button
      type="button"
      onClick={() => void handleCopy()}
      aria-label={`Copy ${label}`}
      title={`Copy ${label}`}
      className="flex size-7 shrink-0 items-center justify-center rounded-lg text-muted transition-colors hover:bg-white/5 hover:text-foreground"
    >
      <AnimatePresence mode="wait" initial={false}>
        <motion.span
          key={copied ? 'copied' : 'idle'}
          initial={{ scale: 0.5, opacity: 0 }}
          animate={{ scale: 1, opacity: 1 }}
          exit={{ scale: 0.5, opacity: 0 }}
          transition={{ duration: 0.12 }}
          className="inline-flex"
        >
          {copied ? (
            <Check className="size-3.5 text-primary" aria-hidden />
          ) : (
            <Copy className="size-3.5" aria-hidden />
          )}
        </motion.span>
      </AnimatePresence>
    </button>
  )
}
