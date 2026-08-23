import React, { useState, useEffect } from "react";
import { loadPlayers, buildConnectionFlow } from "@/lib/crafters";
import { subscribeWorker } from "@/lib/workerService";
import { PieChart, Pie, Cell, ResponsiveContainer, LineChart, Line, XAxis, YAxis, Tooltip, CartesianGrid, BarChart, Bar } from "recharts";
import { motion } from "framer-motion";

export default function Statistics() {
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
  const offline = total - online;

  const pieData = [
    { name: "Premium", value: premium, color: "hsl(255 90% 66%)" },
    { name: "No-Premium", value: noPremium, color: "hsl(240 8% 30%)" },
  ];
  const statusData = [
    { name: "Online", value: online, color: "hsl(160 64% 46%)" },
    { name: "Offline", value: offline, color: "hsl(240 8% 30%)" },
  ];
  const flow = buildConnectionFlow(players);

  const methodCounts = players.reduce((acc, p) => {
    const m = p.login_method || "Unknown";
    acc[m] = (acc[m] || 0) + 1;
    return acc;
  }, {});
  const methodData = Object.entries(methodCounts).map(([name, value]) => ({ name, value }));

  return (
    <div className="px-4 pt-6 space-y-5">
      <header>
        <p className="text-xs text-muted-foreground">CraftersLogin</p>
        <h1 className="text-2xl font-bold tracking-tight">Statistics</h1>
      </header>

      {loading ? (
        <div className="flex justify-center py-20">
          <div className="w-8 h-8 border-4 border-primary/30 border-t-primary rounded-full animate-spin" />
        </div>
      ) : (
        <>
          <motion.div initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} className="rounded-2xl border border-border bg-card p-4">
            <h2 className="text-sm font-semibold mb-1">Premium vs. No-Premium</h2>
            <div className="h-48">
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie data={pieData} dataKey="value" innerRadius={50} outerRadius={80} paddingAngle={3} stroke="none" label={({ value }) => value}>
                    {pieData.map((e, i) => <Cell key={i} fill={e.color} />)}
                  </Pie>
                  <Tooltip contentStyle={{ background: "hsl(240 10% 9%)", border: "1px solid hsl(240 8% 18%)", borderRadius: 12, fontSize: 12 }} />
                </PieChart>
              </ResponsiveContainer>
            </div>
            <div className="flex justify-center gap-4 mt-1">
              {pieData.map((e) => (
                <div key={e.name} className="flex items-center gap-1.5 text-xs">
                  <span className="w-3 h-3 rounded-full" style={{ background: e.color }} />
                  <span>{e.name}: <b>{e.value}</b></span>
                </div>
              ))}
            </div>
          </motion.div>

          <div className="rounded-2xl border border-border bg-card p-4">
            <h2 className="text-sm font-semibold mb-1">Connection Status</h2>
            <div className="h-40">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={statusData} margin={{ top: 5, right: 5, left: -20, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="hsl(240 8% 18%)" vertical={false} />
                  <XAxis dataKey="name" tick={{ fontSize: 11, fill: "hsl(240 5% 60%)" }} axisLine={false} tickLine={false} />
                  <YAxis tick={{ fontSize: 9, fill: "hsl(240 5% 60%)" }} axisLine={false} tickLine={false} width={24} />
                  <Tooltip contentStyle={{ background: "hsl(240 10% 9%)", border: "1px solid hsl(240 8% 18%)", borderRadius: 12, fontSize: 12 }} cursor={{ fill: "hsl(240 8% 14%)" }} />
                  <Bar dataKey="value" radius={[8, 8, 0, 0]}>
                    {statusData.map((e, i) => <Cell key={i} fill={e.color} />)}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>

          <div className="rounded-2xl border border-border bg-card p-4">
            <h2 className="text-sm font-semibold mb-1">Connection Flow (24h)</h2>
            <div className="h-44">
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
            <h2 className="text-sm font-semibold mb-3">Login Methods</h2>
            <div className="space-y-2">
              {methodData.map((m) => (
                <div key={m.name} className="flex items-center justify-between text-sm">
                  <span className="capitalize">{m.name}</span>
                  <span className="font-semibold">{m.value}</span>
                </div>
              ))}
              {methodData.length === 0 && <p className="text-xs text-muted-foreground">No data.</p>}
            </div>
          </div>
        </>
      )}
    </div>
  );
}