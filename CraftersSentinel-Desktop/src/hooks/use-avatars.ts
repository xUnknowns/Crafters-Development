import { useEffect, useMemo, useState } from 'react'
import type { AvatarAssets, PlayerData } from '@/types'
import { bridge } from '@/lib/bridge'

const EMPTY_AVATAR: AvatarAssets = { headSrc: null, skinSrc: null }

/** Loads cached heads/skins for every online player, keyed by UUID. */
export function useAvatars(players: PlayerData[]): Record<string, AvatarAssets> {
  const [avatars, setAvatars] = useState<Record<string, AvatarAssets>>({})

  const rosterKey = useMemo(
    () =>
      players
        .map(
          player =>
            `${player.uuid}:${player.username}:${player.is_premium ? 'p' : 'c'}:${player.is_bedrock ? 'b' : 'j'}`,
        )
        .join('|'),
    [players],
  )

  useEffect(() => {
    let cancelled = false
    const pending = players.filter(player => !avatars[player.uuid])
    if (pending.length === 0) return

    void Promise.all(
      pending.map(async player => [player.uuid, await bridge.getAvatar(player)] as const),
    ).then(entries => {
      if (cancelled) return
      setAvatars(previous => {
        const next = { ...previous }
        for (const [uuid, assets] of entries) next[uuid] = assets
        return next
      })
    })

    return () => {
      cancelled = true
    }
    // The roster key captures every identity field that affects the asset lookup.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rosterKey])

  return avatars
}

export function avatarFor(
  avatars: Record<string, AvatarAssets>,
  uuid: string,
): AvatarAssets {
  return avatars[uuid] ?? EMPTY_AVATAR
}
