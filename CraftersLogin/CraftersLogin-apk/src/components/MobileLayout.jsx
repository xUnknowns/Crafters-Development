import React from "react";
import { Outlet, useLocation, useNavigate } from "react-router-dom";
import { LayoutDashboard, Users, BarChart3, Settings } from "lucide-react";
import { cn } from "@/lib/utils";

const tabs = [
  { label: "Home", icon: LayoutDashboard, path: "/" },
  { label: "Users", icon: Users, path: "/usuarios" },
  { label: "Statistics", icon: BarChart3, path: "/estadisticas" },
  { label: "Settings", icon: Settings, path: "/ajustes" },
];

export default function MobileLayout() {
  const location = useLocation();
  const navigate = useNavigate();

  return (
    <div className="min-h-screen bg-background text-foreground flex flex-col items-center font-body">
      <div className="w-full max-w-md flex-1 flex flex-col min-h-screen">
        <main className="flex-1 overflow-y-auto pb-24">
          <Outlet />
        </main>
        <nav className="fixed bottom-0 left-1/2 -translate-x-1/2 w-full max-w-md z-50">
          <div className="mx-3 mb-3 rounded-2xl border border-border bg-card/90 backdrop-blur-xl shadow-2xl shadow-black/40 flex items-center justify-around px-2 py-2">
            {tabs.map(({ label, icon: Icon, path }) => {
              const active = location.pathname === path;
              return (
                <button
                  key={path}
                  onClick={() => navigate(path)}
                  className={cn(
                    "flex flex-col items-center gap-1 px-3 py-1.5 rounded-xl transition-all duration-300",
                    active ? "text-primary" : "text-muted-foreground hover:text-foreground"
                  )}
                >
                  <div className={cn(
                    "flex items-center justify-center w-9 h-9 rounded-xl transition-all duration-300",
                    active ? "bg-primary/15 scale-105" : "bg-transparent"
                  )}>
                    <Icon className="w-5 h-5" strokeWidth={active ? 2.5 : 2} />
                  </div>
                  <span className={cn("text-[10px] font-medium tracking-wide", active && "font-semibold")}>{label}</span>
                </button>
              );
            })}
          </div>
        </nav>
      </div>
    </div>
  );
}