import { AnimatePresence, motion } from 'framer-motion'
import { AlertTriangle, CheckCircle2, Info, X } from 'lucide-react'
import type { ToastItem, ToastTone } from '@/types'
import { cn } from '@/lib/cn'

const TONES: Record<ToastTone, { tile: string; Icon: typeof CheckCircle2 }> = {
  success: { tile: 'bg-primary/15 text-primary', Icon: CheckCircle2 },
  error: { tile: 'bg-danger/15 text-danger', Icon: AlertTriangle },
  info: { tile: 'bg-warning/15 text-warning', Icon: Info },
}

type ToastsProps = {
  items: ToastItem[]
  onDismiss: (id: number) => void
}

export function Toasts({ items, onDismiss }: ToastsProps) {
  return (
    <div
      aria-live="polite"
      className="pointer-events-none fixed inset-x-4 bottom-4 z-50 flex flex-col items-end gap-2 sm:inset-x-auto sm:right-5 sm:bottom-5"
    >
      <AnimatePresence initial={false}>
        {items.map(item => {
          const { tile, Icon } = TONES[item.tone]
          return (
            <motion.div
              key={item.id}
              layout
              role="status"
              initial={{ opacity: 0, y: 14, scale: 0.96 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, y: 8, scale: 0.96 }}
              transition={{ type: 'spring', stiffness: 460, damping: 34 }}
              className="pointer-events-auto flex w-full max-w-sm items-start gap-3 rounded-2xl border border-border bg-surface-strong/95 p-3 shadow-[0_24px_60px_-20px_rgba(0,0,0,0.85)] backdrop-blur-md"
            >
              <span
                className={cn('mt-0.5 flex size-6 shrink-0 items-center justify-center rounded-xl', tile)}
                aria-hidden
              >
                <Icon className="size-3.5" strokeWidth={2.2} />
              </span>
              <div className="min-w-0 flex-1">
                <p className="text-sm font-medium text-balance">{item.title}</p>
                {item.description ? (
                  <p className="mt-0.5 text-xs text-muted">{item.description}</p>
                ) : null}
              </div>
              <button
                type="button"
                onClick={() => onDismiss(item.id)}
                aria-label="Dismiss notification"
                className="-mt-0.5 -mr-0.5 flex size-6 shrink-0 items-center justify-center rounded-lg text-muted transition-colors hover:bg-white/5 hover:text-foreground"
              >
                <X className="size-3.5" />
              </button>
            </motion.div>
          )
        })}
      </AnimatePresence>
    </div>
  )
}
