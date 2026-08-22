import { useEffect, useState } from "react";
import { Database, Plus, Check, Trash2, HardDrive, RefreshCw, Wifi, Link2, Unplug, ShieldCheck } from "lucide-react";
import { motion, AnimatePresence } from "framer-motion";
import { useTheme } from "@/components/ThemeProvider";
import {
  clearLocalStore,
  getLocalDatabaseConfigs,
  getLocalStoreInfo,
  setLocalDatabaseConfigs,
} from "@/lib/localStore";
import { refreshDemoData } from "@/lib/crafters";
import {
  DEFAULT_SERVER_ID,
  DEFAULT_WORKER_URL,
  connectSavedWorker,
  disconnectWorker,
  getWorkerConfig,
  getWorkerState,
  pairWithWorker,
  subscribeWorker,
} from "@/lib/workerService";
import { cn } from "@/lib/utils";

const LOCAL_DB = {
  id: "local-device",
  name: "Device Local Storage",
  type: "local",
  is_active: true,
};

function withLocalDefault(configs) {
  const list = Array.isArray(configs) ? configs : [];
  const local = list.find((item) => item.id === LOCAL_DB.id) || LOCAL_DB;
  return [{ ...local, is_active: true }, ...list.filter((item) => item.id !== LOCAL_DB.id).map((item) => ({ ...item, is_active: false }))];
}

export default function Settings() {
  const [dbs, setDbs] = useState([]);
  const [loading, setLoading] = useState(true);
  const [showForm, setShowForm] = useState(false);
  const [form, setForm] = useState({ name: "", type: "local" });
  const [saving, setSaving] = useState(false);
  const [syncing, setSyncing] = useState(false);
  const [clearing, setClearing] = useState(false);
  const [storeInfo, setStoreInfo] = useState(null);
  const [workerConfig, setWorkerConfig] = useState(() => getWorkerConfig());
  const [workerState, setWorkerState] = useState(() => getWorkerState());
  const [pairingCode, setPairingCode] = useState("");
  const [connecting, setConnecting] = useState(false);
  const { theme, setTheme } = useTheme();

  const refresh = async () => {
    const configs = withLocalDefault(await getLocalDatabaseConfigs());
    await setLocalDatabaseConfigs(configs);
    setDbs(configs);
    setStoreInfo(await getLocalStoreInfo());
  };

  useEffect(() => {
    const unsubscribe = subscribeWorker(setWorkerState);
    refresh().finally(() => setLoading(false));
    return unsubscribe;
  }, []);

  useEffect(() => {
    setWorkerConfig(getWorkerConfig());
  }, [workerState.status]);

  const refreshLocalData = async () => {
    setSyncing(true);
    try {
      await refreshDemoData();
      await refresh();
    } finally {
      setSyncing(false);
    }
  };

  const connect = async () => {
    const code = pairingCode.replace(/\D/g, "").slice(0, 6);
    if (!/^\d{6}$/.test(code)) {
      setWorkerState((current) => ({ ...current, status: "error", error: "Enter the six-digit code shown by /crafterslogin pair." }));
      return;
    }
    setConnecting(true);
    try {
      await pairWithWorker({ url: workerConfig.url, serverId: workerConfig.serverId, code });
      setPairingCode("");
    } catch (error) {
      setWorkerState((current) => ({ ...current, status: "error", error: error.message }));
    } finally {
      setConnecting(false);
    }
  };

  const reconnect = async () => {
    setConnecting(true);
    try {
      await connectSavedWorker();
    } finally {
      setConnecting(false);
    }
  };

  const save = async () => {
    if (!form.name.trim()) return;
    setSaving(true);
    try {
      const configs = withLocalDefault(await getLocalDatabaseConfigs());
      const created = {
        id: `local-profile-${Date.now()}`,
        name: form.name.trim(),
        type: "local",
        is_active: false,
      };
      await setLocalDatabaseConfigs([...configs, created]);
      setForm({ name: "", type: "local" });
      setShowForm(false);
      await refresh();
    } finally {
      setSaving(false);
    }
  };

  const activate = async (id) => {
    const configs = withLocalDefault(await getLocalDatabaseConfigs()).map((item) => ({ ...item, is_active: item.id === id }));
    await setLocalDatabaseConfigs(configs);
    setDbs(configs);
  };

  const deleteConfig = async (id) => {
    if (id === LOCAL_DB.id) return;
    const configs = withLocalDefault(await getLocalDatabaseConfigs()).filter((item) => item.id !== id);
    await setLocalDatabaseConfigs(configs);
    await refresh();
  };

  const clearData = async () => {
    if (!window.confirm("Delete the cached players, servers, and local avatars saved on this device?")) return;
    setClearing(true);
    try {
      await clearLocalStore();
      await refresh();
    } finally {
      setClearing(false);
    }
  };

  return (
    <div className="px-4 pt-6 space-y-5">
      <header className="flex items-start justify-between gap-3">
        <div>
          <p className="text-xs text-muted-foreground">CraftersLogin</p>
          <h1 className="text-2xl font-bold tracking-tight">Settings</h1>
        </div>
        <button onClick={refreshLocalData} disabled={syncing} className="flex items-center gap-1.5 rounded-xl border border-border bg-card px-3 py-2 text-xs font-medium disabled:opacity-50">
          <RefreshCw className={cn("w-3.5 h-3.5", syncing && "animate-spin")} />
          {syncing ? "Refreshing" : "Refresh Local Data"}
        </button>
      </header>

      <section className="rounded-2xl border border-primary/30 bg-card p-4 space-y-3">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold">CraftersLogin Worker</h2>
            <p className="text-[11px] text-muted-foreground mt-1">The Worker relays live snapshots. Player data remains stored locally on this device.</p>
          </div>
          <StatusBadge status={workerState.status} />
        </div>

        <Field label="Worker URL" value={workerConfig.url || DEFAULT_WORKER_URL} onChange={(value) => setWorkerConfig({ ...workerConfig, url: value })} placeholder={DEFAULT_WORKER_URL} />
        <Field label="Server ID" value={workerConfig.serverId || DEFAULT_SERVER_ID} onChange={(value) => setWorkerConfig({ ...workerConfig, serverId: value })} placeholder={DEFAULT_SERVER_ID} />

        {workerState.status !== "connected" && (
          <>
            <Field label="Pairing Code" value={pairingCode} onChange={(value) => setPairingCode(value.replace(/\D/g, "").slice(0, 6))} placeholder="123456" />
            <button onClick={connect} disabled={connecting} className="w-full flex items-center justify-center gap-2 rounded-xl bg-primary px-3 py-3 text-sm font-semibold text-primary-foreground disabled:opacity-50">
              <Link2 className="w-4 h-4" />
              {connecting ? "Connecting…" : "Connect with Pairing Code"}
            </button>
            {workerConfig.token && (
              <button onClick={reconnect} disabled={connecting} className="w-full flex items-center justify-center gap-2 rounded-xl border border-border px-3 py-2.5 text-xs font-semibold disabled:opacity-50">
                <RefreshCw className={cn("w-3.5 h-3.5", connecting && "animate-spin")} /> Reconnect Saved Pairing
              </button>
            )}
          </>
        )}

        {workerState.status === "connected" && (
          <button onClick={() => disconnectWorker()} className="w-full flex items-center justify-center gap-2 rounded-xl border border-border px-3 py-2.5 text-xs font-semibold">
            <Unplug className="w-3.5 h-3.5" /> Disconnect Worker
          </button>
        )}
        {workerConfig.token && (
          <button onClick={() => disconnectWorker({ clearToken: true })} className="w-full text-xs text-destructive font-medium">Forget pairing on this device</button>
        )}
        {workerState.error && <p className="text-xs text-destructive">{workerState.error}</p>}
        <p className="flex items-center gap-1.5 text-[10px] text-muted-foreground"><ShieldCheck className="w-3.5 h-3.5" /> Pairing tokens are saved only in device preferences.</p>
      </section>

      <div className="rounded-2xl border border-border bg-card p-4">
        <h2 className="text-sm font-semibold mb-3">Local Storage Status</h2>
        <div className="grid grid-cols-2 gap-3">
          <Stat label="Saved Players" value={storeInfo?.playerCount ?? 0} />
          <Stat label="Saved Servers" value={storeInfo?.serverCount ?? 0} />
        </div>
        <div className="mt-3 flex items-center gap-2 text-[11px] text-muted-foreground">
          <Wifi className="w-3.5 h-3.5" />
          <span>{storeInfo?.lastSyncAt ? `Last local sync: ${new Date(storeInfo.lastSyncAt).toLocaleString()}` : "No local sync has been recorded yet"}</span>
        </div>
        <button onClick={clearData} disabled={clearing} className="mt-3 flex items-center gap-1.5 text-xs font-medium text-destructive disabled:opacity-50">
          <Trash2 className="w-3.5 h-3.5" />
          {clearing ? "Clearing local cache…" : "Clear local cache"}
        </button>
      </div>

      <div className="rounded-2xl border border-border bg-card p-4">
        <h2 className="text-sm font-semibold mb-3">Appearance</h2>
        <div className="flex items-center justify-between">
          <div><p className="text-sm font-medium">Theme</p><p className="text-[11px] text-muted-foreground">Saved on this device.</p></div>
          <div className="flex rounded-xl border border-border overflow-hidden">
            <button onClick={() => setTheme("dark")} className={cn("px-3 py-1.5 text-xs font-medium", theme === "dark" ? "bg-primary text-primary-foreground" : "bg-background text-muted-foreground")}>Dark</button>
            <button onClick={() => setTheme("light")} className={cn("px-3 py-1.5 text-xs font-medium", theme === "light" ? "bg-primary text-primary-foreground" : "bg-background text-muted-foreground")}>Light</button>
          </div>
        </div>
      </div>

      <div>
        <div className="flex items-center justify-between mb-1">
          <h2 className="text-sm font-semibold">Local Profiles</h2>
          <button onClick={() => setShowForm((value) => !value)} className="flex items-center gap-1 text-xs font-medium text-primary"><Plus className="w-4 h-4" /> Add</button>
        </div>
        <p className="text-xs text-muted-foreground mb-3">The interface is bundled with the app. Live data is optional and is cached locally after a Worker connection.</p>

        <AnimatePresence>
          {showForm && (
            <motion.div initial={{ opacity: 0, height: 0 }} animate={{ opacity: 1, height: "auto" }} exit={{ opacity: 0, height: 0 }} className="overflow-hidden">
              <div className="rounded-2xl border border-primary/40 bg-card p-4 space-y-3 mb-3">
                <Field label="Profile Name" value={form.name} onChange={(value) => setForm({ ...form, name: value })} placeholder="Tournament Profile" />
                <p className="text-[11px] text-muted-foreground">Profiles are local labels only. They do not create a second database connection.</p>
                <button onClick={save} disabled={saving} className="w-full py-3 rounded-xl bg-primary text-primary-foreground text-sm font-semibold disabled:opacity-50">{saving ? "Saving…" : "Save Local Profile"}</button>
              </div>
            </motion.div>
          )}
        </AnimatePresence>

        {loading ? (
          <div className="flex justify-center py-10"><div className="w-8 h-8 border-4 border-primary/30 border-t-primary rounded-full animate-spin" /></div>
        ) : (
          <div className="space-y-2.5">
            {dbs.map((item) => (
              <div key={item.id} className={cn("rounded-2xl border bg-card p-4 flex items-center gap-3", item.is_active ? "border-primary/50" : "border-border")}>
                <div className={cn("w-10 h-10 rounded-xl flex items-center justify-center", item.is_active ? "bg-primary/15 text-primary" : "bg-muted text-muted-foreground")}><HardDrive className="w-5 h-5" /></div>
                <div className="flex-1 min-w-0">
                  <div className="flex items-center gap-2"><p className="text-sm font-semibold truncate">{item.name}</p><span className="text-[9px] font-bold uppercase px-1.5 py-0.5 rounded bg-muted text-muted-foreground">LOCAL</span>{item.is_active && <span className="text-[9px] font-bold text-primary flex items-center gap-0.5"><Check className="w-3 h-3" />ACTIVE</span>}</div>
                  <p className="text-[11px] text-muted-foreground font-mono truncate">Device-local cache</p>
                </div>
                {!item.is_active && <button onClick={() => activate(item.id)} className="text-[11px] font-medium text-primary px-2 py-1 rounded-lg bg-primary/10">Activate</button>}
                {item.id !== LOCAL_DB.id && <button onClick={() => deleteConfig(item.id)} className="text-muted-foreground hover:text-destructive p-1"><Trash2 className="w-4 h-4" /></button>}
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="flex items-center gap-2 text-[11px] text-muted-foreground/70 pt-2"><Database className="w-3.5 h-3.5" /><span>UI assets and cached data stay on this device.</span></div>
    </div>
  );
}

function StatusBadge({ status }) {
  const labels = { connected: "CONNECTED", connecting: "CONNECTING", pairing: "PAIRING", error: "ERROR", disconnected: "OFFLINE" };
  return <span className={cn("text-[9px] font-bold px-2 py-1 rounded-md", status === "connected" ? "bg-emerald-500/20 text-emerald-400" : status === "error" ? "bg-destructive/20 text-destructive" : "bg-muted text-muted-foreground")}>{labels[status] || "OFFLINE"}</span>;
}

function Stat({ label, value }) {
  return <div className="rounded-xl border border-border bg-background p-3"><p className="text-xl font-bold">{value}</p><p className="text-[11px] text-muted-foreground">{label}</p></div>;
}

function Field({ label, value, onChange, placeholder }) {
  return <div><label className="text-[11px] text-muted-foreground uppercase tracking-wide">{label}</label><input type="text" value={value} onChange={(event) => onChange(event.target.value)} placeholder={placeholder} className="w-full mt-1 bg-background border border-border rounded-lg px-3 py-2.5 text-sm placeholder:text-muted-foreground/50 focus:outline-none focus:ring-2 focus:ring-primary/40" /></div>;
}
