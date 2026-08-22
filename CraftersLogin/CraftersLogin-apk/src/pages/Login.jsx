import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { LogIn, KeyRound } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { connectWorker, getWorkerState } from "@/lib/workerService";
import { useToast } from "@/components/ui/use-toast";

export default function Login() {
  const navigate = useNavigate();
  const { toast } = useToast();
  const [pairingCode, setPairingCode] = useState("");
  const [isLoading, setIsLoading] = useState(false);

  const handlePair = async (e) => {
    e.preventDefault();
    if (!pairingCode) return;
    setIsLoading(true);
    
    try {
      await connectWorker({ pairingCode });
      
      const checkState = setInterval(() => {
        const state = getWorkerState();
        if (state.status === "connected") {
          clearInterval(checkState);
          setIsLoading(false);
          toast({
            title: "Paired Successfully",
            description: "You are now connected to the CraftersLogin server.",
          });
          navigate("/");
        } else if (state.status === "error") {
          clearInterval(checkState);
          setIsLoading(false);
          toast({
            variant: "destructive",
            title: "Pairing Failed",
            description: state.error || "The pairing code was rejected.",
          });
        }
      }, 500);
      
      setTimeout(() => {
        clearInterval(checkState);
        if (isLoading) {
          setIsLoading(false);
          toast({
            variant: "destructive",
            title: "Timeout",
            description: "Timed out waiting for server response.",
          });
        }
      }, 15000);
      
    } catch (error) {
      setIsLoading(false);
      toast({
        variant: "destructive",
        title: "Connection Error",
        description: error.message,
      });
    }
  };

  return (
    <AuthLayout icon={KeyRound} title="Pair Device" subtitle="Enter the pairing code from the game server">
      <form onSubmit={handlePair} className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          Use the command <span className="font-mono text-primary">/cl pair</span> in-game to generate a code.
        </p>
        
        <div className="space-y-2">
          <Input
            value={pairingCode}
            onChange={(e) => setPairingCode(e.target.value)}
            placeholder="e.g. A1!b2C#d3E$f4G%h5..."
            disabled={isLoading}
            className="font-mono text-center"
          />
        </div>
        
        <Button type="submit" className="w-full h-12 font-medium" disabled={isLoading || !pairingCode}>
          {isLoading ? "Connecting..." : "Pair Device"}
        </Button>
      </form>
    </AuthLayout>
  );
}
