import React, { useState, useEffect } from "react";
import { motion } from "framer-motion";
import { Trash2, AlertTriangle, Check, Loader2, X, Database, Eraser } from "lucide-react";
import { cn } from "@/lib/utils";

const PURGE_STEPS = [
  { key: "scan", label: "Scanning for information traces", desc: "Identifying residual data and records." },
  { key: "purge", label: "Purging residual data", desc: "Removing all information traces from the database." },
  { key: "verify", label: "Verifying that no traces remain", desc: "Confirming that the database is completely clean." },
  { key: "remove", label: "Removing database connection", desc: "Removing the database from the list." },
];

export default function DeleteDatabaseFlow({ db, onCancel, onComplete }) {
  const [phase, setPhase] = useState("confirm");
  const [progress, setProgress] = useState(0);
  const [currentStep, setCurrentStep] = useState(0);

  useEffect(() => {
    if (phase !== "purging") return;
    const totalDuration = 2000 * PURGE_STEPS.length;
    let progressVal = 0;
    const tick = setInterval(() => {
      progressVal += 100 / (totalDuration / 40);
      if (progressVal >= 100) {
        progressVal = 100;
        clearInterval(tick);
        setProgress(100);
        setTimeout(() => onComplete(db.id), 350);
        return;
      }
      setProgress(progressVal);
      setCurrentStep(Math.min(PURGE_STEPS.length - 1, Math.floor((progressVal / 100) * PURGE_STEPS.length)));
    }, 40);
    return () => clearInterval(tick);
  }, [phase, db.id, onComplete]);

  const startPurge = () => setPhase("purging");

  return (
    <div className="fixed inset-0 z-[100] bg-background/95 backdrop-blur-md flex items-center justify-center p-4">
      <motion.div
        initial={{ opacity: 0, scale: 0.96, y: 10 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        className="w-full max-w-md rounded-3xl border border-border bg-card p-6"
      >
        {phase === "confirm" ? (
          <>
            <div className="flex items-center gap-3 mb-3">
              <div className="w-11 h-11 rounded-xl bg-destructive/15 flex items-center justify-center">
                <AlertTriangle className="w-5 h-5 text-destructive" />
              </div>
              <div>
                <h2 className="text-base font-bold">Delete database?</h2>
                <p className="text-xs text-muted-foreground">This action cannot be undone.</p>
              </div>
            </div>

            <div className="rounded-xl border border-border bg-background p-3 mb-4">
              <p className="text-sm font-semibold truncate">{db.name}</p>
              <p className="text-[11px] text-muted-foreground font-mono truncate">
                {db.type === "local" ? "Local database" : `${db.host}:${db.port}/${db.database_name}`}
              </p>
            </div>

            <div className="flex items-start gap-2 mb-5 p-3 rounded-xl bg-amber-500/10 border border-amber-500/20">
              <Eraser className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
              <p className="text-[11px] text-amber-300/90">
                Before deleting it, all information stored in this database will be purged so no residual data remains.
              </p>
            </div>

            <div className="flex gap-2">
              <button
                onClick={onCancel}
                className="flex-1 py-3 rounded-xl border border-border bg-background text-sm font-medium flex items-center justify-center gap-1.5"
              >
                <X className="w-4 h-4" /> Cancel
              </button>
              <button
                onClick={startPurge}
                className="flex-1 py-3 rounded-xl bg-destructive text-destructive-foreground text-sm font-semibold flex items-center justify-center gap-1.5"
              >
                <Trash2 className="w-4 h-4" /> Yes, delete
              </button>
            </div>
          </>
        ) : (
          <>
            <div className="flex items-center gap-3 mb-1">
              <div className="w-11 h-11 rounded-xl bg-destructive/15 flex items-center justify-center">
                <Database className="w-5 h-5 text-destructive" />
              </div>
              <div>
                <h2 className="text-base font-bold">Purging and deleting</h2>
                <p className="text-xs text-muted-foreground">Limpiando <span className="text-destructive font-medium">{db.name}</span></p>
              </div>
            </div>

            <div className="mt-5 mb-2">
              <div className="flex items-center justify-between text-[11px] text-muted-foreground mb-1.5">
                <span>Progress</span>
                <span>{Math.round(progress)}%</span>
              </div>
              <div className="h-2 rounded-full bg-muted overflow-hidden">
                <motion.div
                  className="h-full rounded-full bg-destructive"
                  style={{ width: `${progress}%` }}
                  transition={{ duration: 0.1 }}
                />
              </div>
            </div>

            <div className="space-y-3 mt-5">
              {PURGE_STEPS.map((step, i) => {
                const done = i < currentStep;
                const active = i === currentStep;
                return (
                  <div key={step.key} className="flex items-start gap-3">
                    <div className={cn(
                      "w-7 h-7 rounded-full flex items-center justify-center shrink-0 transition-colors",
                      done ? "bg-destructive text-destructive-foreground" : active ? "bg-destructive/15 text-destructive" : "bg-muted text-muted-foreground"
                    )}>
                      {done ? <Check className="w-4 h-4" /> : active ? <Loader2 className="w-4 h-4 animate-spin" /> : <span className="text-[11px] font-semibold">{i + 1}</span>}
                    </div>
                    <div className="flex-1 min-w-0">
                      <p className={cn("text-sm font-medium", done || active ? "text-foreground" : "text-muted-foreground")}>{step.label}</p>
                      <p className="text-[11px] text-muted-foreground">{step.desc}</p>
                    </div>
                  </div>
                );
              })}
            </div>

            <div className="flex items-center gap-2 mt-5 p-3 rounded-xl bg-amber-500/10 border border-amber-500/20">
              <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
              <p className="text-[11px] text-amber-300/90">Do not close the app while the data purge is in progress.</p>
            </div>
          </>
        )}
      </motion.div>
    </div>
  );
}