import React, { useState, useEffect } from "react";
import { loadPlayers, timeAgo, buildConnectionFlow } from "@/lib/crafters";
import { subscribeWorker } from "@/lib/workerService";
import CachedAvatar from "@/components/CachedAvatar";
import { PieChart, Pie, Cell, ResponsiveContainer, LineChart, Line, XAxis, YAxis, Tooltip, CartesianGrid } from "recharts";
import { Users, Wifi, UserPlus, Crown, Clock, ShieldCheck, AlertCircle } from "lucide-react";
import { motion } from "framer-motion";

function KpiCard({ icon: Icon, label, value, sub, accent }) {
  return (
    <motion.div
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      className="rounded-2xl border border-border bg-card p-4 flex flex-col gap-2"
    >
      <div className="flex items-center justify-between">
        <div className={`w-10 h-10 rounded-xl flex items-center justify-center ${accent}`}>
          <Icon className="w-5 h-5" />
        </div>
      </div>
      <div>
        <p className="text-2xl font-bold tracking-tight">{value}</p>
        <p className="text-xs text-muted-foreground mt-0.5">{label}</p>
        {sub && <p className="text-[11px] text-muted-foreground/80 mt-1">{sub}</p>}
      </div>
    </motion.div>
  );
}

export default function Dashboard() {
  const [players, setPlayers] = useState([]);
  const [loading, setLoading] = useState(true);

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

  const total = players.length;
  const premium = players.filter((p) => p.is_premium).length;
  const noPremium = total - premium;
  const online = players.filter((p) => p.is_online).length;
  const onlineAuth = players.filter((p) => p.is_online && p.is_authenticated).length;
  const onlinePending = online - onlineAuth;
  const premiumPct = total ? Math.round((premium / total) * 100) : 0;

  const today = new Date(); today.setHours(0, 0, 0, 0);
  const weekAgo = new Date(today.getTime() - 7 * 86400000);
  const monthAgo = new Date(today.getTime() - 30 * 86400000);
  const newToday = players.filter((p) => p.created_date && new Date(p.created_date) >= today).length;
  const newWeek = players.filter((p) => p.created_date && new Date(p.created_date) >= weekAgo).length;
  const newMonth = players.filter((p) => p.created_date && new Date(p.created_date) >= monthAgo).length;

  const pieData = [
    { name: "Premium", value: premium, color: "hsl(255 90% 66%)" },
    { name: "No-Premium", value: noPremium, color: "hsl(240 8% 30%)" },
  ];
  const flow = buildConnectionFlow(players);

  return (
    <div className="px-4 pt-6 space-y-5">
      <header className="flex items-center justify-between">
        <div>
          <p className="text-xs text-muted-foreground">CraftersLogin</p>
          <h1 className="text-2xl font-bold tracking-tight">Dashboard</h1>
        </div>
        <div className="w-10 h-10 rounded-full bg-primary/15 flex items-center justify-center">
          <ShieldCheck className="w-5 h-5 text-primary" />
        </div>
      </header>

      {loading ? (
        <div className="flex justify-center py-20">
          <div className="w-8 h-8 border-4 border-primary/30 border-t-primary rounded-full animate-spin" />
        </div>
      ) : (
        <>
          <div className="grid grid-cols-2 gap-3">
            <KpiCard icon={Users} label="Total Registered" value={total} sub={`${premium} Premium · ${noPremium} No-Premium`} accent="bg-primary/15 text-primary" />
            <KpiCard icon={Wifi} label="Connected Users" value={online} sub={`${onlineAuth} Authenticated · ${onlinePending} Pending`} accent="bg-emerald-500/15 text-emerald-400" />
            <KpiCard icon={UserPlus} label="New Registrations" value={newToday} sub={`Today · ${newWeek} this week · ${newMonth} this month`} accent="bg-sky-500/15 text-sky-400" />
            <KpiCard icon={Crown} label="Premium Percentage" value={`${premiumPct}%`} sub={`${premium} of ${total} accounts`} accent="bg-amber-500/15 text-amber-400" />
          </div>

          <div className="rounded-2xl border border-border bg-card p-4">
            <h2 className="text-sm font-semibold mb-1">Premium vs. No-Premium</h2>
            <p className="text-xs text-muted-foreground mb-3">Registered account distribution</p>
            <div className="flex items-center gap-3">
              <div className="relative w-32 h-32 shrink-0">
                <ResponsiveContainer width="100%" height="100%">
                  <PieChart>
                    <Pie data={pieData} dataKey="value" innerRadius={38} outerRadius={60} paddingAngle={3} stroke="none">
                      {pieData.map((e, i) => <Cell key={i} fill={e.color} />)}
                    </Pie>
                  </PieChart>
                </ResponsiveContainer>
                <div className="absolute inset-0 flex flex-col items-center justify-center">
                  <span className="text-lg font-bold">{total}</span>
                  <span className="text-[10px] text-muted-foreground">Total</span>
                </div>
              </div>
              <div className="flex-1 space-y-2">
                {pieData.map((e) => (
                  <div key={e.name} className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                      <span className="w-3 h-3 rounded-full" style={{ background: e.color }} />
                      <span className="text-sm">{e.name}</span>
                    </div>
                    <span className="text-sm font-medium">{e.value}</span>
                  </div>
                ))}
              </div>
            </div>
          </div>

          <div className="rounded-2xl border border-border bg-card p-4">
            <h2 className="text-sm font-semibold mb-1">Connection Flow</h2>
            <p className="text-xs text-muted-foreground mb-3">Last 24 hours</p>
            <div className="h-40">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={flow} margin={{ top: 5, right: 5, left: -20, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="hsl(240 8% 18%)" vertical={false} />
                  <XAxis dataKey="hora" tick={{ fontSize: 9, fill: "hsl(240 5% 60%)" }} interval={3} axisLine={false} tickLine={false} />
                  <YAxis tick={{ fontSize: 9, fill: "hsl(240 5% 60%)" }} axisLine={false} tickLine={false} width={24} />
                  <Tooltip contentStyle={{ background: "hsl(240 10% 9%)", border: "1px solid hsl(240 8% 18%)", borderRadius: 12, fontSize: 12 }} labelStyle={{ color: "hsl(240 5% 60%)" }} />
                  <Line type="monotone" dataKey="conexiones" stroke="hsl(255 90% 66%)" strokeWidth={2.5} dot={false} activeDot={{ r: 4 }} />
                </LineChart>
              </ResponsiveContainer>
            </div>
          </div>

          <div className="rounded-2xl border border-border bg-card p-4">
            <h2 className="text-sm font-semibold mb-3">Recent Activity</h2>
            <div className="space-y-2.5">
              {players.slice(0, 5).map((p) => (
                <div key={p.id} className="flex items-center gap-3">
                  <CachedAvatar player={p} variant="face-32" className="w-8 h-8 rounded-lg bg-muted" />
                  <div className="flex-1 min-w-0">
                    <p className="text-sm font-medium truncate">{p.name}</p>
                    <p className="text-[11px] text-muted-foreground flex items-center gap-1"><Clock className="w-3 h-3" />{timeAgo(p.last_seen)}</p>
                  </div>
                  {p.is_online
                    ? <span className="flex items-center gap-1 text-[10px] font-semibold text-emerald-400"><span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />ONLINE</span>
                    : <span className="flex items-center gap-1 text-[10px] text-muted-foreground"><span className="w-1.5 h-1.5 rounded-full bg-muted-foreground/50" />OFFLINE</span>}
                </div>
              ))}
              {players.length === 0 && <div className="flex items-center gap-2 text-sm text-muted-foreground"><AlertCircle className="w-4 h-4" />No players registered yet.</div>}
            </div>
          </div>
        </>
      )}
    </div>
  );
}