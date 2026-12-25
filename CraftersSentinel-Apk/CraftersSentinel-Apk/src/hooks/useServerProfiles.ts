import { useCallback, useEffect, useState } from "react";
import type { ServerProfile } from "../types/player";
import { deleteProfile, loadProfiles, saveProfile } from "../services/storage";

export function useServerProfiles() {
  const [profiles, setProfiles] = useState<ServerProfile[]>([]);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    let cancelled = false;
    void loadProfiles().then((loaded) => {
      if (cancelled) return;
      setProfiles(loaded);
      setReady(true);
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const rememberProfile = useCallback(async (profile: ServerProfile) => {
    setProfiles(await saveProfile(profile));
  }, []);

  const forgetProfile = useCallback(async (serverId: string) => {
    setProfiles(await deleteProfile(serverId));
  }, []);

  return { profiles, ready, rememberProfile, forgetProfile };
}
