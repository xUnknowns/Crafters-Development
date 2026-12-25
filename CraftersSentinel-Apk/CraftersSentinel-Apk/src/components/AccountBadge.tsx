import { Blocks, Crown, Shield, type LucideIcon } from "lucide-react";
import type { AccountType } from "../types/player";

const BADGE_META: Record<
  AccountType,
  { label: string; icon: LucideIcon; className: string }
> = {
  premium: {
    label: "Premium",
    icon: Crown,
    className: "border-primary/35 bg-primary/10 text-primary",
  },
  cracked: {
    label: "Cracked",
    icon: Shield,
    className: "border-border bg-surface-2 text-muted-foreground",
  },
  bedrock: {
    label: "Bedrock",
    icon: Blocks,
    className: "border-border bg-surface-2 text-foreground/80",
  },
};

export default function AccountBadge({
  accountType,
  size = "md",
}: {
  accountType: AccountType;
  size?: "sm" | "md";
}) {
  const meta = BADGE_META[accountType];
  const Icon = meta.icon;

  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full border font-medium ${
        size === "sm" ? "px-2 py-0.5 text-[11px]" : "px-2.5 py-1 text-xs"
      } ${meta.className}`}
    >
      <Icon className={size === "sm" ? "h-3 w-3" : "h-3.5 w-3.5"} aria-hidden="true" />
      {meta.label}
    </span>
  );
}
