import { motion } from 'framer-motion'
import { cn } from '@/lib/cn'

type StatusLedProps = {
  active: boolean
  className?: string
}

/** Pulsing LED: mint when the player is authenticated, amber when pending. */
export function StatusLed({ active, className }: StatusLedProps) {
  const color = active ? 'bg-primary' : 'bg-warning'

  return (
    <span
      aria-hidden
      className={cn('relative inline-flex size-2.5 shrink-0 items-center justify-center', className)}
    >
      <motion.span
        className={cn('absolute inset-0 rounded-full', color)}
        animate={{ scale: [1, 2.3], opacity: [0.55, 0] }}
        transition={{ duration: 1.9, repeat: Infinity, ease: 'easeOut' }}
      />
      <span className={cn('relative size-2 rounded-full', color)} />
    </span>
  )
}
