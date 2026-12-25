import { motion } from "framer-motion";
import { AlertTriangle, CheckCircle2, Info, type LucideIcon } from "lucide-react";

export type ToastTone = "info" | "success" | "error";

export interface ToastMessage {
  id: number;
  message: string;
  tone: ToastTone;
}

const TONE_STYLES: Record<ToastTone, { icon: LucideIcon; className: string }> = {
  info: { icon: Info, className: "border-border" },
  success: { icon: CheckCircle2, className: "border-success/40" },
  error: { icon: AlertTriangle, className: "border-danger/40" },
};

export default function Toast({ toast }: { toast: ToastMessage }) {
  const { icon: Icon, className } = TONE_STYLES[toast.tone];

  return (
    <motion.div
      role="status"
      aria-live="polite"
      initial={{ opacity: 0, y: 24 }}
      animate={{ opacity: 1, y: 0 }}
      exit={{ opacity: 0, y: 12 }}
      transition={{ type: "spring", stiffness: 420, damping: 32 }}
      className="pointer-events-none fixed inset-x-0 bottom-[calc(env(safe-area-inset-bottom)+16px)] z-[60] flex justify-center px-4"
    >
      <div
        className={`glass flex max-w-[448px] items-start gap-2.5 rounded-2xl border px-4 py-3 shadow-2xl ${className}`}
      >
        <Icon
          className={`mt-0.5 h-4 w-4 shrink-0 ${
            toast.tone === "success"
              ? "text-success"
              : toast.tone === "error"
                ? "text-danger"
                : "text-primary"
          }`}
          aria-hidden="true"
        />
        <p className="text-sm font-medium leading-snug text-foreground">{toast.message}</p>
      </div>
    </motion.div>
  );
}
