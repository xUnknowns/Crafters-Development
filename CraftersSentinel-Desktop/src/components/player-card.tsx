import { motion } from 'framer-motion'
import { ChevronRight } from 'lucide-react'
import type { AvatarAssets, PlayerData } from '@/types'
import { cn } from '@/lib/cn'
import { formatClock, maskIp, sessionSeconds } from '@/lib/format'
import { AccountBadge } from './account-badge'
import { Avatar } from './avatar'
import { StatusLed } from './status-led'

type PlayerCardProps = {
  player: PlayerData
  avatar: AvatarAssets
  selected: boolean
  now: number
  onSelect: (uuid: string) => void
}

export function PlayerCard({ player, avatar, selected, now, onSelect }: PlayerCardProps) {
  const session = sessionSeconds(player, now)

  return (
    <motion.button
      type="button"
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      exit={{ opacity: 0, scale: 0.97 }}
      transition={{ type: 'spring', stiffness: 480, damping: 38 }}
      whileHover={{ scale: 1.012 }}
      whileTap={{ scale: 0.98 }}
      onClick={() => onSelect(player.uuid)}
      aria-pressed={selected}
      className={cn(
        'group flex w-full items-center gap-3 rounded-2xl border px-2.5 py-2.5 text-left transition-colors duration-150',
        selected
          ? 'border-primary/40 bg-primary/10'
          : 'border-transparent bg-surface/55 hover:border-border hover:bg-surface',
      )}
    >
      <span className="relative shrink-0">
        <Avatar
          src={avatar.headSrc}
          name={player.username}
          className="size-10 rounded-xl text-xs"
        />
        <span className="absolute -right-1 -bottom-1 flex size-4 items-center justify-center rounded-full bg-background ring-2 ring-background">
          <StatusLed active={player.is_authenticated} className="size-2" />
        </span>
      </span>

      <span className="min-w-0 flex-1">
        <span className="flex items-center gap-2">
          <span className="truncate text-[13px] font-medium">{player.username}</span>
          <AccountBadge player={player} iconOnly className="ml-auto" />
        </span>
        <span className="mt-1 flex items-center gap-1.5 text-[11px] text-muted">
          <span
            className={cn(
              'shrink-0 whitespace-nowrap',
              player.is_authenticated ? 'text-primary' : 'text-warning',
            )}
          >
            {player.is_authenticated ? 'Authenticated' : 'Unauthenticated'}
          </span>
          <span aria-hidden className="shrink-0">
            ·
          </span>
          <span className="shrink-0 font-mono whitespace-nowrap tabular-nums">
            {formatClock(session)}
          </span>
          <span aria-hidden className="hidden shrink-0 xl:inline">
            ·
          </span>
          <span className="hidden min-w-0 font-mono truncate xl:inline">
            {maskIp(player.ip_address)}
          </span>
        </span>
      </span>

      <ChevronRight
        aria-hidden
        className={cn(
          'size-4 shrink-0 transition-opacity',
          selected ? 'opacity-70 text-primary' : 'opacity-0 group-hover:opacity-50',
        )}
      />
    </motion.button>
  )
}
