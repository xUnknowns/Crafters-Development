import { useCallback, useEffect, useRef, useState } from 'react'
import { Loader2 } from 'lucide-react'
import type {
  AdminAction,
  ConnectionState,
  PlayerData,
  PlayerFilter,
  ServerProfile,
  ToastItem,
  ToastTone,
} from '@/types'
import { bridge, IDLE_CONNECTION } from '@/lib/bridge'
import { ADMIN_ACTIONS, sortPlayers } from '@/lib/format'
import { avatarFor, useAvatars } from '@/hooks/use-avatars'
import { useNow } from '@/hooks/use-now'
import { ConnectionScreen } from '@/components/connection-screen'
import { PlayerInspector } from '@/components/player-inspector'
import { PlayerList } from '@/components/player-list'
import { Toasts } from '@/components/toasts'
import { TopBar } from '@/components/top-bar'

type ToastInput = { title: string; description?: string; tone?: ToastTone }

const EMPTY_AVATAR = { headSrc: null, skinSrc: null }

export default function App() {
  const [profiles, setProfiles] = useState<ServerProfile[]>([])
  const [connection, setConnection] = useState<ConnectionState>(IDLE_CONNECTION)
  const [players, setPlayers] = useState<PlayerData[]>([])
  const [selectedUuid, setSelectedUuid] = useState<string | null>(null)
  const [search, setSearch] = useState('')
  const [filter, setFilter] = useState<PlayerFilter>('all')
  const [toasts, setToasts] = useState<ToastItem[]>([])

  const toastSeed = useRef(0)
  const now = useNow(1000)
  const avatars = useAvatars(players)

  const pushToast = useCallback((toast: ToastInput) => {
    const id = ++toastSeed.current
    setToasts(previous => [
      ...previous.slice(-2),
      {
        id,
        title: toast.title,
        description: toast.description,
        tone: toast.tone ?? 'info',
      },
    ])
    window.setTimeout(() => {
      setToasts(previous => previous.filter(item => item.id !== id))
    }, 3800)
  }, [])

  useEffect(() => {
    const unsubscribe = bridge.subscribe(event => {
      switch (event.type) {
        case 'connection-status':
          setConnection(event.state)
          if (event.state.status === 'disconnected') setPlayers([])
          break
        case 'players-sync':
          setPlayers(event.players)
          break
        case 'player-join':
          setPlayers(previous => [
            ...previous.filter(player => player.uuid !== event.player.uuid),
            event.player,
          ])
          break
        case 'player-quit':
          setPlayers(previous => previous.filter(player => player.uuid !== event.uuid))
          break
        case 'player-auth-update':
          setPlayers(previous =>
            previous.map(player =>
              player.uuid === event.uuid
                ? { ...player, is_authenticated: event.is_authenticated }
                : player,
            ),
          )
          break
      }
    })

    let cancelled = false

    void bridge
      .getSession()
      .then(snapshot => {
        if (cancelled) return
        setConnection(snapshot.connection)
        setPlayers(snapshot.players)
      })
      .catch(error => console.warn('Could not restore the active session:', error))

    void bridge
      .loadProfiles()
      .then(list => {
        if (!cancelled) setProfiles(list)
      })
      .catch(error => console.warn('Could not load saved profiles:', error))

    return () => {
      cancelled = true
      unsubscribe()
    }
  }, [])

  useEffect(() => {
    if (players.length === 0) {
      if (selectedUuid !== null) setSelectedUuid(null)
      return
    }
    if (selectedUuid && players.some(player => player.uuid === selectedUuid)) return
    setSelectedUuid(sortPlayers(players)[0].uuid)
  }, [players, selectedUuid])

  const handleConnect = useCallback(
    async (profile: ServerProfile, save: boolean) => {
      if (save) {
        const existing = profiles.find(
          item => item.host === profile.host && item.port === profile.port,
        )
        const stored: ServerProfile = existing ? { ...profile, id: existing.id } : profile
        const next = [...profiles.filter(item => item.id !== stored.id), stored]
        setProfiles(next)
        void bridge
          .saveProfiles(next)
          .catch(error => console.warn('Could not save the server profile:', error))
      }

      try {
        await bridge.connect(profile)
      } catch (error) {
        setConnection({
          status: 'error',
          host: profile.host,
          port: profile.port,
          attempt: 0,
          retry_in_ms: null,
          message: error instanceof Error ? error.message : String(error),
        })
      }
    },
    [profiles],
  )

  const handleDeleteProfile = useCallback(
    (id: string) => {
      const next = profiles.filter(item => item.id !== id)
      setProfiles(next)
      void bridge
        .saveProfiles(next)
        .catch(error => console.warn('Could not update the profile list:', error))
    },
    [profiles],
  )

  const handleDisconnect = useCallback(() => {
    setPlayers([])
    setSelectedUuid(null)
    setSearch('')
    setFilter('all')
    void bridge.disconnect().catch(error => {
      pushToast({
        title: 'Could not close the connection',
        description: error instanceof Error ? error.message : String(error),
        tone: 'error',
      })
    })
  }, [pushToast])

  const handleAdminAction = useCallback(
    async (action: AdminAction, player: PlayerData) => {
      try {
        await bridge.sendAdminAction(action, player.uuid)
        pushToast({
          title: ADMIN_ACTIONS[action].done,
          description: `${player.username} · action sent to CraftersLogin`,
          tone: 'success',
        })
      } catch (error) {
        pushToast({
          title: 'Could not send the action',
          description: error instanceof Error ? error.message : String(error),
          tone: 'error',
        })
      }
    },
    [pushToast],
  )

  const showSession =
    connection.status === 'connected' || connection.status === 'reconnecting'
  const selectedPlayer = selectedUuid
    ? (players.find(player => player.uuid === selectedUuid) ?? null)
    : null

  return (
    <div className="app-backdrop flex h-dvh flex-col overflow-hidden text-foreground">
      <TopBar
        connection={connection}
        playerCount={players.length}
        demo={!bridge.isDesktop}
        onDisconnect={handleDisconnect}
      />

      {showSession ? (
        <>
          {connection.status === 'reconnecting' ? (
            <div
              role="status"
              className="flex items-center justify-center gap-2 border-b border-warning/20 bg-warning/10 px-4 py-2 text-xs text-warning"
            >
              <Loader2 className="size-3.5 animate-spin" aria-hidden />
              <span>
                Connection lost to {connection.host}:{connection.port}. Reconnecting
                {connection.attempt > 0 ? ` (attempt ${connection.attempt})` : ''}…
              </span>
            </div>
          ) : null}

          <main className="flex min-h-0 flex-1 flex-col md:flex-row">
            <PlayerList
              players={players}
              avatars={avatars}
              selectedUuid={selectedUuid}
              search={search}
              filter={filter}
              now={now}
              onSearchChange={setSearch}
              onFilterChange={setFilter}
              onSelect={setSelectedUuid}
            />
            <PlayerInspector
              player={selectedPlayer}
              avatar={selectedPlayer ? avatarFor(avatars, selectedPlayer.uuid) : EMPTY_AVATAR}
              now={now}
              onAdminAction={handleAdminAction}
              onNotify={pushToast}
            />
          </main>
        </>
      ) : (
        <ConnectionScreen
          profiles={profiles}
          connection={connection}
          demo={!bridge.isDesktop}
          onConnect={(profile, save) => {
            void handleConnect(profile, save)
          }}
          onDeleteProfile={handleDeleteProfile}
        />
      )}

      <Toasts
        items={toasts}
        onDismiss={id => setToasts(previous => previous.filter(item => item.id !== id))}
      />
    </div>
  )
}
