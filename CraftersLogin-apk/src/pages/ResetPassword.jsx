import { useNavigate } from "react-router-dom";
import { ArrowLeft, Lock } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function ResetPassword() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={Lock} title="Plugin-managed access" subtitle="Password changes are managed by the Minecraft server">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          Server access is controlled by the CraftersLogin plugin. Use a new pairing code when administrator approval is required.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          <ArrowLeft className="w-4 h-4 mr-2" /> Back to sign-in
        </Button>
      </div>
    </AuthLayout>
  );
}
