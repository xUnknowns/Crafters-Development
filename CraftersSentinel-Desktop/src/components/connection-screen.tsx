import { type FormEvent, useState } from 'react'
import { AnimatePresence, motion } from 'framer-motion'
import {
  AlertCircle,
  ArrowRight,
  Eye,
  EyeOff,
  Info,
  Loader2,
  LockKeyhole,
  PersonStanding,
  PlugZap,
  Radio,
  Save,
  Server,
  ShieldAlert,
  Trash2,
  Wifi,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import type { ConnectionState, ServerProfile } from '@/types'
import { cn } from '@/lib/cn'
import { newProfileId } from '@/lib/format'
import { BrandMark } from './brand-mark'

type ConnectionScreenProps = {
  profiles: ServerProfile[]
  connection: ConnectionState
  demo: boolean
  onConnect: (profile: ServerProfile, save: boolean) => void
  onDeleteProfile: (id: string) => void
}

const INPUT_CLASS =
  'w-full rounded-2xl border border-border bg-background/70 px-3.5 py-2.5 text-sm text-foreground outline-none transition placeholder:text-muted/50 focus:border-primary/50 focus:ring-2 focus:ring-primary/15'

const LABEL_CLASS =
  'mb-1.5 block text-[11px] font-medium tracking-[0.12em] text-muted uppercase'

const FEATURES: Array<{ icon: LucideIcon; title: string; description: string }> = [
  {
    icon: Radio,
    title: 'Live sync',
    description: 'Joins, quits and logins the instant they happen over WebSocket.',
  },
  {
    icon: PersonStanding,
    title: '3D skins',
    description: 'Inspect the full skin with a local disk cache.',
  },
  {
    icon: ShieldAlert,
    title: 'Quick moderation',
    description: 'Force login, reset, kick or ban by IP.',
  },
]

export function ConnectionScreen({
  profiles,
  connection,
  demo,
  onConnect,
  onDeleteProfile,
}: ConnectionScreenProps) {
  const [host, setHost] = useState('')
  const [port, setPort] = useState('8080')
  const [token, setToken] = useState('')
  const [alias, setAlias] = useState('')
  const [secure, setSecure] = useState(false)
  const [saveProfile, setSaveProfile] = useState(true)
  const [showToken, setShowToken] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)

  const busy = connection.status === 'connecting'
  const serverError =
    connection.status === 'error'
      ? (connection.message ?? 'Could not connect to the server.')
      : null
  const error = formError ?? serverError

  function fillFromProfile(profile: ServerProfile) {
    setHost(profile.host)
    setPort(String(profile.port))
    setToken(profile.token)
    setAlias(profile.name)
    setSecure(profile.secure)
    setSaveProfile(true)
    setFormError(null)
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()

    const rawHost = host.trim()
    const wantsTls = /^wss:\/\//i.test(rawHost)
    const cleanHost = rawHost.replace(/^wss?:\/\//i, '').replace(/\/+$/, '')

    if (!cleanHost) {
      setFormError('Enter the server IP or domain.')
      return
    }
    if (/\s/.test(cleanHost)) {
      setFormError('The host cannot contain spaces.')
      return
    }

    const portNumber = Number(port)
    if (!Number.isInteger(portNumber) || portNumber < 1 || portNumber > 65535) {
      setFormError('The port must be a number between 1 and 65535.')
      return
    }

    const cleanToken = token.trim()
    if (!cleanToken) {
      setFormError('Enter the secret token from the CraftersLogin plugin.')
      return
    }

    setFormError(null)
    const profile: ServerProfile = {
      id: newProfileId(),
      name: alias.trim() || cleanHost,
      host: cleanHost,
      port: portNumber,
      token: cleanToken,
      secure: secure || wantsTls,
    }
    onConnect(profile, saveProfile)
  }

  return (
    <main className="relative min-h-0 flex-1 overflow-y-auto">
      <div className="relative mx-auto flex min-h-full w-full max-w-6xl flex-col justify-center gap-8 px-5 py-6 sm:px-8 md:flex-row md:items-center md:gap-10 lg:gap-14 [@media(max-height:680px)]:py-4">
        <motion.section
          initial={{ opacity: 0, y: 16 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ type: 'spring', stiffness: 260, damping: 30 }}
          className="w-full max-w-xl md:min-w-0 md:flex-1"
        >
          <div className="inline-flex items-center gap-2 rounded-full border border-border bg-surface/70 py-1 pr-3 pl-1.5 text-[11px] font-medium text-muted backdrop-blur-md">
            <BrandMark className="size-6 rounded-lg" />
            Spigot · Paper · Bedrock
          </div>

          <h1 className="mt-4 text-3xl leading-[1.08] font-semibold tracking-tight text-balance sm:text-4xl xl:text-5xl">
            Manage your server while it&apos;s <span className="text-primary">live</span>.
          </h1>

          <p className="mt-4 max-w-md text-[15px] leading-relaxed text-muted text-pretty">
            CraftersSentinel Desktop connects to your plugin over WebSocket and shows you every
            player in real time: 3D skin, live session and moderation actions without opening
            the server console.
          </p>

          <ul className="mt-5 grid gap-2.5 sm:grid-cols-3 sm:gap-3">
            {FEATURES.map((feature, index) => (
              <motion.li
                key={feature.title}
                initial={{ opacity: 0, y: 12 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ delay: 0.08 + index * 0.06, type: 'spring', stiffness: 320, damping: 30 }}
                className="rounded-2xl border border-border bg-surface/50 p-3 backdrop-blur-md"
              >
                <span className="flex size-7 items-center justify-center rounded-xl bg-primary/10 text-primary">
                  <feature.icon className="size-3.5" aria-hidden />
                </span>
                <p className="mt-2 text-[13px] font-medium">{feature.title}</p>
                <p className="mt-1 text-xs leading-relaxed text-muted text-pretty">{feature.description}</p>
              </motion.li>
            ))}
          </ul>
        </motion.section>

        <div className="w-full max-w-md shrink-0">
          <motion.div
            initial={{ opacity: 0, y: 20 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ type: 'spring', stiffness: 300, damping: 32, delay: 0.05 }}
            className="rounded-3xl border border-border bg-surface/75 p-5 shadow-[0_40px_100px_-40px_rgba(0,0,0,0.9)] backdrop-blur-xl sm:p-6 [@media(max-height:680px)]:p-4"
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="text-lg font-semibold tracking-tight">Connect to your server</h2>
                <p className="mt-1 text-[13px] leading-relaxed text-muted [@media(max-height:680px)]:hidden">
                  Use the public IP, the plugin port and your secret token.
                </p>
              </div>
              <span
                className={cn(
                  'mt-0.5 inline-flex shrink-0 items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-medium',
                  busy
                    ? 'border-warning/25 bg-warning/10 text-warning'
                    : 'border-border bg-surface-strong/70 text-muted',
                )}
              >
                {busy ? (
                  <Loader2 className="size-3 animate-spin" aria-hidden />
                ) : (
                  <Wifi className="size-3" aria-hidden />
                )}
                {busy ? 'Connecting' : 'Offline'}
              </span>
            </div>

            <form onSubmit={handleSubmit} noValidate className="mt-5 space-y-3.5 [@media(max-height:680px)]:mt-3.5 [@media(max-height:680px)]:space-y-2.5">
              <div className="grid grid-cols-[minmax(0,1fr)_110px] gap-3">
                <div>
                  <label htmlFor="server-host" className={LABEL_CLASS}>
                    Host
                  </label>
                  <input
                    id="server-host"
                    name="host"
                    value={host}
                    onChange={event => {
                      setHost(event.target.value)
                      setFormError(null)
                    }}
                    placeholder="play.yourserver.net"
                    autoComplete="off"
                    autoCapitalize="off"
                    spellCheck={false}
                    className={INPUT_CLASS}
                  />
                </div>
                <div>
                  <label htmlFor="server-port" className={LABEL_CLASS}>
                    Port
                  </label>
                  <input
                    id="server-port"
                    name="port"
                    value={port}
                    onChange={event => {
                      setPort(event.target.value.replace(/[^\d]/g, '').slice(0, 5))
                      setFormError(null)
                    }}
                    inputMode="numeric"
                    placeholder="8080"
                    autoComplete="off"
                    className={cn(INPUT_CLASS, 'font-mono')}
                  />
                </div>
              </div>

              <div>
                <label htmlFor="server-token" className={LABEL_CLASS}>
                  Plugin token
                </label>
                <div className="relative">
                  <input
                    id="server-token"
                    name="token"
                    type={showToken ? 'text' : 'password'}
                    value={token}
                    onChange={event => {
                      setToken(event.target.value)
                      setFormError(null)
                    }}
                    placeholder="CraftersLogin secret token"
                    autoComplete="off"
                    spellCheck={false}
                    className={cn(INPUT_CLASS, 'pr-11 font-mono')}
                  />
                  <button
                    type="button"
                    onClick={() => setShowToken(value => !value)}
                    aria-label={showToken ? 'Hide token' : 'Show token'}
                    aria-pressed={showToken}
                    className="absolute top-1/2 right-2 flex size-8 -translate-y-1/2 items-center justify-center rounded-xl text-muted transition-colors hover:bg-white/5 hover:text-foreground"
                  >
                    {showToken ? (
                      <EyeOff className="size-4" aria-hidden />
                    ) : (
                      <Eye className="size-4" aria-hidden />
                    )}
                  </button>
                </div>
              </div>

              <AnimatePresence initial={false}>
                {saveProfile ? (
                  <motion.div
                    key="alias"
                    initial={{ opacity: 0, height: 0 }}
                    animate={{ opacity: 1, height: 'auto' }}
                    exit={{ opacity: 0, height: 0 }}
                    transition={{ duration: 0.2, ease: 'easeOut' }}
                    className="overflow-hidden"
                  >
                    <div className="pt-0.5">
                      <label htmlFor="profile-alias" className={LABEL_CLASS}>
                        Profile name
                      </label>
                      <input
                        id="profile-alias"
                        name="alias"
                        value={alias}
                        onChange={event => setAlias(event.target.value)}
                        placeholder="My survival server"
                        autoComplete="off"
                        className={INPUT_CLASS}
                      />
                    </div>
                  </motion.div>
                ) : null}
              </AnimatePresence>

              <div className="flex flex-wrap items-center gap-x-4 gap-y-2 pt-1">
                <ToggleSwitch
                  checked={saveProfile}
                  onChange={setSaveProfile}
                  label="Save profile"
                  icon={Save}
                />
                <ToggleSwitch
                  checked={secure}
                  onChange={setSecure}
                  label="Use wss:// (TLS)"
                  icon={LockKeyhole}
                />
              </div>

              <AnimatePresence initial={false}>
                {error ? (
                  <motion.p
                    key="error"
                    role="alert"
                    initial={{ opacity: 0, y: -4 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0 }}
                    className="flex items-start gap-2 rounded-2xl border border-danger/25 bg-danger/10 px-3 py-2.5 text-xs leading-relaxed text-danger"
                  >
                    <AlertCircle className="mt-px size-3.5 shrink-0" aria-hidden />
                    <span>{error}</span>
                  </motion.p>
                ) : null}
              </AnimatePresence>

              <button
                type="submit"
                disabled={busy}
                className="inline-flex w-full items-center justify-center gap-2 rounded-2xl bg-primary px-4 py-3 text-sm font-semibold text-primary-foreground transition-colors hover:bg-primary-strong disabled:cursor-not-allowed disabled:opacity-70"
              >
                {busy ? (
                  <Loader2 className="size-4 animate-spin" aria-hidden />
                ) : (
                  <PlugZap className="size-4" aria-hidden />
                )}
                {busy ? 'Connecting…' : 'Connect to server'}
              </button>

              {demo ? (
                <p className="flex items-start gap-2 rounded-2xl border border-border bg-surface-strong/50 px-3 py-2.5 text-[11px] leading-relaxed text-muted [@media(max-height:680px)]:hidden">
                  <Info className="mt-px size-3.5 shrink-0 text-primary" aria-hidden />
                  <span>
                    Web preview: the connection is simulated with sample players. The desktop
                    app opens the real WebSocket against the plugin.
                  </span>
                </p>
              ) : null}
            </form>
          </motion.div>

          {profiles.length > 0 ? (
            <section className="mt-4" aria-labelledby="saved-profiles-title">
              <div className="mb-2 flex items-center justify-between px-1">
                <h3
                  id="saved-profiles-title"
                  className="text-[11px] font-semibold tracking-[0.14em] text-muted uppercase"
                >
                  Saved profiles
                </h3>
                <span className="font-mono text-[11px] text-muted">{profiles.length}</span>
              </div>
              <ul className="space-y-2">
                <AnimatePresence initial={false}>
                  {profiles.map(profile => (
                    <motion.li
                      key={profile.id}
                      layout
                      initial={{ opacity: 0, y: 8 }}
                      animate={{ opacity: 1, y: 0 }}
                      exit={{ opacity: 0, scale: 0.97 }}
                      transition={{ type: 'spring', stiffness: 420, damping: 34 }}
                      className="flex items-center gap-1.5 rounded-2xl border border-border bg-surface/60 p-1.5 backdrop-blur-md transition-colors hover:border-white/15 hover:bg-surface"
                    >
                      <button
                        type="button"
                        onClick={() => fillFromProfile(profile)}
                        title="Load this profile into the form"
                        className="flex min-w-0 flex-1 items-center gap-2.5 rounded-xl px-1.5 py-1.5 text-left"
                      >
                        <span className="flex size-8 shrink-0 items-center justify-center rounded-xl bg-surface-strong text-muted">
                          <Server className="size-4" aria-hidden />
                        </span>
                        <span className="min-w-0">
                          <span className="block truncate text-[13px] font-medium">
                            {profile.name}
                          </span>
                          <span className="block truncate font-mono text-[11px] text-muted">
                            {profile.host}:{profile.port}
                            {profile.secure ? ' · wss' : ''}
                          </span>
                        </span>
                      </button>
                      <button
                        type="button"
                        onClick={() => onConnect(profile, false)}
                        disabled={busy}
                        aria-label={`Connect to ${profile.name}`}
                        title="Connect now"
                        className="flex size-8 shrink-0 items-center justify-center rounded-xl border border-primary/25 bg-primary/10 text-primary transition-colors hover:bg-primary/20 disabled:cursor-not-allowed disabled:opacity-50"
                      >
                        <ArrowRight className="size-4" aria-hidden />
                      </button>
                      <button
                        type="button"
                        onClick={() => onDeleteProfile(profile.id)}
                        aria-label={`Delete profile ${profile.name}`}
                        title="Delete profile"
                        className="flex size-8 shrink-0 items-center justify-center rounded-xl text-muted transition-colors hover:bg-danger/10 hover:text-danger"
                      >
                        <Trash2 className="size-4" aria-hidden />
                      </button>
                    </motion.li>
                  ))}
                </AnimatePresence>
              </ul>
            </section>
          ) : null}
        </div>
      </div>
    </main>
  )
}

type ToggleSwitchProps = {
  checked: boolean
  onChange: (value: boolean) => void
  label: string
  icon: LucideIcon
}

function ToggleSwitch({ checked, onChange, label, icon: Icon }: ToggleSwitchProps) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      onClick={() => onChange(!checked)}
      className="inline-flex items-center gap-2 text-xs font-medium text-muted transition-colors hover:text-foreground"
    >
      <span
        className={cn(
          'flex h-5 w-9 items-center rounded-full border p-0.5 transition-colors',
          checked ? 'border-primary/50 bg-primary/25' : 'border-border bg-surface-strong',
        )}
      >
        <span
          className={cn(
            'size-3.5 rounded-full transition-[transform,background-color] duration-200 ease-out',
            checked ? 'translate-x-4 bg-primary' : 'translate-x-0 bg-muted/70',
          )}
        />
      </span>
      <Icon className="size-3.5" aria-hidden />
      {label}
    </button>
  )
}
