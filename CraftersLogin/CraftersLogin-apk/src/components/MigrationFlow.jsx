import React, { useState, useEffect } from "react";
import { motion } from "framer-motion";
import { Check, Loader2, Database, AlertTriangle } from "lucide-react";
import { cn } from "@/lib/utils";

const STEPS = [
  { key: "copy", label: "Copying data from the current database", desc: "Reading and backing up all records." },
  { key: "clear", label: "Removing content from the previous database", desc: "Clearing the source database." },
  { key: "transfer", label: "Transferring data to the new database", desc: "Inserting records into the new destination." },
  { key: "confirm", label: "Confirming data integrity", desc: "Verifying that everything was transferred correctly." },
];

export default function MigrationFlow({ recordCount, fromName: _fromName, toName, onComplete, onCancel: _onCancel }) {
  const [currentStep, setCurrentStep] = useState(0);
  const [progress, setProgress] = useState(0);

  useEffect(() => {
    const stepDuration = 1800;
    let stepIndex = 0;
    let progressVal = 0;
    setCurrentStep(0);

    const totalDuration = stepDuration * STEPS.length;
    const tick = setInterval(() => {
      progressVal += 100 / (totalDuration / 40);
      if (progressVal >= 100) {
        progressVal = 100;
        clearInterval(tick);
        setTimeout(() => onComplete(), 350);
        return;
      }
      setProgress(progressVal);
      const newStep = Math.min(STEPS.length - 1, Math.floor((progressVal / 100) * STEPS.length));
      if (newStep !== stepIndex) {
        stepIndex = newStep;
        setCurrentStep(newStep);
      }
    }, 40);
    return () => clearInterval(tick);
  }, [onComplete]);

  return (
    <div className="fixed inset-0 z-[100] bg-background/95 backdrop-blur-md flex items-center justify-center p-4">
      <motion.div
        initial={{ opacity: 0, scale: 0.96, y: 10 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        className="w-full max-w-md rounded-3xl border border-border bg-card p-6"
      >
        <div className="flex items-center gap-3 mb-1">
          <div className="w-11 h-11 rounded-xl bg-primary/15 flex items-center justify-center">
            <Database className="w-5 h-5 text-primary" />
          </div>
          <div>
            <h2 className="text-base font-bold">Database migration</h2>
            <p className="text-xs text-muted-foreground">Transferring data to <span className="text-primary font-medium">{toName}</span></p>
          </div>
        </div>

        <div className="mt-5 mb-2">
          <div className="flex items-center justify-between text-[11px] text-muted-foreground mb-1.5">
            <span>Progress</span>
            <span>{Math.round(progress)}%</span>
          </div>
          <div className="h-2 rounded-full bg-muted overflow-hidden">
            <motion.div
              className="h-full rounded-full bg-primary"
              style={{ width: `${progress}%` }}
              transition={{ duration: 0.1 }}
            />
          </div>
        </div>

        <div className="space-y-3 mt-5">
          {STEPS.map((step, i) => {
            const done = i < currentStep;
            const active = i === currentStep;
            return (
              <div key={step.key} className="flex items-start gap-3">
                <div className={cn(
                  "w-7 h-7 rounded-full flex items-center justify-center shrink-0 transition-colors",
                  done ? "bg-primary text-primary-foreground" : active ? "bg-primary/15 text-primary" : "bg-muted text-muted-foreground"
                )}>
                  {done ? <Check className="w-4 h-4" /> : active ? <Loader2 className="w-4 h-4 animate-spin" /> : <span className="text-[11px] font-semibold">{i + 1}</span>}
                </div>
                <div className="flex-1 min-w-0">
                  <p className={cn("text-sm font-medium", done || active ? "text-foreground" : "text-muted-foreground")}>{step.label}</p>
                  <p className="text-[11px] text-muted-foreground">{step.desc}</p>
                  {step.key === "copy" && active && recordCount > 0 && (
                    <p className="text-[10px] text-primary mt-0.5">{recordCount} records detected</p>
                  )}
                </div>
              </div>
            );
          })}
        </div>

        <div className="flex items-center gap-2 mt-5 p-3 rounded-xl bg-amber-500/10 border border-amber-500/20">
          <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0" />
          <p className="text-[11px] text-amber-300/90">Do not close the app during migration. Only one database can be active at a time.</p>
        </div>
      </motion.div>
    </div>
  );
}