import type {
  AdminAction,
  AvatarAssets,
  BridgeEvent,
  ConnectionState,
  PlayerData,
  ServerProfile,
  SessionSnapshot,
} from '@/types'
import { createDemoEngine } from './demo'

export const isTauriRuntime =
  typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window

type Subscriber = (event: BridgeEvent) => void

const subscribers = new Set<Subscriber>()
const avatarCache = new Map<string, Promise<AvatarAssets>>()

let tauriListenersAttached = false

function emitToSubscribers(event: BridgeEvent) {
  for (const subscriber of subscribers) subscriber(event)
}

const demo = createDemoEngine(emitToSubscribers)

async function attachTauriListeners() {
  try {
    const { listen } = await import('@tauri-apps/api/event')
    await Promise.all([
      listen<PlayerData[]>('players-sync', event =>
        emitToSubscribers({ type: 'players-sync', players: event.payload }),
      ),
      listen<PlayerData>('player-join', event =>
        emitToSubscribers({ type: 'player-join', player: event.payload }),
      ),
      listen<{ uuid: string }>('player-quit', event =>
        emitToSubscribers({ type: 'player-quit', uuid: event.payload.uuid }),
      ),
      listen<{ uuid: string; is_authenticated: boolean }>('player-auth-update', event =>
        emitToSubscribers({
          type: 'player-auth-update',
          uuid: event.payload.uuid,
          is_authenticated: event.payload.is_authenticated,
        }),
      ),
      listen<ConnectionState>('connection-status', event =>
        emitToSubscribers({ type: 'connection-status', state: event.payload }),
      ),
    ])
  } catch (error) {
    tauriListenersAttached = false
    console.error('Could not register Tauri events:', error)
  }
}

function subscribe(handler: Subscriber): () => void {
  subscribers.add(handler)
  if (isTauriRuntime && !tauriListenersAttached) {
    tauriListenersAttached = true
    void attachTauriListeners()
  }
  return () => {
    subscribers.delete(handler)
  }
}

async function connect(profile: ServerProfile): Promise<void> {
  if (isTauriRuntime) {
    const { invoke } = await import('@tauri-apps/api/core')
    await invoke('connect_server', { profile })
    return
  }
  await demo.connect(profile)
}

async function disconnect(): Promise<void> {
  if (isTauriRuntime) {
    const { invoke } = await import('@tauri-apps/api/core')
    await invoke('disconnect_server')
    return
  }
  demo.disconnect()
}

async function getSession(): Promise<SessionSnapshot> {
  if (isTauriRuntime) {
    const { invoke } = await import('@tauri-apps/api/core')
    return invoke<SessionSnapshot>('get_session')
  }
  return { connection: demo.getConnection(), players: demo.getPlayers() }
}

async function sendAdminAction(action: AdminAction, targetUuid: string): Promise<void> {
  if (isTauriRuntime) {
    const { invoke } = await import('@tauri-apps/api/core')
    await invoke('send_admin_action', { action, targetUuid })
    return
  }
  demo.sendAdminAction(action, targetUuid)
}

async function loadProfiles(): Promise<ServerProfile[]> {
  if (isTauriRuntime) {
    const { invoke } = await import('@tauri-apps/api/core')
    return invoke<ServerProfile[]>('load_profiles')
  }
  return demo.loadProfiles()
}

async function saveProfiles(profiles: ServerProfile[]): Promise<void> {
  if (isTauriRuntime) {
    const { invoke } = await import('@tauri-apps/api/core')
    await invoke('save_profiles', { profiles })
    return
  }
  demo.saveProfiles(profiles)
}

type CachedAvatarPayload = {
  head_path: string
  skin_path: string
  skin_data_url: string
}

type AvatarSubject = Pick<PlayerData, 'uuid' | 'username' | 'is_premium' | 'is_bedrock'>

async function resolveAvatar(subject: AvatarSubject): Promise<AvatarAssets> {
  if (!isTauriRuntime) return demo.getAvatar(subject)

  try {
    const { invoke, convertFileSrc } = await import('@tauri-apps/api/core')
    const cached = await invoke<CachedAvatarPayload>('get_cached_avatar', {
      uuid: subject.uuid,
      username: subject.username,
      isPremium: subject.is_premium,
      isBedrock: subject.is_bedrock,
    })
    return {
      headSrc: cached.head_path ? convertFileSrc(cached.head_path) : null,
      skinSrc:
        cached.skin_data_url ||
        (cached.skin_path ? convertFileSrc(cached.skin_path) : null),
    }
  } catch (error) {
    console.warn('Local cache unavailable, using mc-heads.net directly:', error)
    return demo.getAvatar(subject)
  }
}

function getAvatar(subject: AvatarSubject): Promise<AvatarAssets> {
  const key = `${subject.uuid}:${subject.username}:${subject.is_premium ? 'p' : 'c'}:${subject.is_bedrock ? 'b' : 'j'}`
  const cached = avatarCache.get(key)
  if (cached) return cached

  const task = resolveAvatar(subject).catch<AvatarAssets>(() => ({
    headSrc: null,
    skinSrc: null,
  }))
  avatarCache.set(key, task)
  return task
}

export const bridge = {
  isDesktop: isTauriRuntime,
  subscribe,
  connect,
  disconnect,
  getSession,
  sendAdminAction,
  loadProfiles,
  saveProfiles,
  getAvatar,
}

export const IDLE_CONNECTION: ConnectionState = {
  status: 'disconnected',
  host: null,
  port: null,
  attempt: 0,
  retry_in_ms: null,
  message: null,
}
