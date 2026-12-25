import { ShieldCheck } from 'lucide-react'
import { cn } from '@/lib/cn'

export function BrandMark({ className }: { className?: string }) {
  return (
    <span
      aria-hidden
      className={cn(
        'inline-flex shrink-0 items-center justify-center rounded-2xl bg-linear-to-br from-primary to-primary-strong text-primary-foreground shadow-[0_12px_36px_-14px_rgba(91,231,192,0.7)]',
        className ?? 'size-10',
      )}
    >
      <ShieldCheck className="size-[58%]" strokeWidth={2.4} />
    </span>
  )
}
