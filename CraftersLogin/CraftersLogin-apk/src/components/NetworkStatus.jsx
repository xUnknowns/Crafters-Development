import { useEffect, useState } from "react";
import { Capacitor } from "@capacitor/core";
import { Network } from "@capacitor/network";
import { motion, AnimatePresence } from "framer-motion";
import { WifiOff } from "lucide-react";

// Device connectivity status. Cached local data remains available while offline.
export default function NetworkStatus() {
  const [online, setOnline] = useState(typeof navigator !== "undefined" ? navigator.onLine : true);

  useEffect(() => {
    let nativeListener;
    let disposed = false;
    const on = () => setOnline(true);
    const off = () => setOnline(false);

    window.addEventListener("online", on);
    window.addEventListener("offline", off);

    if (Capacitor.isNativePlatform?.()) {
      Network.getStatus().then((status) => {
        if (!disposed) setOnline(status.connected);
      }).catch(() => {});
      Network.addListener("networkStatusChange", (status) => {
        if (!disposed) setOnline(status.connected);
      }).then((listener) => { nativeListener = listener; }).catch(() => {});
    }

    return () => {
      disposed = true;
      window.removeEventListener("online", on);
      window.removeEventListener("offline", off);
      nativeListener?.remove?.();
    };
  }, []);

  return (
    <AnimatePresence>
      {!online && (
        <motion.div
          initial={{ y: -40, opacity: 0 }}
          animate={{ y: 0, opacity: 1 }}
          exit={{ y: -40, opacity: 0 }}
          className="fixed top-3 left-1/2 -translate-x-1/2 z-[120] flex items-center gap-2 px-4 py-2 rounded-full bg-destructive text-destructive-foreground text-xs font-medium shadow-lg shadow-black/30"
        >
          <WifiOff className="w-3.5 h-3.5" /> Offline · Showing cached data
        </motion.div>
      )}
    </AnimatePresence>
  );
}
