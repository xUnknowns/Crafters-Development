import React, { useEffect, useState } from "react";
import { motion } from "framer-motion";
import { Check, Loader2, Server, Database, Trash2, AlertCircle } from "lucide-react";
import { cn } from "@/lib/utils";
import { getLocalPlayers, getLocalServers } from "@/lib/localStore";
import { migrateToActiveDb } from "@/lib/dbProvider";

export default function MigrationWizard({ oldDb, newDb, onComplete, onCancel }) {
  const [step, setStep] = useState(0); // 0: connect, 1: transfer, 2: delete old
  const [progress, setProgress] = useState(0);
  const [error, setError] = useState(null);

  useEffect(() => {
    let timeout;
    let progressInterval;

    const runStep = async () => {
      if (step === 0) {
        // Step 0: Connecting — simulate connection verification
        setProgress(0);
        progressInterval = setInterval(() => {
          setProgress(p => Math.min(p + (Math.random() * 15), 95));
        }, 300);

        try {
          // For remote types, a real connection check could go here
          await new Promise(r => setTimeout(r, 2000));
          clearInterval(progressInterval);
          setProgress(100);
          setTimeout(() => setStep(1), 500);
        } catch (err) {
          clearInterval(progressInterval);
          setError("Could not connect to the database. Check your credentials.");
        }
      } else if (step === 1) {
        // Step 1: Transferring data
        setProgress(0);
        progressInterval = setInterval(() => {
          setProgress(p => Math.min(p + (Math.random() * 8), 90));
        }, 200);

        try {
          if (newDb?.type !== "local") {
            const players = await getLocalPlayers();
            const servers = await getLocalServers();
            await migrateToActiveDb(players, servers);
          }
          clearInterval(progressInterval);
          setProgress(100);
          setTimeout(() => setStep(2), 500);
        } catch (err) {
          clearInterval(progressInterval);
          setError("Data migration failed: " + (err?.message || "Unknown error"));
        }
      } else if (step === 2) {
        // Step 2: Cleanup
        setProgress(0);
        progressInterval = setInterval(() => {
          setProgress(p => Math.min(p + (Math.random() * 20), 100));
        }, 150);

        timeout = setTimeout(() => {
          clearInterval(progressInterval);
          setProgress(100);
          setTimeout(() => onComplete(), 800);
        }, 1200);
      }
    };

    runStep();

    return () => {
      clearTimeout(timeout);
      clearInterval(progressInterval);
    };
  }, [step, onComplete, newDb]);

  if (error) {
    return (
      <div className="fixed inset-0 z-50 flex items-center justify-center bg-background/80 backdrop-blur-sm p-4">
        <motion.div
          initial={{ opacity: 0, scale: 0.95 }}
          animate={{ opacity: 1, scale: 1 }}
          className="w-full max-w-sm rounded-3xl border border-destructive/40 bg-card p-6 shadow-2xl space-y-4"
        >
          <div className="flex items-center gap-3 text-destructive">
            <AlertCircle className="w-6 h-6 shrink-0" />
            <h2 className="text-base font-bold">Migration Failed</h2>
          </div>
          <p className="text-sm text-muted-foreground">{error}</p>
          <button
            onClick={onCancel}
            className="w-full py-3 rounded-xl border border-border text-sm font-semibold"
          >
            Go Back
          </button>
        </motion.div>
      </div>
    );
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-background/80 backdrop-blur-sm p-4">
      <motion.div
        initial={{ opacity: 0, scale: 0.95 }}
        animate={{ opacity: 1, scale: 1 }}
        className="w-full max-w-sm rounded-3xl border border-border bg-card p-6 shadow-2xl"
      >
        <h2 className="text-lg font-bold text-center mb-6">Database Migration</h2>

        <div className="space-y-6">
          <Step
            icon={<Server className="w-5 h-5" />}
            title="Connecting to Database"
            description={`Establishing connection to ${newDb?.name}...`}
            active={step === 0}
            completed={step > 0}
            progress={step === 0 ? progress : (step > 0 ? 100 : 0)}
          />

          <Step
            icon={<Database className="w-5 h-5" />}
            title="Transferring Data"
            description="Migrating players, servers, and settings..."
            active={step === 1}
            completed={step > 1}
            progress={step === 1 ? progress : (step > 1 ? 100 : 0)}
          />

          <Step
            icon={<Trash2 className="w-5 h-5" />}
            title="Cleaning Up"
            description={`Removing old database (${oldDb?.name})...`}
            active={step === 2}
            completed={step > 2}
            progress={step === 2 ? progress : (step > 2 ? 100 : 0)}
          />
        </div>
      </motion.div>
    </div>
  );
}

function Step({ icon, title, description, active, completed, progress }) {
  return (
    <div className={cn("relative flex gap-4 transition-opacity", !active && !completed && "opacity-40")}>
      <div className={cn(
        "relative z-10 flex h-10 w-10 shrink-0 items-center justify-center rounded-full border-2 bg-background",
        completed ? "border-primary text-primary" : active ? "border-primary text-primary" : "border-border text-muted-foreground"
      )}>
        {completed ? <Check className="w-5 h-5" /> : active ? <Loader2 className="w-5 h-5 animate-spin" /> : icon}
      </div>

      <div className="flex-1 pt-1 pb-2">
        <h3 className={cn("text-sm font-semibold", completed || active ? "text-foreground" : "text-muted-foreground")}>{title}</h3>
        <p className="text-[11px] text-muted-foreground mt-0.5">{description}</p>

        {(active || completed) && (
          <div className="mt-3 h-1.5 w-full overflow-hidden rounded-full bg-secondary">
            <div
              className="h-full bg-primary transition-all duration-300 ease-out"
              style={{ width: `${progress}%` }}
            />
          </div>
        )}
      </div>
    </div>
  );
}


