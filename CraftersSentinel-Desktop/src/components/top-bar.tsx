import { LogOut, Users } from 'lucide-react'
import type { ConnectionState } from '@/types'
import { cn } from '@/lib/cn'
import { BrandMark } from './brand-mark'
import { StatusLed } from './status-led'

type TopBarProps = {
  connection: ConnectionState
  playerCount: number
  demo: boolean
  onDisconnect: () => void
}

export function TopBar({ connection, playerCount, demo, onDisconnect }: TopBarProps) {
  const connected = connection.status === 'connected'
  const reconnecting = connection.status === 'reconnecting'
  const showSession = (connected || reconnecting) && connection.host !== null
  const statusLabel = connected
    ? 'Connected'
    : connection.attempt > 1
      ? `Retry ${connection.attempt}`
      : 'Reconnecting…'

  return (
    <header
      data-tauri-drag-region
      className="flex h-14 shrink-0 items-center gap-3 border-b border-border bg-surface/60 px-4 backdrop-blur-md"
    >
      <div className="flex min-w-0 items-center gap-2.5">
        <BrandMark className="size-8 rounded-xl" />
        <p className="truncate text-sm font-semibold tracking-tight">
          CraftersSentinel <span className="font-normal text-muted">Desktop</span>
        </p>
      </div>

      <div className="ml-auto flex shrink-0 items-center gap-2">
        {showSession ? (
          <div
            title={`${connection.host}:${connection.port}`}
            className="hidden items-center gap-2 rounded-full border border-border bg-surface-strong/70 py-1.5 pr-3 pl-2.5 sm:flex"
          >
            <StatusLed active={connected} />
            <span className="max-w-[200px] truncate font-mono text-xs text-foreground/90">
              {connection.host}:{connection.port}
            </span>
            <span className={cn('text-[11px] font-medium', connected ? 'text-primary' : 'text-warning')}>
              {statusLabel}
            </span>
          </div>
        ) : null}

        {showSession ? (
          <span className="hidden items-center gap-1.5 rounded-full border border-border bg-surface-strong/70 px-2.5 py-1.5 text-[11px] font-medium text-muted lg:inline-flex">
            <Users className="size-3.5" aria-hidden />
            {playerCount} {playerCount === 1 ? 'player' : 'players'}
          </span>
        ) : null}

        {demo ? (
          <span
            title="The web preview uses a simulated server. The desktop app connects to the real plugin."
            className="rounded-full border border-primary/25 bg-primary/10 px-2.5 py-1.5 text-[11px] font-medium text-primary"
          >
            Demo mode
          </span>
        ) : null}

        {showSession ? (
          <button
            type="button"
            onClick={onDisconnect}
            className="inline-flex items-center gap-2 rounded-full border border-border bg-surface-strong/70 px-3 py-1.5 text-xs font-medium transition-colors hover:border-danger/40 hover:bg-danger/10 hover:text-danger"
          >
            <LogOut className="size-3.5" aria-hidden />
            <span className="hidden sm:inline">Disconnect</span>
          </button>
        ) : null}
      </div>
    </header>
  )
}
