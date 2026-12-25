import { useEffect, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import { Check, Loader2 } from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { cn } from '@/lib/cn'

type ConfirmActionButtonProps = {
  label: string
  confirmLabel: string
  icon: LucideIcon
  tone: 'primary' | 'neutral' | 'danger'
  hint?: string
  size?: 'md' | 'sm'
  onConfirm: () => void | Promise<void>
}

const TONES = {
  primary:
    'border border-transparent bg-primary text-primary-foreground hover:bg-primary-strong',
  neutral:
    'border border-border bg-surface-strong/70 text-foreground hover:border-white/15 hover:bg-surface-strong',
  danger: 'border border-danger/30 bg-danger/10 text-danger hover:bg-danger/15',
} as const

const ARMED_CLASS = 'border border-warning/45 bg-warning/15 text-warning'

/** Two-step action button: first click arms it, second click sends the command. */
export function ConfirmActionButton({
  label,
  confirmLabel,
  icon: Icon,
  tone,
  hint,
  size = 'md',
  onConfirm,
}: ConfirmActionButtonProps) {
  const [armed, setArmed] = useState(false)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    if (!armed) return
    const timeout = window.setTimeout(() => setArmed(false), 3200)
    return () => window.clearTimeout(timeout)
  }, [armed])

  async function handleClick() {
    if (busy) return
    if (!armed) {
      setArmed(true)
      return
    }
    setBusy(true)
    try {
      await onConfirm()
    } finally {
      setBusy(false)
      setArmed(false)
    }
  }

  const state = busy ? 'busy' : armed ? 'armed' : 'idle'

  return (
    <button
      type="button"
      onClick={handleClick}
      disabled={busy}
      title={hint}
      className={cn(
        'inline-flex items-center justify-center gap-2 rounded-2xl font-semibold transition-colors disabled:cursor-wait disabled:opacity-70',
        size === 'md' ? 'px-3.5 py-2.5 text-[13px]' : 'rounded-xl px-2.5 py-1.5 text-[11px]',
        armed ? ARMED_CLASS : TONES[tone],
      )}
    >
      <AnimatePresence mode="wait" initial={false}>
        <motion.span
          key={state}
          initial={{ opacity: 0, y: 4 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, y: -4 }}
          transition={{ duration: 0.12, ease: 'easeOut' }}
          className="inline-flex items-center gap-2 whitespace-nowrap"
        >
          {busy ? (
            <Loader2 className="size-4 animate-spin" aria-hidden />
          ) : armed ? (
            <Check className="size-4" aria-hidden />
          ) : (
            <Icon className={size === 'md' ? 'size-4' : 'size-3.5'} aria-hidden />
          )}
          {busy ? 'Sending…' : armed ? confirmLabel : label}
        </motion.span>
      </AnimatePresence>
    </button>
  )
}
