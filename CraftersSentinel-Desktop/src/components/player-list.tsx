import { useMemo } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { Search, SearchX, UsersRound, X } from 'lucide-react'
import type { AvatarAssets, PlayerData, PlayerFilter } from '@/types'
import { cn } from '@/lib/cn'
import { matchesFilter, matchesQuery, sortPlayers } from '@/lib/format'
import { PlayerCard } from './player-card'

type PlayerListProps = {
  players: PlayerData[]
  avatars: Record<string, AvatarAssets>
  selectedUuid: string | null
  search: string
  filter: PlayerFilter
  now: number
  onSearchChange: (value: string) => void
  onFilterChange: (filter: PlayerFilter) => void
  onSelect: (uuid: string) => void
}

type FilterDefinition = {
  key: PlayerFilter
  label: string
}

const FILTERS: FilterDefinition[] = [
  { key: 'all', label: 'All' },
  { key: 'premium', label: 'Premium' },
  { key: 'cracked', label: 'Cracked' },
  { key: 'pending', label: 'Unauthenticated' },
]

export function PlayerList({
  players,
  avatars,
  selectedUuid,
  search,
  filter,
  now,
  onSearchChange,
  onFilterChange,
  onSelect,
}: PlayerListProps) {
  const sorted = useMemo(() => sortPlayers(players), [players])

  const counts = useMemo(() => {
    const base: Record<PlayerFilter, number> = { all: players.length, premium: 0, cracked: 0, pending: 0 }
    for (const player of players) {
      if (player.is_premium) base.premium += 1
      if (!player.is_premium && !player.is_bedrock) base.cracked += 1
      if (!player.is_authenticated) base.pending += 1
    }
    return base
  }, [players])

  const visible = useMemo(
    () => sorted.filter(player => matchesFilter(player, filter) && matchesQuery(player, search)),
    [sorted, filter, search],
  )

  return (
    <aside className="flex max-h-[46vh] w-full shrink-0 flex-col border-b border-border bg-background/40 md:max-h-none md:w-[336px] md:border-r md:border-b-0">
      <div className="space-y-3 p-4 pb-3">
        <div className="relative">
          <Search
            aria-hidden
            className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted"
          />
          <input
            type="search"
            value={search}
            onChange={event => onSearchChange(event.target.value)}
            placeholder="Search by name or UUID…"
            aria-label="Search players"
            autoComplete="off"
            spellCheck={false}
            className="w-full rounded-2xl border border-border bg-surface/70 py-2.5 pr-9 pl-9 text-sm outline-none transition placeholder:text-muted/60 focus:border-primary/40 focus:ring-2 focus:ring-primary/10 [&::-webkit-search-cancel-button]:hidden"
          />
          {search ? (
            <button
              type="button"
              onClick={() => onSearchChange('')}
              aria-label="Clear search"
              className="absolute top-1/2 right-2 flex size-7 -translate-y-1/2 items-center justify-center rounded-xl text-muted transition-colors hover:bg-white/5 hover:text-foreground"
            >
              <X className="size-3.5" aria-hidden />
            </button>
          ) : null}
        </div>

        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter players">
          {FILTERS.map(definition => {
            const active = filter === definition.key
            return (
              <button
                key={definition.key}
                type="button"
                onClick={() => onFilterChange(definition.key)}
                aria-pressed={active}
                className={cn(
                  'relative inline-flex items-center gap-1.5 rounded-full px-2.5 py-1.5 text-[11px] font-medium transition-colors',
                  active ? 'text-primary' : 'text-muted hover:text-foreground',
                )}
              >
                {active ? (
                  <motion.span
                    layoutId="player-filter-pill"
                    transition={{ type: 'spring', stiffness: 520, damping: 38 }}
                    className="absolute inset-0 rounded-full border border-primary/30 bg-primary/12"
                  />
                ) : null}
                <span className="relative">{definition.label}</span>
                <span
                  className={cn(
                    'relative font-mono text-[10px] tabular-nums',
                    active ? 'text-primary/80' : 'text-muted/70',
                  )}
                >
                  {counts[definition.key]}
                </span>
              </button>
            )
          })}
        </div>
      </div>

      <div className="flex items-center justify-between px-4 pb-2">
        <h2 className="text-[11px] font-semibold tracking-[0.14em] text-muted uppercase">
          Live players
        </h2>
        <span className="font-mono text-[11px] text-muted tabular-nums">
          {visible.length} / {players.length}
        </span>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto px-2.5 pb-4">
        {visible.length === 0 ? (
          <EmptyList hasPlayers={players.length > 0} />
        ) : (
          <ul className="space-y-1.5" aria-label="Connected players">
            <AnimatePresence initial={false}>
              {visible.map(player => (
                <li key={player.uuid}>
                  <PlayerCard
                    player={player}
                    avatar={avatars[player.uuid] ?? { headSrc: null, skinSrc: null }}
                    selected={player.uuid === selectedUuid}
                    now={now}
                    onSelect={onSelect}
                  />
                </li>
              ))}
            </AnimatePresence>
          </ul>
        )}
      </div>
    </aside>
  )
}

function EmptyList({ hasPlayers }: { hasPlayers: boolean }) {
  const Icon = hasPlayers ? SearchX : UsersRound
  return (
    <div className="flex flex-col items-center gap-2 px-4 py-10 text-center">
      <span className="flex size-11 items-center justify-center rounded-2xl border border-border bg-surface-strong/60 text-muted">
        <Icon className="size-5" aria-hidden />
      </span>
      <p className="text-sm font-medium">
        {hasPlayers ? 'No results' : 'No players connected'}
      </p>
      <p className="max-w-[220px] text-xs leading-relaxed text-muted text-pretty">
        {hasPlayers
          ? 'Try another filter or check your search.'
          : 'Players show up here the moment they join the server.'}
      </p>
    </div>
  )
}
