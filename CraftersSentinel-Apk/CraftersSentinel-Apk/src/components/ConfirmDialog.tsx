import { motion } from "framer-motion";
import type { LucideIcon } from "lucide-react";

interface ConfirmDialogProps {
  title: string;
  description: string;
  confirmLabel: string;
  tone: "primary" | "danger";
  icon: LucideIcon;
  onCancel: () => void;
  onConfirm: () => void;
}

export default function ConfirmDialog({
  title,
  description,
  confirmLabel,
  tone,
  icon: Icon,
  onCancel,
  onConfirm,
}: ConfirmDialogProps) {
  const confirmClasses =
    tone === "danger" ? "bg-danger text-danger-foreground" : "bg-primary text-primary-foreground";
  const iconClasses =
    tone === "danger"
      ? "border-danger/30 bg-danger/10 text-danger"
      : "border-primary/30 bg-primary/10 text-primary";

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center px-5">
      <motion.button
        type="button"
        aria-label="Cancel"
        onClick={onCancel}
        initial={{ opacity: 0 }}
        animate={{ opacity: 1 }}
        exit={{ opacity: 0 }}
        className="absolute inset-0 bg-background/85 backdrop-blur-sm"
      />
      <motion.div
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="confirm-title"
        aria-describedby="confirm-description"
        initial={{ opacity: 0, scale: 0.94, y: 12 }}
        animate={{ opacity: 1, scale: 1, y: 0 }}
        exit={{ opacity: 0, scale: 0.96, y: 8 }}
        transition={{ type: "spring", stiffness: 420, damping: 32 }}
        className="relative w-full max-w-[400px] rounded-3xl border border-border bg-surface p-5 shadow-2xl"
      >
        <div
          className={`flex h-11 w-11 items-center justify-center rounded-2xl border ${iconClasses}`}
        >
          <Icon className="h-5 w-5" aria-hidden="true" />
        </div>
        <h2 id="confirm-title" className="mt-4 font-display text-lg font-semibold text-foreground">
          {title}
        </h2>
        <p
          id="confirm-description"
          className="mt-1.5 text-sm leading-relaxed text-muted-foreground"
        >
          {description}
        </p>
        <div className="mt-5 flex gap-2.5">
          <button
            type="button"
            onClick={onCancel}
            className="h-11 flex-1 rounded-2xl border border-border bg-surface-2 text-sm font-semibold text-foreground transition active:scale-[0.98]"
          >
            Cancel
          </button>
          <button
            type="button"
            autoFocus
            onClick={onConfirm}
            className={`h-11 flex-1 rounded-2xl text-sm font-semibold transition active:scale-[0.98] ${confirmClasses}`}
          >
            {confirmLabel}
          </button>
        </div>
      </motion.div>
    </div>
  );
}
