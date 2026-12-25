import { useCallback, useEffect, useRef, useState } from 'react'
import { Download, ImageOff, Loader2, Pause, PersonStanding, Play } from 'lucide-react'
import {
  FlyingAnimation,
  IdleAnimation,
  RunningAnimation,
  SkinViewer,
  WalkingAnimation,
} from 'skinview3d'
import type { PlayerAnimation } from 'skinview3d'
import { cn } from '@/lib/cn'

type Pose = 'idle' | 'walk' | 'run' | 'fly'

const POSES: Array<{ key: Pose; label: string }> = [
  { key: 'idle', label: 'Idle' },
  { key: 'walk', label: 'Walking' },
  { key: 'run', label: 'Running' },
  { key: 'fly', label: 'Flying' },
]

function createAnimation(pose: Pose): PlayerAnimation {
  switch (pose) {
    case 'walk': {
      const animation = new WalkingAnimation()
      animation.speed = 0.85
      return animation
    }
    case 'run': {
      const animation = new RunningAnimation()
      animation.speed = 1.1
      return animation
    }
    case 'fly': {
      const animation = new FlyingAnimation()
      animation.speed = 0.9
      return animation
    }
    default: {
      const animation = new IdleAnimation()
      animation.speed = 1
      return animation
    }
  }
}

type SkinViewer3DProps = {
  skinSrc: string | null
  username: string
  className?: string
}

const CONTROL_BUTTON =
  'inline-flex h-8 items-center gap-1.5 rounded-full px-2.5 text-[11px] font-medium text-muted transition-colors hover:bg-white/5 hover:text-foreground disabled:cursor-not-allowed disabled:opacity-50'

export function SkinViewer3D({ skinSrc, username, className }: SkinViewer3DProps) {
  const containerRef = useRef<HTMLDivElement>(null)
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const viewerRef = useRef<SkinViewer | null>(null)

  const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading')
  const [pose, setPose] = useState<Pose>('idle')
  const [rotating, setRotating] = useState(true)
  const [downloading, setDownloading] = useState(false)

  useEffect(() => {
    const canvas = canvasRef.current
    const container = containerRef.current
    if (!canvas || !container) return

    let viewer: SkinViewer
    try {
      const rect = container.getBoundingClientRect()
      viewer = new SkinViewer({
        canvas,
        width: Math.max(1, Math.round(rect.width)) || 320,
        height: Math.max(1, Math.round(rect.height)) || 320,
        fov: 42,
        zoom: 0.84,
        enableControls: true,
        animation: new IdleAnimation(),
      })
    } catch (error) {
      console.warn('Could not start the 3D viewer (is WebGL disabled?):', error)
      setStatus('error')
      return
    }

    viewer.autoRotate = true
    viewer.autoRotateSpeed = 0.55
    viewer.controls.enableZoom = false
    viewer.controls.enablePan = false
    viewerRef.current = viewer

    const resizeObserver = new ResizeObserver(entries => {
      const box = entries[0]?.contentRect
      if (!box || box.width < 1 || box.height < 1) return
      viewer.setSize(Math.round(box.width), Math.round(box.height))
    })
    resizeObserver.observe(container)

    return () => {
      resizeObserver.disconnect()
      viewer.dispose()
      viewerRef.current = null
    }
  }, [])

  useEffect(() => {
    const viewer = viewerRef.current
    if (viewer) viewer.animation = createAnimation(pose)
  }, [pose])

  useEffect(() => {
    const viewer = viewerRef.current
    if (viewer) viewer.autoRotate = rotating
  }, [rotating])

  useEffect(() => {
    const viewer = viewerRef.current
    if (!viewer) return

    if (!skinSrc) {
      viewer.resetSkin()
      setStatus('error')
      return
    }

    let cancelled = false
    setStatus('loading')

    void (async () => {
      try {
        await viewer.loadSkin(skinSrc, { model: 'auto-detect' })
        if (!cancelled) setStatus('ready')
      } catch (error) {
        if (cancelled) return
        console.warn('Could not load the skin texture:', error)
        setStatus('error')
      }
    })()

    return () => {
      cancelled = true
    }
  }, [skinSrc])

  const cyclePose = useCallback(() => {
    setPose(current => POSES[(POSES.indexOf(POSES.find(item => item.key === current)!) + 1) % POSES.length].key)
  }, [])

  const handleDownload = useCallback(async () => {
    if (!skinSrc) return
    setDownloading(true)
    try {
      const response = await fetch(skinSrc)
      if (!response.ok) throw new Error(`HTTP ${response.status}`)
      const blob = await response.blob()
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = `${username}-skin.png`
      document.body.appendChild(anchor)
      anchor.click()
      anchor.remove()
      window.setTimeout(() => URL.revokeObjectURL(url), 2000)
    } catch (error) {
      console.warn('Could not download the skin texture:', error)
      window.open(skinSrc, '_blank', 'noopener,noreferrer')
    } finally {
      setDownloading(false)
    }
  }, [skinSrc, username])

  const poseLabel = POSES.find(item => item.key === pose)?.label ?? 'Idle'

  return (
    <div ref={containerRef} className={cn('relative overflow-hidden select-none', className)}>
      <div className="stage-grid pointer-events-none absolute inset-0" aria-hidden />

      <canvas
        ref={canvasRef}
        role="img"
        aria-label={`Interactive 3D view of ${username}'s skin`}
        className="absolute inset-0 size-full cursor-grab active:cursor-grabbing"
      />

      {status === 'loading' ? (
        <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
          <span className="flex size-10 items-center justify-center rounded-2xl border border-border bg-surface-strong/80 text-muted backdrop-blur-md">
            <Loader2 className="size-4 animate-spin" aria-hidden />
          </span>
        </div>
      ) : null}

      {status === 'error' ? (
        <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center gap-2 px-8 pb-10 text-center">
          <ImageOff className="size-5 text-muted" aria-hidden />
          <p className="text-xs leading-relaxed text-muted">
            Could not load the skin for {username}.
          </p>
        </div>
      ) : null}

      <div className="absolute inset-x-0 bottom-3 flex justify-center px-3">
        <div className="flex items-center gap-0.5 rounded-full border border-border bg-surface-strong/85 p-1 shadow-[0_18px_40px_-18px_rgba(0,0,0,0.9)] backdrop-blur-md">
          <button
            type="button"
            onClick={() => setRotating(value => !value)}
            aria-pressed={!rotating}
            aria-label={rotating ? 'Pause auto-rotation' : 'Resume auto-rotation'}
            className={CONTROL_BUTTON}
          >
            {rotating ? (
              <Pause className="size-3.5" aria-hidden />
            ) : (
              <Play className="size-3.5" aria-hidden />
            )}
            <span className="hidden sm:inline">{rotating ? 'Pause' : 'Spin'}</span>
          </button>

          <button
            type="button"
            onClick={cyclePose}
            aria-label={`Change pose (current: ${poseLabel})`}
            className={CONTROL_BUTTON}
          >
            <PersonStanding className="size-3.5" aria-hidden />
            {poseLabel}
          </button>

          <button
            type="button"
            onClick={() => void handleDownload()}
            disabled={!skinSrc || downloading}
            aria-label={`Download ${username}'s PNG texture`}
            title="Download PNG texture"
            className={CONTROL_BUTTON}
          >
            {downloading ? (
              <Loader2 className="size-3.5 animate-spin" aria-hidden />
            ) : (
              <Download className="size-3.5" aria-hidden />
            )}
            <span className="hidden md:inline">PNG</span>
          </button>
        </div>
      </div>
    </div>
  )
}
