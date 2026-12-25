import type { ConnectionStatus } from "../services/relay";

const STATUS_META: Record<
  ConnectionStatus,
  { label: string; dot: string; pulse: boolean; text: string; frame: string }
> = {
  connected: {
    label: "Connected",
    dot: "bg-success",
    pulse: true,
    text: "text-success",
    frame: "border-success/30 bg-success/10",
  },
  connecting: {
    label: "Connecting",
    dot: "bg-warning",
    pulse: true,
    text: "text-warning",
    frame: "border-warning/30 bg-warning/10",
  },
  reconnecting: {
    label: "Reconnecting",
    dot: "bg-warning",
    pulse: true,
    text: "text-warning",
    frame: "border-warning/30 bg-warning/10",
  },
  disconnected: {
    label: "Disconnected",
    dot: "bg-danger",
    pulse: false,
    text: "text-danger",
    frame: "border-danger/30 bg-danger/10",
  },
};

export default function StatusPill({
  status,
  className = "",
}: {
  status: ConnectionStatus;
  className?: string;
}) {
  const meta = STATUS_META[status];

  return (
    <span
      aria-live="polite"
      className={`inline-flex items-center gap-2 rounded-full border px-3 py-1 text-xs font-medium ${meta.frame} ${meta.text} ${className}`}
    >
      <span className="relative flex h-2 w-2" aria-hidden="true">
        <span
          className={`absolute inline-flex h-full w-full rounded-full opacity-60 ${meta.dot} ${
            meta.pulse ? "animate-ping" : ""
          }`}
        />
        <span className={`relative inline-flex h-2 w-2 rounded-full ${meta.dot}`} />
      </span>
      {meta.label}
    </span>
  );
}
