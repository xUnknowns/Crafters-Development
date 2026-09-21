import React, { useEffect, useState } from "react";
import { motion, AnimatePresence } from "framer-motion";
import { Box } from "lucide-react";

// Splash de entrada: se muestra siempre al abrir/reiniciar la app y se desvanece.
export default function SplashScreen() {
  const [show, setShow] = useState(true);

  useEffect(() => {
    const t = setTimeout(() => setShow(false), 1900);
    return () => clearTimeout(t);
  }, []);

  return (
    <AnimatePresence>
      {show && (
        <motion.div
          exit={{ opacity: 0 }}
          transition={{ duration: 0.6, ease: "easeInOut" }}
          className="fixed inset-0 z-[200] bg-background flex flex-col items-center justify-center"
        >
          <motion.div
            initial={{ scale: 0.6, opacity: 0 }}
            animate={{ scale: 1, opacity: 1 }}
            transition={{ duration: 0.5, ease: "easeOut" }}
            className="w-20 h-20 rounded-2xl bg-primary/15 flex items-center justify-center mb-5"
          >
            <motion.div
              animate={{ scale: [1, 1.12, 1] }}
              transition={{ duration: 1.2, repeat: Infinity, ease: "easeInOut" }}
            >
              <Box className="w-10 h-10 text-primary" strokeWidth={2} />
            </motion.div>
          </motion.div>

          <motion.h1
            initial={{ opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: 0.25, duration: 0.4 }}
            className="text-xl font-bold tracking-tight"
          >
            CraftersLogin
          </motion.h1>
          <motion.p
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            transition={{ delay: 0.5 }}
            className="text-xs text-muted-foreground mt-1"
          >
            Loading admin dashboard…
          </motion.p>

          <motion.div
            initial={{ width: 0 }}
            animate={{ width: 120 }}
            transition={{ delay: 0.2, duration: 1.4, ease: "easeInOut" }}
            className="h-1 rounded-full bg-primary mt-6"
          />
        </motion.div>
      )}
    </AnimatePresence>
  );
}