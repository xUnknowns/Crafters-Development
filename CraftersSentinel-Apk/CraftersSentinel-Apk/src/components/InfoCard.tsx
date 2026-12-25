import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

export function InfoCard({
  title,
  icon: Icon,
  children,
}: {
  title: string;
  icon: LucideIcon;
  children: ReactNode;
}) {
  return (
    <section className="rounded-3xl border border-border/70 bg-surface-2/50 px-4 py-3.5">
      <h4 className="flex items-center gap-2 text-[11px] font-semibold uppercase tracking-[0.16em] text-muted-foreground">
        <Icon className="h-3.5 w-3.5 text-primary/90" aria-hidden="true" />
        {title}
      </h4>
      <dl className="mt-1.5 divide-y divide-border/50">{children}</dl>
    </section>
  );
}

export function InfoRow({
  label,
  value,
  children,
}: {
  label: string;
  value?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <div className="flex items-center justify-between gap-3 py-2.5 first:pt-1.5 last:pb-0.5">
      <dt className="shrink-0 text-[13px] text-muted-foreground">{label}</dt>
      <dd className="min-w-0 text-right text-sm font-medium text-foreground">
        {children ?? value}
      </dd>
    </div>
  );
}
