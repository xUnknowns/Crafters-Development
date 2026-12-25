import { useCallback, useEffect, useRef, useState } from "react";
import { Capacitor } from "@capacitor/core";
import { Directory, Filesystem } from "@capacitor/filesystem";
import { Share } from "@capacitor/share";
import { Download, Footprints, Loader2, Pause, Play, type LucideIcon } from "lucide-react";
import { IdleAnimation, SkinViewer, WalkingAnimation } from "skinview3d";
import type { PlayerData } from "../types/player";
import { buildSkinUrl, skinLookupQueries } from "../services/skin";
import { hapticTap } from "../services/haptics";

interface SkinViewer3DProps {
  player: Pick<PlayerData, "uuid" | "username" | "accountType">;
  onNotify: (message: string) => void;
}

function blobToBase64(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Unable to read the skin texture."));
    reader.onload = () => {
      const result = String(reader.result);
      resolve(result.slice(result.indexOf(",") + 1));
    };
    reader.readAsDataURL(blob);
  });
}

export default function SkinViewer3D({ player, onNotify }: SkinViewer3DProps) {
  const stageRef = useRef<HTMLDivElement>(null);
  const viewerRef = useRef<SkinViewer | null>(null);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [spinning, setSpinning] = useState(true);
  const [walking, setWalking] = useState(false);

  useEffect(() => {
    const stage = stageRef.current;
    if (!stage) return;

    let cancelled = false;
    setLoading(true);
    setFailed(false);

    // A fresh canvas per mount: a WebGL context cannot be re-created on a
    // canvas that was already bound to a disposed renderer (StrictMode remounts).
    const canvas = document.createElement("canvas");
    canvas.setAttribute("role", "img");
    canvas.setAttribute("aria-label", `3D skin preview of ${player.username}. Drag to rotate.`);
    canvas.className = "block h-full w-full cursor-grab active:cursor-grabbing";
    stage.insertBefore(canvas, stage.firstChild);

    let viewer: SkinViewer;
    try {
      viewer = new SkinViewer({
        canvas,
        width: stage.clientWidth || 320,
        height: stage.clientHeight || 292,
        fov: 42,
        zoom: 0.86,
        enableControls: true,
        animation: new IdleAnimation(),
      });
    } catch {
      canvas.remove();
      setLoading(false);
      setFailed(true);
      return;
    }

    viewer.autoRotate = true;
    viewer.autoRotateSpeed = 0.9;
    viewer.controls.enablePan = false;
    viewer.controls.enableZoom = false;
    viewer.controls.enableDamping = true;
    viewer.background = null;
    viewerRef.current = viewer;

    const observer = new ResizeObserver(() => {
      const width = stage.clientWidth;
      const height = stage.clientHeight;
      if (width > 0 && height > 0) viewer.setSize(width, height);
    });
    observer.observe(stage);

    void (async () => {
      for (const query of skinLookupQueries(player)) {
        try {
          await viewer.loadSkin(buildSkinUrl(query), { model: "auto-detect" });
          if (!cancelled) {
            setLoading(false);
            setFailed(false);
          }
          return;
        } catch {
          // Offline-mode UUIDs and Bedrock accounts are not in the Mojang database; try the next lookup.
        }
      }
      if (!cancelled) {
        setLoading(false);
        setFailed(true);
      }
    })();

    return () => {
      cancelled = true;
      observer.disconnect();
      viewerRef.current = null;
      viewer.dispose();
      canvas.remove();
    };
  }, [player.uuid, player.username, player.accountType]);

  useEffect(() => {
    const viewer = viewerRef.current;
    if (viewer) viewer.autoRotate = spinning;
  }, [spinning]);

  useEffect(() => {
    const viewer = viewerRef.current;
    if (viewer) viewer.animation = walking ? new WalkingAnimation() : new IdleAnimation();
  }, [walking]);

  const handleDownload = useCallback(async () => {
    hapticTap();
    for (const query of skinLookupQueries(player)) {
      try {
        const response = await fetch(buildSkinUrl(query));
        if (!response.ok) continue;
        const blob = await response.blob();
        const fileName = `${player.username}-skin.png`;

        if (Capacitor.isNativePlatform()) {
          const written = await Filesystem.writeFile({
            path: fileName,
            data: await blobToBase64(blob),
            directory: Directory.Cache,
          });
          await Share.share({
            title: fileName,
            files: [written.uri],
            dialogTitle: "Save or share skin texture",
          });
        } else {
          const url = URL.createObjectURL(blob);
          const link = document.createElement("a");
          link.href = url;
          link.download = fileName;
          document.body.appendChild(link);
          link.click();
          link.remove();
          URL.revokeObjectURL(url);
        }

        onNotify(`Skin texture for ${player.username} is ready.`);
        return;
      } catch {
        // Try the next lookup query.
      }
    }
    onNotify(`No skin texture was found for ${player.username}.`);
  }, [onNotify, player]);

  return (
    <div className="mt-4 overflow-hidden rounded-3xl border border-border/70 bg-surface-2/50">
      <div ref={stageRef} className="relative h-[292px] w-full touch-none">
        {loading && !failed && (
          <div className="pointer-events-none absolute inset-0 z-10 flex items-center justify-center bg-surface-2/40">
            <Loader2 className="h-5 w-5 animate-spin text-muted-foreground" aria-hidden="true" />
          </div>
        )}

        {failed && (
          <div className="absolute inset-0 z-10 flex flex-col items-center justify-center gap-1.5 px-8 text-center">
            <p className="text-sm font-medium text-foreground">3D skin preview unavailable</p>
            <p className="text-xs leading-relaxed text-muted-foreground">
              The skin texture could not be rendered on this device.
            </p>
          </div>
        )}

        {!loading && !failed && (
          <span className="pointer-events-none absolute left-3 top-3 rounded-full border border-border/70 bg-background/70 px-2.5 py-1 text-[11px] font-medium text-muted-foreground backdrop-blur">
            Drag to rotate
          </span>
        )}
      </div>

      <div className="grid grid-cols-3 gap-2 border-t border-border/60 p-3">
        <ViewerButton
          active={spinning}
          icon={spinning ? Pause : Play}
          label={spinning ? "Pause spin" : "Spin"}
          onClick={() => {
            setSpinning((value) => !value);
            hapticTap();
          }}
        />
        <ViewerButton
          active={walking}
          icon={Footprints}
          label={walking ? "Idle pose" : "Walk pose"}
          onClick={() => {
            setWalking((value) => !value);
            hapticTap();
          }}
        />
        <ViewerButton icon={Download} label="Save skin" onClick={() => void handleDownload()} />
      </div>
    </div>
  );
}

function ViewerButton({
  active,
  icon: Icon,
  label,
  onClick,
}: {
  active?: boolean;
  icon: LucideIcon;
  label: string;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={`inline-flex h-10 items-center justify-center gap-1.5 rounded-xl border px-2 text-xs font-medium transition active:scale-[0.97] ${
        active
          ? "border-primary/45 bg-primary/10 text-primary"
          : "border-border/70 bg-surface/70 text-foreground hover:border-border"
      }`}
    >
      <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
      <span className="truncate">{label}</span>
    </button>
  );
}
