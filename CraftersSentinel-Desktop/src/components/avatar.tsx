import { useEffect, useState } from 'react'
import { cn } from '@/lib/cn'

type AvatarProps = {
  src: string | null
  name: string
  className?: string
}

export function Avatar({ src, name, className }: AvatarProps) {
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    setFailed(false)
  }, [src])

  if (!src || failed) {
    return (
      <span
        aria-hidden
        className={cn(
          'flex shrink-0 items-center justify-center overflow-hidden bg-surface-strong text-sm font-semibold text-muted ring-1 ring-white/5 ring-inset',
          className,
        )}
      >
        {name.slice(0, 2).toUpperCase()}
      </span>
    )
  }

  return (
    <img
      src={src}
      alt=""
      width={64}
      height={64}
      draggable={false}
      decoding="async"
      onError={() => setFailed(true)}
      className={cn(
        'shrink-0 overflow-hidden bg-surface-strong object-cover ring-1 ring-white/5 ring-inset',
        className,
      )}
    />
  )
}
