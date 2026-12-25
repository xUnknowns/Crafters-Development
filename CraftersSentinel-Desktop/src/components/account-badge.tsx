import { Box, Crown, Shield } from 'lucide-react'
import type { PlayerData } from '@/types'
import { cn } from '@/lib/cn'

type AccountBadgeProps = {
  player: Pick<PlayerData, 'is_premium' | 'is_bedrock'>
  iconOnly?: boolean
  className?: string
}

export function AccountBadge({ player, iconOnly = false, className }: AccountBadgeProps) {
  const kind = player.is_bedrock ? 'bedrock' : player.is_premium ? 'premium' : 'cracked'
  const config = {
    premium: {
      label: 'Premium',
      Icon: Crown,
      styles: 'border-warning/25 bg-warning/10 text-warning',
    },
    cracked: {
      label: 'Cracked',
      Icon: Shield,
      styles: 'border-border bg-surface-strong/80 text-muted',
    },
    bedrock: {
      label: 'Bedrock',
      Icon: Box,
      styles: 'border-primary/25 bg-primary/10 text-primary',
    },
  }[kind]

  return (
    <span
      title={`Account: ${config.label}`}
      className={cn(
        'inline-flex shrink-0 items-center gap-1 rounded-full border py-0.5 text-[11px] leading-none font-medium',
        iconOnly ? 'px-1.5' : 'px-2',
        config.styles,
        className,
      )}
    >
      <config.Icon className="size-3" strokeWidth={2.2} aria-hidden />
      {iconOnly ? <span className="sr-only">Account: {config.label}</span> : config.label}
    </span>
  )
}
