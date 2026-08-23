import { useEffect, useState } from "react";

const COLORS = ["#2563eb", "#0f766e", "#7c3aed", "#be123c", "#b45309", "#475569"];

function localAvatarDataUrl(player) {
  const name = String(player?.name || "?").trim();
  const initial = name.replace(/[^A-Za-z0-9]/g, "").slice(0, 1).toUpperCase() || "?";
  const hash = [...name].reduce((total, character) => total + character.charCodeAt(0), 0);
  const requestedColor = String(player?.avatar_color || "");
  const color = /^#[0-9a-fA-F]{6}$/.test(requestedColor) ? requestedColor : COLORS[hash % COLORS.length];
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="256" height="256" viewBox="0 0 256 256"><rect width="256" height="256" rx="48" fill="${color}"/><text x="128" y="145" text-anchor="middle" font-family="Arial,sans-serif" font-size="112" font-weight="700" fill="white">${initial}</text></svg>`;
  return `data:image/svg+xml;charset=UTF-8,${encodeURIComponent(svg)}`;
}

export default function CachedAvatar({ player, variant = "face-64", className = "", alt = "" }) {
  const [src, setSrc] = useState(() => localAvatarDataUrl(player));

  useEffect(() => {
    setSrc(localAvatarDataUrl(player));
  }, [player?.id, player?.uuid, player?.avatar_color, player?.name, variant]);

  return <img src={src} alt={alt || player?.name || "Player avatar"} className={className} loading="lazy" />;
}
