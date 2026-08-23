import { useEffect, useState } from "react";
import { useParams, useNavigate } from "react-router-dom";
import { closeSession, fullBody3dUrl, headSkinUrl, loadPlayer, timeAgo } from "@/lib/crafters";
import { getWorkerState, isWorkerConnected, subscribeWorker } from "@/lib/workerService";
import CachedAvatar from "@/components/CachedAvatar";
import { ArrowLeft, LogOut, Globe, KeyRound, Fingerprint, Clock, Wifi, ShieldCheck } from "lucide-react";
import { motion } from "framer-motion";
import { cn } from "@/lib/utils";

export default function PlayerDetail() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [player, setPlayer] = useState(null);
  const [loading, setLoading] = useState(true);
  const [revoking, setRevoking] = useState(false);
  const [workerState, setWorkerState] = useState(() => getWorkerState());

  useEffect(() => {
    loadPlayer(id, { onUpdate: setPlayer })
      .then((loadedPlayer) => { setPlayer(loadedPlayer); setLoading(false); })
      .catch(() => setLoading(false));
    return subscribeWorker(setWorkerState);
  }, [id]);

  const revokeSession = async () => {
    if (!player?.is_online || revoking) return;
    if (!isWorkerConnected()) {
      window.alert("An approved Worker connection is required to close a live server session.");
      return;
    }
    const confirmation = `Force close ${player.name}'s authenticated session on the Minecraft server?`;
    if (!window.confirm(confirmation)) return;
    if (!player.uuid || !player.ip_address) {
      window.alert("This player record does not contain the UUID and IP address required for a safe session close.");
      return;
    }
    setRevoking(true);
    try {
      const updated = await closeSession(player.id);
      if (updated) setPlayer(updated);
    } catch (error) {
      window.alert(error.message || "The server could not close the session.");
    } finally {
      setRevoking(false);
    }
  };

  if (loading) {
    return <div className="flex justify-center py-32"><div className="w-8 h-8 border-4 border-primary/30 border-t-primary rounded-full animate-spin" /></div>;
  }
  if (!player) {
    return <div className="px-6 py-32 text-center text-sm text-muted-foreground">Player not found.</div>;
  }

  const bodyUrl = fullBody3dUrl(player.uuid);
  const faceUrl = headSkinUrl(player.uuid);

  return (
    <div className="px-4 pt-6 space-y-5">
      <button onClick={() => navigate(-1)} className="flex items-center gap-1.5 text-sm text-muted-foreground hover:text-foreground"><ArrowLeft className="w-4 h-4" /> Back</button>

      <motion.div initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="rounded-3xl border border-border bg-gradient-to-b from-primary/10 to-card p-5 flex flex-col items-center text-center">
        <div className="relative flex items-end justify-center min-h-44 w-full">
          <CachedAvatar player={player} variant="full-256" className="h-44 max-w-full object-contain drop-shadow-2xl" />
          {bodyUrl && <img src={bodyUrl} alt={`${player.name} 3D Minecraft skin`} className="absolute h-44 max-w-full object-contain drop-shadow-2xl" onError={(event) => { event.currentTarget.hidden = true; }} />}
        </div>
        <div className="flex items-center gap-3 mt-3">
          {faceUrl && <img src={faceUrl} alt={`${player.name} Minecraft face`} className="w-12 h-12 rounded-xl border border-border bg-background" onError={(event) => { event.currentTarget.hidden = true; }} />}
          <div className="text-left"><h1 className="text-xl font-bold">{player.name}</h1><p className="text-[10px] text-muted-foreground">UUID-based Minecraft skin</p></div>
        </div>
        <div className="flex items-center gap-2 mt-3">
          <span className={cn("text-[10px] font-bold px-2 py-0.5 rounded-md", player.is_premium ? "bg-sky-500/20 text-sky-400" : "bg-muted text-muted-foreground")}>{player.is_premium ? "PREMIUM" : "NO-PREMIUM"}</span>
          {player.is_online ? <span className="flex items-center gap-1 text-[10px] font-semibold text-emerald-400"><span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />ONLINE</span> : <span className="flex items-center gap-1 text-[10px] text-muted-foreground"><span className="w-1.5 h-1.5 rounded-full bg-muted-foreground/50" />OFFLINE</span>}
        </div>
      </motion.div>

      <div className="flex items-center gap-2 rounded-xl border border-border bg-card px-3 py-2 text-[11px] text-muted-foreground">
        {workerState.status === "connected" ? <Wifi className="w-3.5 h-3.5 text-emerald-400" /> : <ShieldCheck className="w-3.5 h-3.5" />}
        <span>{workerState.status === "connected" ? "Live Worker data and server commands are enabled." : "No current plugin snapshot is available. Live commands require an approved Worker connection."}</span>
      </div>

      <div className="grid grid-cols-2 gap-3">
        <InfoTile icon={KeyRound} label="UUID" value={player.uuid || "—"} mono />
        <InfoTile icon={Fingerprint} label="Login Method" value={player.login_method || "—"} />
        <InfoTile icon={Globe} label="Current IP" value={player.ip_address || "—"} />
        <InfoTile icon={Clock} label="Last Connection" value={timeAgo(player.last_seen)} />
      </div>

      <div className="rounded-2xl border border-border bg-card p-4">
        <h2 className="text-sm font-semibold mb-3">IP Address History</h2>
        <div className="space-y-2">
          {(player.ip_history?.length ? player.ip_history : (player.ip_address ? [player.ip_address] : [])).map((ip, index) => (
            <div key={ip + index} className="flex items-center justify-between text-sm"><span className="font-mono text-xs">{ip}</span>{index === 0 && <span className="text-[10px] text-emerald-400 font-semibold">Current</span>}</div>
          ))}
          {(!player.ip_history?.length && !player.ip_address) && <p className="text-xs text-muted-foreground">No IP history.</p>}
        </div>
        <p className="text-[11px] text-muted-foreground/70 mt-3">The history shown here is the copy saved in the app's local store.</p>
      </div>

      <button onClick={revokeSession} disabled={revoking || !player.is_online || workerState.status !== "connected" || !player.uuid || !player.ip_address} className={cn("w-full flex items-center justify-center gap-2 py-3.5 rounded-2xl font-semibold text-sm transition-all", player.is_online && workerState.status === "connected" && player.uuid && player.ip_address ? "bg-destructive text-destructive-foreground active:scale-[0.99]" : "bg-card border border-border text-muted-foreground")}>
        <LogOut className="w-4 h-4" />
        {revoking ? "Closing session…" : !player.is_online ? "No Active Session" : workerState.status !== "connected" ? "Worker Approval Required" : !player.uuid || !player.ip_address ? "Missing Session Identity" : "Force Close Session"}
      </button>
    </div>
  );
}

/**
 * @param {{icon: React.ElementType, label: string, value: React.ReactNode, mono?: boolean}} props
 */
function InfoTile({ icon: Icon, label, value, mono = false }) {
  return <div className="rounded-2xl border border-border bg-card p-3"><div className="flex items-center gap-1.5 text-muted-foreground mb-1.5"><Icon className="w-3.5 h-3.5" /><span className="text-[10px] uppercase tracking-wide">{label}</span></div><p className={cn("text-xs font-medium break-all", mono && "font-mono")}>{value}</p></div>;
}
