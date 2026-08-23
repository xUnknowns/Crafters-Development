import { useEffect, useState } from "react";
import { Database, Plus, Check, Trash2, HardDrive, RefreshCw, Wifi, Unplug, ShieldCheck } from "lucide-react";
import { motion, AnimatePresence } from "framer-motion";
import { useTheme } from "@/components/ThemeProvider";
import {
  clearLocalStore,
  getLocalDatabaseConfigs,
  getLocalStoreInfo,
  setLocalDatabaseConfigs,
} from "@/lib/localStore";
import { refreshLocalData } from "@/lib/crafters";
import { disconnectWorker, getWorkerState, subscribeWorker } from "@/lib/workerService";
import { cn } from "@/lib/utils";
import MigrationWizard from "@/components/MigrationWizard";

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
  const [workerState, setWorkerState] = useState(() => getWorkerState());
  const { theme, setTheme } = useTheme();
  const [migrationOldDb, setMigrationOldDb] = useState(null);
  const [migrationNewDb, setMigrationNewDb] = useState(null);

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


  const reloadLocalCache = async () => {
    setSyncing(true);
    try {
      await refreshLocalData();
      await refresh();
    } finally {
      setSyncing(false);
    }
  };


  const save = async () => {
    if (!form.name.trim()) return;
    
    const activeDb = dbs.find(d => d.is_active) || LOCAL_DB;
    
    const created = {
      id: `db-profile-${Date.now()}`,
      name: form.name.trim(),
      type: form.type,
      config: { ...form },
      is_active: false,
    };
    
    setMigrationOldDb(activeDb);
    setMigrationNewDb(created);
  };

  const handleMigrationComplete = async () => {
    setSaving(true);
    try {
      const configs = withLocalDefault(await getLocalDatabaseConfigs());
      
      // Delete old active db if it was not the default LOCAL_DB
      const filteredConfigs = configs.filter(c => c.id !== migrationOldDb.id || c.id === LOCAL_DB.id);
      
      // Add the new one and make it active
      const finalConfigs = [...filteredConfigs, migrationNewDb].map(c => ({
        ...c,
        is_active: c.id === migrationNewDb.id
      }));
      
      await setLocalDatabaseConfigs(finalConfigs);
      setForm({ name: "", type: "local" });
      setShowForm(false);
      setMigrationOldDb(null);
      setMigrationNewDb(null);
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
        <button onClick={reloadLocalCache} disabled={syncing} className="flex items-center gap-1.5 rounded-xl border border-border bg-card px-3 py-2 text-xs font-medium disabled:opacity-50">
          <RefreshCw className={cn("w-3.5 h-3.5", syncing && "animate-spin")} />
          {syncing ? "Refreshing" : "Refresh Local Data"}
        </button>
      </header>

      <section className="rounded-2xl border border-primary/30 bg-card p-4 space-y-3">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold">Live server connection</h2>
            <p className="text-[11px] text-muted-foreground mt-1">The endpoint is built into the app. Live data appears only after the plugin approves this device.</p>
          </div>
          <StatusBadge status={workerState.status} />
        </div>
        <div className="rounded-xl border border-border bg-background p-3 text-[11px] text-muted-foreground">
          <p className="font-medium text-foreground">Server: {workerState.serverId || "N/A"}</p>
          <p className="mt-1">Last snapshot: {workerState.lastSnapshotAt ? new Date(workerState.lastSnapshotAt).toLocaleString() : "N/A"}</p>
        </div>
        {workerState.status === "connected" && (
          <button onClick={() => disconnectWorker()} className="w-full flex items-center justify-center gap-2 rounded-xl border border-border px-3 py-2.5 text-xs font-semibold">
            <Unplug className="w-3.5 h-3.5" /> Sign out from server
          </button>
        )}
        {workerState.error && <p className="text-xs text-destructive">{workerState.error}</p>}
        <p className="flex items-center gap-1.5 text-[10px] text-muted-foreground"><ShieldCheck className="w-3.5 h-3.5" /> Authentication is approved by the CraftersLogin plugin.</p>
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
            <button onClick={() => setTheme("system")} className={cn("px-3 py-1.5 text-xs font-medium", theme === "system" ? "bg-primary text-primary-foreground" : "bg-background text-muted-foreground")}>System</button>
            <button onClick={() => setTheme("dark")} className={cn("px-3 py-1.5 text-xs font-medium", theme === "dark" ? "bg-primary text-primary-foreground" : "bg-background text-muted-foreground")}>Dark</button>
            <button onClick={() => setTheme("light")} className={cn("px-3 py-1.5 text-xs font-medium", theme === "light" ? "bg-primary text-primary-foreground" : "bg-background text-muted-foreground")}>Light</button>
          </div>
        </div>
      </div>

      <div>
        <div className="flex items-center justify-between mb-1">
          <h2 className="text-sm font-semibold">Databases</h2>
          <button onClick={() => setShowForm((value) => !value)} className="flex items-center gap-1 text-xs font-medium text-primary"><Plus className="w-4 h-4" /> Add</button>
        </div>
        <p className="text-xs text-muted-foreground mb-3">Configure local or remote databases to store your players, servers, and app settings.</p>

        <AnimatePresence>
          {showForm && (
            <motion.div initial={{ opacity: 0, height: 0 }} animate={{ opacity: 1, height: "auto" }} exit={{ opacity: 0, height: 0 }} className="overflow-hidden">
              <div className="rounded-2xl border border-primary/40 bg-card p-4 space-y-3 mb-3">
                <Field label="Profile Name" value={form.name} onChange={(value) => setForm({ ...form, name: value })} placeholder="My Database" />
                
                <div>
                  <label className="text-[11px] text-muted-foreground uppercase tracking-wide">Database Type</label>
                  <select 
                    value={form.type} 
                    onChange={(e) => setForm({ ...form, type: e.target.value })}
                    className="w-full mt-1 bg-background border border-border rounded-lg px-3 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-primary/40"
                  >
                    <option value="local">Local Storage (This Device)</option>
                    <option value="firebase">Firebase (Cloud Firestore)</option>
                    <option value="supabase">Supabase</option>
                  </select>
                </div>

                {form.type === "firebase" && (
                  <div className="space-y-3 border-t border-border pt-3">
                    <Field label="Project ID" value={form.projectId || ""} onChange={(v) => setForm({ ...form, projectId: v })} placeholder="your-project-id" />
                    <Field label="Web API Key" value={form.apiKey || ""} onChange={(v) => setForm({ ...form, apiKey: v })} placeholder="AIzaSy..." />
                  </div>
                )}

                {form.type === "supabase" && (
                  <div className="space-y-3 border-t border-border pt-3">
                    <Field label="Project URL" value={form.url || ""} onChange={(v) => setForm({ ...form, url: v })} placeholder="https://xyz.supabase.co" />
                    <Field label="Anon Key" value={form.key || ""} onChange={(v) => setForm({ ...form, key: v })} placeholder="eyJhbGciOiJIUzI1Ni..." />
                  </div>
                )}

                <p className="text-[11px] text-muted-foreground">Adding a new database will migrate all existing data from your active database into the new one, and then delete the old one.</p>
                <button onClick={save} disabled={saving} className="w-full py-3 rounded-xl bg-primary text-primary-foreground text-sm font-semibold disabled:opacity-50">{saving ? "Saving…" : "Save and Migrate"}</button>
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
                <div className={cn("w-10 h-10 rounded-xl flex items-center justify-center", item.is_active ? "bg-primary/15 text-primary" : "bg-muted text-muted-foreground")}><Database className="w-5 h-5" /></div>
                <div className="flex-1 min-w-0">
                  <div className="flex items-center gap-2"><p className="text-sm font-semibold truncate">{item.name}</p><span className="text-[9px] font-bold uppercase px-1.5 py-0.5 rounded bg-muted text-muted-foreground">{item.type}</span>{item.is_active && <span className="text-[9px] font-bold text-primary flex items-center gap-0.5"><Check className="w-3 h-3" />ACTIVE</span>}</div>
                  <p className="text-[11px] text-muted-foreground font-mono truncate">{item.type === "local" ? "Device-local cache" : "Remote Database"}</p>
                </div>
                {!item.is_active && <button onClick={() => activate(item.id)} className="text-[11px] font-medium text-primary px-2 py-1 rounded-lg bg-primary/10">Activate</button>}
                {item.id !== LOCAL_DB.id && <button onClick={() => deleteConfig(item.id)} className="text-muted-foreground hover:text-destructive p-1"><Trash2 className="w-4 h-4" /></button>}
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="flex items-center gap-2 text-[11px] text-muted-foreground/70 pt-2"><Database className="w-3.5 h-3.5" /><span>UI assets and cached data stay on this device.</span></div>
      
      {migrationNewDb && (
        <MigrationWizard 
          oldDb={migrationOldDb}
          newDb={migrationNewDb}
          onComplete={handleMigrationComplete}
          onCancel={() => { setMigrationNewDb(null); setMigrationOldDb(null); }}
        />
      )}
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
