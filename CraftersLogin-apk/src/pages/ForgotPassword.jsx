import { useNavigate } from "react-router-dom";
import { ArrowLeft, Mail } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function ForgotPassword() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={Mail} title="Administrator pairing" subtitle="Password recovery is not used for server access">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          Server access is granted only after the CraftersLogin plugin approves this device with a one-time pairing code.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          <ArrowLeft className="w-4 h-4 mr-2" /> Back to sign-in
        </Button>
      </div>
    </AuthLayout>
  );
}
