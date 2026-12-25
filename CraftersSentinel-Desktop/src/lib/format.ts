import type { AdminAction, PlayerData } from '@/types'

const DAY_MS = 24 * 60 * 60 * 1000

const dateFormatter = new Intl.DateTimeFormat('en', { day: '2-digit', month: 'short', year: 'numeric' })
const timeFormatter = new Intl.DateTimeFormat('en', { hour: '2-digit', minute: '2-digit' })

export function formatPlaytime(totalSeconds: number): string {
  const seconds = Math.max(0, Math.floor(totalSeconds))
  const days = Math.floor(seconds / 86400)
  const hours = Math.floor((seconds % 86400) / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)

  if (days > 0) return `${days} d ${hours} h`
  if (hours > 0) return `${hours} h ${minutes} min`
  if (minutes > 0) return `${minutes} min`
  return `${seconds} s`
}

export function formatClock(totalSeconds: number): string {
  const seconds = Math.max(0, Math.floor(totalSeconds))
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  const secs = seconds % 60
  const mm = String(minutes).padStart(2, '0')
  const ss = String(secs).padStart(2, '0')
  return hours > 0 ? `${hours}:${mm}:${ss}` : `${mm}:${ss}`
}

export function sessionSeconds(player: PlayerData, now: number): number {
  if (player.session_start_ms <= 0) return 0
  return Math.max(0, (now - player.session_start_ms) / 1000)
}

export function formatFirstPlayed(timestampMs: number): string {
  if (!timestampMs) return 'No record'
  const date = new Date(timestampMs)
  return `${dateFormatter.format(date)} · ${timeFormatter.format(date)}`
}

export function formatCountry(countryCode: string | null): string {
  if (!countryCode) return 'Unknown'
  const code = countryCode.toUpperCase()
  try {
    const names = new Intl.DisplayNames(['en'], { type: 'region' })
    return names.of(code) ?? code
  } catch {
    return code
  }
}

export function maskIp(ipAddress: string): string {
  if (!ipAddress) return '—'
  return ipAddress.replace(/[0-9a-zA-Z]/g, '•')
}

export const ADMIN_ACTIONS: Record<AdminAction, { label: string; done: string }> = {
  forcelogin: { label: 'Force login', done: 'Login forced' },
  kick: { label: 'Kick', done: 'Player kicked' },
  unregister: { label: 'Reset password', done: 'Password reset' },
  ban_ip: { label: 'Ban IP', done: 'IP banned' },
}

export function sortPlayers(players: PlayerData[]): PlayerData[] {
  return [...players].sort((a, b) => {
    if (a.is_authenticated !== b.is_authenticated) return a.is_authenticated ? 1 : -1
    return a.username.localeCompare(b.username, 'en', { sensitivity: 'base' })
  })
}

export function matchesFilter(player: PlayerData, filter: 'all' | 'premium' | 'cracked' | 'pending'): boolean {
  switch (filter) {
    case 'premium':
      return player.is_premium
    case 'cracked':
      return !player.is_premium && !player.is_bedrock
    case 'pending':
      return !player.is_authenticated
    default:
      return true
  }
}

export function matchesQuery(player: PlayerData, query: string): boolean {
  const needle = query.trim().toLowerCase()
  if (!needle) return true
  const compact = needle.replace(/-/g, '')
  return (
    player.username.toLowerCase().includes(needle) ||
    player.uuid.toLowerCase().includes(needle) ||
    player.uuid.toLowerCase().replace(/-/g, '').includes(compact)
  )
}

export function newProfileId(): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) return crypto.randomUUID()
  return `profile-${Math.random().toString(36).slice(2)}-${Date.now()}`
}

export function daysAgo(days: number): number {
  return Date.now() - days * DAY_MS
}
