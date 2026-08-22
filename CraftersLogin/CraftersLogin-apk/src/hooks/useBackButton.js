import { useEffect } from "react";
import { useNavigate, useLocation } from "react-router-dom";

// Interceptar el boton Atras de Android (Capacitor) para navegar entre vistas
// o pedir confirmacion antes de salir. En web, el navegador gestiona el historial.
export function useBackButton() {
  const navigate = useNavigate();
  const location = useLocation();

  useEffect(() => {
    const Cap = typeof window !== "undefined" ? window.Capacitor : undefined;
    if (!Cap || !Cap.isNativePlatform || !Cap.isNativePlatform()) return;
    const App = Cap.Plugins?.App;
    if (!App) return;

    let listener;
    App.addListener("backButton", () => {
      if (location.pathname !== "/") { navigate(-1); return; }
      if (window.history.length > 1) { navigate(-1); return; }
      if (window.confirm("Exit CraftersLogin?")) App.exitApp?.();
    }).then((l) => { listener = l; });

    return () => { listener?.remove?.(); };
  }, [navigate, location]);
}