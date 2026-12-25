const DATE_FORMATTER = new Intl.DateTimeFormat("en", { dateStyle: "medium" });
const DAY_MS = 86_400_000;

export function formatDate(ms: number | null): string {
  if (ms === null || !Number.isFinite(ms) || ms <= 0) return "Unknown";
  return DATE_FORMATTER.format(new Date(ms));
}

export function formatPlaytime(ms: number | null): string {
  if (ms === null || !Number.isFinite(ms) || ms < 0) return "—";
  const totalMinutes = Math.floor(ms / 60_000);
  const days = Math.floor(totalMinutes / 1440);
  const hours = Math.floor((totalMinutes % 1440) / 60);
  const minutes = totalMinutes % 60;
  if (days > 0) return `${days}d ${hours}h`;
  if (hours > 0) return `${hours}h ${minutes}m`;
  return `${minutes}m`;
}

export function formatSessionClock(ms: number): string {
  const totalSeconds = Math.max(0, Math.floor(ms / 1000));
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  return [hours, minutes, seconds].map((value) => String(value).padStart(2, "0")).join(":");
}

export function formatLastConnected(ms: number | null): string {
  if (ms === null || !Number.isFinite(ms)) return "";
  const now = Date.now();
  const diff = Math.max(0, now - ms);
  if (diff < DAY_MS && new Date(ms).toDateString() === new Date(now).toDateString()) return "Today";
  if (diff < 2 * DAY_MS) return "Yesterday";
  if (diff < 7 * DAY_MS) return `${Math.floor(diff / DAY_MS)} days ago`;
  return DATE_FORMATTER.format(new Date(ms));
}

export function maskIp(ip: string): string {
  return ip.replace(/[0-9a-fA-F]/g, "•");
}
