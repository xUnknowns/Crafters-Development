import type {
  AdminAction,
  AvatarAssets,
  BridgeEvent,
  ConnectionState,
  PlayerData,
  ServerProfile,
} from '@/types'
import { daysAgo } from './format'

const STORAGE_KEY = 'crafterssentinel.desktop.profiles.demo'
const MINUTE = 60_000
const HOUR = 60 * MINUTE

const IDLE_CONNECTION: ConnectionState = {
  status: 'disconnected',
  host: null,
  port: null,
  attempt: 0,
  retry_in_ms: null,
  message: null,
}

function demoAvatar(username: string): AvatarAssets {
  const id = encodeURIComponent(username)
  return {
    headSrc: `https://mc-heads.net/avatar/${id}/64`,
    skinSrc: `https://mc-heads.net/skin/${id}`,
  }
}

function randomIp(): string {
  return `185.24.${1 + Math.floor(Math.random() * 253)}.${2 + Math.floor(Math.random() * 250)}`
}

function seedPlayers(): PlayerData[] {
  const now = Date.now()
  return [
    {
      username: 'Notch',
      uuid: '069a79f4-44e9-4726-a5be-fca90e38aaf5',
      is_premium: true,
      is_bedrock: false,
      is_authenticated: true,
      first_played_ms: daysAgo(412),
      total_playtime_sec: 4 * 86400 + 2 * 3600 + 18 * 60,
      session_start_ms: now - 25 * MINUTE,
      ip_address: '185.24.112.37',
      country_code: 'ES',
      alt_accounts: [],
    },
    {
      username: 'jeb_',
      uuid: '853c80ef-3c37-49fd-aa8a-11aaad7caefa',
      is_premium: true,
      is_bedrock: false,
      is_authenticated: true,
      first_played_ms: daysAgo(690),
      total_playtime_sec: 12 * 86400 + 8 * 3600,
      session_start_ms: now - 72 * MINUTE,
      ip_address: '84.31.204.19',
      country_code: 'NL',
      alt_accounts: ['jeb_storage'],
    },
    {
      username: 'Dinnerbone',
      uuid: '61699b2e-d327-4a01-9f1e-0ea8c3f06bc6',
      is_premium: true,
      is_bedrock: false,
      is_authenticated: true,
      first_played_ms: daysAgo(238),
      total_playtime_sec: 7 * 86400 + 3 * 3600 + 42 * 60,
      session_start_ms: now - 8 * MINUTE,
      ip_address: '73.190.44.6',
      country_code: 'US',
      alt_accounts: [],
    },
    {
      username: 'SkyForge',
      uuid: 'c1f4a0b2-5d3e-4f8a-9b71-2a6c8e0d4f15',
      is_premium: true,
      is_bedrock: false,
      is_authenticated: false,
      first_played_ms: daysAgo(12),
      total_playtime_sec: 3 * 3600 + 12 * 60,
      session_start_ms: now - 45_000,
      ip_address: '91.64.180.22',
      country_code: 'DE',
      alt_accounts: [],
    },
    {
      username: 'ValeriaMC',
      uuid: '7a2b9c34-18ef-4d6a-b0c5-93e1f7d2a846',
      is_premium: false,
      is_bedrock: false,
      is_authenticated: true,
      first_played_ms: daysAgo(58),
      total_playtime_sec: 9 * 3600 + 51 * 60,
      session_start_ms: now - 33 * MINUTE,
      ip_address: '190.6.75.148',
      country_code: 'CO',
      alt_accounts: [],
    },
    {
      username: 'NoxArcher',
      uuid: 'e8d5b1a7-6c24-4f93-8e15-0b7a2c9d3e61',
      is_premium: true,
      is_bedrock: false,
      is_authenticated: true,
      first_played_ms: daysAgo(154),
      total_playtime_sec: 1 * 86400 + 6 * 3600 + 5 * 60,
      session_start_ms: now - 2 * HOUR - 5 * MINUTE,
      ip_address: '78.192.63.104',
      country_code: 'FR',
      alt_accounts: ['NoxAlt', 'NoxStorage'],
    },
    {
      username: 'LunaMine',
      uuid: 'b3a1d9f6-2e47-4c8b-a951-6f0d8c2e7b34',
      is_premium: false,
      is_bedrock: false,
      is_authenticated: false,
      first_played_ms: daysAgo(2),
      total_playtime_sec: 22 * 60,
      session_start_ms: now - 70_000,
      ip_address: '201.141.88.9',
      country_code: 'MX',
      alt_accounts: [],
    },
    {
      username: 'BedrockAlex',
      uuid: '5f0c8ad2-9b41-4e73-a6d8-1c2e7b9f0a53',
      is_premium: false,
      is_bedrock: true,
      is_authenticated: true,
      first_played_ms: daysAgo(9),
      total_playtime_sec: 5 * 3600 + 26 * 60,
      session_start_ms: now - 18 * MINUTE,
      ip_address: '62.210.71.133',
      country_code: 'GB',
      alt_accounts: [],
    },
    {
      username: 'PixelTomas',
      uuid: 'a4e9c7b0-3f18-42d6-b7e2-8c5f1a0d6b92',
      is_premium: false,
      is_bedrock: false,
      is_authenticated: false,
      first_played_ms: daysAgo(5),
      total_playtime_sec: 40 * 60 + 12,
      session_start_ms: now - 12_000,
      ip_address: '181.44.207.65',
      country_code: 'AR',
      alt_accounts: [],
    },
  ]
}

const EXTRA_PLAYERS: Array<Pick<PlayerData, 'username' | 'is_premium' | 'is_bedrock' | 'country_code'>> = [
  { username: 'ElytraKai', is_premium: true, is_bedrock: false, country_code: 'CA' },
  { username: 'MossyBrick', is_premium: false, is_bedrock: false, country_code: 'PT' },
  { username: 'RedstoneVera', is_premium: true, is_bedrock: false, country_code: 'IT' },
  { username: 'ObsidianWolf', is_premium: true, is_bedrock: false, country_code: 'SE' },
  { username: 'CraftyJuan', is_premium: false, is_bedrock: false, country_code: 'CL' },
  { username: 'BeeKeeperLu', is_premium: false, is_bedrock: true, country_code: 'BR' },
]

export function createDemoEngine(emit: (event: BridgeEvent) => void) {
  let players: PlayerData[] = []
  let connection: ConnectionState = IDLE_CONNECTION
  let generation = 0
  let connectTimer: number | null = null
  let tickTimer: number | null = null

  function setConnection(next: ConnectionState) {
    connection = next
    emit({ type: 'connection-status', state: next })
  }

  function clearTimers() {
    if (connectTimer !== null) window.clearTimeout(connectTimer)
    if (tickTimer !== null) window.clearInterval(tickTimer)
    connectTimer = null
    tickTimer = null
  }

  function emitAuthUpdate(player: PlayerData) {
    emit({ type: 'player-auth-update', uuid: player.uuid, is_authenticated: player.is_authenticated })
  }

  function joinRandomPlayer() {
    const available = EXTRA_PLAYERS.filter(extra => !players.some(p => p.username === extra.username))
    if (available.length === 0) return
    const picked = available[Math.floor(Math.random() * available.length)]
    const now = Date.now()
    const player: PlayerData = {
      username: picked.username,
      uuid: crypto.randomUUID(),
      is_premium: picked.is_premium,
      is_bedrock: picked.is_bedrock,
      is_authenticated: Math.random() < 0.45,
      first_played_ms: daysAgo(1 + Math.floor(Math.random() * 180)),
      total_playtime_sec: Math.floor(Math.random() * 6 * 3600),
      session_start_ms: now,
      ip_address: randomIp(),
      country_code: picked.country_code,
      alt_accounts: [],
    }
    players = [...players, player]
    emit({ type: 'player-join', player })
  }

  function tick() {
    if (connection.status !== 'connected') return
    if (players.length < 6) return joinRandomPlayer()

    const pending = players.filter(player => !player.is_authenticated)
    const roll = Math.random()

    if (pending.length > 0 && roll < 0.55) {
      const chosen = pending[Math.floor(Math.random() * pending.length)]
      chosen.is_authenticated = true
      emitAuthUpdate(chosen)
      return
    }

    if (roll < 0.8) return joinRandomPlayer()

    const victim = players[Math.floor(Math.random() * players.length)]
    players = players.filter(player => player.uuid !== victim.uuid)
    emit({ type: 'player-quit', uuid: victim.uuid })
  }

  async function connect(profile: ServerProfile) {
    clearTimers()
    const currentGeneration = ++generation
    setConnection({
      status: 'connecting',
      host: profile.host,
      port: profile.port,
      attempt: 0,
      retry_in_ms: null,
      message: null,
    })

    await new Promise<void>(resolve => {
      connectTimer = window.setTimeout(resolve, 650)
    })
    if (currentGeneration !== generation) return

    players = seedPlayers()
    emit({ type: 'players-sync', players })
    setConnection({
      status: 'connected',
      host: profile.host,
      port: profile.port,
      attempt: 0,
      retry_in_ms: null,
      message: null,
    })
    tickTimer = window.setInterval(tick, 9000)
  }

  function disconnect() {
    generation += 1
    clearTimers()
    players = []
    setConnection(IDLE_CONNECTION)
  }

  function sendAdminAction(action: AdminAction, targetUuid: string) {
    if (connection.status !== 'connected') {
      throw new Error('There is no active connection to the server.')
    }
    const target = players.find(player => player.uuid === targetUuid)
    if (!target) throw new Error('The player is no longer connected.')

    switch (action) {
      case 'forcelogin':
        target.is_authenticated = true
        emitAuthUpdate(target)
        break
      case 'kick':
        players = players.filter(player => player.uuid !== targetUuid)
        emit({ type: 'player-quit', uuid: targetUuid })
        break
      case 'unregister':
        target.is_authenticated = false
        target.session_start_ms = Date.now()
        emitAuthUpdate(target)
        break
      case 'ban_ip': {
        const banned = players.filter(player => player.ip_address === target.ip_address)
        players = players.filter(player => player.ip_address !== target.ip_address)
        for (const player of banned) emit({ type: 'player-quit', uuid: player.uuid })
        break
      }
    }
  }

  function loadProfiles(): ServerProfile[] {
    try {
      const raw = window.localStorage.getItem(STORAGE_KEY)
      if (raw) {
        const parsed: unknown = JSON.parse(raw)
        if (Array.isArray(parsed)) return parsed as ServerProfile[]
      }
    } catch {
      // Corrupt or unavailable storage falls through to the seeded profile.
    }
    const seeded: ServerProfile[] = [
      {
        id: 'demo-local-profile',
        name: 'Test server',
        host: 'play.craftersmc.net',
        port: 8080,
        token: 'demo-token',
        secure: false,
      },
    ]
    saveProfiles(seeded)
    return seeded
  }

  function saveProfiles(profiles: ServerProfile[]) {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(profiles))
    } catch {
      // Ignore quota / privacy mode errors in the browser demo.
    }
  }

  return {
    connect,
    disconnect,
    sendAdminAction,
    loadProfiles,
    saveProfiles,
    getAvatar: (player: Pick<PlayerData, 'username'>) => demoAvatar(player.username),
    getConnection: () => connection,
    getPlayers: () => players,
  }
}
