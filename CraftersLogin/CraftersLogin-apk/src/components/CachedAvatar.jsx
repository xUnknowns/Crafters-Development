import { useEffect, useState } from "react";
import { localAvatarDataUrl } from "@/lib/demoData";

export default function CachedAvatar({ player, variant = "face-64", className = "", alt = "" }) {
  const [src, setSrc] = useState(() => localAvatarDataUrl(player, variant));

  useEffect(() => {
    setSrc(localAvatarDataUrl(player, variant));
  }, [player?.id, player?.uuid, player?.avatar_color, player?.name, variant]);

  return <img src={src} alt={alt || player?.name || "Player avatar"} className={className} loading="lazy" />;
}
