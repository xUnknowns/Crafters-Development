import { useNavigate } from "react-router-dom";
import { UserPlus } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function Register() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={UserPlus} title="Plugin-managed access" subtitle="Account creation is managed by the Minecraft server">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          The dashboard is available only after the CraftersLogin plugin approves this device with a one-time pairing code.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          Open sign-in
        </Button>
      </div>
    </AuthLayout>
  );
}
