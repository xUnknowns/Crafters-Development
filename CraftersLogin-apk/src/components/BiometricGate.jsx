import React, { useEffect, useState } from "react";
import { motion } from "framer-motion";
import { Fingerprint } from "lucide-react";
import { pref } from "@/lib/preferences";

// Biometric Lock: cuando esta activado, pide autenticación del dispositivo al abrir la app.
// Usa el autenticador de plataforma (WebAuthn) que en el movil se traduce a huella/rostro/PIN.
// En el build nativo con Capacitor se puede sustituir por @capacitor-community/native-biometric.
export default function BiometricGate({ children }) {
  const enabled = pref.get("cl_biometric", "off") === "on";
  const [unlocked, setUnlocked] = useState(!enabled);
  const [attempt, setAttempt] = useState(0);
  const [status, setStatus] = useState("");

  useEffect(() => {
    if (!enabled || unlocked) return;
    let cancelled = false;
    (async () => {
      try {
        const hasWebAuthn = !!window.PublicKeyCredential?.isUserVerifyingPlatformAuthenticatorAvailable;
        const supported = hasWebAuthn && await window.PublicKeyCredential.isUserVerifyingPlatformAuthenticatorAvailable();
        if (!supported) { if (!cancelled) setStatus("unsupported"); return; }
        const challenge = new Uint8Array(32);
        crypto.getRandomValues(challenge);
        const cred = await navigator.credentials.get({
          publicKey: { challenge, timeout: 60000, userVerification: "required" },
        });
        if (cancelled) return;
        if (cred) setUnlocked(true);
        else setStatus("failed");
      } catch {
        if (!cancelled) setStatus("failed");
      }
    })();
    return () => { cancelled = true; };
  }, [enabled, unlocked, attempt]);

  if (unlocked) return children;

  return (
    <div className="fixed inset-0 z-[150] bg-background flex flex-col items-center justify-center p-6">
      <motion.div
        initial={{ scale: 0.9, opacity: 0 }}
        animate={{ scale: 1, opacity: 1 }}
        className="flex flex-col items-center text-center"
      >
        <div className="w-16 h-16 rounded-2xl bg-primary/15 flex items-center justify-center mb-4">
          <Fingerprint className="w-8 h-8 text-primary" />
        </div>
        <h2 className="text-lg font-bold">Biometric Lock</h2>
        <p className="text-xs text-muted-foreground mt-1 max-w-xs">
          {status === "unsupported"
            ? "Your device does not have biometric authentication configured. Set it up in system settings or disable biometric lock in Settings."
            : "Authenticate with your fingerprint or face to continue."}
        </p>
        {status === "failed" && (
          <p className="text-xs text-destructive mt-2">Verification failed. Try again.</p>
        )}
        <button
          onClick={() => { setStatus(""); setAttempt((a) => a + 1); }}
          className="mt-5 px-5 py-2.5 rounded-xl bg-primary text-primary-foreground text-sm font-semibold flex items-center gap-1.5"
        >
          <Fingerprint className="w-4 h-4" /> Try Again
        </button>
      </motion.div>
    </div>
  );
}