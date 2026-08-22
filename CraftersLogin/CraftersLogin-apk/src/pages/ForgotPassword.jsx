import { useNavigate } from "react-router-dom";
import { ArrowLeft, Mail } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function ForgotPassword() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={Mail} title="Demo mode" subtitle="Password recovery is disabled in this local prototype">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          There is no external account service connected. Your local demo data does not require a password.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          <ArrowLeft className="w-4 h-4 mr-2" /> Back to dashboard
        </Button>
      </div>
    </AuthLayout>
  );
}
