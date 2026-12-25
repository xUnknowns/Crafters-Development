export type PlayerData = {
  username: string
  uuid: string
  is_premium: boolean
  is_bedrock: boolean
  is_authenticated: boolean
  first_played_ms: number
  total_playtime_sec: number
  session_start_ms: number
  ip_address: string
  country_code: string | null
  alt_accounts: string[]
}

export type ServerProfile = {
  id: string
  name: string
  host: string
  port: number
  token: string
  secure: boolean
}

export type ConnectionStatus = 'disconnected' | 'connecting' | 'connected' | 'reconnecting' | 'error'

export type ConnectionState = {
  status: ConnectionStatus
  host: string | null
  port: number | null
  attempt: number
  retry_in_ms: number | null
  message: string | null
}

export type AdminAction = 'forcelogin' | 'kick' | 'unregister' | 'ban_ip'

export type AvatarAssets = {
  headSrc: string | null
  skinSrc: string | null
}

export type PlayerFilter = 'all' | 'premium' | 'cracked' | 'pending'

export type SessionSnapshot = {
  connection: ConnectionState
  players: PlayerData[]
}

export type BridgeEvent =
  | { type: 'connection-status'; state: ConnectionState }
  | { type: 'players-sync'; players: PlayerData[] }
  | { type: 'player-join'; player: PlayerData }
  | { type: 'player-quit'; uuid: string }
  | { type: 'player-auth-update'; uuid: string; is_authenticated: boolean }

export type ToastTone = 'success' | 'error' | 'info'

export type ToastItem = {
  id: number
  title: string
  description?: string
  tone: ToastTone
}
