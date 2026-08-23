import { useState } from "react";
import { ShieldCheck, KeyRound, Loader2 } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/lib/AuthContext";

const PAIRING_CODE_PATTERN = /^(?=.{16,48}$)(?=.*[A-Z])(?=.*[a-z])(?=.*[0-9])(?=.*[^A-Za-z0-9])[\x21-\x7E]+$/;
const MIN_LENGTH = 16;
const MAX_LENGTH = 48;

export default function Login() {
  const { authenticateWithCode, isLoadingAuth, authError, workerState, deviceId } = useAuth();
  const [code, setCode] = useState("");
  const [localError, setLocalError] = useState("");

  const submit = async (event) => {
    event.preventDefault();
    const value = code.trim();
    if (value.length < MIN_LENGTH || value.length > MAX_LENGTH || !PAIRING_CODE_PATTERN.test(value)) {
      setLocalError("Enter the pairing code exactly as shown by /crafterslogin pair, including uppercase, lowercase, a number, and a symbol.");
      return;
    }
    setLocalError("");
    try {
      await authenticateWithCode(value);
    } catch {
      // AuthContext exposes the user-facing error.
    }
  };

  const error = localError || authError?.message || workerState.error;

  return (
    <AuthLayout icon={ShieldCheck} title="Administrator verification" subtitle="Approval from your CraftersLogin plugin is required">
      <form className="space-y-4" onSubmit={submit}>
        <div className="rounded-2xl border border-primary/20 bg-primary/5 p-4 text-center">
          <KeyRound className="mx-auto mb-2 h-7 w-7 text-primary" />
          <p className="text-sm text-foreground">Enter the one-time code generated in Minecraft.</p>
          <p className="mt-1 text-[11px] text-muted-foreground">The dashboard opens only after the plugin confirms this device.</p>
        </div>

        <label className="block">
          <span className="text-[11px] font-semibold uppercase tracking-wide text-muted-foreground">Pairing code</span>
          <input
            autoFocus
            autoComplete="one-time-code"
            inputMode="text"
            spellCheck="false"
            value={code}
            onChange={(event) => setCode(event.target.value.slice(0, MAX_LENGTH))}
            placeholder="Paste the pairing code"
            className="mt-1 w-full rounded-xl border border-border bg-background px-3 py-3 font-mono text-sm tracking-wider outline-none focus:ring-2 focus:ring-primary/40"
            aria-label="Pairing code"
          />
        </label>

        {error && <p className="text-xs text-destructive" role="alert">{error}</p>}

        <Button className="h-12 w-full font-medium" type="submit" disabled={isLoadingAuth}>
          {isLoadingAuth ? <><Loader2 className="mr-2 h-4 w-4 animate-spin" />Waiting for plugin approval…</> : "Verify device"}
        </Button>

        <p className="text-center text-[10px] text-muted-foreground">Device ID: <span className="font-mono">{deviceId.slice(0, 12)}…</span></p>
      </form>
    </AuthLayout>
  );
}
