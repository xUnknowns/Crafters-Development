import React, { useState, useEffect, useMemo } from "react";
import { useNavigate } from "react-router-dom";
import { loadPlayers, timeAgo } from "@/lib/crafters";
import { subscribeWorker } from "@/lib/workerService";
import CachedAvatar from "@/components/CachedAvatar";
import { Search, X } from "lucide-react";
import { motion } from "framer-motion";
import { cn } from "@/lib/utils";

const FILTERS = [
  { key: "all", label: "All" },
  { key: "online", label: "Online" },
  { key: "offline", label: "Offline" },
  { key: "premium", label: "Premium" },
  { key: "nopremium", label: "No-Premium" },
];

export default function Users() {
  const navigate = useNavigate();
  const [players, setPlayers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState("all");

  useEffect(() => {
    const load = () => {
      setLoading(true);
      loadPlayers({ onUpdate: setPlayers }).then((p) => { setPlayers(p); setLoading(false); }).catch(() => setLoading(false));
    };
    let lastSnapshotAt = null;
    const unsubscribe = subscribeWorker((nextState) => {
      if (nextState.lastSnapshotAt && nextState.lastSnapshotAt !== lastSnapshotAt) {
        lastSnapshotAt = nextState.lastSnapshotAt;
        load();
      }
    });
    load();
    return unsubscribe;
  }, []);

  const filtered = useMemo(() => {
    return players.filter((p) => {
      if (filter === "online" && !p.is_online) return false;
      if (filter === "offline" && p.is_online) return false;
      if (filter === "premium" && !p.is_premium) return false;
      if (filter === "nopremium" && p.is_premium) return false;
      if (!query) return true;
      const q = query.toLowerCase();
      return (p.name?.toLowerCase().includes(q) || p.uuid?.toLowerCase().includes(q) || p.ip_address?.toLowerCase().includes(q));
    });
  }, [players, filter, query]);

  return (
    <div className="px-4 pt-6 space-y-4">
      <header>
        <p className="text-xs text-muted-foreground">CraftersLogin</p>
        <h1 className="text-2xl font-bold tracking-tight">Users</h1>
      </header>

      <div className="relative">
        <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-muted-foreground" />
        <input
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Search by IGN, IP, or UUID…"
          className="w-full bg-card border border-border rounded-xl pl-9 pr-9 py-3 text-sm placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-primary/40"
        />
        {query && <button onClick={() => setQuery("")} className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground"><X className="w-4 h-4" /></button>}
      </div>

      <div className="flex gap-2 overflow-x-auto -mx-4 px-4 pb-1 no-scrollbar">
        {FILTERS.map((f) => (
          <button
            key={f.key}
            onClick={() => setFilter(f.key)}
            className={cn(
              "shrink-0 px-4 py-1.5 rounded-full text-xs font-medium transition-all",
              filter === f.key ? "bg-primary text-primary-foreground" : "bg-card border border-border text-muted-foreground"
            )}
          >
            {f.label}
          </button>
        ))}
      </div>

      {loading ? (
        <div className="flex justify-center py-20">
          <div className="w-8 h-8 border-4 border-primary/30 border-t-primary rounded-full animate-spin" />
        </div>
      ) : filtered.length === 0 ? (
        <div className="text-center text-sm text-muted-foreground py-20">No users found.</div>
      ) : (
        <div className="space-y-2.5">
          {filtered.map((p, i) => (
            <motion.button
              key={p.id}
              initial={{ opacity: 0, y: 8 }}
              animate={{ opacity: 1, y: 0 }}
              transition={{ delay: Math.min(i * 0.03, 0.3) }}
              onClick={() => navigate(`/usuarios/${p.id}`)}
              className="w-full flex items-center gap-3 rounded-2xl border border-border bg-card p-3 text-left active:scale-[0.99] transition-transform"
            >
              <div className="relative">
                <CachedAvatar player={p} variant="face-64" className="w-11 h-11 rounded-xl bg-muted" />
                <span className={cn("absolute -bottom-0.5 -right-0.5 w-3 h-3 rounded-full border-2 border-card", p.is_online ? "bg-emerald-400" : "bg-muted-foreground/50")} />
              </div>
              <div className="flex-1 min-w-0">
                <div className="flex items-center gap-2">
                  <p className="text-sm font-semibold truncate">{p.name}</p>
                  <span className={cn("text-[9px] font-bold px-1.5 py-0.5 rounded-md", p.is_premium ? "bg-sky-500/20 text-sky-400" : "bg-muted text-muted-foreground")}>
                    {p.is_premium ? "PREMIUM" : "NO-PREMIUM"}
                  </span>
                </div>
                <p className="text-[11px] text-muted-foreground truncate">{p.ip_address || "—"}</p>
                <p className="text-[10px] text-muted-foreground/70">{timeAgo(p.last_seen)}</p>
              </div>
            </motion.button>
          ))}
        </div>
      )}
    </div>
  );
}