import React from "react";
import ReactDOM from "react-dom/client";
import App from "@/App.jsx";
import AppErrorBoundary from "@/components/AppErrorBoundary";
import "@/index.css";
import { hydratePreferences } from "@/lib/preferences";

// Some Android WebViews do not expose ResizeObserver, which is used by the
// chart containers. Provide a small first-render fallback in that case.
if (typeof window !== "undefined" && typeof window.ResizeObserver === "undefined") {
  window.ResizeObserver = class ResizeObserver {
    constructor(callback) { this.callback = callback; this.elements = new Set(); }
    observe(element) {
      this.elements.add(element);
      this.callback([{ target: element, contentRect: element.getBoundingClientRect() }]);
    }
    unobserve(element) { this.elements.delete(element); }
    disconnect() { this.elements.clear(); }
  };
}

function renderApp() {
  const root = document.getElementById("root");
  if (!root) return;

  ReactDOM.createRoot(root).render(
    <React.StrictMode>
      <AppErrorBoundary>
        <App />
      </AppErrorBoundary>
    </React.StrictMode>
  );
}

// Preference hydration is optional. It must never block the first render.
void hydratePreferences().catch((error) => {
  console.warn("Preferences hydration skipped", error);
});

renderApp();
